package com.morrow.glorymod.blueprint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.morrow.glorymod.util.CodecUtil;
import com.morrow.glorymod.util.Vec3f;
import java.util.List;

/** 部件在武器空间的变换。rot 为四元数 [x,y,z,w]。 */
public record BlueprintTransform(Vec3f pos, List<Float> rot, Vec3f scale) {

    public static final BlueprintTransform IDENTITY = new BlueprintTransform(Vec3f.ZERO, List.of(0f, 0f, 0f, 1f), Vec3f.ONE);

    public static final Codec<BlueprintTransform> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            CodecUtil.VEC3.optionalFieldOf("pos", Vec3f.ZERO).forGetter(BlueprintTransform::pos),
            Codec.FLOAT.listOf().optionalFieldOf("rot", List.of(0f, 0f, 0f, 1f)).forGetter(BlueprintTransform::rot),
            CodecUtil.VEC3.optionalFieldOf("scale", Vec3f.ONE).forGetter(BlueprintTransform::scale)
    ).apply(instance, BlueprintTransform::new));
}
