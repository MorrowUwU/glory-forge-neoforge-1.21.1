package com.morrow.glorymod.part;

import net.minecraft.resources.ResourceLocation;

/**
 * 宝石镶嵌外观配置（按宝石类型）：模型名、贴图、染色、尺寸系数与贴图安全 UV 窗口。
 *
 * <p>模型名对应 {@code geometry.GemModels} 内置的 3D 宝石网格（如 {@code hemisphere12}）；尺寸系数为
 * 宝石底面半径占目标面短边的比例（会再按面内区域钳制中心，保证完整贴合在面上）。
 * UV 窗口（u0..u1, v0..v1）必须是贴图上完全不透明的矩形区域，避免物品贴图透明边角在 3D 模型上
 * 产生镂空缝隙。</p>
 */
public record GemStyle(String model, ResourceLocation texture, int tintArgb, float scale,
                       float uMin, float vMin, float uMax, float vMax) {

    public GemStyle(String model, ResourceLocation texture, int tintArgb, float scale) {
        this(model, texture, tintArgb, scale, 0.25f, 0.25f, 0.75f, 0.75f);
    }

    public GemStyle {
        model = model == null || model.isBlank() ? GemStyleCatalog.DEFAULT_MODEL : model.trim();
        if (texture == null) {
            texture = ResourceLocation.withDefaultNamespace("textures/item/diamond.png");
        }
        if (!Float.isFinite(scale) || scale <= 0f) {
            scale = GemStyleCatalog.DEFAULT_SCALE;
        }
        scale = Math.max(0.03f, Math.min(0.80f, scale));
        if (!(Float.isFinite(uMin) && Float.isFinite(vMin) && Float.isFinite(uMax) && Float.isFinite(vMax))
                || uMax - uMin < 0.02f || vMax - vMin < 0.02f) {
            uMin = 0.25f; vMin = 0.25f; uMax = 0.75f; vMax = 0.75f;
        }
        uMin = clamp01(uMin); vMin = clamp01(vMin); uMax = clamp01(uMax); vMax = clamp01(vMax);
        if (uMax - uMin < 0.02f) {
            uMin = 0.25f; uMax = 0.75f;
        }
        if (vMax - vMin < 0.02f) {
            vMin = 0.25f; vMax = 0.75f;
        }
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
