package com.morrow.glorymod.client.input;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.net.payload.C2SRequestFormSwitchPayload;
import com.morrow.glorymod.net.payload.C2SRequestSheathPayload;
import com.morrow.glorymod.weapon.SheathState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** 客户端游戏总线事件：消费按键并发送形态切换/收刀拔刀请求（仅客户端）。 */
@EventBusSubscriber(modid = GloryForge.MODID, value = Dist.CLIENT)
public final class ClientInputHandler {

    private ClientInputHandler() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        while (ModKeyMappings.SWITCH_FORM.consumeClick()) {
            if (minecraft.player != null) {
                PacketDistributor.sendToServer(C2SRequestFormSwitchPayload.INSTANCE);
            }
        }
        while (ModKeyMappings.SHEATH_TOGGLE.consumeClick()) {
            if (minecraft.player != null) {
                ItemStack held = minecraft.player.getMainHandItem();
                if (SheathState.requiresSheath(held)) {
                    PacketDistributor.sendToServer(new C2SRequestSheathPayload(!SheathState.isDrawn(held)));
                }
            }
        }
    }

    /** 左键攻击（挥空/命中/方块都算）：主手打刀入鞘时立即请求自动拔刀（docs/67）。 */
    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        ItemStack held = minecraft.player.getMainHandItem();
        if (SheathState.requiresSheath(held) && !SheathState.isDrawn(held)) {
            PacketDistributor.sendToServer(new C2SRequestSheathPayload(true));
        }
    }
}
