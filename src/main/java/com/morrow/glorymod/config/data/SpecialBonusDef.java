package com.morrow.glorymod.config.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;

/** 材料特殊加成（数据包 JSON）。 */
public record SpecialBonusDef(ResourceLocation id, String attribute, double value, String appliesFrom) {

    public static final Codec<SpecialBonusDef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("id").forGetter(SpecialBonusDef::id),
            Codec.STRING.fieldOf("attribute").forGetter(SpecialBonusDef::attribute),
            Codec.DOUBLE.fieldOf("value").forGetter(SpecialBonusDef::value),
            Codec.STRING.optionalFieldOf("appliesFrom", "full").forGetter(SpecialBonusDef::appliesFrom)
    ).apply(instance, SpecialBonusDef::new));
}
