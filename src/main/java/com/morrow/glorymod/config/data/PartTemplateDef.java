package com.morrow.glorymod.config.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;

/**
 * 部件模板：data/&lt;ns&gt;/glory/part_templates/&lt;name&gt;.json
 *
 * <p>allowFloating=true 的模板是“魔法部件”，豁免连通/浮空校验。
 * attributeBonuses 为该模板对所在部件提供的固定数值增益（每部件一次，如 attack/attackSpeed/durability），
 * weightMultiplier 为该模板对所在部件材料重量的倍率（默认 1.0）；不同模板因此具有不同数值差异，且均可在 JSON 配置。</p>
 */
public record PartTemplateDef(
        String displayName,
        String slot,
        boolean allowFloating,
        List<Integer> budgetOptionsMb,
        List<Float> defaultCubeSize,
        List<String> ports,
        List<net.minecraft.resources.ResourceLocation> allowedMaterials,
        List<String> allowedMaterialTags,
        Map<String, Double> attributeBonuses,
        double weightMultiplier
) {

    /** 兼容未声明 attributeBonuses/weightMultiplier 的 8 参数构造器。 */
    public PartTemplateDef(String displayName, String slot, boolean allowFloating, List<Integer> budgetOptionsMb,
                           List<Float> defaultCubeSize, List<String> ports,
                           List<net.minecraft.resources.ResourceLocation> allowedMaterials,
                           List<String> allowedMaterialTags) {
        this(displayName, slot, allowFloating, budgetOptionsMb, defaultCubeSize, ports, allowedMaterials, allowedMaterialTags,
                Map.of(), 1.0);
    }

    /** 兼容未声明材料白名单的 6 参数构造器。 */
    public PartTemplateDef(String displayName, String slot, boolean allowFloating, List<Integer> budgetOptionsMb,
                           List<Float> defaultCubeSize, List<String> ports) {
        this(displayName, slot, allowFloating, budgetOptionsMb, defaultCubeSize, ports, List.of(), List.of(), Map.of(), 1.0);
    }

    public PartTemplateDef {
        attributeBonuses = attributeBonuses == null ? Map.of() : Map.copyOf(attributeBonuses);
        if (!Double.isFinite(weightMultiplier) || weightMultiplier < 0.0) weightMultiplier = 1.0;
    }

    public static final Codec<PartTemplateDef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("displayName", "").forGetter(PartTemplateDef::displayName),
            Codec.STRING.optionalFieldOf("slot", "").forGetter(PartTemplateDef::slot),
            Codec.BOOL.optionalFieldOf("allowFloating", false).forGetter(PartTemplateDef::allowFloating),
            Codec.INT.listOf().optionalFieldOf("budgetOptionsMb", List.of(1000, 800)).forGetter(PartTemplateDef::budgetOptionsMb),
            Codec.FLOAT.listOf().optionalFieldOf("defaultCubeSize", List.of(1.0f, 1.0f, 1.0f)).forGetter(PartTemplateDef::defaultCubeSize),
            Codec.STRING.listOf().optionalFieldOf("ports", List.of()).forGetter(PartTemplateDef::ports),
            net.minecraft.resources.ResourceLocation.CODEC.listOf()
                    .optionalFieldOf("allowedMaterials", List.of()).forGetter(PartTemplateDef::allowedMaterials),
            Codec.STRING.listOf().optionalFieldOf("allowedMaterialTags", List.of()).forGetter(PartTemplateDef::allowedMaterialTags),
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("attributeBonuses", Map.of()).forGetter(PartTemplateDef::attributeBonuses),
            Codec.DOUBLE.optionalFieldOf("weightMultiplier", 1.0).forGetter(PartTemplateDef::weightMultiplier)
    ).apply(instance, PartTemplateDef::new));

    /**
     * 材料白名单（M8 编辑器 Inspector）：两个白名单都为空 → 不限；否则命中 allowedMaterials（id）
     * 或材料 tags 与 allowedMaterialTags 有交集即允许（并集语义）。
     */
    public boolean allowsMaterial(net.minecraft.resources.ResourceLocation materialId, MaterialDef def) {
        if (allowedMaterials.isEmpty() && allowedMaterialTags.isEmpty()) {
            return true;
        }
        if (!allowedMaterials.isEmpty() && materialId != null && allowedMaterials.contains(materialId)) {
            return true;
        }
        if (!allowedMaterialTags.isEmpty() && def != null) {
            for (String tag : def.tags()) {
                if (allowedMaterialTags.contains(tag)) {
                    return true;
                }
            }
        }
        return false;
    }
}
