package com.morrow.glorymod.geometry;

import java.util.List;

/**
 * 纯数学射线求交（用于编辑器 3D 视图点击选择部件/面）：调用方负责把射线变换到部件本地坐标系。
 */
public final class MeshRaycast {

    private MeshRaycast() {
    }

    /** 射线 vs AABB（slab），返回最近正距离 t；未命中返回 Double.NaN。 */
    public static double intersectAabb(float[] origin, float[] dir, float[] min, float[] max) {
        double tmin = 0.0, tmax = Double.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            double o = origin[axis], d = dir[axis];
            double lo = min[axis], hi = max[axis];
            if (Math.abs(d) < 1e-8) {
                if (o < lo || o > hi) {
                    return Double.NaN;
                }
            } else {
                double t1 = (lo - o) / d;
                double t2 = (hi - o) / d;
                if (t1 > t2) {
                    double tmp = t1;
                    t1 = t2;
                    t2 = tmp;
                }
                tmin = Math.max(tmin, t1);
                tmax = Math.min(tmax, t2);
                if (tmin > tmax) {
                    return Double.NaN;
                }
            }
        }
        return tmin;
    }

    /** 射线 vs 本地包围盒：返回最近正距离 t（未命中返回 Double.NaN）。 */
    public static double intersectBounds(PartMeshData mesh, float[] origin, float[] dir) {
        if (mesh == null || mesh.vertices().isEmpty()) {
            return Double.NaN;
        }
        float[] b = mesh.bounds();
        float[] min = {b[0], b[1], b[2]};
        float[] max = {b[3], b[4], b[5]};
        return intersectAabb(origin, dir, min, max);
    }

    /** 在射线上拾取最近的顶点手柄：射线前方且垂直距离 ≤ maxPerpDist，返回顶点序号（未命中 -1）。 */
    public static int pickVertex(PartMeshData mesh, float[] origin, float[] dir, double maxPerpDist) {
        if (mesh == null || origin == null || dir == null || maxPerpDist <= 0) {
            return -1;
        }
        double len = Math.sqrt((double) dir[0] * dir[0] + (double) dir[1] * dir[1] + (double) dir[2] * dir[2]);
        if (len < 1e-8) {
            return -1;
        }
        double dx = dir[0] / len, dy = dir[1] / len, dz = dir[2] / len;
        int best = -1;
        double bestDist = maxPerpDist;
        double bestT = Double.POSITIVE_INFINITY;
        for (int i = 0; i < mesh.vertices().size(); i++) {
            float[] p = mesh.vertices().get(i);
            double wx = p[0] - origin[0], wy = p[1] - origin[1], wz = p[2] - origin[2];
            double t = wx * dx + wy * dy + wz * dz;
            if (t <= 0) {
                continue;
            }
            double cx = wx - dx * t, cy = wy - dy * t, cz = wz - dz * t;
            double perp = Math.sqrt(cx * cx + cy * cy + cz * cz);
            if (perp <= bestDist + 1e-6 && (perp < bestDist - 1e-6 || t < bestT)) {
                bestDist = perp;
                bestT = t;
                best = i;
            }
        }
        return best;
    }

    /** 在射线上拾取最近的网格边手柄：返回边端点 {@code int[]{v0,v1}}，未命中返回 null。 */
    public static int[] pickEdge(PartMeshData mesh, float[] origin, float[] dir, double maxPerpDist) {
        if (mesh == null || origin == null || dir == null || maxPerpDist <= 0) {
            return null;
        }
        double len = Math.sqrt((double) dir[0] * dir[0] + (double) dir[1] * dir[1] + (double) dir[2] * dir[2]);
        if (len < 1e-8) {
            return null;
        }
        double dx = dir[0] / len, dy = dir[1] / len, dz = dir[2] / len;
        int[] bestEdge = null;
        double bestDist = maxPerpDist;
        double bestT = Double.POSITIVE_INFINITY;
        for (int[] edge : MeshOps.uniqueEdges(mesh)) {
            float[] a = mesh.vertices().get(edge[0]);
            float[] b = mesh.vertices().get(edge[1]);
            double ex = b[0] - a[0], ey = b[1] - a[1], ez = b[2] - a[2];
            double c = ex * ex + ey * ey + ez * ez;
            if (c < 1e-12) {
                continue;
            }
            double wx = origin[0] - a[0], wy = origin[1] - a[1], wz = origin[2] - a[2];
            double bDotE = dx * ex + dy * ey + dz * ez;
            double d = dx * wx + dy * wy + dz * wz;
            double e = ex * wx + ey * wy + ez * wz;
            double denom = c - bDotE * bDotE;
            double s = Math.abs(denom) < 1e-10 ? 0.0 : (e - bDotE * d) / denom;
            s = Math.max(0.0, Math.min(1.0, s));
            // 由 s 反求射线上最近点参数 t
            double qx = a[0] + ex * s - origin[0];
            double qy = a[1] + ey * s - origin[1];
            double qz = a[2] + ez * s - origin[2];
            double t = qx * dx + qy * dy + qz * dz;
            if (t <= 0) {
                continue;
            }
            double cx = qx - dx * t, cy = qy - dy * t, cz = qz - dz * t;
            double perp = Math.sqrt(cx * cx + cy * cy + cz * cz);
            if (perp <= bestDist + 1e-6 && (perp < bestDist - 1e-6 || t < bestT)) {
                bestDist = perp;
                bestT = t;
                bestEdge = edge;
            }
        }
        return bestEdge;
    }

    /** 射线 vs 网格多边形面（扇形三角化、双面求交），返回最近命中的 face 下标（未命中 -1）。 */
    public static int pickFace(PartMeshData mesh, float[] origin, float[] dir) {
        if (mesh == null) {
            return -1;
        }
        int bestFace = -1;
        double bestT = Double.POSITIVE_INFINITY;
        for (int f = 0; f < mesh.faces().size(); f++) {
            List<Integer> idx = mesh.faces().get(f).indices();
            for (int i = 1; i < idx.size() - 1; i++) {
                float[] a = mesh.vertices().get(idx.get(0));
                float[] b = mesh.vertices().get(idx.get(i));
                float[] c = mesh.vertices().get(idx.get(i + 1));
                double t = intersectTriangle(origin, dir, a, b, c);
                if (!Double.isNaN(t) && t > 1e-4 && t < bestT) {
                    bestT = t;
                    bestFace = f;
                }
            }
        }
        return bestFace;
    }

    private static double intersectTriangle(float[] o, float[] d, float[] a, float[] b, float[] c) {
        float[] e1 = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        float[] e2 = {c[0] - a[0], c[1] - a[1], c[2] - a[2]};
        float[] p = cross(d, e2);
        double det = dot(e1, p);
        if (Math.abs(det) < 1e-8) {
            return Double.NaN;
        }
        float[] s = {o[0] - a[0], o[1] - a[1], o[2] - a[2]};
        double invDet = 1.0 / det;
        double u = dot(s, p) * invDet;
        if (u < -1e-5 || u > 1.00001) {
            return Double.NaN;
        }
        float[] q = cross(s, e1);
        double v = dot(d, q) * invDet;
        if (v < -1e-5 || u + v > 1.00001) {
            return Double.NaN;
        }
        double t = dot(e2, q) * invDet;
        return t > 1e-6 ? t : Double.NaN;
    }

    private static float[] cross(float[] a, float[] b) {
        return new float[]{
                (float) (a[1] * b[2] - a[2] * b[1]),
                (float) (a[2] * b[0] - a[0] * b[2]),
                (float) (a[0] * b[1] - a[1] * b[0])};
    }

    private static double dot(float[] a, float[] b) {
        return (double) a[0] * b[0] + (double) a[1] * b[1] + (double) a[2] * b[2];
    }
}
