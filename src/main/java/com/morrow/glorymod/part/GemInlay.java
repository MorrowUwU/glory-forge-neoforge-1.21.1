package com.morrow.glorymod.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * 镶嵌在成品武器某个部件上的一颗宝石（持久化在 {@link PartState#gems()}）。
 *
 * <p>保存宝石类型（itemId）、显示名、属性加成，以及 3D 外观与放置信息：
 * 模型名（model）、贴图（texture）、目标面（face）与面内归一化放置位置（u,v）。
 * 旧版存档只有 point（5×5 贴纸格，face&lt;0）时仍按旧贴纸渲染，保持兼容。</p>
 */
public record GemInlay(ResourceLocation itemId, String label, Map<String, Double> attributes, int point,
                       String model, String texture, int face, float u, float v, float size) {

    public static final float MIN_SIZE = 0.4f;
    public static final float MAX_SIZE = 2.0f;

    public GemInlay(ResourceLocation id, String label, Map<String, Double> attrs) {
        this(id, label, attrs, -1,
                GemStyleCatalog.defaultModel(id), GemStyleCatalog.defaultTexture(id).toString(),
                0, 0.5f, 0.5f, 1f);
    }

    /** 旧版 5×5 贴纸格构造（face&lt;0 保持贴纸渲染兼容）。 */
    public GemInlay(ResourceLocation id, String label, Map<String, Double> attrs, int point) {
        this(id, label, attrs, point, "", "", -1, 0.5f, 0.5f, 1f);
    }

    public GemInlay {
        label = label == null || label.isBlank() ? (itemId != null ? itemId.getPath() : "gem") : label;
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
        model = model == null ? "" : model.trim();
        texture = texture == null ? "" : texture.trim();
        if (!Float.isFinite(u)) {
            u = 0.5f;
        }
        if (!Float.isFinite(v)) {
            v = 0.5f;
        }
        size = clampSize(size);
    }

    /** 玩家可调大小倍率（0.4~2.0，1.0 = 类型配置默认大小）。 */
    public static float clampSize(float s) {
        if (!Float.isFinite(s) || s <= 0f) return 1f;
        return Math.max(MIN_SIZE, Math.min(MAX_SIZE, s));
    }

    public static final Codec<GemInlay> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("itemId").forGetter(GemInlay::itemId),
            Codec.STRING.optionalFieldOf("label", "").forGetter(GemInlay::label),
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("attributes", Map.of())
                    .forGetter(GemInlay::attributes),
            Codec.INT.optionalFieldOf("point", 22).forGetter(GemInlay::point),
            Codec.STRING.optionalFieldOf("model", "").forGetter(GemInlay::model),
            Codec.STRING.optionalFieldOf("texture", "").forGetter(GemInlay::texture),
            Codec.INT.optionalFieldOf("face", -1).forGetter(GemInlay::face),
            Codec.FLOAT.optionalFieldOf("u", 0.5f).forGetter(GemInlay::u),
            Codec.FLOAT.optionalFieldOf("v", 0.5f).forGetter(GemInlay::v),
            Codec.FLOAT.optionalFieldOf("size", 1f).forGetter(GemInlay::size)
    ).apply(instance, GemInlay::new));

    /** 是否旧版贴纸数据（无自定义 3D 放置信息）。 */
    public boolean legacySticker() {
        return face < 0;
    }

    /** 目标面下标（旧版由 point 的百位反推）。 */
    public int faceIndex() {
        return face >= 0 ? face : Math.max(0, point / 100);
    }

    /** 面内归一化 U（旧版由 5×5 贴纸格中心反推）。 */
    public float placeU() {
        if (face >= 0) {
            return Math.max(0f, Math.min(1f, u));
        }
        int cell = point >= 0 ? (point % 100) % 5 : 2;
        return (cell + 0.5f) / 5f;
    }

    /** 面内归一化 V（旧版由 5×5 贴纸格中心反推）。 */
    public float placeV() {
        if (face >= 0) {
            return Math.max(0f, Math.min(1f, v));
        }
        int cell = point >= 0 ? (point % 100) / 5 : 2;
        return (cell + 0.5f) / 5f;
    }

    /** 把列表中所有宝石的属性逐项求和。 */
    public static Map<String, Double> sumAttributes(List<GemInlay> gems) {
        Map<String, Double> out = new java.util.LinkedHashMap<>();
        if (gems == null) {
            return out;
        }
        for (GemInlay g : gems) {
            if (g != null) {
                g.attributes().forEach((k, v) -> out.merge(k, v, Double::sum));
            }
        }
        return out;
    }
}
