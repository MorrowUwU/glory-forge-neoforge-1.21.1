package com.morrow.glorymod.geometry;

import java.util.List;

/**
 * UV 矩形纯函数运算（坐标范围 [0,1]，只改 UvFace 数据，绝不触碰 mesh 顶点/面）。
 */
public final class UvOps {

    private UvOps() {
    }

    public static float clamp01(float v) {
        if (!Float.isFinite(v)) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, v));
    }

    public static PartMeshData.UvFace rect(float u0, float v0, float u1, float v1, int rot) {
        float a = clamp01(u0), b = clamp01(u1);
        float c = clamp01(v0), d = clamp01(v1);
        return new PartMeshData.UvFace(List.of(round(Math.min(a, b)), round(Math.min(c, d)),
                round(Math.max(a, b)), round(Math.max(c, d))), normalizeRot(rot));
    }

    public static int normalizeRot(int rot) {
        int r = ((rot % 360) + 360) % 360;
        return Math.round(r / 90f) * 90 % 360;
    }

    public static int cycleRot(int rot) {
        return (normalizeRot(rot) + 90) % 360;
    }

    /** 整体平移 UV 矩形（保持宽高），自动夹在 [0,1] 内。 */
    public static PartMeshData.UvFace move(PartMeshData.UvFace face, float du, float dv) {
        float w = Math.min(1f, Math.abs(face.u1() - face.u0()));
        float h = Math.min(1f, Math.abs(face.v1() - face.v0()));
        float u0 = clamp01(Math.min(face.u0(), face.u1()) + du);
        float v0 = clamp01(Math.min(face.v0(), face.v1()) + dv);
        if (u0 + w > 1f) {
            u0 = 1f - w;
        }
        if (v0 + h > 1f) {
            v0 = 1f - h;
        }
        return new PartMeshData.UvFace(List.of(round(u0), round(v0), round(u0 + w), round(v0 + h)), face.rot());
    }

    /**
     * 拖动某个角手柄：corner 0=(u0,v0), 1=(u1,v0), 2=(u1,v1), 3=(u0,v1)。
     * 允许拖过对角线（自动翻转 min/max）。
     */
    public static PartMeshData.UvFace resizeCorner(PartMeshData.UvFace face, int corner, float u, float v) {
        float u0 = face.u0(), v0 = face.v0(), u1 = face.u1(), v1 = face.v1();
        float cu = clamp01(u), cv = clamp01(v);
        switch (corner) {
            case 0 -> {
                u0 = cu;
                v0 = cv;
            }
            case 1 -> {
                u1 = cu;
                v0 = cv;
            }
            case 2 -> {
                u1 = cu;
                v1 = cv;
            }
            case 3 -> {
                u0 = cu;
                v1 = cv;
            }
            default -> {
                return face;
            }
        }
        return rect(u0, v0, u1, v1, face.rot());
    }

    /** 命中手柄检测：返回 corner 0..3，未命中返回 -1；tol 为 UV 空间容差。 */
    public static int hitCorner(PartMeshData.UvFace face, float u, float v, float tol) {
        float[][] corners = {
                {face.u0(), face.v0()}, {face.u1(), face.v0()},
                {face.u1(), face.v1()}, {face.u0(), face.v1()}};
        int best = -1;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            float dx = corners[i][0] - u;
            float dy = corners[i][1] - v;
            float d2 = dx * dx + dy * dy;
            if (d2 <= tol * tol && d2 < bestDist) {
                best = i;
                bestDist = d2;
            }
        }
        return best;
    }

    private static float round(float v) {
        return Math.round(v * 10000f) / 10000f;
    }
}
