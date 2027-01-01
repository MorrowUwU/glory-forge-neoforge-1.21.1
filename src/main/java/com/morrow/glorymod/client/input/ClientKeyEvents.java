package com.morrow.glorymod.client.input;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.client.render.WeaponClientExtensions;
import com.morrow.glorymod.registry.ModItems;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** 客户端模组总线事件：注册按键映射与银武客户端手部扩展。 */
@EventBusSubscriber(modid = GloryForge.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientKeyEvents {

    private ClientKeyEvents() {
    }

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(ModKeyMappings.SWITCH_FORM);
        event.register(ModKeyMappings.SHEATH_TOGGLE);
        GloryForge.LOGGER.info("Registered key mapping: switch_form (default V), sheath_toggle (default R)");
    }

    @SubscribeEvent
    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(WeaponClientExtensions.INSTANCE, ModItems.MODULAR_WEAPON.get());
    }
}
