package com.morrow.glorymod.blueprint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.morrow.glorymod.util.CodecUtil;
import com.morrow.glorymod.util.Vec3f;

/** 部件端口（连接点）。 */
public record BlueprintPort(String id, Vec3f pos) {
    public static final Codec<BlueprintPort> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(BlueprintPort::id),
            CodecUtil.VEC3.fieldOf("pos").forGetter(BlueprintPort::pos)
    ).apply(instance, BlueprintPort::new));
}
