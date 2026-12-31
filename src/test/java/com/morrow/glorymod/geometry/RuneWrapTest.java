package com.morrow.glorymod.geometry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.part.RunePattern;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 自定义铭文投影：单面显示（仅根面）、正方形比例、中心钳制与面积守恒。 */
class RuneWrapTest {

    private static int[] full(int color) {
        int[] cells = new int[RunePattern.CELLS];
        java.util.Arrays.fill(cells, color);
        return cells;
    }

    /** 3D 多边形面积（扇形三角化）。 */
    private static double area3d(RuneWrap.Poly p) {
        float[] x = p.xyz();
        int n = x.length / 3;
        double sum = 0;
        for (int k = 1; k + 1 < n; k++) {
            double ax = x[3 * k] - x[0], ay = x[3 * k + 1] - x[1], az = x[3 * k + 2] - x[2];
            double bx = x[3 * (k + 1)] - x[0], by = x[3 * (k + 1) + 1] - x[1], bz = x[3 * (k + 1) + 2] - x[2];
            double cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
            sum += 0.5 * Math.sqrt(cx * cx + cy * cy + cz * cz);
        }
        return sum;
    }

    @Test
    void squareFaceKeepsSquareRuneOnSingleFace() {
        // 0.3×0.3×0.3 方块，正面 0.3×0.3：边长 = 0.55×0.3 = 0.165
        PartMeshData mesh = PartMeshData.cube(0.30f, 0.30f, 0.30f, "");
        RuneWrap.Layout layout = RuneWrap.build(mesh, 0, 0.5f, 0.5f, full(1), RuneWrap.DEPTH);
        assertEquals(0.165f, layout.side(), 1e-4f);
        assertFalse(layout.polys().isEmpty());
        double total = 0;
        for (RuneWrap.Poly p : layout.polys()) {
            // 全部贴片都停留在 +Z 面（法线 +Z、z = 0.15 + DEPTH）
            assertEquals(0f, p.nx(), 1e-4f);
            assertEquals(0f, p.ny(), 1e-4f);
            assertEquals(1f, p.nz(), 1e-4f);
            float[] xyz = p.xyz();
            for (int i = 0; i < xyz.length; i += 3) {
                assertEquals(0.15f + RuneWrap.DEPTH, xyz[i + 2], 1e-4f);
            }
            total += area3d(p);
        }
        // 16×16 全绘 → 总面积 = 边长²（等距映射，无拉伸/压缩）
        assertEquals(0.165 * 0.165, total, 1e-5);
    }

    @Test
    void singleCellStaysSquareInWorldSpace() {
        // 0.3×0.6×0.1 长方体：正面 0.3×0.6，短边封顶 0.9×0.3 = 0.27 < 0.55×0.6
        PartMeshData mesh = PartMeshData.cube(0.30f, 0.60f, 0.10f, "");
        int[] cells = new int[RunePattern.CELLS];
        cells[8 * 16 + 8] = 3; // 靠近中心的一格
        RuneWrap.Layout layout = RuneWrap.build(mesh, 0, 0.5f, 0.5f, cells, RuneWrap.DEPTH);
        assertEquals(0.27f, layout.side(), 1e-4f);
        assertFalse(layout.polys().isEmpty(), "中心格有贴片输出");
        float cell = layout.side() / 16f;
        // 中心格可能被面的三角化对角线拆成两块；合并后的面积与包围盒仍必须是 cell×cell 的正方形
        double area = 0;
        float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y0 = Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (RuneWrap.Poly p : layout.polys()) {
            area += area3d(p);
            float[] xyz = p.xyz();
            for (int i = 0; i < xyz.length; i += 3) {
                assertEquals(0.05f + RuneWrap.DEPTH, xyz[i + 2], 1e-4f, "贴在正面 (+Z)");
                x0 = Math.min(x0, xyz[i]);
                x1 = Math.max(x1, xyz[i]);
                y0 = Math.min(y0, xyz[i + 1]);
                y1 = Math.max(y1, xyz[i + 1]);
            }
        }
        assertEquals(cell * cell, area, 1e-5, "单格面积守恒（无拉伸/压缩）");
        assertEquals(cell, x1 - x0, 1e-4, "横向边长 = 格宽");
        assertEquals(cell, y1 - y0, 1e-4, "纵向边长 = 格宽（严格正方形，无畸变）");
    }

