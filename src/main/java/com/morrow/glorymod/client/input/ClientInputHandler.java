package com.morrow.glorymod.client.input;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.net.payload.C2SRequestFormSwitchPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** 客户端游戏总线事件：消费按键并发送形态切换请求（仅客户端）。 */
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
    }
}
