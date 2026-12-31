package com.morrow.glorymod.workbench;

import com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import com.morrow.glorymod.GloryForge;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;

/**
 * 工作台容器关闭兜底：无论玩家用 ESC、背包键、右键其他容器还是断线关闭界面，
 * 服务端都立即作废未完成的迷宫/替换/打磨暂存挑战并把会话退回 EDITING，避免重开后卡死。
 */
@EventBusSubscriber(modid = GloryForge.MODID)
public final class WorkbenchContainerEvents {

    private WorkbenchContainerEvents() {
    }

    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!(event.getContainer() instanceof ModularUIContainerMenu menu)
                || !(menu.uiHolder instanceof BlockUIMenuType.BlockUIHolder holder)) {
            return;
        }
        if (holder.player == null || !holder.player.getUUID().equals(player.getUUID())) {
            return;
        }
        if (player.level().getBlockEntity(holder.pos) instanceof WeaponWorkbenchBlockEntity be) {
            be.cancelPendingChallenges(0, true);
        }
    }
}
