package com.morrow.glorymod.blueprint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** 部件之间的连接：本部件 port ↔ toPart 的 toPort。 */
public record BlueprintLink(String port, String to, String toPort) {
    public static final Codec<BlueprintLink> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("port").forGetter(BlueprintLink::port),
            Codec.STRING.fieldOf("to").forGetter(BlueprintLink::to),
            Codec.STRING.fieldOf("toPort").forGetter(BlueprintLink::toPort)
    ).apply(instance, BlueprintLink::new));
}
