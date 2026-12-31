package com.morrow.glorymod.weapon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * 成品武器的服务端结算结果（写入物品 DataComponent）。
 *
 * @param attributes 属性名（attack/durability/weight/...）→ 数值
 * @param abilities  ItemAbility name 列表（整包替换，见 docs/design/01-data-and-schema.md）
 * @param quality    迷宫小游戏品质乘数（0..1）
 */
public record WeaponStats(
        Map<String, Double> attributes,
        List<String> abilities,
        ResourceLocation weaponType,
        float quality
) {

    public static final Codec<WeaponStats> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("attributes", Map.of()).forGetter(WeaponStats::attributes),
            Codec.STRING.listOf().optionalFieldOf("abilities", List.of()).forGetter(WeaponStats::abilities),
            ResourceLocation.CODEC.fieldOf("weaponType").forGetter(WeaponStats::weaponType),
            Codec.FLOAT.optionalFieldOf("quality", 1.0f).forGetter(WeaponStats::quality)
    ).apply(instance, WeaponStats::new));

    public double attribute(String name, double fallback) {
        return attributes.getOrDefault(name, fallback);
    }
}