    @Test
    void narrowFaceShowsWholeRuneWithoutWrapping() {
        // 标准剑刃 0.16×0.90×0.06：正面 0.16×0.90，短边封顶 0.9×0.16 = 0.144 < 0.55×0.90
        PartMeshData mesh = PartMeshData.cube(0.16f, 0.90f, 0.06f, "");
        RuneWrap.Layout layout = RuneWrap.build(mesh, 0, 0.5f, 0.5f, full(2), RuneWrap.DEPTH);
        assertEquals(0.144f, layout.side(), 1e-4f, "边长以短边封顶，完整图案落在单个面内");
        double total = 0;
        for (RuneWrap.Poly p : layout.polys()) {
            // 只允许出现在正面 (+Z)，不展开到侧面/背面
            assertEquals(0f, p.nx(), 1e-4f, "不应绕到 ±X 侧面");
            assertEquals(0f, p.ny(), 1e-4f, "不应绕到上下端面");
            assertEquals(1f, p.nz(), 1e-4f, "只停留在根面 +Z");
            total += area3d(p);
        }
        // 正方形完整落在正面内：总面积 = 边长²（无裁剪损失）
        assertEquals(0.144 * 0.144, total, 1e-5);
    }

    @Test
    void anchorIsClampedToKeepSquareInsideFace() {
        // 锚点拖到最左（u=0）时中心被钳制，使整个正方形仍完整落在正面内、不越界也不绕面
        PartMeshData mesh = PartMeshData.cube(0.30f, 0.30f, 0.30f, "");
        RuneWrap.Layout layout = RuneWrap.build(mesh, 0, 0f, 0.5f, full(4), RuneWrap.DEPTH);
        float half = layout.side() * 0.5f;
        // 面本地坐标原点在面首顶点（0..0.3）：锚点被钳制到 [half, 0.3-half] 的边界上
        assertTrue(Math.abs(layout.anchorX() - half) < 1e-4f
                || Math.abs(layout.anchorX() - (0.30f - half)) < 1e-4f,
                "中心钳制到面边界 ± 半边长，实际 " + layout.anchorX());
        double total = 0;
        for (RuneWrap.Poly p : layout.polys()) {
            assertEquals(1f, p.nz(), 1e-4f, "只停留在根面 +Z");
            float[] xyz = p.xyz();
            for (int i = 0; i < xyz.length; i += 3) {
                assertTrue(xyz[i] >= -0.15f - 1e-4f && xyz[i] <= 0.15f + 1e-4f, "贴片不超出根面");
                assertTrue(xyz[i + 1] >= -0.15f - 1e-4f && xyz[i + 1] <= 0.15f + 1e-4f, "贴片不超出根面");
            }
            total += area3d(p);
        }
        assertEquals(layout.side() * layout.side(), total, 1e-5, "正方形完整显示（无裁剪损失）");
    }

    @Test
    void sizeScaleResizesRuneWithinFace() {
        PartMeshData mesh = PartMeshData.cube(0.30f, 0.30f, 0.30f, "");
        RuneWrap.Layout base = RuneWrap.build(mesh, 0, 0.5f, 0.5f, full(1), RuneWrap.DEPTH);
        assertEquals(0.165f, base.side(), 1e-4f);
        RuneWrap.Layout big = RuneWrap.build(mesh, 0, 0.5f, 0.5f, full(1), RuneWrap.DEPTH, 1.5f);
        assertEquals(0.2475f, big.side(), 1e-4f, "1.5 倍大小按比例放大");
        double bigArea = 0;
        for (RuneWrap.Poly p : big.polys()) bigArea += area3d(p);
        assertEquals(big.side() * big.side(), bigArea, 1e-4, "放大后仍完整落在面内（无裁剪损失）");
        RuneWrap.Layout small = RuneWrap.build(mesh, 0, 0.5f, 0.5f, full(1), RuneWrap.DEPTH, 0.5f);
        assertEquals(0.0825f, small.side(), 1e-4f, "0.5 倍大小按比例缩小");
        // 超界倍率钳制：最大 1.8 倍（0.165×1.8=0.297），且不超过面短边
        RuneWrap.Layout max = RuneWrap.build(mesh, 0, 0.5f, 0.5f, full(1), RuneWrap.DEPTH, 9f);
        assertEquals(0.297f, max.side(), 1e-4f, "超界倍率钳制到 MAX_SIZE");
        assertTrue(max.side() <= 0.30f + 1e-5f);
    }

