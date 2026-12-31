package com.morrow.glorymod.geometry;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * 新建部件的几何体参数（{@link PartShape} + 尺寸/半径/高度/厚度/段数/斜角）。
 *
 * <p>尺寸单位为米（1 m 对应 10000 mb 体积预算）。所有参数统一以本记录传递，
 * 不同形状只使用其中相关的字段，{@link #sanitized()} 负责把数值夹到安全范围。</p>
 */
public record PartShapeParams(
        PartShape shape,
        float sizeX, float sizeY, float sizeZ,
        float radius, float height, float thickness,
        int segments, float bevel
) {
    public static final int MIN_SEGMENTS = 3;
    public static final int MAX_SEGMENTS = 32;
    public static final float MAX_DIM = 4.0f;
    public static final float MIN_DIM = 0.02f;
    public static final float MAX_RADIUS = 2.0f;
    public static final float MAX_THICKNESS = 2.0f;
    public static final float MIN_THICKNESS = 0.005f;

    public static final float DEFAULT_SIZE = 0.3f;
    public static final float DEFAULT_RADIUS = 0.15f;
    public static final float DEFAULT_HEIGHT = 0.3f;
    public static final float DEFAULT_THICKNESS = 0.04f;
    public static final int DEFAULT_SEGMENTS = 12;
    public static final float DEFAULT_BEVEL = 0.04f;

    public static final PartShapeParams DEFAULT = new PartShapeParams(
            PartShape.CUBE, DEFAULT_SIZE, DEFAULT_SIZE, DEFAULT_SIZE,
            DEFAULT_RADIUS, DEFAULT_HEIGHT, DEFAULT_THICKNESS, DEFAULT_SEGMENTS, DEFAULT_BEVEL);

    public PartShapeParams {
        shape = shape == null ? PartShape.CUBE : shape;
    }

    /** 仅替换形状，其余参数沿用当前值。 */
    public PartShapeParams withShape(PartShape newShape) {
        return new PartShapeParams(newShape == null ? PartShape.CUBE : newShape,
                sizeX, sizeY, sizeZ, radius, height, thickness, segments, bevel);
    }

    /** 把全部字段夹到合法范围（尺寸 0.02..4m，段数 3..32，圆筒/圆环的厚度不超过半径等）。 */
    public PartShapeParams sanitized() {
        float sx = clamp(sizeX, MIN_DIM, MAX_DIM, DEFAULT_SIZE);
        float sy = clamp(sizeY, MIN_DIM, MAX_DIM, DEFAULT_SIZE);
        float sz = clamp(sizeZ, MIN_DIM, MAX_DIM, DEFAULT_SIZE);
        float r = clamp(radius, MIN_DIM, MAX_RADIUS, DEFAULT_RADIUS);
        float h = clamp(height, MIN_DIM, MAX_DIM, DEFAULT_HEIGHT);
        float t = clamp(thickness, MIN_THICKNESS, MAX_THICKNESS, DEFAULT_THICKNESS);
        int seg = Math.max(MIN_SEGMENTS, Math.min(MAX_SEGMENTS, segments <= 0 ? DEFAULT_SEGMENTS : segments));
        float bevelCap = Math.min(Math.min(sx, sy), sz) * 0.45f;
        float bv = Math.max(0.0005f, Math.min(bevelCap, Float.isFinite(bevel) && bevel > 0f ? bevel : Math.min(DEFAULT_BEVEL, bevelCap)));
        if (shape == PartShape.TUBE) {
            // 圆筒：厚度为壁厚，内半径 = 半径 - 厚度，至少保留 10% 半径
            t = Math.max(0.002f, Math.min(t, r * 0.9f));
        } else if (shape == PartShape.TORUS) {
            // 圆环：厚度为管半径，不应超过主半径以免自相交
            t = Math.max(0.004f, Math.min(t, r * 0.9f));
        }
        return new PartShapeParams(shape, sx, sy, sz, r, h, t, seg, bv);
    }

    /** 从 add_part 的 JSON 参数中读取形状参数（缺省字段使用默认值）。 */
    public static PartShapeParams fromJson(JsonObject args, float[] fallbackSize) {
        PartShape shape = PartShape.fromId(str(args, "shape", "cube"));
        float sx = DEFAULT_SIZE, sy = DEFAULT_SIZE, sz = DEFAULT_SIZE;
        if (fallbackSize != null && fallbackSize.length == 3 && allFinite(fallbackSize)) {
            sx = fallbackSize[0];
            sy = fallbackSize[1];
            sz = fallbackSize[2];
        }
        if (args != null && args.has("size") && args.get("size").isJsonArray()) {
            JsonArray arr = args.getAsJsonArray("size");
            if (arr.size() == 3 && arr.get(0).isJsonPrimitive() && arr.get(1).isJsonPrimitive() && arr.get(2).isJsonPrimitive()) {
                try {
                    sx = arr.get(0).getAsFloat();
                    sy = arr.get(1).getAsFloat();
                    sz = arr.get(2).getAsFloat();
                } catch (RuntimeException ignored) {
                    // 保持默认
                }
            }
        }
        float radius = fl(args, "radius", DEFAULT_RADIUS);
        float height = fl(args, "height", DEFAULT_HEIGHT);
        float thickness = fl(args, "thickness", DEFAULT_THICKNESS);
        int segments = (int) Math.round(fl(args, "segments", DEFAULT_SEGMENTS));
        float bevel = fl(args, "bevel", DEFAULT_BEVEL);
        return new PartShapeParams(shape, sx, sy, sz, radius, height, thickness, segments, bevel).sanitized();
    }

    private static boolean allFinite(float[] a) {
        for (float f : a) {
            if (!Float.isFinite(f)) {
                return false;
            }
        }
        return true;
    }

    private static float clamp(float v, float min, float max, float fallback) {
        if (!Float.isFinite(v)) {
            return Math.max(min, Math.min(max, fallback));
        }
        return Math.max(min, Math.min(max, v));
    }

    private static float fl(JsonObject o, String key, float fallback) {
        if (o == null) {
            return fallback;
        }
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsFloat() : fallback;
    }

    private static String str(JsonObject o, String key, String fallback) {
        if (o == null) {
            return fallback;
        }
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : fallback;
    }
}
