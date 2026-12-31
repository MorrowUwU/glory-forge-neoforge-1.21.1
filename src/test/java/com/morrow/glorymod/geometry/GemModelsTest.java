package com.morrow.glorymod.geometry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.part.GemStyleCatalog;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GemModelsTest {

    private static final List<String> FACETED_SHAPES = List.of(
            "round", "emerald", "asscher", "princess", "cushion", "pear", "marquise",
            "heart", "radiant", "trillion", "baguette", "octagon8", "prism6");

    private static double quadArea(GemModels.Quad q) {
        float[] x = q.xyz();
        double ux = x[3] - x[0], uy = x[4] - x[1], uz = x[5] - x[2];
        double vx = x[6] - x[0], vy = x[7] - x[1], vz = x[8] - x[2];
        double cx = uy * vz - uz * vy, cy = uz * vx - ux * vz, cz = ux * vy - uy * vx;
        return 0.5 * Math.sqrt(cx * cx + cy * cy + cz * cz);
    }

    /** 从底面封口（全部顶点 z=0 且法线朝 -z）提取底面轮廓顶点（去重，排除中心）。 */
    private static List<float[]> baseRing(String model) {
        Map<Long, float[]> pts = new HashMap<>();
        for (GemModels.Quad q : GemModels.build(model)) {
            float[] x = q.xyz(), n = q.nrm();
            boolean cap = true;
            for (int i = 0; i < 4; i++) {
                if (Math.abs(x[3 * i + 2]) > 1e-6f || n[3 * i + 2] > -0.99f) {
                    cap = false;
                    break;
                }
            }
            if (!cap) continue;
            for (int i = 0; i < 4; i++) {
                float px = x[3 * i], py = x[3 * i + 1];
                if (Math.hypot(px, py) < 0.05f) continue; // 扇形中心点
                long key = Math.round(px * 1e4) * 1_000_000L + Math.round(py * 1e4);
                pts.putIfAbsent(key, new float[]{px, py});
            }
        }
        List<float[]> out = new ArrayList<>(pts.values());
        out.sort(Comparator.comparingDouble((float[] p) -> Math.atan2(p[1], p[0])));
        return out;
    }

    private static float[] bbox(List<float[]> pts) {
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (float[] p : pts) {
            minX = Math.min(minX, p[0]); maxX = Math.max(maxX, p[0]);
            minY = Math.min(minY, p[1]); maxY = Math.max(maxY, p[1]);
        }
        return new float[]{minX, maxX, minY, maxY};
    }

    private static float cross(float[] a, float[] b, float[] c) {
        return (b[0] - a[0]) * (c[1] - b[1]) - (b[1] - a[1]) * (c[0] - b[0]);
    }

    private static int countConvexitySign(List<float[]> ring, boolean positive) {
        int n = ring.size(), cnt = 0;
        for (int i = 0; i < n; i++) {
            float c = cross(ring.get(i), ring.get((i + 1) % n), ring.get((i + 2) % n));
            if (positive ? c > 1e-6f : c < -1e-6f) cnt++;
        }
        return cnt;
    }

    private static double cornerAngleDeg(List<float[]> ring, int i) {
        int n = ring.size();
        float[] prev = ring.get((i + n - 1) % n), cur = ring.get(i), next = ring.get((i + 1) % n);
        double ax = prev[0] - cur[0], ay = prev[1] - cur[1];
        double bx = next[0] - cur[0], by = next[1] - cur[1];
        double dot = ax * bx + ay * by;
        double len = Math.hypot(ax, ay) * Math.hypot(bx, by);
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot / len))));
    }

    @Test
    void hemisphere12HasTwelveSidesSmoothNormalsAndFlatBase() {
        List<GemModels.Quad> quads = GemModels.build("hemisphere12");
        assertFalse(quads.isEmpty());
        // 12 边 × (3 环带 + 顶点 1 圈 + 平底封口 1 圈) = 60 个四边形
        assertEquals(60, quads.size());
        Set<Long> baseDirections = new HashSet<>();
        int bottomCaps = 0;
        for (GemModels.Quad q : quads) {
            assertTrue(quadArea(q) > 1e-6, "不应有零面积退化面");
            float[] x = q.xyz();
            float[] n = q.nrm();
            boolean allFlatBottom = true;
            float maxZ = -1f;
            for (int i = 0; i < 4; i++) {
                float z = x[3 * i + 2];
                maxZ = Math.max(maxZ, z);
                assertTrue(z >= -1e-6f && z <= 1.0001f, "高度应在底面 0 到顶点 1 之间: " + z);
                float rad = (float) Math.hypot(x[3 * i], x[3 * i + 1]);
                assertTrue(rad <= 1.0001f, "底面半径不超过 1: " + rad);
                if (Math.abs(z) < 1e-6f && rad > 0.99f) {
                    baseDirections.add((long) Math.round((float) Math.atan2(x[3 * i + 1], x[3 * i]) * 1000f));
                }
                if (Math.abs(z) > 1e-6f) {
                    allFlatBottom = false;
                }
                float u = q.uv()[2 * i], v = q.uv()[2 * i + 1];
                assertTrue(u >= 0f && u <= 1f && v >= 0f && v <= 1f, "UV 应为归一化 0..1: " + u + "," + v);
                double nl = Math.sqrt(n[3 * i] * n[3 * i] + n[3 * i + 1] * n[3 * i + 1] + n[3 * i + 2] * n[3 * i + 2]);
                assertEquals(1.0, nl, 1e-3, "法线应为单位向量");
            }
            if (maxZ <= 1e-6f && allFlatBottom) {
                bottomCaps++;
                for (int i = 0; i < 4; i++) {
                    assertEquals(-1f, n[3 * i + 2], 1e-3f, "平底封口法线应朝 -z");
                }
            }
        }
        assertEquals(12, baseDirections.size(), "十二边半球体底面应为 12 个方向");
        assertEquals(12, bottomCaps, "底面应由 12 个扇形四边形封平");
    }

    @Test
    void octagon8HasStraightEdgesAndTwoLongTwoShortSlants() {
        List<GemModels.Quad> quads = GemModels.build("octagon8");
        // 8 直腰 + 8 冠部 + 8 顶台 + 8 底封 = 32 个四边形
        assertEquals(32, quads.size());
        List<float[]> ring = baseRing("octagon8");
        assertEquals(8, ring.size(), "八边切面宝石底面应有 8 个顶点");
        int straight = 0, slanted = 0;
        List<Double> slants = new ArrayList<>();
        for (int i = 0; i < ring.size(); i++) {
            float[] a = ring.get(i), b = ring.get((i + 1) % ring.size());
            float dx = b[0] - a[0], dy = b[1] - a[1];
            double len = Math.hypot(dx, dy);
            if (Math.abs(dx) < 1e-3f || Math.abs(dy) < 1e-3f) {
                straight++;
            } else {
                slanted++;
                slants.add(len);
            }
        }
        assertEquals(4, straight, "应有 4 条直边（上下横边 + 左右竖边）");
        assertEquals(4, slanted, "应有 4 条斜边");
        slants.sort(Double::compare);
        assertTrue(Math.abs(slants.get(0) - slants.get(1)) < 1e-3, "两条短斜边应等长");
        assertTrue(Math.abs(slants.get(2) - slants.get(3)) < 1e-3, "两条长斜边应等长");
        assertTrue(slants.get(2) > slants.get(1) * 1.2, "长斜边应明显比短斜边长: " + slants);
        for (GemModels.Quad q : quads) {
            assertTrue(quadArea(q) > 1e-6);
            float[] x = q.xyz();
            for (int i = 0; i < 4; i++) {
                assertTrue(x[3 * i + 2] >= -1e-6f && x[3 * i + 2] <= 0.87f, "高度应在 0~0.86");
                assertTrue(Math.hypot(x[3 * i], x[3 * i + 1]) <= 1.0001f);
            }
        }
    }

    @Test
    void allCommonShapesBuildValidGeometryWithFlatBaseAndTable() {
        List<String> all = new ArrayList<>(GemStyleCatalog.SHAPES);
        all.add("hemisphere12");
        for (String model : all) {
            List<GemModels.Quad> quads = GemModels.build(model);
            assertFalse(quads.isEmpty(), model + " 应有几何");
            int bottomCaps = 0, topCaps = 0;
            float uMin = 1f, uMax = 0f, vMin = 1f, vMax = 0f;
            float maxZ = 0f;
            for (GemModels.Quad q : quads) {
                assertEquals(12, q.xyz().length);
                assertEquals(12, q.nrm().length);
                assertEquals(8, q.uv().length);
                assertTrue(quadArea(q) > 1e-7, model + " 面面积应大于 0");
                for (float f : q.xyz()) {
                    assertTrue(Float.isFinite(f), model + " 坐标应有限");
                }
                float[] x = q.xyz(), n = q.nrm();
                float qMaxZ = -1f;
                for (int i = 0; i < 4; i++) {
                    qMaxZ = Math.max(qMaxZ, x[3 * i + 2]);
                    maxZ = Math.max(maxZ, x[3 * i + 2]);
                    assertTrue(Math.hypot(x[3 * i], x[3 * i + 1]) <= 1.0001f, model + " 底面半径不超过 1");
                    double nl = Math.sqrt(n[3 * i] * n[3 * i] + n[3 * i + 1] * n[3 * i + 1] + n[3 * i + 2] * n[3 * i + 2]);
                    assertEquals(1.0, nl, 1e-3, model + " 法线应为单位向量");
                    float u = q.uv()[2 * i], v = q.uv()[2 * i + 1];
                    assertTrue(u >= 0f && u <= 1f && v >= 0f && v <= 1f, model + " UV 应为 0..1");
                    uMin = Math.min(uMin, u); uMax = Math.max(uMax, u);
                    vMin = Math.min(vMin, v); vMax = Math.max(vMax, v);
                }
                boolean flat = true;
                for (int i = 0; i < 4; i++) {
                    if (Math.abs(x[3 * i + 2]) > 1e-6f) flat = false;
                }
                if (flat && n[2] < -0.99f) bottomCaps++;
                if (qMaxZ > 1e-4f && Math.abs(qMaxZ - maxZ) < 1e-6f && n[2] > 0.99f && n[5] > 0.99f && n[8] > 0.99f && n[11] > 0.99f) {
                    topCaps++;
                }
            }
            assertTrue(bottomCaps > 0, model + " 应有朝下的平整底面封口");
            assertTrue(uMax - uMin > 0.99f && vMax - vMin > 0.99f, model + " UV 应铺满 0..1");
            if (FACETED_SHAPES.contains(model)) {
                assertTrue(topCaps > 0, model + " 应有平整台面（朝上封盖）");
            }
            assertTrue(quads.size() <= 64, model + " 应为低面数模型（不超过 64 个四边形）: " + quads.size());
        }
        // 未知模型回落默认椭圆蛋面
        assertEquals(GemModels.build("oval").size(), GemModels.build("unknown_model").size());
        assertEquals("prism6", GemStyleCatalog.normalizeModel("glory_forge:prism6"));
    }

    @Test
    void commonCutOutlinesMatchTheirShape() {
        // 圆形：24 边近圆轮廓
        assertEquals(12, baseRing("round").size(), "圆形应为 12 边明亮式");
        // 公主方形：4 个直角尖角、等宽等高
        List<float[]> princess = baseRing("princess");
        assertEquals(4, princess.size());
        float[] pb = bbox(princess);
        assertEquals(pb[1] - pb[0], pb[3] - pb[2], 1e-3f, "公主方形应为正方形");
        assertEquals(4, countConvexitySign(princess, true), "公主方形应为凸四边形");

        // 方形与长方形类：阿斯切(切角正方形)/祖母绿形(切角长方形)/雷迪恩形(切角长方形)/梯方形(细长矩形)
        List<float[]> asscher = baseRing("asscher");
        assertEquals(8, asscher.size());
        float[] ab = bbox(asscher);
        assertEquals(ab[1] - ab[0], ab[3] - ab[2], 1e-3f, "阿斯切形应为正方形切角");
        List<float[]> emerald = baseRing("emerald");
        assertEquals(8, emerald.size());
        float[] eb = bbox(emerald);
        assertTrue((eb[3] - eb[2]) > (eb[1] - eb[0]) * 1.2f, "祖母绿形应为长方形切角");
        List<float[]> radiant = baseRing("radiant");
        assertEquals(8, radiant.size());
        float[] rb = bbox(radiant);
        assertTrue((rb[3] - rb[2]) > (rb[1] - rb[0]) * 1.1f, "雷迪恩形应为长方形切角");
        List<float[]> baguette = baseRing("baguette");
        assertEquals(4, baguette.size());
        float[] bb = bbox(baguette);
        assertTrue((bb[3] - bb[2]) > (bb[1] - bb[0]) * 2.2f, "梯方形应细长");
        // 阶梯刻面：祖母绿/阿斯切/梯方形冠部应有多圈阶梯环（面数明显多于单冠明亮式 8 边）
        assertTrue(GemModels.build("emerald").size() >= 8 * 5, "祖母绿形应有阶梯式冠部");
        assertTrue(GemModels.build("asscher").size() >= 8 * 5, "阿斯切形应有阶梯式冠部");
        assertTrue(GemModels.build("baguette").size() >= 4 * 5, "梯方形应有阶梯式冠部");

        // 垫形：圆角方形（边数更多、四角圆润、长宽相等）
        List<float[]> cushion = baseRing("cushion");
        assertTrue(cushion.size() >= 12, "垫形应为圆角方形轮廓");
        float[] cb = bbox(cushion);
        assertEquals(cb[1] - cb[0], cb[3] - cb[2], 1e-2f, "垫形应接近正方形");
        assertEquals(cushion.size(), countConvexitySign(cushion, true), "垫形轮廓应处处凸且圆润");

        // 梨形：上端单点收尖、下端圆润，纵向较长
        List<float[]> pear = baseRing("pear");
        float[] yb = bbox(pear);
        assertTrue((yb[3] - yb[2]) > (yb[1] - yb[0]) * 1.2f, "梨形应纵向较长");
        int pearTopTips = 0;
        for (float[] p : pear) if (p[1] > yb[3] - 1e-3f) pearTopTips++;
        assertEquals(1, pearTopTips, "梨形上端应只有一个尖点");
        int pearBottomArc = 0;
        for (float[] p : pear) if (p[1] < yb[2] + (yb[3] - yb[2]) * 0.12f) pearBottomArc++;
        assertTrue(pearBottomArc >= 2, "梨形下端应圆润成弧");

        // 马眼形：上下两端各一个尖点、整体修长
        List<float[]> marquise = baseRing("marquise");
        float[] mb = bbox(marquise);
        assertTrue((mb[3] - mb[2]) > (mb[1] - mb[0]) * 1.4f, "马眼形应修长");
        int marTips = 0;
        for (float[] p : marquise) if (p[1] > mb[3] - 1e-3f || p[1] < mb[2] + 1e-3f) marTips++;
        assertEquals(2, marTips, "马眼形应有上下两个尖点");

        // 心形：左右对称、顶部有凹入缺口（非凸）
        List<float[]> heart = baseRing("heart");
        assertTrue(heart.size() >= 16, "心形轮廓应有足够采样");
        assertTrue(countConvexitySign(heart, false) >= 1, "心形顶部应有凹入缺口");
        for (float[] p : heart) {
            boolean mirrored = false;
            for (float[] q : heart) {
                if (Math.abs(q[0] + p[0]) < 2e-3f && Math.abs(q[1] - p[1]) < 2e-3f) { mirrored = true; break; }
            }
            assertTrue(mirrored, "心形应左右对称");
        }

        // 三角形／盾形：圆角三角形轮廓（三边等长、凸、角圆润）
        List<float[]> trillion = baseRing("trillion");
        assertTrue(trillion.size() >= 9, "三角形应为圆角轮廓");
        assertEquals(trillion.size(), countConvexitySign(trillion, true), "三角形轮廓应处处凸");
        for (int i = 0; i < trillion.size(); i++) {
            assertTrue(cornerAngleDeg(trillion, i) > 95.0, "圆角三角形不应有尖锐内角");
        }
    }

    @Test
    void ovalIsSmoothEllipseWithoutSharpCorners() {
        List<float[]> ring = baseRing("oval");
        assertEquals(12, ring.size());
        for (float[] p : ring) {
            double e = (p[0] / 0.74f) * (p[0] / 0.74f) + (p[1] / 1.0f) * (p[1] / 1.0f);
            assertEquals(1.0, e, 1e-3, "椭圆底轮廓");
        }
        int smoothQuads = 0;
        for (GemModels.Quad q : GemModels.build("oval")) {
            float[] n = q.nrm();
            float dx = n[0] - n[6], dy = n[1] - n[7], dz = n[2] - n[8];
            if (dx * dx + dy * dy + dz * dz > 1e-6f) smoothQuads++;
        }
        assertTrue(smoothQuads >= 36, "椭圆蛋面应为平滑曲面（逐顶点法线变化）");
    }
}
