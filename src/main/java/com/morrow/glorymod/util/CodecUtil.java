package com.morrow.glorymod.util;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.List;

/** Codec 辅助。 */
public final class CodecUtil {

    /** [x, y, z] ↔ Vec3f */
    public static final Codec<Vec3f> VEC3 = Codec.FLOAT.listOf().comapFlatMap(
            list -> list.size() == 3
                    ? DataResult.success(new Vec3f(list.get(0), list.get(1), list.get(2)))
                    : DataResult.error(() -> "Expected 3 floats, got " + list.size()),
            v -> List.of(v.x(), v.y(), v.z()));

    private CodecUtil() {
    }
}