    @Test
    void glowHaloSurroundsPatternAndFadesWithDistance() {
        // 单个居中的纹素：光晕贴片应覆盖纹素之外的周围区域、全部裁在根面内、alpha 随距离衰减且打包在高字节
        PartMeshData mesh = PartMeshData.cube(0.30f, 0.30f, 0.30f, "");
        int[] cells = new int[RunePattern.CELLS];
        cells[8 * 16 + 8] = 1;
        RuneWrap.Layout layout = RuneWrap.build(mesh, 0, 0.5f, 0.5f, cells, RuneWrap.DEPTH);
        assertFalse(layout.polys().isEmpty());
        assertFalse(layout.glow().isEmpty(), "应生成柔光光晕贴片");
        int maxAlpha = 0, minAlpha = 255;
        for (RuneWrap.Poly p : layout.glow()) {
            int a = (p.argb() >>> 24) & 0xFF;
            maxAlpha = Math.max(maxAlpha, a);
            minAlpha = Math.min(minAlpha, a);
            assertTrue(a > 0 && a <= 120, "光晕 alpha 应在衰减范围内: " + a);
            float[] xyz = p.xyz();
            for (int i = 0; i < xyz.length; i += 3) {
                assertEquals(0.15f + RuneWrap.DEPTH, xyz[i + 2], 1e-4f, "光晕与核心同层外偏");
                assertTrue(xyz[i] >= -0.15f - 1e-4f && xyz[i] <= 0.15f + 1e-4f, "光晕不超出根面");
                assertTrue(xyz[i + 1] >= -0.15f - 1e-4f && xyz[i + 1] <= 0.15f + 1e-4f, "光晕不超出根面");
            }
        }
        assertTrue(maxAlpha > minAlpha, "光晕应随距离衰减（存在不同 alpha）");
        // 光晕覆盖面积应大于核心单格面积（向外扩散）
        double coreArea = 0, glowArea = 0;
        for (RuneWrap.Poly p : layout.polys()) coreArea += area3d(p);
        for (RuneWrap.Poly p : layout.glow()) glowArea += area3d(p);
        assertTrue(glowArea > coreArea * 2.0, "光晕面积应明显大于核心: " + coreArea + " vs " + glowArea);
    }

    @Test
    void fullPatternPolysTileSquareWithoutGapsOrOverlap() {
        // 满绘 16×16：全部贴片同向（CCW，法线一致）、无零面积退化多边形，且正方形内每个采样点恰好落在一个贴片内
        PartMeshData mesh = PartMeshData.cube(0.30f, 0.30f, 0.30f, "");
        RuneWrap.Layout layout = RuneWrap.build(mesh, 0, 0.5f, 0.5f, full(1), RuneWrap.DEPTH);
        float half = layout.side() * 0.5f;
        for (RuneWrap.Poly p : layout.polys()) {
            assertTrue(area3d(p) > 1e-10, "不应输出零面积退化贴片");
            float[] x = p.xyz();
            int m = x.length / 3;
            double signed = 0;
            for (int k = 0; k < m; k++) {
                int j = (k + 1) % m;
                signed += x[3 * k] * x[3 * j + 1] - x[3 * j] * x[3 * k + 1];
            }
            assertTrue(signed > 0, "贴片应为 CCW（正面朝外）");
        }
        int n = 24;
        int holes = 0, overlaps = 0;
        for (int iy = 0; iy < n; iy++) {
            for (int ix = 0; ix < n; ix++) {
                float px = -half + layout.side() * (ix + 0.37f) / n;
                float py = -half + layout.side() * (iy + 0.41f) / n;
                int hits = 0;
                for (RuneWrap.Poly p : layout.polys()) {
                    float[] x = p.xyz();
                    int m = x.length / 3;
                    boolean inside = true;
                    for (int k = 0; k < m; k++) {
                        int j = (k + 1) % m;
                        float ex = x[3 * j] - x[3 * k], ey = x[3 * j + 1] - x[3 * k + 1];
                        float cross = ex * (py - x[3 * k + 1]) - ey * (px - x[3 * k]);
                        if (cross < -1e-7f) { inside = false; break; }
                    }
                    if (inside) hits++;
                }
                if (hits == 0) holes++;
                if (hits > 1) overlaps++;
            }
        }
        assertEquals(0, holes, "满绘时不应有缝隙");
        assertEquals(0, overlaps, "满绘时不应有重叠");
    }
}
