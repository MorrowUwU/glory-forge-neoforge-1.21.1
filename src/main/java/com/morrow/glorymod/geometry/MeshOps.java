package com.morrow.glorymod.geometry;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 多面体网格拓扑编辑纯函数（返回新 {@link PartMeshData}，不修改入参）。
 *
 * <p>核心保证：UV 编辑只走 {@link #setUvFace}/{@link #setUvAtlas}，mesh 块（vertices/faces）原样保留；
 * 拓扑变更后通过 {@link MeshJson#normalizeActiveUv} 保持 activeSet.faces 与 face 一一对应。</p>
 */
public final class MeshOps {

    private MeshOps() {
    }

    /** 重置为标准方块（替换拓扑，保留材质组与 atlas）。 */
    public static Optional<PartMeshData> resetCube(PartMeshData m, float w, float h, float d) {
        if (m == null || !finite(w) || !finite(h) || !finite(d)) {
            return Optional.empty();
        }
        PartMeshData cube = PartMeshData.cube(clampSize(w), clampSize(h), clampSize(d), m.activeUv().atlas());
        Map<String, PartMeshData.MeshGroup> groups = new LinkedHashMap<>(m.groups());
        groups.putIfAbsent("body", PartMeshData.MeshGroup.DEFAULT);
        return Optional.of(new PartMeshData(cube.vertices(), cube.faces(), groups, m.binding(),
                cube.uvSets(), cube.activeUvSet(), m.textures()));
    }

    /** 整体缩放现有顶点（保留拉伸/多面体拓扑），系数 0.05..8。 */
    public static Optional<PartMeshData> scaleMesh(PartMeshData m, float sx, float sy, float sz) {
        if (m == null || !positiveFactor(sx) || !positiveFactor(sy) || !positiveFactor(sz)) {
            return Optional.empty();
        }
        List<float[]> verts = new ArrayList<>(m.vertices().size());
        for (float[] v : m.vertices()) {
            float[] nv = new float[]{v[0] * sx, v[1] * sy, v[2] * sz};
            for (float f : nv) {
                if (!finite(f) || Math.abs(f) > PartMeshData.MAX_COORD) {
                    return Optional.empty();
                }
            }
            verts.add(nv);
        }
        return Optional.of(m.withVertices(verts));
    }

    /**
     * 同拓扑改形（docs/60 M3）：以包围盒中心为基准按轴缩放 (sx,sy,sz)，再沿包围盒最长轴做线性锥度
     * （该轴起端系数 1.0、末端 1+taper，作用于垂直于该轴的两个方向）。顶点数与面索引保持不变，
     * 因此按面索引+面内 uv 定位的铭文/宝石自然跟随，不会错位。
     */
    public static Optional<PartMeshData> reshape(PartMeshData m, float sx, float sy, float sz, float taper) {
        if (m == null || m.vertices().isEmpty()) {
            return Optional.empty();
        }
        if (!finite(sx) || !finite(sy) || !finite(sz) || !finite(taper) || sx <= 0f || sy <= 0f || sz <= 0f) {
            return Optional.empty();
        }
        if (Math.abs(taper) > 0.95f) {
            return Optional.empty();
        }
        float[] b = m.bounds();
        float cx = (b[0] + b[3]) / 2f, cy = (b[1] + b[4]) / 2f, cz = (b[2] + b[5]) / 2f;
        float ex = b[3] - b[0], ey = b[4] - b[1], ez = b[5] - b[2];
        int axis = (ey >= ex && ey >= ez) ? 1 : (ex >= ez ? 0 : 2);
        float lo = b[axis];
        float len = Math.max(1e-6f, b[axis + 3] - lo);
        List<float[]> verts = new ArrayList<>(m.vertices().size());
        for (float[] v : m.vertices()) {
            float x = cx + (v[0] - cx) * sx;
            float y = cy + (v[1] - cy) * sy;
            float z = cz + (v[2] - cz) * sz;
            if (taper != 0f) {
                float tt = Math.max(0f, Math.min(1f, ((axis == 0 ? v[0] : axis == 1 ? v[1] : v[2]) - lo) / len));
                float f = 1f + taper * tt;
                if (axis == 0) {
                    y = cy + (y - cy) * f;
                    z = cz + (z - cz) * f;
                } else if (axis == 1) {
                    x = cx + (x - cx) * f;
                    z = cz + (z - cz) * f;
                } else {
                    x = cx + (x - cx) * f;
                    y = cy + (y - cy) * f;
                }
            }
            float[] nv = new float[]{PartMeshData.round4(x), PartMeshData.round4(y), PartMeshData.round4(z)};
            for (float fv : nv) {
                if (!finite(fv) || Math.abs(fv) > PartMeshData.MAX_COORD) {
                    return Optional.empty();
                }
            }
            verts.add(nv);
        }
        return Optional.of(m.withVertices(verts));
    }

    public static Optional<PartMeshData> moveVertex(PartMeshData m, int vertexIndex, float x, float y, float z) {
        if (m == null || vertexIndex < 0 || vertexIndex >= m.vertices().size()
                || !finite(x) || !finite(y) || !finite(z)
                || Math.abs(x) > PartMeshData.MAX_COORD || Math.abs(y) > PartMeshData.MAX_COORD
                || Math.abs(z) > PartMeshData.MAX_COORD) {
            return Optional.empty();
        }
        List<float[]> verts = new ArrayList<>(m.vertices().size());
        for (int i = 0; i < m.vertices().size(); i++) {
            verts.add(i == vertexIndex ? new float[]{x, y, z} : m.vertices().get(i));
        }
        return Optional.of(m.withVertices(verts));
    }

    /**
     * 计算封闭多面体网格的体积（立方米，单位 m³）：按面扇形三角化后用散度定理累加四面体有符号体积取绝对值。
     * 面为空或计算体积退化时回退为包围盒体积。用于将几何尺寸直接折算为部件体积预算（mb）。
     */
    public static double volume(PartMeshData m) {
        if (m == null || m.vertices().isEmpty()) {
            return 0.0;
        }
        List<float[]> vs = m.vertices();
        double sum = 0.0;
        for (PartMeshData.MeshFace f : m.faces()) {
            List<Integer> idx = f.indices();
            if (idx == null || idx.size() < 3) {
                continue;
            }
            Integer i0 = idx.get(0);
            if (i0 == null || i0 < 0 || i0 >= vs.size()) {
                continue;
            }
            float[] a = vs.get(i0);
            for (int k = 1; k + 1 < idx.size(); k++) {
                Integer i1 = idx.get(k), i2 = idx.get(k + 1);
                if (i1 == null || i2 == null || i1 < 0 || i2 < 0 || i1 >= vs.size() || i2 >= vs.size()) {
                    continue;
                }
                float[] b = vs.get(i1);
                float[] c = vs.get(i2);
                // det(a, b, c) = a · (b × c)
                double bcx = (double) b[1] * c[2] - (double) b[2] * c[1];
                double bcy = (double) b[2] * c[0] - (double) b[0] * c[2];
                double bcz = (double) b[0] * c[1] - (double) b[1] * c[0];
                sum += (double) a[0] * bcx + (double) a[1] * bcy + (double) a[2] * bcz;
            }
        }
        double vol = Math.abs(sum) / 6.0;
        if (!Double.isFinite(vol) || vol < 1e-8) {
            float[] b = m.bounds();
            vol = Math.max(0.0, (double) (b[3] - b[0]) * (b[4] - b[1]) * (b[5] - b[2]));
        }
        return vol;
    }

    /** 判断 (v0,v1) 是否是网格至少一个面的多边形边（含首尾闭合边，不区分方向）。 */
    public static boolean isMeshEdge(PartMeshData m, int v0, int v1) {
        if (m == null || v0 < 0 || v1 < 0 || v0 == v1
                || v0 >= m.vertices().size() || v1 >= m.vertices().size()) {
            return false;
        }
        for (PartMeshData.MeshFace f : m.faces()) {
            if (faceHasEdge(f.indices(), v0, v1)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 在边 (v0,v1) 上按参数 t∈(0,1) 线性插值插入一个新顶点，并细分所有共享该边的面（保持流形拓扑）。
     * 新顶点固定追加在顶点表末尾，下标为 {@code m.vertices().size()}；面顺序与数量不变，因此 UV 引用保持不变。
     */
    public static Optional<PartMeshData> insertVertexOnEdge(PartMeshData m, int v0, int v1, float t) {
        if (m == null || !finite(t) || t <= 0.005f || t >= 0.995f
                || v0 < 0 || v1 < 0 || v0 == v1
                || v0 >= m.vertices().size() || v1 >= m.vertices().size()) {
            return Optional.empty();
        }
        float[] a = m.vertices().get(v0), b = m.vertices().get(v1);
        float x = a[0] + (b[0] - a[0]) * t;
        float y = a[1] + (b[1] - a[1]) * t;
        float z = a[2] + (b[2] - a[2]) * t;
        return insertVertexOnEdgeAt(m, v0, v1, x, y, z);
    }

    /** 与 {@link #insertVertexOnEdge} 相同，但允许直接指定新顶点位置（在边上自由偏移后再用移动微调均可）。 */
    public static Optional<PartMeshData> insertVertexOnEdgeAt(PartMeshData m, int v0, int v1, float x, float y, float z) {
        if (m == null || v0 < 0 || v1 < 0 || v0 == v1
                || v0 >= m.vertices().size() || v1 >= m.vertices().size()
                || !finite(x) || !finite(y) || !finite(z)
                || Math.abs(x) > PartMeshData.MAX_COORD || Math.abs(y) > PartMeshData.MAX_COORD
                || Math.abs(z) > PartMeshData.MAX_COORD
                || m.vertices().size() >= PartMeshData.MAX_VERTICES) {
            return Optional.empty();
        }
        boolean found = false;
        // 单面顶点上限 8（MeshJson 约束），若细分会导致任一相邻面超过 8 顶点则拒绝
        for (PartMeshData.MeshFace f : m.faces()) {
            if (faceHasEdge(f.indices(), v0, v1)) {
                if (f.indices().size() >= 8) {
                    return Optional.empty();
                }
                found = true;
            }
        }
        if (!found) {
            return Optional.empty();
        }
        // 不能与已有顶点重合（含端点本身）
        for (float[] v : m.vertices()) {
            float dx = v[0] - x, dy = v[1] - y, dz = v[2] - z;
            if (dx * dx + dy * dy + dz * dz < 1e-8f) {
                return Optional.empty();
            }
        }

        int newIdx = m.vertices().size();
        List<float[]> verts = new ArrayList<>(m.vertices().size() + 1);
        for (float[] v : m.vertices()) {
            verts.add(v.clone());
        }
        verts.add(new float[]{x, y, z});

        List<PartMeshData.MeshFace> faces = new ArrayList<>(m.faces().size());
        for (PartMeshData.MeshFace f : m.faces()) {
            List<Integer> idx = f.indices();
            if (!faceHasEdge(idx, v0, v1)) {
                faces.add(f);
                continue;
            }
            List<Integer> next = new ArrayList<>(idx.size() + 1);
            for (int i = 0; i < idx.size(); i++) {
                int aIdx = idx.get(i);
                int bIdx = idx.get((i + 1) % idx.size());
                next.add(aIdx);
                if ((aIdx == v0 && bIdx == v1) || (aIdx == v1 && bIdx == v0)) {
                    next.add(newIdx);
                }
            }
            faces.add(new PartMeshData.MeshFace(next, f.group(), f.uvFace(), f.cornerUvs()));
        }
        PartMeshData out = new PartMeshData(verts, faces, m.groups(), m.binding(), m.uvSets(), m.activeUvSet(), m.textures());
        return Optional.of(MeshJson.normalizeActiveUv(out));
    }

    /** 枚举网格中全部不重复的无向边（每条为 {@code int[]{小序号, 大序号}}，按首次出现顺序去重）。 */
    public static List<int[]> uniqueEdges(PartMeshData m) {
        List<int[]> out = new ArrayList<>();
        if (m == null) {
            return out;
        }
        Set<Long> seen = new HashSet<>();
        for (PartMeshData.MeshFace f : m.faces()) {
            List<Integer> idx = f.indices();
            if (idx.size() < 2) {
                continue;
            }
            for (int i = 0; i < idx.size(); i++) {
                int a = idx.get(i), b = idx.get((i + 1) % idx.size());
                if (a == b || a < 0 || b < 0 || a >= m.vertices().size() || b >= m.vertices().size()) {
                    continue;
                }
                int lo = Math.min(a, b), hi = Math.max(a, b);
                long key = ((long) lo << 32) | (hi & 0xffffffffL);
                if (seen.add(key)) {
                    out.add(new int[]{lo, hi});
                }
            }
        }
        return out;
    }

    private static boolean faceHasEdge(List<Integer> idx, int v0, int v1) {
        for (int i = 0; i < idx.size(); i++) {
            int a = idx.get(i);
            int b = idx.get((i + 1) % idx.size());
            if ((a == v0 && b == v1) || (a == v1 && b == v0)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 拉伸面（extrude）：沿面法线方向偏移 distance，原面替换为顶盖（保留原 UV 矩形），每条边生成一个侧面（默认 UV）。
     */
    public static Optional<PartMeshData> extrudeFace(PartMeshData m, int faceIndex, float distance) {
        if (m == null || faceIndex < 0 || faceIndex >= m.faces().size() || !finite(distance)
                || Math.abs(distance) < 1e-4f || Math.abs(distance) > 8f) {
            return Optional.empty();
        }
        PartMeshData.MeshFace target = m.faces().get(faceIndex);
        float[] normal = faceNormal(m, target);
        if (normal == null) {
            return Optional.empty();
        }

        List<float[]> verts = new ArrayList<>();
        for (float[] v : m.vertices()) {
            verts.add(v.clone());
        }
        List<Integer> capIndices = new ArrayList<>(target.indices().size());
        int firstNew = verts.size();
        for (int vi : target.indices()) {
            float[] v = m.vertices().get(vi);
            capIndices.add(verts.size());
            verts.add(new float[]{
                    v[0] + normal[0] * distance,
                    v[1] + normal[1] * distance,
                    v[2] + normal[2] * distance});
        }
        if (verts.size() > PartMeshData.MAX_VERTICES) {
            return Optional.empty();
        }

        List<PartMeshData.MeshFace> faces = new ArrayList<>();
        for (int i = 0; i < m.faces().size(); i++) {
            if (i != faceIndex) {
                faces.add(m.faces().get(i));
            }
        }
        // 顶盖放在原位置（这样 normalizeActiveUv 会保留原面的 UV rect/rot）
        int insertAt = faceIndex;
        faces.add(insertAt, new PartMeshData.MeshFace(capIndices, target.group(), target.uvFace(), null));

        int k = target.indices().size();
        float[] faceCenter = centroid(m.vertices(), target.indices());
        float[] capCenter = centroid(verts, capIndices);
        for (int e = 0; e < k; e++) {
            int a = target.indices().get(e);
            int b = target.indices().get((e + 1) % k);
            int na = firstNew + e;
            int nb = firstNew + ((e + 1) % k);
            List<Integer> quad = new ArrayList<>(List.of(a, b, nb, na));
            // 保证侧面法线朝外（背离面中心 → 侧中心的向量）
            float[] mid = {
                    (m.vertices().get(a)[0] + verts.get(na)[0]) * 0.5f,
                    (m.vertices().get(a)[1] + verts.get(na)[1]) * 0.5f,
                    (m.vertices().get(a)[2] + verts.get(na)[2]) * 0.5f};
            float[] out = {mid[0] - (faceCenter[0] + capCenter[0]) * 0.5f,
                    mid[1] - (faceCenter[1] + capCenter[1]) * 0.5f,
                    mid[2] - (faceCenter[2] + capCenter[2]) * 0.5f};
            float[] fn = quadNormal(verts, quad);
            if (fn != null && fn[0] * out[0] + fn[1] * out[1] + fn[2] * out[2] < 0) {
                List<Integer> rev = new ArrayList<>(4);
                for (int r = 3; r >= 0; r--) {
                    rev.add(quad.get(r));
                }
                quad = rev;
            }
            faces.add(new PartMeshData.MeshFace(quad, target.group(), Integer.MAX_VALUE));
        }

        if (faces.size() > PartMeshData.MAX_FACES) {
            return Optional.empty();
        }
        return Optional.of(MeshJson.normalizeActiveUv(m.withVertices(verts).withFaces(faces)));
    }

    /** 删除面并压缩未引用的顶点（重映射剩余面的索引）；至少保留 1 个面。 */
    public static Optional<PartMeshData> removeFace(PartMeshData m, int faceIndex) {
        if (m == null || faceIndex < 0 || faceIndex >= m.faces().size() || m.faces().size() <= 1) {
            return Optional.empty();
        }
        List<PartMeshData.MeshFace> remaining = new ArrayList<>();
        for (int i = 0; i < m.faces().size(); i++) {
            if (i != faceIndex) {
                remaining.add(m.faces().get(i));
            }
        }
        boolean[] used = new boolean[m.vertices().size()];
        for (PartMeshData.MeshFace f : remaining) {
            for (int vi : f.indices()) {
                used[vi] = true;
            }
        }
        int[] remap = new int[used.length];
        List<float[]> newVerts = new ArrayList<>();
        for (int i = 0; i < used.length; i++) {
            if (used[i]) {
                remap[i] = newVerts.size();
                newVerts.add(m.vertices().get(i));
            }
        }
        List<PartMeshData.MeshFace> remapped = new ArrayList<>(remaining.size());
        for (PartMeshData.MeshFace f : remaining) {
            List<Integer> idx = new ArrayList<>(f.indices().size());
            for (int vi : f.indices()) {
                idx.add(remap[vi]);
            }
            remapped.add(new PartMeshData.MeshFace(idx, f.group(), f.uvFace(), f.cornerUvs()));
        }
        PartMeshData next = new PartMeshData(newVerts, remapped, m.groups(), m.binding(), m.uvSets(), m.activeUvSet(), m.textures());
        return Optional.of(MeshJson.normalizeActiveUv(next));
    }

    /** 从已有顶点下标新建 3~8 边形面（用于删面后补面或自定义多面体）。 */
    public static Optional<PartMeshData> addFace(PartMeshData m, List<Integer> vertexIndices, String group) {
        if (m == null || vertexIndices == null || vertexIndices.size() < 3 || vertexIndices.size() > 8
                || group == null || group.isBlank() || group.length() > 32
                || m.faces().size() >= PartMeshData.MAX_FACES) {
            return Optional.empty();
        }
        Set<Integer> seen = new HashSet<>();
        for (Integer vi : vertexIndices) {
            if (vi == null || vi < 0 || vi >= m.vertices().size() || !seen.add(vi)) {
                return Optional.empty();
            }
        }
        List<PartMeshData.MeshFace> faces = new ArrayList<>(m.faces());
        faces.add(new PartMeshData.MeshFace(vertexIndices, group, Integer.MAX_VALUE));
        Map<String, PartMeshData.MeshGroup> groups = new LinkedHashMap<>(m.groups());
        groups.putIfAbsent(group, PartMeshData.MeshGroup.DEFAULT);
        PartMeshData next = new PartMeshData(m.vertices(), faces, groups, m.binding(), m.uvSets(), m.activeUvSet(), m.textures());
        return Optional.of(MeshJson.normalizeActiveUv(next));
    }

    public static Optional<PartMeshData> setFaceGroup(PartMeshData m, int faceIndex, String group) {
        if (m == null || faceIndex < 0 || faceIndex >= m.faces().size()
                || group == null || group.isBlank() || group.length() > 32) {
            return Optional.empty();
        }
        List<PartMeshData.MeshFace> faces = new ArrayList<>(m.faces());
        PartMeshData.MeshFace old = faces.get(faceIndex);
        faces.set(faceIndex, new PartMeshData.MeshFace(old.indices(), group, old.uvFace(), old.cornerUvs()));
        Map<String, PartMeshData.MeshGroup> groups = new LinkedHashMap<>(m.groups());
        groups.putIfAbsent(group, PartMeshData.MeshGroup.DEFAULT);
        return Optional.of(new PartMeshData(m.vertices(), faces, groups, m.binding(), m.uvSets(), m.activeUvSet(), m.textures()));
    }

    /** 只改 UV 块：设置第 faceIndex 个面的 UV 矩形与旋转；返回的网格 vertices 与 faces 与入参完全相同实例。 */
    public static Optional<PartMeshData> setUvFace(PartMeshData m, int faceIndex, float u0, float v0,
                                                   float u1, float v1, int rot) {
        if (m == null || faceIndex < 0 || faceIndex >= m.faces().size()
                || !finite(u0) || !finite(v0) || !finite(u1) || !finite(v1)) {
            return Optional.empty();
        }
        PartMeshData.MeshFace face = m.faces().get(faceIndex);
        List<PartMeshData.UvFace> uvFaces = new ArrayList<>(m.activeUv().faces());
        while (uvFaces.size() <= face.uvFace()) {
            uvFaces.add(PartMeshData.UvFace.DEFAULT_TILE);
        }
        uvFaces.set(face.uvFace(), UvOps.rect(u0, v0, u1, v1, rot));
        Map<String, PartMeshData.UvSet> sets = new LinkedHashMap<>(m.uvSets());
        sets.put(dataActiveKey(m), new PartMeshData.UvSet(m.activeUv().atlas(), uvFaces));
        // faces 列表不重建（保持同一 List 实例引用，单测可直接 assertSame）
        return Optional.of(new PartMeshData(m.vertices(), m.faces(), m.groups(), m.binding(), sets, m.activeUvSet(), m.textures()));
    }

    public static PartMeshData setUvAtlas(PartMeshData m, String atlas) {
        Map<String, PartMeshData.UvSet> sets = new LinkedHashMap<>(m.uvSets());
        sets.put(dataActiveKey(m), new PartMeshData.UvSet(atlas == null ? "" : atlas.trim(), m.activeUv().faces()));
        return new PartMeshData(m.vertices(), m.faces(), m.groups(), m.binding(), sets, m.activeUvSet(), m.textures());
    }

    /** 网格法线（Newell 算法，支持 3~8 边形与凹凸面），失败返回 null。 */
    public static float[] faceNormal(PartMeshData m, PartMeshData.MeshFace face) {
        float nx = 0, ny = 0, nz = 0;
        List<Integer> idx = face.indices();
        int k = idx.size();
        for (int i = 0; i < k; i++) {
            float[] a = m.vertices().get(idx.get(i));
            float[] b = m.vertices().get(idx.get((i + 1) % k));
            nx += (a[1] - b[1]) * (a[2] + b[2]);
            ny += (a[2] - b[2]) * (a[0] + b[0]);
            nz += (a[0] - b[0]) * (a[1] + b[1]);
        }
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-6f || !Float.isFinite(len)) {
            return null;
        }
        return new float[]{nx / len, ny / len, nz / len};
    }

    public static float[] quadNormal(List<float[]> verts, List<Integer> quad) {
        float[] a = verts.get(quad.get(0));
        float[] b = verts.get(quad.get(1));
        float[] c = verts.get(quad.get(2));
        float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
        float vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2];
        float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-8f) {
            return null;
        }
        return new float[]{nx / len, ny / len, nz / len};
    }

    private static String dataActiveKey(PartMeshData m) {
        return m.activeUvSet();
    }

    private static float[] centroid(List<float[]> verts, List<Integer> indices) {
        float x = 0, y = 0, z = 0;
        for (int i : indices) {
            float[] v = verts.get(i);
            x += v[0];
            y += v[1];
            z += v[2];
        }
        float inv = 1f / indices.size();
        return new float[]{x * inv, y * inv, z * inv};
    }

    private static float clampSize(float s) {
        return Math.max(0.01f, Math.min(8f, s));
    }

    private static boolean positiveFactor(float f) {
        return finite(f) && f >= 0.05f && f <= 8f;
    }

    private static boolean finite(float f) {
        return Float.isFinite(f);
    }
}
