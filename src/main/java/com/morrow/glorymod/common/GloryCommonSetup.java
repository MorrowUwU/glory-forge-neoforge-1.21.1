package com.morrow.glorymod.common;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.registry.ModItems;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import software.bernie.geckolib.animatable.GeoItem;

/** 通用初始化：注册 GeckoLib 同步动画的 GeoItem（M6 形态切换动画需要）。 */
@EventBusSubscriber(modid = GloryForge.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class GloryCommonSetup {

    private GloryCommonSetup() {
    }

    @SubscribeEvent
    public static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            GeoItem.registerSyncedAnimatable(ModItems.MODULAR_WEAPON.get());
            GloryForge.LOGGER.info("Registered modular weapon as synced GeckoLib GeoItem");
        });
    }
}
