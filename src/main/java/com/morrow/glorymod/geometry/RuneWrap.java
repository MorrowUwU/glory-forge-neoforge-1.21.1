package com.morrow.glorymod.geometry;

import com.morrow.glorymod.part.RunePattern;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 自定义铭文的贴花投影（单面显示）。
 *
 * <p>纹饰是 16×16 的正方形图案，只绘制在玩家选中的单个面（根面）上：
 * 把图案放在根面的切平面内，保持 1:1 比例不拉伸；正方形边长取根面长边的 {@link #SPAN} 倍、
 * 并以短边的 {@link #FIT} 倍封顶，确保完整图案落在该面内；超出根面多边形的部分直接裁剪掉，
 * 不会展开/环绕到相邻面，因此不会出现跨面错位、重叠或破碎。</p>
 *
 * <p>除核心贴片 {@link Layout#polys()} 外，还会生成一层柔光光晕 {@link Layout#glow()}（半分辨率格子、
 * 按到最近纹素的距离二次衰减、颜色向白色提亮，alpha 打包在 ARGB 高字节）：渲染时先以加色混合绘制光晕、
 * 再绘制提亮后的核心，形成自发光贴图观感（见 {@code PartMeshRenderer.runeLayer}）。</p>
 */
public final class RuneWrap {

    /** 纹饰正方形边长 = 根面切平面内包围盒长边 × SPAN。 */
    public static final float SPAN = 0.55f;
    /** 纹饰正方形边长上限 = 根面切平面内包围盒短边 × FIT（保证完整图案落在单个面内）。 */
    public static final float FIT = 0.90f;
    /**
     * 贴花沿面法线外偏距离（部件本地单位）：铭文图层略高于部件表面，避免与原表面深度冲突，
     * 同时尽量贴合、不出现明显悬浮间隙（docs/40 由 0.0045 回调至 0.0020）。
     */
    public static final float DEPTH = 0.0020f;

    private static final int GRID = RunePattern.GRID;
    private static final float EPS = 1e-5f;

    /** 玩家可调大小倍率范围（1.0 = 默认大小）。 */
    public static final float MIN_SIZE = 0.4f;
    public static final float MAX_SIZE = 1.8f;

    /** 柔光光晕半径（纹饰格子单位）与最大不透明度。 */
    private static final float HALO_RADIUS = 2.6f;
    private static final float HALO_MAX_ALPHA = 0.42f;
    /** 光晕颜色向白色提亮比例。 */
    private static final float HALO_WHITEN = 0.55f;

    private RuneWrap() {
    }

    /** 一个裁剪后的凸多边形贴片：xyz 为部件本地空间顶点（已沿面法线外偏），argb 为调色盘颜色（光晕贴片高字节为 alpha）。 */
    public record Poly(float[] xyz, float nx, float ny, float nz, int argb) {
    }

    /**
     * 投影结果：side 为纹饰正方形边长（本地单位）；anchorX/Y 为根面切平面内的中心；
     * polys 为核心贴片；glow 为柔光光晕贴片（argb 高字节为衰减后的不透明度）。
     */
    public record Layout(float side, float anchorX, float anchorY, List<Poly> polys, List<Poly> glow) {
        public static final Layout EMPTY = new Layout(0f, 0f, 0f, List.of(), List.of());
    }

    private static final class FaceGeo {
        final int index;
        final float ox, oy, oz;
        final float exx, exy, exz;
        final float eyx, eyy, eyz;
        final float nx, ny, nz;
        final int[] ids;
        final float[] lx, ly;
        final float minX, minY, maxX, maxY;

        FaceGeo(int index, float[] o, float[] ex, float[] ey, float[] n, int[] ids, float[] lx, float[] ly) {
            this.index = index;
            this.ox = o[0]; this.oy = o[1]; this.oz = o[2];
            this.exx = ex[0]; this.exy = ex[1]; this.exz = ex[2];
            this.eyx = ey[0]; this.eyy = ey[1]; this.eyz = ey[2];
            this.nx = n[0]; this.ny = n[1]; this.nz = n[2];
            this.ids = ids;
            this.lx = lx;
            this.ly = ly;
            float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
            for (int i = 0; i < lx.length; i++) {
                x0 = Math.min(x0, lx[i]); y0 = Math.min(y0, ly[i]);
                x1 = Math.max(x1, lx[i]); y1 = Math.max(y1, ly[i]);
            }
            this.minX = x0; this.minY = y0; this.maxX = x1; this.maxY = y1;
        }
    }

    /**
     * 构建纹饰投影（仅根面）。
     *
     * @param mesh  部件网格（本地空间）
     * @param face  根面下标（玩家选中的面）
     * @param u     纹饰中心在根面内的归一化 U（0..1，按前 4 个面的顶点双线性插值）
     * @param v     纹饰中心在根面内的归一化 V（0..1）
     * @param cells 16×16 调色盘索引（0=透明）
     * @param depth 沿面法线外偏距离
     */
    public static Layout build(PartMeshData mesh, int face, float u, float v, int[] cells, float depth) {
        return build(mesh, face, u, v, cells, depth, 1f);
    }

    /**
     * 构建纹饰投影（仅根面），带玩家可调大小倍率。
     *
     * @param sizeScale 大小倍率（0.4~1.8，1.0=默认；边长按比例缩放并封顶到面短边，保证不越出该面）
     */
    public static Layout build(PartMeshData mesh, int face, float u, float v, int[] cells, float depth, float sizeScale) {
        if (mesh == null || cells == null || mesh.vertices().isEmpty()
                || face < 0 || face >= mesh.faces().size()) {
            return Layout.EMPTY;
        }
        FaceGeo root = buildFace(mesh, face);
        if (root == null) {
            return Layout.EMPTY;
        }
        // 根面切平面内的锚点（沿用前 4 顶点的双线性参数化，兼容旧存档的 runeU/runeV）
        float uu = clamp01(u), vv = clamp01(v);
        int nRoot = root.ids.length;
        float[] p0 = mesh.vertices().get(root.ids[0]);
        float[] p1 = mesh.vertices().get(root.ids[Math.min(1, nRoot - 1)]);
        float[] p2 = mesh.vertices().get(root.ids[Math.min(2, nRoot - 1)]);
        float[] p3 = mesh.vertices().get(root.ids[Math.min(3, nRoot - 1)]);
        float w0 = (1f - uu) * (1f - vv), w1 = uu * (1f - vv), w2 = uu * vv, w3 = (1f - uu) * vv;
        float ax3 = w0 * p0[0] + w1 * p1[0] + w2 * p2[0] + w3 * p3[0];
        float ay3 = w0 * p0[1] + w1 * p1[1] + w2 * p2[1] + w3 * p3[1];
        float az3 = w0 * p0[2] + w1 * p1[2] + w2 * p2[2] + w3 * p3[2];
        float ax = (ax3 - root.ox) * root.exx + (ay3 - root.oy) * root.exy + (az3 - root.oz) * root.exz;
        float ay = (ax3 - root.ox) * root.eyx + (ay3 - root.oy) * root.eyy + (az3 - root.oz) * root.eyz;

        float rootW = root.maxX - root.minX;
        float rootH = root.maxY - root.minY;
        if (!(rootW > 1e-4f) || !(rootH > 1e-4f)) {
            return Layout.EMPTY;
        }
        // 单面显示：默认边长取长边×SPAN，并以短边×FIT 封顶；玩家倍率再乘上去（最大到面短边）
        float baseSide = Math.min(SPAN * Math.max(rootW, rootH), FIT * Math.min(rootW, rootH));
        float mult = Float.isFinite(sizeScale) && sizeScale > 0f ? sizeScale : 1f;
        mult = Math.max(MIN_SIZE, Math.min(MAX_SIZE, mult));
        float side = Math.min(baseSide * mult, Math.min(rootW, rootH));
        if (!(side > 1e-3f)) {
            return Layout.EMPTY;
        }
        float half = side * 0.5f;
        // 纹饰中心限制在面内，尽量让正方形完整落在根面包围盒里（非矩形/凸多边形仍按面轮廓再裁剪）
        ax = clampCenter(ax, root.minX, root.maxX, half);
        ay = clampCenter(ay, root.minY, root.maxY, half);

        // 收集非透明格
        List<int[]> painted = new ArrayList<>();
        for (int row = 0; row < GRID; row++) {
            for (int col = 0; col < GRID; col++) {
                int cv = cells[row * GRID + col];
                if (cv >= 1 && cv <= RunePattern.PALETTE.length) {
                    painted.add(new int[]{col, row, cv});
                }
            }
        }
        if (painted.isEmpty()) {
            return new Layout(side, ax, ay, List.of(), List.of());
        }

        float cell = side / GRID;
        float qx0 = ax - half, qx1 = ax + half;
        float qy0 = ay - half, qy1 = ay + half;
        // 根面扇形三角化（统一为 CCW），核心与光晕共用
        List<float[]> tris = new ArrayList<>();
        for (int k = 1; k + 1 < nRoot; k++) {
            float[] tri = orientedTriangle(root, k);
            if (tri != null) tris.add(tri);
        }
        if (tris.isEmpty()) {
            return new Layout(side, ax, ay, List.of(), List.of());
        }
        List<Poly> polys = new ArrayList<>();
        // 核心贴片：按扇形三角化把每格四边形裁剪到根面内，再回投到该面（沿法线外偏 depth）
        for (float[] tri : tris) {
            for (int[] pc : painted) {
                int col = pc[0], row = pc[1], ci = pc[2];
                float x0 = qx0 + col * cell;
                float x1 = x0 + cell;
                float yTop = qy1 - row * cell, yBot = yTop - cell;
                addClippedCell(root, tri, x0, yBot, x1, yTop, depth, RunePattern.colorOf(ci), polys);
            }
        }
        List<Poly> glow = buildGlow(root, tris, painted, qx0, qy1, cell, depth);
        return new Layout(side, ax, ay, List.copyOf(polys), glow);
    }

    /** 取根面第 k 个扇形三角形（k 从 1 起），按绕向排成 CCW；退化三角形返回 null。 */
    private static float[] orientedTriangle(FaceGeo root, int k) {
        float tx0 = root.lx[0], ty0 = root.ly[0];
        float tx1 = root.lx[k], ty1 = root.ly[k];
        float tx2 = root.lx[k + 1], ty2 = root.ly[k + 1];
        float area2 = (tx1 - tx0) * (ty2 - ty0) - (tx2 - tx0) * (ty1 - ty0);
        if (Math.abs(area2) < 1e-9f) return null;
        return area2 > 0 ? new float[]{tx0, ty0, tx1, ty1, tx2, ty2}
                : new float[]{tx0, ty0, tx2, ty2, tx1, ty1};
    }

    /** 把矩形格 [x0,x1]×[y0,y1] 裁剪到根面三角形内（凸裁剪），清理退化顶点并保证 CCW，回投为带外偏的贴片。 */
    private static void addClippedCell(FaceGeo root, float[] tri, float x0, float y0, float x1, float y1,
                                       float depth, int argb, List<Poly> out) {
        float tMinX = Math.min(tri[0], Math.min(tri[2], tri[4]));
        float tMaxX = Math.max(tri[0], Math.max(tri[2], tri[4]));
        float tMinY = Math.min(tri[1], Math.min(tri[3], tri[5]));
        float tMaxY = Math.max(tri[1], Math.max(tri[3], tri[5]));
        if (x1 <= tMinX || x0 >= tMaxX || y1 <= tMinY || y0 >= tMaxY) return;
        float[] quad = {x0, y0, x1, y0, x1, y1, x0, y1};
        float[] clipped = clipConvex(quad, tri);
        if (clipped == null || clipped.length < 6) return;
        // 清理裁剪产生的重复顶点，并丢弃只接触面边界的零面积退化多边形
        float[] clean = new float[clipped.length];
        int cnt = 0;
        int raw = clipped.length / 2;
        for (int i = 0; i < raw; i++) {
            float cx = clipped[2 * i], cy = clipped[2 * i + 1];
            if (cnt > 0) {
                float px = clean[2 * (cnt - 1)], py = clean[2 * (cnt - 1) + 1];
                if (Math.abs(cx - px) < 1e-6f && Math.abs(cy - py) < 1e-6f) continue;
            }
            clean[2 * cnt] = cx;
            clean[2 * cnt + 1] = cy;
            cnt++;
        }
        if (cnt > 1 && Math.abs(clean[0] - clean[2 * (cnt - 1)]) < 1e-6f
                && Math.abs(clean[1] - clean[2 * (cnt - 1) + 1]) < 1e-6f) {
            cnt--;
        }
        if (cnt < 3) return;
        float polyArea2 = 0f;
        for (int i = 0; i < cnt; i++) {
            int j = (i + 1) % cnt;
            polyArea2 += clean[2 * i] * clean[2 * j + 1] - clean[2 * j] * clean[2 * i + 1];
        }
        if (Math.abs(polyArea2) < 1e-9f) return;
        if (polyArea2 < 0f) {
            // 数值误差导致绕向反转时翻回 CCW，保证正面朝外、法线一致
            for (int l = 0, r = cnt - 1; l < r; l++, r--) {
                float tx = clean[2 * l], ty = clean[2 * l + 1];
                clean[2 * l] = clean[2 * r]; clean[2 * l + 1] = clean[2 * r + 1];
                clean[2 * r] = tx; clean[2 * r + 1] = ty;
            }
        }
        float[] xyz = new float[cnt * 3];
        for (int i = 0; i < cnt; i++) {
            float cx = clean[2 * i], cy = clean[2 * i + 1];
            xyz[3 * i] = root.ox + cx * root.exx + cy * root.eyx + root.nx * depth;
            xyz[3 * i + 1] = root.oy + cx * root.exy + cy * root.eyy + root.ny * depth;
            xyz[3 * i + 2] = root.oz + cx * root.exz + cy * root.eyz + root.nz * depth;
        }
        out.add(new Poly(xyz, root.nx, root.ny, root.nz, argb));
    }

    /**
     * 柔光光晕：以半分辨率格子（每格 2×2 纹饰格）覆盖图案及其外扩 ±2 格区域，
     * 每个格子按中心到最近已绘制纹素的距离做二次衰减，颜色取最近纹素并向白色提亮；
     * 与核心一样裁剪到根面内并沿法线外偏相同距离。alpha 打包在 ARGB 高字节（0~255）。
     */
    private static List<Poly> buildGlow(FaceGeo root, List<float[]> tris, List<int[]> painted,
                                        float qx0, float qy1, float cell, float depth) {
        final int hn = GRID / 2 + 2; // 10 格半分辨率格子 = 覆盖 [-2, 18) 纹饰格（图案 + 两侧各 2 格余量）
        final float hs = cell * 2f;
        List<Poly> out = new ArrayList<>();
        for (int hr = 0; hr < hn; hr++) {
            for (int hc = 0; hc < hn; hc++) {
                // 光晕格中心（以纹饰格为单位；已绘制纹素（col,row）中心位于 (col+0.5, row+0.5)）
                float px = 2f * hc - 1f;
                float py = 2f * hr - 1f;
                float best = Float.MAX_VALUE;
                int color = 0;
                for (int[] pc : painted) {
                    float dx = px - (pc[0] + 0.5f), dy = py - (pc[1] + 0.5f);
                    float d2 = dx * dx + dy * dy;
                    if (d2 < best) {
                        best = d2;
                        color = RunePattern.colorOf(pc[2]);
                    }
                }
                float d = (float) Math.sqrt(best);
                if (d >= HALO_RADIUS || color == 0) continue;
                float t = 1f - d / HALO_RADIUS;
                int alpha = Math.round(HALO_MAX_ALPHA * t * t * 255f);
                if (alpha < 6) continue;
                int r0 = (color >> 16) & 0xFF, g0 = (color >> 8) & 0xFF, b0 = color & 0xFF;
                int r = Math.min(255, Math.round(r0 + (255 - r0) * HALO_WHITEN));
                int g = Math.min(255, Math.round(g0 + (255 - g0) * HALO_WHITEN));
                int b = Math.min(255, Math.round(b0 + (255 - b0) * HALO_WHITEN));
                int argb = (alpha << 24) | (r << 16) | (g << 8) | b;
                float x0 = qx0 - cell * 2f + hc * hs;
                float x1 = x0 + hs;
                float yTop = qy1 + cell * 2f - hr * hs;
                float yBot = yTop - hs;
                for (float[] tri : tris) {
                    addClippedCell(root, tri, x0, yBot, x1, yTop, depth, argb, out);
                }
            }
        }
        return List.copyOf(out);
    }

    private static float clampCenter(float c, float min, float max, float half) {
        if (max - min <= half * 2f) {
            return (min + max) * 0.5f;
        }
        return Math.max(min + half, Math.min(max - half, c));
    }

    private static FaceGeo buildFace(PartMeshData mesh, int fi) {
        PartMeshData.MeshFace f = mesh.faces().get(fi);
        List<Integer> idxList = f.indices();
        int n = idxList.size();
        if (n < 3) return null;
        float[] normal = MeshOps.faceNormal(mesh, f);
        if (normal == null) return null;
        float[] v0 = mesh.vertices().get(idxList.get(0));
        float exx = 0, exy = 0, exz = 0;
        boolean found = false;
        for (int k = 1; k < n; k++) {
            float[] vk = mesh.vertices().get(idxList.get(k));
            float dx = vk[0] - v0[0], dy = vk[1] - v0[1], dz = vk[2] - v0[2];
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len > EPS) {
                exx = dx / len; exy = dy / len; exz = dz / len;
                found = true;
                break;
            }
        }
        if (!found) return null;
        // ex 投影到面平面并归一化
        float dot = exx * normal[0] + exy * normal[1] + exz * normal[2];
        exx -= dot * normal[0]; exy -= dot * normal[1]; exz -= dot * normal[2];
        float elen = (float) Math.sqrt(exx * exx + exy * exy + exz * exz);
        if (elen < EPS) return null;
        exx /= elen; exy /= elen; exz /= elen;
        // ey = n × ex（右手系，使 (ex, ey, n) 正交）
        float[] ey = {
                normal[1] * exz - normal[2] * exy,
                normal[2] * exx - normal[0] * exz,
                normal[0] * exy - normal[1] * exx};
        int[] ids = new int[n];
        float[] lx = new float[n], ly = new float[n];
        for (int k = 0; k < n; k++) {
            ids[k] = idxList.get(k);
            float[] v = mesh.vertices().get(ids[k]);
            float dx = v[0] - v0[0], dy = v[1] - v0[1], dz = v[2] - v0[2];
            lx[k] = dx * exx + dy * exy + dz * exz;
            ly[k] = dx * ey[0] + dy * ey[1] + dz * ey[2];
        }
        return new FaceGeo(fi, new float[]{v0[0], v0[1], v0[2]},
                new float[]{exx, exy, exz}, ey, normal, ids, lx, ly);
    }

    /** 凸多边形裁剪（Sutherland–Hodgman）：subj 与 clip 均为 CCW 的 (x,y) 扁平数组。 */
    private static float[] clipConvex(float[] subj, float[] clip) {
        float[] cur = subj;
        int cn = clip.length / 2;
        for (int i = 0; i < cn; i++) {
            float ax = clip[2 * i], ay = clip[2 * i + 1];
            int j = (i + 1) % cn;
            float bx = clip[2 * j], by = clip[2 * j + 1];
            float ex = bx - ax, ey = by - ay;
            int m = cur.length / 2;
            float[] out = new float[20];
            int o = 0;
            float px = cur[2 * (m - 1)], py = cur[2 * (m - 1) + 1];
            float pd = ex * (py - ay) - ey * (px - ax);
            for (int k = 0; k < m; k++) {
                float cx = cur[2 * k], cy = cur[2 * k + 1];
                float cd = ex * (cy - ay) - ey * (cx - ax);
                if (cd >= 0f) {
                    if (pd < 0f) {
                        float t = pd / (pd - cd);
                        if (o + 2 <= out.length) {
                            out[o++] = px + (cx - px) * t;
                            out[o++] = py + (cy - py) * t;
                        }
                    }
                    if (o + 2 <= out.length) {
                        out[o++] = cx;
                        out[o++] = cy;
                    }
                } else if (pd >= 0f) {
                    float t = pd / (pd - cd);
                    if (o + 2 <= out.length) {
                        out[o++] = px + (cx - px) * t;
                        out[o++] = py + (cy - py) * t;
                    }
                }
                px = cx; py = cy; pd = cd;
            }
            if (o < 6) return null;
            cur = Arrays.copyOf(out, o);
        }
        return cur;
    }

    private static float clamp01(float v) {
        return Float.isFinite(v) ? Math.max(0f, Math.min(1f, v)) : 0.5f;
    }
}
