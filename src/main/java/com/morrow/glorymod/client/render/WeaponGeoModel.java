package com.morrow.glorymod.client.render;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * 银武的 GeckoLib 模型（仅客户端加载）：
 * 几何 {@code assets/glory_forge/geo/modular_weapon.geo.json}（骨骼 blade 的立方体）、
 * 动画 {@code assets/glory_forge/animations/modular_weapon.animation.json}（含 "switch" 触发式动画）、
 * 贴图暂用原版铁剑（后续可换为按材料生成的动态贴图）。
 */
public class WeaponGeoModel extends GeoModel<ModularWeaponItem> {

    private static final ResourceLocation MODEL =
            ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "geo/modular_weapon.geo.json");
    private static final ResourceLocation ANIMATION =
            ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "animations/modular_weapon.animation.json");
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/item/iron_sword.png");

    @Override
    public ResourceLocation getModelResource(ModularWeaponItem animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(ModularWeaponItem animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(ModularWeaponItem animatable) {
        return ANIMATION;
    }
}
