package com.morrow.glorymod.config.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * 材料定义：data/&lt;ns&gt;/glory/materials/&lt;name&gt;.json
 *
 * <p>{@code volumes} 是形态 → 该形态的单位体积（mb），例如 {@code {"ingot":144,"block":1000}}；
 * {@code items} 是形态 → 该形态对应的原版/模组物品 id，例如 {@code {"ingot":"minecraft:iron_ingot","block":"minecraft:iron_block"}}。
 * 具体消耗数量与形态按材料 {@code tags} 由 {@code MaterialCostRules}（TOML {@code [material_cost]}）统一计算。</p>
 *
 * <p>texture 是该材料用于部件渲染的贴图（按 fills[].group 绑定，见 docs/design/01-data-and-schema.md §1.3）；
 * tint 为可选乘色（ARGB 0..1）。durability 属性参与武器耐久加权计算。</p>
 */
public record MaterialDef(
        String displayName,
        Map<String, Integer> volumes,
        Map<String, ResourceLocation> items,
        Map<String, Double> attributes,
        List<SpecialBonusDef> specialBonuses,
        boolean allowFloating,
        Optional<ResourceLocation> texture,
        List<Float> tint,
        List<String> tags,
        MiningSpec mining,
        AttributeBasis attributeBasis,
        double density, int repairDurability, float integrityLoss, int gemSlots, int hardness,
        int grade
) {
    /** 兼容未声明 grade 的 16 参数构造器（grade=0，按 1 品处理）。 */
    public MaterialDef(String displayName, Map<String, Integer> volumes, Map<String, ResourceLocation> items,
                       Map<String, Double> attributes, List<SpecialBonusDef> specialBonuses, boolean allowFloating,
                       Optional<ResourceLocation> texture, List<Float> tint, List<String> tags, MiningSpec mining,
                       AttributeBasis attributeBasis, double density, int repairDurability, float integrityLoss,
                       int gemSlots, int hardness) {
        this(displayName, volumes, items, attributes, specialBonuses, allowFloating, texture, tint, tags, mining,
                attributeBasis, density, repairDurability, integrityLoss, gemSlots, hardness, 0);
    }
    /** 兼容未声明 grade 的 12 参数构造器。 */
    public MaterialDef(String displayName, Map<String,Integer> volumes, Map<String,ResourceLocation> items,Map<String,Double> attributes,List<SpecialBonusDef> specialBonuses,boolean allowFloating,Optional<ResourceLocation> texture,List<Float> tint,List<String> tags,MiningSpec mining,AttributeBasis attributeBasis,double density){
        this(displayName,volumes,items,attributes,specialBonuses,allowFloating,texture,tint,tags,mining,attributeBasis,density,100,.05f,-1,2);
    }
    public ResourceLocation repairItem(){
        if(tags.contains("wood") || items.values().stream().anyMatch(i->i.getPath().endsWith("_log")))return ResourceLocation.withDefaultNamespace("stick");
        return items.entrySet().stream().min(java.util.Comparator.comparingInt(e->volumes.getOrDefault(e.getKey(),Integer.MAX_VALUE))).map(Map.Entry::getValue).orElse(ResourceLocation.withDefaultNamespace("air"));
    }
    /**
     * 体积属性基准（标准正态分布曲线）：
     * 在 basisMb（默认 288，曲线均值/峰值）体积处该材料提供 {@code values} 的属性数值，其它体积按
     * {@code exp(-0.5 * ((v - basisMb) / sigma)^2)} 衰减；sigma 可由 {@code sigmaMb} 指定（<=0 时用 TOML
     * gaussianSigmaRatio × basisMb）。{@code values.weight} 在新体系中忽略，重量改由顶层 {@code density} 计算。
     */
    public record AttributeBasis(int basisMb, Map<String, Double> values, double sigmaMb) {
        public static final AttributeBasis DEFAULT = new AttributeBasis(288, Map.of(), 0.0);

        /** 兼容未声明 sigmaMb 的 2 参数构造器。 */
        public AttributeBasis(int basisMb, Map<String, Double> values) {
            this(basisMb, values, 0.0);
        }

        public boolean enabled() {
            return values != null && !values.isEmpty();
        }

        public AttributeBasis {
            if (basisMb <= 0) basisMb = 288;
            values = values == null ? Map.of() : Map.copyOf(values);
            if (!Double.isFinite(sigmaMb) || sigmaMb < 0.0) sigmaMb = 0.0;
        }

        public static final Codec<AttributeBasis> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("basisMb", 288).forGetter(AttributeBasis::basisMb),
                Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("values", Map.of()).forGetter(AttributeBasis::values),
                Codec.DOUBLE.optionalFieldOf("sigmaMb", 0.0).forGetter(AttributeBasis::sigmaMb)
        ).apply(instance, AttributeBasis::new));
    }

    /** 挖掘扩展：level=挖掘等级(wood/stone/copper/iron/diamond/netherite/gold)，speed=挖掘速度(0 用默认)，range=连锁范围(1/3/5)。 */
    public record MiningSpec(String level, float speed, int range) {
        public static final MiningSpec DEFAULT = new MiningSpec("", 0f, 1);

        public MiningSpec {
            level = level == null ? "" : level;
        }

        public static final Codec<MiningSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.optionalFieldOf("level", "").forGetter(MiningSpec::level),
                Codec.FLOAT.optionalFieldOf("speed", 0f).forGetter(MiningSpec::speed),
                Codec.INT.optionalFieldOf("range", 1).forGetter(MiningSpec::range)
        ).apply(instance, MiningSpec::new));
    }

    /** 兼容未声明 density 的 11 参数构造器。 */
    public MaterialDef(String displayName, Map<String, Integer> volumes, Map<String, ResourceLocation> items,
                       Map<String, Double> attributes, List<SpecialBonusDef> specialBonuses, boolean allowFloating,
                       Optional<ResourceLocation> texture, List<Float> tint, List<String> tags, MiningSpec mining,
                       AttributeBasis attributeBasis) {
        this(displayName, volumes, items, attributes, specialBonuses, allowFloating, texture, tint, tags, mining,
                attributeBasis, 0.0);
    }

    /** 兼容未声明 attributeBasis 的 10 参数构造器。 */
    public MaterialDef(String displayName, Map<String, Integer> volumes, Map<String, ResourceLocation> items,
                       Map<String, Double> attributes, List<SpecialBonusDef> specialBonuses, boolean allowFloating,
                       Optional<ResourceLocation> texture, List<Float> tint, List<String> tags, MiningSpec mining) {
        this(displayName, volumes, items, attributes, specialBonuses, allowFloating, texture, tint, tags, mining, AttributeBasis.DEFAULT, 0.0);
    }

    /** 兼容未声明 mining 的 9 参数构造器。 */
    public MaterialDef(String displayName, Map<String, Integer> volumes, Map<String, ResourceLocation> items,
                       Map<String, Double> attributes, List<SpecialBonusDef> specialBonuses, boolean allowFloating,
                       Optional<ResourceLocation> texture, List<Float> tint, List<String> tags) {
        this(displayName, volumes, items, attributes, specialBonuses, allowFloating, texture, tint, tags, MiningSpec.DEFAULT, AttributeBasis.DEFAULT, 0.0);
    }

    /** 兼容未声明 tags 的 8 参数构造器。 */
    public MaterialDef(String displayName, Map<String, Integer> volumes, Map<String, ResourceLocation> items,
                       Map<String, Double> attributes, List<SpecialBonusDef> specialBonuses, boolean allowFloating,
                       Optional<ResourceLocation> texture, List<Float> tint) {
        this(displayName, volumes, items, attributes, specialBonuses, allowFloating, texture, tint, List.of(), MiningSpec.DEFAULT, AttributeBasis.DEFAULT, 0.0);
    }

    public MaterialDef {
        tags = tags == null ? List.of() : List.copyOf(tags);
        mining = mining == null ? MiningSpec.DEFAULT : mining;
        attributeBasis = attributeBasis == null ? AttributeBasis.DEFAULT : attributeBasis;
        if (!Double.isFinite(density) || density < 0.0) density = 0.0;
        grade = Math.max(0, Math.min(5, grade));
    }

    public static final Codec<MaterialDef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("displayName", "").forGetter(MaterialDef::displayName),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("volumes", Map.of()).forGetter(MaterialDef::volumes),
            Codec.unboundedMap(Codec.STRING, ResourceLocation.CODEC).optionalFieldOf("items", Map.of()).forGetter(MaterialDef::items),
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("attributes", Map.of()).forGetter(MaterialDef::attributes),
            SpecialBonusDef.CODEC.listOf().optionalFieldOf("specialBonuses", List.of()).forGetter(MaterialDef::specialBonuses),
            Codec.BOOL.optionalFieldOf("allowFloating", false).forGetter(MaterialDef::allowFloating),
            ResourceLocation.CODEC.optionalFieldOf("texture").forGetter(MaterialDef::texture),
            Codec.FLOAT.listOf().optionalFieldOf("tint", List.of(1.0f, 1.0f, 1.0f, 1.0f)).forGetter(MaterialDef::tint),
            Codec.STRING.listOf().optionalFieldOf("tags", List.of()).forGetter(MaterialDef::tags),
            MiningSpec.CODEC.optionalFieldOf("mining", MiningSpec.DEFAULT).forGetter(MaterialDef::mining),
            AttributeBasis.CODEC.optionalFieldOf("attributeBasis", AttributeBasis.DEFAULT).forGetter(MaterialDef::attributeBasis),
            Codec.DOUBLE.optionalFieldOf("density", 0.0).forGetter(MaterialDef::density),
            Codec.intRange(1,100000).optionalFieldOf("repairDurability",100).forGetter(MaterialDef::repairDurability),
            Codec.floatRange(0,1).optionalFieldOf("integrityLoss",.05f).forGetter(MaterialDef::integrityLoss),
            Codec.intRange(-1,32).optionalFieldOf("gemSlots",-1).forGetter(MaterialDef::gemSlots),
            Codec.intRange(0,10).optionalFieldOf("hardness",2).forGetter(MaterialDef::hardness)
    ).apply(instance, MaterialDef::new));

    /** 设置材料品级（0..5，0 按 1 品处理）；数据包由 {@code GloryDataReloadListener.Materials} 解析 grade 字段后调用。 */
    public MaterialDef withGrade(int newGrade) {
        return new MaterialDef(displayName, volumes, items, attributes, specialBonuses, allowFloating, texture, tint,
                tags, mining, attributeBasis, density, repairDurability, integrityLoss, gemSlots, hardness,
                Math.max(0, Math.min(5, newGrade)));
    }

    public double attribute(String name, double fallback) {
        return attributes.getOrDefault(name, fallback);
    }

    public ResourceLocation textureOrNull() {
        return texture.orElse(null);
    }
}
