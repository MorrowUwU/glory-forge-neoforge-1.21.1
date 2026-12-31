package com.morrow.glorymod.util;

/** 纯数据三维向量（float）。 */
public record Vec3f(float x, float y, float z) {
    public static final Vec3f ZERO = new Vec3f(0f, 0f, 0f);
    public static final Vec3f ONE = new Vec3f(1f, 1f, 1f);
}
