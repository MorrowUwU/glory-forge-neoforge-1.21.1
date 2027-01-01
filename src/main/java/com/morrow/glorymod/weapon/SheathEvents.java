package com.morrow.glorymod.weapon;

import com.morrow.glorymod.GloryForge;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

/** 服务端游戏总线：攻击事件触发打刀自动拔刀（docs/67）。 */
@EventBusSubscriber(modid = GloryForge.MODID)
public final class SheathEvents {

    private SheathEvents() {
    }

    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SheathService.ensureDrawnForAttack(player);
        }
    }
}
