package com.morrow.glorymod.tool;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import com.morrow.glorymod.weapon.WeaponStats;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * 斧形态砍树（M6）：手持“可砍树”武器类型（canFellTree=true）且具备 axe_dig 能力时，
 * 破坏一个原木会沿着连通原木（6 邻接）继续砍倒，上限 [tool] fellTreeMaxBlocks（默认 64），
 * 每多砍一块消耗 1 点耐久；潜行时禁用。
 */
@EventBusSubscriber(modid = GloryForge.MODID)
public final class TreeFeller {

    private static final int[][] NEIGHBORS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    /** 递归保护：连锁破坏不再次触发事件处理。 */
    private static boolean felling;

    private TreeFeller() {
    }

    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (felling || event.isCanceled()) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isShiftKeyDown()) {
            return; // 潜行禁用
        }
        ItemStack tool = player.getMainHandItem();
        if (!(tool.getItem() instanceof ModularWeaponItem) || com.morrow.glorymod.craft.Care.broken(tool)) {
            return;
        }
        WeaponStats stats = tool.get(ModDataComponents.WEAPON_STATS.get());
        if (stats == null || !stats.abilities().contains("axe_dig")) {
            return;
        }
        com.morrow.glorymod.weapon.WeaponForms forms = tool.get(ModDataComponents.WEAPON_FORMS.get());
        if (forms != null && !com.morrow.glorymod.form.FormRules.isPrimaryIndex(forms.currentIndex())) {
            return; // 非主形态不享受连锁砍树
        }
        WeaponTypeDef type = GloryData.weaponType(stats.weaponType());
        if (type == null || !type.canFellTree()) {
            return;
        }
        if (!event.getState().is(BlockTags.LOGS)) {
            return;
        }
        int max = Math.max(1, GloryConfig.TOOL_FELL_TREE_MAX_BLOCKS.get());
        List<BlockPos> logs = collectLogs(level, event.getPos(), max);
        if (logs.size() <= 1) {
            return;
        }
        felling = true;
        try {
            for (int i = 1; i < logs.size(); i++) {
                // 银武的 damageItem 会把损伤夹在损坏线之前，物品永不 isEmpty；必须显式检查 broken，
                // 否则耐久耗尽后仍会继续免费连锁破坏剩余原木。
                if (tool.isEmpty() || com.morrow.glorymod.craft.Care.broken(tool)) {
                    break;
                }
                BlockPos pos = logs.get(i);
                if (!level.getBlockState(pos).is(BlockTags.LOGS)) {
                    continue;
                }
                level.destroyBlock(pos, true, player);
                if (player instanceof ServerPlayer serverPlayer) {
                    tool.hurtAndBreak(1, serverPlayer, EquipmentSlot.MAINHAND);
                }
            }
        } finally {
            felling = false;
        }
    }

    /** 从 origin 起 BFS 收集连通原木（含 origin），上限 max 个。 */
    public static List<BlockPos> collectLogs(ServerLevel level, BlockPos origin, int max) {
        List<BlockPos> logs = new ArrayList<>();
        if (max <= 0 || !level.getBlockState(origin).is(BlockTags.LOGS)) {
            return logs;
        }
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(origin);
        seen.add(origin);
        while (!queue.isEmpty() && logs.size() < max) {
            BlockPos pos = queue.poll();
            logs.add(pos);
            for (int[] d : NEIGHBORS) {
                BlockPos next = pos.offset(d[0], d[1], d[2]);
                if (seen.add(next) && level.getBlockState(next).is(BlockTags.LOGS)) {
                    queue.add(next);
                }
            }
        }
        return logs;
    }
}
