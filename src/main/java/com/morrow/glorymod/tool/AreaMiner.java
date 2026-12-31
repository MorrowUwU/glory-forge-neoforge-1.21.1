package com.morrow.glorymod.tool;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.material.MaterialMining;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.weapon.MiningProfile;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * 按主导材料范围的范围连锁挖掘（镐/铲/锄/剪，也可经 weapon_types mechanics.chainMine 配置给任意类型）。
 *
 * <p>挖掘中心方块时，在其垂直于玩家视线主轴的平面上按材料 {@code range}（1=1×1 即不扩展，3=3×3，5=5×5）
 * 连锁破坏同一平面内的可挖方块。挖掘等级与掉落正确性由武器的 TOOL 组件决定（如木镐不会连锁挖掉钻石矿）。
 * 每多破坏 1 个方块扣 1 点耐久；潜行或矿石/工具范围外方块不触发；中心方块本身由原版本挖掘流程处理。</p>
 */
@EventBusSubscriber(modid = GloryForge.MODID)
public final class AreaMiner {

    private static boolean mining;

    private AreaMiner() {
    }

    /** 计算垂直于视线主轴平面的候选位置（纯几何函数，便于单测）。center 本身不包含在返回值内。 */
    public static List<BlockPos> planeOffsets(BlockPos center, Direction.Axis planeAxis, int range) {
        List<BlockPos> out = new ArrayList<>();
        int r = com.morrow.glorymod.material.MaterialMining.normalizeRange(range);
        int half = (r - 1) / 2;
        for (int a = -half; a <= half; a++) {
            for (int b = -half; b <= half; b++) {
                if (a == 0 && b == 0) {
                    continue; // 中心方块已由原版破坏
                }
                BlockPos p = switch (planeAxis) {
                    case Y -> center.offset(a, 0, b);
                    case X -> center.offset(0, a, b);
                    case Z -> center.offset(a, b, 0);
                };
                out.add(p);
            }
        }
        return out;
    }

    /** 根据玩家视线向量返回最显著的水平/垂直平面轴（即被点击方块表面的法线轴）。 */
    public static Direction.Axis lookPlaneAxis(Vec3 look) {
        double ax = Math.abs(look.x), ay = Math.abs(look.y), az = Math.abs(look.z);
        if (ax >= ay && ax >= az) {
            return Direction.Axis.X;
        }
        if (az >= ax && az >= ay) {
            return Direction.Axis.Z;
        }
        return Direction.Axis.Y;
    }

    /** 判断相邻候选方块是否允许被当前工具范围连锁破坏（纯过滤条件，供逻辑与测试复用）。 */
    public static boolean canChainBreak(ItemStack tool, MiningProfile profile, BlockState state,
                                        ServerLevel level, BlockPos pos) {
        if (state == null || state.isAir() || !state.getFluidState().isEmpty()) {
            return false;
        }
        if (state.getDestroySpeed(level, pos) < 0.0f) {
            return false; // 基岩等不可破坏方块
        }
        if (profile.mineTag() != null && !profile.mineTag().isBlank()) {
            ResourceLocation rl = ResourceLocation.tryParse(profile.mineTag());
            if (rl != null && state.is(TagKey.create(Registries.BLOCK, rl))) {
                // 挖掘等级必须够（例如木镐不连锁钻石矿）
                return tool.isCorrectToolForDrops(state);
            }
        }
        // 剪刀等使用专用 Tool 规则（无单一 mineable tag）：工具挖掘速度 > 1.05 且属于常见可剪目标时允许
        if ("shears".equals(profile.behavior())) {
            boolean shearTarget = state.is(BlockTags.LEAVES) || state.is(BlockTags.WOOL)
                    || state.is(BlockTags.WOOL_CARPETS) || state.is(Blocks.COBWEB)
                    || state.is(Blocks.VINE) || state.is(Blocks.GLOW_LICHEN) || state.is(Blocks.TALL_GRASS);
            return shearTarget && tool.getDestroySpeed(state) > 1.05f;
        }
        return false;
    }

    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (mining || event.isCanceled()) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isShiftKeyDown()) {
            return; // 潜行时只精准挖单格，与砍树一致
        }
        ItemStack tool = player.getMainHandItem();
        if (!(tool.getItem() instanceof ModularWeaponItem)) {
            return;
        }
        MiningProfile profile = tool.get(ModDataComponents.WEAPON_MINING.get());
        if (profile == null || !profile.chainMine()) {
            return;
        }
        int range = MaterialMining.normalizeRange(profile.range());
        if (range <= 1) {
            return; // 材质范围 1（如橡木原木）不做范围扩展
        }
        int maxExtra = areaMaxBlocks();
        if (maxExtra <= 0) {
            return;
        }

        Direction.Axis axis = lookPlaneAxis(player.getLookAngle());
        List<BlockPos> candidates = planeOffsets(event.getPos(), axis, range);
        List<BlockPos> toBreak = new ArrayList<>();
        for (BlockPos p : candidates) {
            if (toBreak.size() >= maxExtra) {
                break;
            }
            BlockState st = level.getBlockState(p);
            if (canChainBreak(tool, profile, st, level, p)) {
                toBreak.add(p);
            }
        }
        if (toBreak.isEmpty()) {
            return;
        }

        mining = true;
        int broken = 0;
        try {
            for (BlockPos p : toBreak) {
                if (tool.isEmpty()) {
                    break;
                }
                BlockState cur = level.getBlockState(p);
                if (canChainBreak(tool, profile, cur, level, p)) {
                    if (level.destroyBlock(p, true, player, Block.UPDATE_ALL)) {
                        broken++;
                    }
                }
            }
        } finally {
            mining = false;
        }

        if (broken > 0 && !tool.isEmpty() && player instanceof ServerPlayer sp) {
            // 额外破坏的方块每个扣 1 点耐久（中心方块已由 mineBlock 按 Tool.damagePerBlock 扣除）
            tool.hurtAndBreak(broken, sp, EquipmentSlot.MAINHAND);
        }
    }

    private static int areaMaxBlocks() {
        try {
            return GloryConfig.TOOL_AREA_MAX_BLOCKS.get();
        } catch (Throwable ignored) {
            return 36;
        }
    }
}
