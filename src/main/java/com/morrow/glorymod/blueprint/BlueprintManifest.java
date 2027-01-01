package com.morrow.glorymod.blueprint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * manifest.json：蓝图清单。绑定“槽位模板”而非冻结模型。
 * 槽位模板是数据包 PartTemplateDef 的 id（glory_forge:blade 等）。
 */
public record BlueprintManifest(
        int formatVersion,
        ResourceLocation id,
        String name,
        String author,
        ResourceLocation primaryWeaponType,
        List<BlueprintFormRef> forms,
        Map<String, ResourceLocation> slotTemplates,
        List<String> requiredSlots,
        List<String> parts,
        String iconPng,
        List<PartTemplateRef> partTemplates,
        java.util.Optional<BlueprintStowed> stowed
) {
    public BlueprintManifest {
        partTemplates = partTemplates == null ? List.of() : List.copyOf(partTemplates);
        stowed = stowed == null ? java.util.Optional.empty() : stowed;
    }

    /** 兼容旧 11 参构造（无入鞘展示 docs/60 M4）。 */
    public BlueprintManifest(int formatVersion, ResourceLocation id, String name, String author,
                             ResourceLocation primaryWeaponType, List<BlueprintFormRef> forms,
                             Map<String, ResourceLocation> slotTemplates, List<String> requiredSlots,
                             List<String> parts, String iconPng, List<PartTemplateRef> partTemplates) {
        this(formatVersion, id, name, author, primaryWeaponType, forms, slotTemplates, requiredSlots,
                parts, iconPng, partTemplates, java.util.Optional.empty());
    }

    /** 兼容旧 10 参构造（无自定义部件模板）。 */
    public BlueprintManifest(int formatVersion, ResourceLocation id, String name, String author,
                             ResourceLocation primaryWeaponType, List<BlueprintFormRef> forms,
                             Map<String, ResourceLocation> slotTemplates, List<String> requiredSlots,
                             List<String> parts, String iconPng) {
        this(formatVersion, id, name, author, primaryWeaponType, forms, slotTemplates, requiredSlots,
                parts, iconPng, List.of(), java.util.Optional.empty());
    }

    public static final Codec<BlueprintManifest> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("formatVersion").forGetter(BlueprintManifest::formatVersion),
            ResourceLocation.CODEC.fieldOf("id").forGetter(BlueprintManifest::id),
            Codec.STRING.optionalFieldOf("name", "").forGetter(BlueprintManifest::name),
            Codec.STRING.optionalFieldOf("author", "").forGetter(BlueprintManifest::author),
            ResourceLocation.CODEC.fieldOf("primaryWeaponType").forGetter(BlueprintManifest::primaryWeaponType),
            BlueprintFormRef.CODEC.listOf().optionalFieldOf("forms", List.of()).forGetter(BlueprintManifest::forms),
            Codec.unboundedMap(Codec.STRING, ResourceLocation.CODEC).optionalFieldOf("slotTemplates", Map.of()).forGetter(BlueprintManifest::slotTemplates),
            Codec.STRING.listOf().optionalFieldOf("requiredSlots", List.of()).forGetter(BlueprintManifest::requiredSlots),
            Codec.STRING.listOf().optionalFieldOf("parts", List.of()).forGetter(BlueprintManifest::parts),
            Codec.STRING.optionalFieldOf("iconPng", "").forGetter(BlueprintManifest::iconPng),
            PartTemplateRef.CODEC.listOf().optionalFieldOf("partTemplates", List.of()).forGetter(BlueprintManifest::partTemplates),
            BlueprintStowed.CODEC.optionalFieldOf("stowed").forGetter(BlueprintManifest::stowed)
    ).apply(instance, BlueprintManifest::new));
}
