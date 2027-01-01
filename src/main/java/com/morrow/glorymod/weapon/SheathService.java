package com.morrow.glorymod.weapon;

import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.net.payload.S2CPlayDbeAnimPayload;
import com.morrow.glorymod.registry.ModDataComponents;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 打刀拔刀/收刀服务端逻辑（docs/67）：状态切换、攻击自动拔刀、动作触发。
 *
 * <p>动作只用于表现（DBE 软兼容，未安装 DBE 或未配置动作 id 时静默跳过）；伤害/属性仍由本模组结算。</p>
 */
public final class SheathService {

    /** 刚拔刀后短时间内（tick）不再叠加攻击动作，避免同一次攻击把拔刀动作顶掉。 */
    private static final long JUST_DREW_WINDOW = 8L;
    private static final Map<UUID, Long> JUST_DREW = new ConcurrentHashMap<>();

    private SheathService() {
    }

    /** 手动请求设置出鞘/入鞘状态（只对主手刃鞘武器生效）。 */
    public static boolean requestDrawn(ServerPlayer player, boolean drawn) {
        ItemStack held = player.getMainHandItem();
        if (!SheathState.requiresSheath(held)) {
            return false;
        }
        if (SheathState.isDrawn(held) == drawn) {
            return false;
        }
        applyDrawn(player, held, drawn, true);
        return true;
    }

    /** 客户端主动收/拔刀键：取反当前状态。 */
    public static boolean toggle(ServerPlayer player) {
        ItemStack held = player.getMainHandItem();
        if (!SheathState.requiresSheath(held)) {
            return false;
        }
        return requestDrawn(player, !SheathState.isDrawn(held));
    }

    /** 攻击事件：主手刃鞘武器入鞘时自动拔刀并播放拔刀动作。返回本次是否触发了自动拔刀。 */
    public static boolean ensureDrawnForAttack(ServerPlayer player) {
        ItemStack held = player.getMainHandItem();
        if (!SheathState.requiresSheath(held)) {
            return false;
        }
        if (SheathState.isDrawn(held)) {
            return false;
        }
        applyDrawn(player, held, true, true);
        return true;
    }

    /** 命中后调用（物品 postHurtEnemy）：入鞘则补拔刀；已出鞘则播放攻击动作（刚拔刀时跳过）。 */
    public static void onWeaponHit(LivingEntity attacker, ItemStack stack) {
        if (!(attacker instanceof ServerPlayer player)) {
            return;
        }
        if (stack == null || stack.isEmpty() || player.getMainHandItem() != stack) {
            return;
        }
        if (!SheathState.requiresSheath(stack)) {
            return;
        }
        if (!SheathState.isDrawn(stack)) {
            applyDrawn(player, stack, true, true);
            return;
        }
        long now = player.level().getGameTime();
        Long drewAt = JUST_DREW.get(player.getUUID());
        if (drewAt != null && now - drewAt <= JUST_DREW_WINDOW) {
            return;
        }
        playAction(player, "attack");
    }

    private static void applyDrawn(ServerPlayer player, ItemStack stack, boolean drawn, boolean animate) {
        boolean was = SheathState.isDrawn(stack);
        SheathState.setDrawn(stack, drawn);
        player.inventoryMenu.broadcastChanges();
        if (drawn && animate) {
            JUST_DREW.put(player.getUUID(), player.level().getGameTime());
        }
        if (animate && was != drawn) {
            playAction(player, drawn ? "draw" : "sheathe");
        }
    }

    /** 按配置解析动作 id 并广播给追踪该玩家的所有客户端（含自己）。 */
    private static void playAction(ServerPlayer player, String key) {
        try {
            if (!GloryConfig.DBE_ENABLED.get()) {
                return;
            }
            String action = switch (key) {
                case "draw" -> GloryConfig.DBE_DRAW_ACTION.get();
                case "sheathe" -> GloryConfig.DBE_SHEATHE_ACTION.get();
                case "attack" -> GloryConfig.DBE_ATTACK_ACTION.get();
                default -> "";
            };
            if (action == null || action.isBlank()) {
                return;
            }
            String pack = GloryConfig.DBE_PACK_ID.get();
            String slot = GloryConfig.DBE_SLOT_ID.get();
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,
                    new S2CPlayDbeAnimPayload(player.getId(), action,
                            pack == null ? "" : pack, slot == null ? "" : slot));
        } catch (Throwable ignored) {
            // 配置未加载（如某些测试/数据生成环境）时跳过动作，不影响核心玩法
        }
    }
}
