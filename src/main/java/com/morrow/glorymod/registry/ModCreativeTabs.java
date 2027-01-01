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
                        // docs/60 M2 修订二：剑胚物品占位（按配置/数据包的剑胚列表生成，每种剑胚一个带组件的占位物品）
                        try {
                            var baseIds = new java.util.ArrayList<>(com.morrow.glorymod.blueprint.WeaponBaseConfig.merged().keySet());
                            baseIds.sort((a, b) -> {
                                var da = com.morrow.glorymod.blueprint.WeaponBaseConfig.get(a);
                                var db = com.morrow.glorymod.blueprint.WeaponBaseConfig.get(b);
                                int ta = da == null ? 0 : da.tier();
                                int tb = db == null ? 0 : db.tier();
                                return ta != tb ? Integer.compare(ta, tb) : a.toString().compareTo(b.toString());
                            });
                            for (net.minecraft.resources.ResourceLocation bid : baseIds) {
                                output.accept(com.morrow.glorymod.item.WeaponBaseItem.stackFor(bid));
                            }
                        } catch (Throwable ignored) {
                            // 数据包/配置不可用时静默跳过
                        }
                        // docs/60 M1 / docs/62：预设武器（战利品"橙武"同款；属性由 config/glory_presets.json 配置）
                        try {
                            for (net.minecraft.resources.ResourceLocation sid
                                    : com.morrow.glorymod.weapon.PresetWeapons.ids()) {
                                com.morrow.glorymod.weapon.PresetWeapons.build(sid).ifPresent(output::accept);
                            }
                        } catch (Throwable ignored) {
                            // 数据包未加载时静默跳过
                        }
                    })
                    .build());

    private ModCreativeTabs() {
    }
}
