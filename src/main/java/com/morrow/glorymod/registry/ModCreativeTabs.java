package com.morrow.glorymod.registry;

import com.morrow.glorymod.GloryForge;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 创造模式标签页。 */
public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, GloryForge.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> GLORY = TABS.register("glory",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.glory_forge"))
                    .icon(() -> new ItemStack(Items.IRON_SWORD))
                    .displayItems((params, output) -> {
                        output.accept(ModItems.BLUEPRINT_TABLE);
                        output.accept(ModItems.WEAPON_WORKBENCH);
                        output.accept(ModItems.MODULAR_WEAPON);
                        output.accept(ModItems.EDGE);
                        output.accept(ModItems.STEEL);
                        output.accept(ModItems.DIG);
                        output.accept(ModItems.WIND);
                        output.accept(ModItems.PEN_LOW);
                        output.accept(ModItems.PEN_COMMON);
                        output.accept(ModItems.PEN_REFINED);
                        output.accept(ModItems.PEN_SPIRIT);
                        output.accept(ModItems.PEN_DIVINE);
                        output.accept(ModItems.INK_LOW);
                        output.accept(ModItems.INK_COMMON);
                        output.accept(ModItems.INK_REFINED);
                        output.accept(ModItems.INK_SPIRIT);
                        output.accept(ModItems.INK_DIVINE);
                        output.accept(ModItems.COARSE_PAPER);
                        output.accept(ModItems.PLANISHING_HAMMER);
                        output.accept(ModItems.FINE_WHETSTONE);
                        output.accept(ModItems.POLISHING_OIL);
                        output.accept(ModItems.CLOTH);
                        output.accept(ModItems.POLISH_POWDER);
                    })
                    .build());

    private ModCreativeTabs() {
    }
}
