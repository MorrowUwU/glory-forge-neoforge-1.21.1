package com.morrow.glorymod.geometry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 基础几何体生成（纯函数）：按 {@link PartShapeParams} 生成 {@link PartMeshData}。
 *
 * <p>所有形状均以原点为中心：圆柱/圆筒/圆锥/圆球沿 Y 轴，圆环在 XZ 平面绕 Y 轴，
 * 平面/圆形为薄片（厚度沿 Y 轴）。生成的面全部为 3~4 边形并自动按朝外方向修正绕序，
 * 初始 UV 沿用标准方块 6 格分块循环分配给每个面（可在编辑器里继续逐面调整）。</p>
 */
public final class PartShapes {

    private PartShapes() {
    }

    /** 按参数生成网格；参数非法或超出顶点/面数量上限时返回 Optional.empty()。 */
    public static Optional<PartMeshData> build(PartShapeParams raw, String atlas) {
        if (raw == null) {
            return Optional.empty();
        }
        PartShapeParams p = raw.sanitized();
        String at = atlas == null ? "" : atlas;
        return switch (p.shape()) {
            case CUBE -> Optional.of(PartMeshData.cube(p.sizeX(), p.sizeY(), p.sizeZ(), at));
            case BEVELED_CUBE -> beveledCube(p, at);
            case PYRAMID -> pyramid(p, at);
            case PLANE -> Optional.of(PartMeshData.cube(p.sizeX(), p.thickness(), p.sizeZ(), at));
            case CIRCLE -> cylinder(p.radius(), p.thickness(), p.segments(), at);
            case CYLINDER -> cylinder(p.radius(), p.height(), p.segments(), at);
            case TUBE -> tube(p, at);
            case CONE -> cone(p, at);
            case SPHERE -> sphere(p, at);
            case TORUS -> torus(p, at);
        };
    }

    // ------------------------------------------------------------------ 具体形状

