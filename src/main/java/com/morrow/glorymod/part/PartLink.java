package com.morrow.glorymod.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** 部件连接：本部件 port ↔ toPart 的 toPort（连通校验用；视为无向边）。 */
public record PartLink(String port, String toPart, String toPort) {

    public static final Codec<PartLink> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("port").forGetter(PartLink::port),
            Codec.STRING.fieldOf("toPart").forGetter(PartLink::toPart),
            Codec.STRING.fieldOf("toPort").forGetter(PartLink::toPort)
    ).apply(instance, PartLink::new));
}
