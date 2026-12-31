package com.morrow.glorymod.geometry;

import java.util.ArrayList;
import java.util.List;

/**
 * 把 3D 宝石模型贴合放置到部件网格某个面的指定位置（纯几何，客户端渲染与校验共用）。
 *
 * <p>底面中心按面内归一化 (u,v) 双线性定位，并钳制在面内包围盒中（预留半径），保证整颗宝石落在该面上；
 * 尺寸（半径）= 外观 scale（可由玩家调整）× 面短边，底面平整贴合部件表面，沿面法线朝外凸起。</p>
 */
public final class GemPlacement {

    /** 放置后的四边形：顶点坐标、逐顶点法线（已变换到部件本地空间且朝外）与归一化 UV（0..1）。 */
    public record PlacedQuad(float[] xyz, float[] nrm, float[] uv) {
    }

    /** 底面距表面的极小抬升（避免与部件表面共面闪烁，同时视觉上贴合）。 */
    private static final float LIFT = 0.0004f;

    private GemPlacement() {
    }

    /** 计算放置后半径（部件本地单位）；无效面返回 0。 */
    public static float radiusOf(PartMeshData mesh, int face, float scale) {
        FaceBasis basis = FaceBasis.of(mesh, face);
        if (basis == null) {
            return 0f;
        }
        float w = basis.maxX - basis.minX;
        float h = basis.maxY - basis.minY;
        float minDim = Math.min(w, h);
        if (!(minDim > 1e-5f)) {
            return 0f;
        }
        return Math.max(0.0005f, scale * minDim);
    }

    /** 计算宝石底面中心在世界（部件本地）坐标下的锚点；无效面返回 null。 */
    public static float[] anchorWorld(PartMeshData mesh, int face, float u, float v, float scale) {
        FaceBasis basis = FaceBasis.of(mesh, face);
        if (basis == null) {
            return null;
        }
        float[] p = anchorLocal(basis, u, v, radiusOf(mesh, face, scale));
        return basis.toWorld(p[0], p[1], 0f);
    }

    /** 生成贴合该面的宝石四边形列表。 */
    public static List<PlacedQuad> build(PartMeshData mesh, int face, float u, float v, String model, float scale) {
        FaceBasis basis = FaceBasis.of(mesh, face);
        if (basis == null) {
            return List.of();
        }
        float radius = radiusOf(mesh, face, scale);
        if (!(radius > 0f)) {
            return List.of();
        }
        float[] center = anchorLocal(basis, u, v, radius);
        float ax = center[0], ay = center[1];
        List<GemModels.Quad> quads = GemModels.build(model);
        List<PlacedQuad> out = new ArrayList<>(quads.size());
        for (GemModels.Quad q : quads) {
            float[] xyz = new float[12];
            float[] nrm = new float[12];
            for (int i = 0; i < 4; i++) {
                float gx = q.xyz()[3 * i] * radius;
                float gy = q.xyz()[3 * i + 1] * radius;
                float gz = q.xyz()[3 * i + 2] * radius + LIFT;
                float[] w = basis.toWorld(ax + gx, ay + gy, gz);
                xyz[3 * i] = w[0];
                xyz[3 * i + 1] = w[1];
                xyz[3 * i + 2] = w[2];
                float nx = basis.exx * q.nrm()[3 * i] + basis.eyx * q.nrm()[3 * i + 1] + basis.nx * q.nrm()[3 * i + 2];
                float ny = basis.exy * q.nrm()[3 * i] + basis.eyy * q.nrm()[3 * i + 1] + basis.ny * q.nrm()[3 * i + 2];
                float nz = basis.exz * q.nrm()[3 * i] + basis.eyz * q.nrm()[3 * i + 1] + basis.nz * q.nrm()[3 * i + 2];
                float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (len > 1e-6f) {
                    nx /= len;
                    ny /= len;
                    nz /= len;
                }
                nrm[3 * i] = nx;
                nrm[3 * i + 1] = ny;
                nrm[3 * i + 2] = nz;
            }
            out.add(new PlacedQuad(xyz, nrm, q.uv().clone()));
        }
        return List.copyOf(out);
    }

    private static float[] anchorLocal(FaceBasis basis, float u, float v, float radius) {
        float[] p = basis.anchorLocal(u, v);
        float w = basis.maxX - basis.minX;
        float h = basis.maxY - basis.minY;
        float ax = (w <= radius * 2f) ? (basis.minX + basis.maxX) * 0.5f
                : Math.max(basis.minX + radius, Math.min(basis.maxX - radius, p[0]));
        float ay = (h <= radius * 2f) ? (basis.minY + basis.maxY) * 0.5f
                : Math.max(basis.minY + radius, Math.min(basis.maxY - radius, p[1]));
        return new float[]{ax, ay};
    }
}