    /** 圆柱/圆形薄片：半径 r，沿 Y 高度 h，n 段（上下底面用三角扇，侧面用四边形）。 */
    private static Optional<PartMeshData> cylinder(float r, float h, int n, String atlas) {
        Builder b = new Builder();
        float hh = h / 2f;
        int[] bottom = new int[n];
        int[] top = new int[n];
        for (int i = 0; i < n; i++) {
            double a = 2.0 * Math.PI * i / n;
            float x = (float) (Math.cos(a) * r);
            float z = (float) (Math.sin(a) * r);
            bottom[i] = b.v(x, -hh, z);
            top[i] = b.v(x, hh, z);
        }
        int cb = b.v(0f, -hh, 0f);
        int ct = b.v(0f, hh, 0f);
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            b.faceCentroid(bottom[i], bottom[j], top[j], top[i]);
            b.faceCentroid(ct, top[i], top[j]);
            b.faceCentroid(cb, bottom[j], bottom[i]);
        }
        return Optional.ofNullable(b.build(atlas));
    }

    /** 圆筒：外半径 r、壁厚 thickness、高 h、n 段；内壁按朝轴方向单独定向。 */
    private static Optional<PartMeshData> tube(PartShapeParams p, String atlas) {
        float r = p.radius();
        float h = p.height();
        float rin = Math.max(0.002f, r - p.thickness());
        int n = p.segments();
        Builder b = new Builder();
        float hh = h / 2f;
        int[] ob = new int[n], ot = new int[n], ib = new int[n], it = new int[n];
        for (int i = 0; i < n; i++) {
            double a = 2.0 * Math.PI * i / n;
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            ob[i] = b.v(r * c, -hh, r * s);
            ot[i] = b.v(r * c, hh, r * s);
            ib[i] = b.v(rin * c, -hh, rin * s);
            it[i] = b.v(rin * c, hh, rin * s);
        }
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            // 外壁
            b.faceCentroid(ob[i], ob[j], ot[j], ot[i]);
            // 内壁：参考方向指向圆心（朝轴）
            float cx = (b.x(ib[i]) + b.x(ib[j]) + b.x(it[j]) + b.x(it[i])) * 0.25f;
            float cz = (b.z(ib[i]) + b.z(ib[j]) + b.z(it[j]) + b.z(it[i])) * 0.25f;
            b.face(new float[]{-cx, 0f, -cz}, ib[i], ib[j], it[j], it[i]);
            // 顶/底圆环面
            b.face(new float[]{0f, 1f, 0f}, ot[i], ot[j], it[j], it[i]);
            b.face(new float[]{0f, -1f, 0f}, ob[i], ob[j], ib[j], ib[i]);
        }
        return Optional.ofNullable(b.build(atlas));
    }

    /** 圆锥：底半径 r，高 h，尖顶在 +Y。 */
    private static Optional<PartMeshData> cone(PartShapeParams p, String atlas) {
        float r = p.radius();
        float hh = p.height() / 2f;
        int n = p.segments();
        Builder b = new Builder();
        int[] base = new int[n];
        for (int i = 0; i < n; i++) {
            double a = 2.0 * Math.PI * i / n;
            base[i] = b.v((float) (Math.cos(a) * r), -hh, (float) (Math.sin(a) * r));
        }
        int apex = b.v(0f, hh, 0f);
        int center = b.v(0f, -hh, 0f);
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            b.faceCentroid(base[i], base[j], apex);
            b.faceCentroid(center, base[j], base[i]);
        }
        return Optional.ofNullable(b.build(atlas));
    }

    /** 球形：半径 r，经度分段 n，纬度环数由 n 推导（最多 16 环，保证顶点数不超上限）。 */
    private static Optional<PartMeshData> sphere(PartShapeParams p, String atlas) {
        float r = p.radius();
        int n = p.segments();
        int rings = Math.max(2, Math.min(16, Math.round(n * 0.5f)));
        Builder b = new Builder();
        int top = b.v(0f, r, 0f);
        int[][] ring = new int[rings][n];
        for (int j = 1; j < rings; j++) {
            double phi = Math.PI * j / rings;
            float y = (float) (Math.cos(phi) * r);
            float rr = (float) (Math.sin(phi) * r);
            for (int i = 0; i < n; i++) {
                double a = 2.0 * Math.PI * i / n;
                ring[j][i] = b.v((float) (Math.cos(a) * rr), y, (float) (Math.sin(a) * rr));
            }
        }
        int bottom = b.v(0f, -r, 0f);
        for (int i = 0; i < n; i++) {
            int i2 = (i + 1) % n;
            b.faceCentroid(top, ring[1][i], ring[1][i2]);
            b.faceCentroid(bottom, ring[rings - 1][i], ring[rings - 1][i2]);
        }
        for (int j = 1; j < rings - 1; j++) {
            for (int i = 0; i < n; i++) {
                int i2 = (i + 1) % n;
                b.faceCentroid(ring[j][i], ring[j][i2], ring[j + 1][i2], ring[j + 1][i]);
            }
        }
        return Optional.ofNullable(b.build(atlas));
    }

    /** 圆环：主半径 R（圆心到管中心），厚度 thickness 为管半径，n 为主段数（细段数由 n 推导，最多 12）。 */
    private static Optional<PartMeshData> torus(PartShapeParams p, String atlas) {
        float R = p.radius();
        float t = p.thickness();
        int n = p.segments();
        int m = Math.max(3, Math.min(12, Math.round(n * 0.5f)));
        Builder b = new Builder();
        int[][] idx = new int[n][m];
        for (int i = 0; i < n; i++) {
            double th = 2.0 * Math.PI * i / n;
            float ct = (float) Math.cos(th), st = (float) Math.sin(th);
            for (int j = 0; j < m; j++) {
                double ph = 2.0 * Math.PI * j / m;
                float tube = R + t * (float) Math.cos(ph);
                idx[i][j] = b.v(tube * ct, t * (float) Math.sin(ph), tube * st);
            }
        }
        for (int i = 0; i < n; i++) {
            int i2 = (i + 1) % n;
            double thC = 2.0 * Math.PI * (i + 0.5) / n;
            float ccx = (float) (Math.cos(thC) * R), ccz = (float) (Math.sin(thC) * R);
            for (int j = 0; j < m; j++) {
                int j2 = (j + 1) % m;
                int[] quad = {idx[i][j], idx[i][j2], idx[i2][j2], idx[i2][j]};
                float[] c = b.centroid(quad);
                b.face(new float[]{c[0] - ccx, c[1], c[2] - ccz}, quad);
            }
        }
        return Optional.ofNullable(b.build(atlas));
    }

    /** 斜角方形：长方体 12 条棱与 8 个角都切角的倒角盒（每角 3 个顶点，共 24 顶点 / 26 面）。 */
    private static Optional<PartMeshData> beveledCube(PartShapeParams p, String atlas) {
        float hx = p.sizeX() / 2f, hy = p.sizeY() / 2f, hz = p.sizeZ() / 2f;
        float b = p.bevel();
        Builder mb = new Builder();
        int[][][][] c = new int[2][2][2][3];
        for (int ix = 0; ix < 2; ix++) {
            for (int iy = 0; iy < 2; iy++) {
                for (int iz = 0; iz < 2; iz++) {
                    float sx = ix == 0 ? -1f : 1f, sy = iy == 0 ? -1f : 1f, sz = iz == 0 ? -1f : 1f;
                    c[ix][iy][iz][0] = mb.v(sx * hx, sy * (hy - b), sz * (hz - b)); // 位于 ±X 面
                    c[ix][iy][iz][1] = mb.v(sx * (hx - b), sy * hy, sz * (hz - b)); // 位于 ±Y 面
                    c[ix][iy][iz][2] = mb.v(sx * (hx - b), sy * (hy - b), sz * hz); // 位于 ±Z 面
                }
            }
        }
        // 6 个主面
        mb.faceCentroid(c[1][0][1][0], c[1][0][0][0], c[1][1][0][0], c[1][1][1][0]);
        mb.faceCentroid(c[0][0][1][0], c[0][0][0][0], c[0][1][0][0], c[0][1][1][0]);
        mb.faceCentroid(c[0][1][1][1], c[1][1][1][1], c[1][1][0][1], c[0][1][0][1]);
        mb.faceCentroid(c[0][0][1][1], c[1][0][1][1], c[1][0][0][1], c[0][0][0][1]);
        mb.faceCentroid(c[0][0][1][2], c[1][0][1][2], c[1][1][1][2], c[0][1][1][2]);
        mb.faceCentroid(c[0][0][0][2], c[1][0][0][2], c[1][1][0][2], c[0][1][0][2]);
        // 12 条棱带
        for (int ix = 0; ix < 2; ix++) {
            for (int iy = 0; iy < 2; iy++) {
                mb.faceCentroid(c[ix][iy][0][0], c[ix][iy][0][1], c[ix][iy][1][1], c[ix][iy][1][0]);
            }
        }
        for (int ix = 0; ix < 2; ix++) {
            for (int iz = 0; iz < 2; iz++) {
                mb.faceCentroid(c[ix][0][iz][0], c[ix][0][iz][2], c[ix][1][iz][2], c[ix][1][iz][0]);
            }
        }
        for (int iy = 0; iy < 2; iy++) {
            for (int iz = 0; iz < 2; iz++) {
                mb.faceCentroid(c[0][iy][iz][1], c[0][iy][iz][2], c[1][iy][iz][2], c[1][iy][iz][1]);
            }
        }
        // 8 个角三角面
        for (int ix = 0; ix < 2; ix++) {
            for (int iy = 0; iy < 2; iy++) {
                for (int iz = 0; iz < 2; iz++) {
                    mb.faceCentroid(c[ix][iy][iz][0], c[ix][iy][iz][1], c[ix][iy][iz][2]);
                }
            }
        }
        return Optional.ofNullable(mb.build(atlas));
    }

    /** 棱锥：底面 X×Z 在 y=-h/2，尖顶在 (0,+h/2,0)。 */
    private static Optional<PartMeshData> pyramid(PartShapeParams p, String atlas) {
        float hx = p.sizeX() / 2f, hz = p.sizeZ() / 2f, hh = p.sizeY() / 2f;
        Builder b = new Builder();
        int[] base = {
                b.v(-hx, -hh, -hz), b.v(hx, -hh, -hz), b.v(hx, -hh, hz), b.v(-hx, -hh, hz)};
        int apex = b.v(0f, hh, 0f);
        b.faceCentroid(base[0], base[1], base[2], base[3]);
        for (int i = 0; i < 4; i++) {
            b.faceCentroid(base[i], base[(i + 1) % 4], apex);
        }
        return Optional.ofNullable(b.build(atlas));
    }

    // ------------------------------------------------------------------ 构造器

    private static final class Builder {
        private final List<float[]> verts = new ArrayList<>();
        private final List<int[]> faces = new ArrayList<>();

        int v(float x, float y, float z) {
            verts.add(new float[]{x, y, z});
            return verts.size() - 1;
        }

        float x(int i) {
            return verts.get(i)[0];
        }

        float z(int i) {
            return verts.get(i)[2];
        }

        float[] centroid(int... idx) {
            float x = 0f, y = 0f, z = 0f;
            for (int i : idx) {
                float[] v = verts.get(i);
                x += v[0];
                y += v[1];
                z += v[2];
            }
            float k = Math.max(1, idx.length);
            return new float[]{x / k, y / k, z / k};
        }

        /** 用面心作为朝外参考方向（适用于包含原点的凸形状）。 */
        void faceCentroid(int... idx) {
            face(centroid(idx), idx);
        }

        /** 添加面并按参考方向（与面法线点积需为正）自动修正绕序为朝外 CCW。 */
        void face(float[] ref, int... idx) {
            if (idx == null || idx.length < 3) {
                return;
            }
            float[] n = newell(idx);
            if (n == null) {
                return;
            }
            float dot = n[0] * ref[0] + n[1] * ref[1] + n[2] * ref[2];
            int[] out = idx.clone();
            if (dot < 0f) {
                for (int i = 0, j = out.length - 1; i < j; i++, j--) {
                    int t = out[i];
                    out[i] = out[j];
                    out[j] = t;
                }
            }
            faces.add(out);
        }

        private float[] newell(int[] idx) {
            float nx = 0f, ny = 0f, nz = 0f;
            int k = idx.length;
            for (int i = 0; i < k; i++) {
                float[] a = verts.get(idx[i]);
                float[] b = verts.get(idx[(i + 1) % k]);
                nx += (a[1] - b[1]) * (a[2] + b[2]);
                ny += (a[2] - b[2]) * (a[0] + b[0]);
                nz += (a[0] - b[0]) * (a[1] + b[1]);
            }
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-7f || !Float.isFinite(len)) {
                return null;
            }
            return new float[]{nx / len, ny / len, nz / len};
        }

        PartMeshData build(String atlas) {
            if (verts.isEmpty() || faces.isEmpty()
                    || verts.size() > PartMeshData.MAX_VERTICES || faces.size() > PartMeshData.MAX_FACES) {
                return null;
            }
            List<PartMeshData.MeshFace> meshFaces = new ArrayList<>(faces.size());
            List<PartMeshData.UvFace> uvFaces = new ArrayList<>(faces.size());
            List<PartMeshData.UvFace> tiles = PartMeshData.defaultCubeUvFaces();
            for (int i = 0; i < faces.size(); i++) {
                int[] idx = faces.get(i);
                List<Integer> list = new ArrayList<>(idx.length);
                for (int index : idx) {
                    list.add(index);
                }
                meshFaces.add(new PartMeshData.MeshFace(list, "body", i));
                uvFaces.add(tiles.get(i % tiles.size()));
            }
            Map<String, PartMeshData.MeshGroup> groups = new LinkedHashMap<>();
            groups.put("body", PartMeshData.MeshGroup.DEFAULT);
            Map<String, PartMeshData.UvSet> sets = new LinkedHashMap<>();
            sets.put("default", new PartMeshData.UvSet(atlas == null ? "" : atlas, uvFaces));
            PartMeshData data = new PartMeshData(verts, meshFaces, groups, "from_fills", sets, "default");
            return MeshJson.isValid(data) ? data : null;
        }
    }
}
