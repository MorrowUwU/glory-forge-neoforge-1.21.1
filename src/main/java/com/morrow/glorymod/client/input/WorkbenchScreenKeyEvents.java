package com.morrow.glorymod.client.input;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.client.ui.ClientWorkbenchUI;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * 工作台弹窗键盘前置拦截：LDLib2 的 ModularUIContainerScreen 不拦截 ESC，原版 Screen.keyPressed 会直接把整个容器界面关掉，
 * 使未完成的迷宫留在服务端 MAZE 阶段。这里在 ScreenEvent.KeyPressed.Pre 阶段只关闭弹窗并通知服务端取消挑战。
 */
@EventBusSubscriber(modid = GloryForge.MODID, value = Dist.CLIENT)
public final class WorkbenchScreenKeyEvents {

    private WorkbenchScreenKeyEvents() {
    }

    @SubscribeEvent
    public static void onScreenKeyPressedPre(ScreenEvent.KeyPressed.Pre event) {
        if (ClientWorkbenchUI.handleModalKeyPre(event.getScreen(), event.getKeyCode())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onScreenKeyReleasedPre(ScreenEvent.KeyReleased.Pre event) {
        if (ClientWorkbenchUI.handleModalKeyReleasePre(event.getScreen(), event.getKeyCode())) {
            event.setCanceled(true);
        }
    }
}
