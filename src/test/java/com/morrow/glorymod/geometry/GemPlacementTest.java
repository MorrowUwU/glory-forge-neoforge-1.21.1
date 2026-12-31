package com.morrow.glorymod.geometry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class GemPlacementTest {

    private static boolean unitLength(float[] n, int vertex) {
        int i = vertex * 3;
        double l = Math.sqrt(n[i] * n[i] + n[i + 1] * n[i + 1] + n[i + 2] * n[i + 2]);
        return Math.abs(l - 1.0) < 1e-3;
    }

    @Test
    void gemSitsFlushOnFaceCenterWithFlatBaseAndOutwardDome() {
        PartMeshData mesh = PartMeshData.cube(0.30f, 0.30f, 0.30f, "");
        float scale = 0.20f;
        List<GemPlacement.PlacedQuad> placed = GemPlacement.build(mesh, 0, 0.5f, 0.5f, "hemisphere12", scale);
        assertFalse(placed.isEmpty());
        float radius = GemPlacement.radiusOf(mesh, 0, scale);
        assertEquals(0.06f, radius, 1e-4f, "半径 = scale × 面短边");
        float maxZ = -Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        float baseZ = 0.15f;
        int bottomQuads = 0;
        for (GemPlacement.PlacedQuad q : placed) {
            float[] x = q.xyz(), n = q.nrm();
            boolean bottomCap = n[2] < -0.99f && n[5] < -0.99f && n[8] < -0.99f && n[11] < -0.99f;
            for (int i = 0; i < 4; i++) {
                assertTrue(x[3 * i + 2] >= baseZ, "宝石应位于面外侧");
                maxZ = Math.max(maxZ, x[3 * i + 2]);
                minZ = Math.min(minZ, x[3 * i + 2]);
                assertTrue(Math.abs(x[3 * i]) <= 0.15f + 1e-4f, "横向不越出目标面");
                assertTrue(Math.abs(x[3 * i + 1]) <= 0.15f + 1e-4f, "纵向不越出目标面");
                assertTrue(unitLength(n, i), "法线应为单位向量");
            }
            if (bottomCap) {
                bottomQuads++;
                // 底面封口应为一个平整平面
                float z0 = x[2];
                for (int i = 0; i < 4; i++) {
                    assertEquals(z0, x[3 * i + 2], 1e-5f, "底面应为平整平面");
                }
            } else {
                for (int i = 0; i < 4; i++) {
                    assertTrue(n[3 * i + 2] >= -1e-4f, "曲面法线不应朝部件内部(-Z)");
                }
                assertTrue(n[2] > 0f || n[5] > 0f || n[8] > 0f || n[11] > 0f, "曲面应至少有一个朝外法线");
            }
        }
        assertTrue(bottomQuads >= 12, "宝石底面应平整封口（12 个扇面）");
        assertTrue(minZ - baseZ < 0.0015f, "平底应贴合部件表面: lift=" + (minZ - baseZ));
        assertTrue(maxZ > baseZ + radius * 0.8f, "半球体应明显朝外凸起: maxZ=" + maxZ);
    }

    @Test
    void anchorClampedInsideFaceWhenPlacedAtEdge() {
        PartMeshData mesh = PartMeshData.cube(0.30f, 0.30f, 0.30f, "");
        float scale = 0.20f;
        float radius = GemPlacement.radiusOf(mesh, 0, scale);
        List<GemPlacement.PlacedQuad> placed = GemPlacement.build(mesh, 0, 0f, 0f, "oval", scale);
        assertFalse(placed.isEmpty());
        for (GemPlacement.PlacedQuad q : placed) {
            float[] x = q.xyz();
            for (int i = 0; i < 4; i++) {
                assertTrue(x[3 * i] >= -0.15f - 1e-4f && x[3 * i] <= 0.15f + 1e-4f,
                        "拖到面边缘时仍应钳制在面内: " + x[3 * i]);
                assertTrue(x[3 * i + 1] >= -0.15f - 1e-4f && x[3 * i + 1] <= 0.15f + 1e-4f,
                        "拖到面边缘时仍应钳制在面内: " + x[3 * i + 1]);
            }
        }
        float[] anchor = GemPlacement.anchorWorld(mesh, 0, 0f, 0f, scale);
        assertEquals(0.15f - radius, Math.abs(anchor[0]), 1e-4f, "锚点钳制到面内边界");
    }

    @Test
    void differentFaceOrientationPlacesOnThatFace() {
        PartMeshData mesh = PartMeshData.cube(0.30f, 0.30f, 0.30f, "");
        // 面 2 = +X 面
        List<GemPlacement.PlacedQuad> placed = GemPlacement.build(mesh, 2, 0.5f, 0.5f, "prism6", 0.2f);
        assertFalse(placed.isEmpty());
        int outward = 0;
        for (GemPlacement.PlacedQuad q : placed) {
            float[] x = q.xyz(), n = q.nrm();
            for (int i = 0; i < 4; i++) {
                assertTrue(x[3 * i] >= 0.15f - 1e-4f, "应位于 +X 面外侧");
                assertTrue(unitLength(n, i));
                if (n[3 * i] > 0.5f) {
                    outward++;
                }
            }
        }
        assertTrue(outward > 0, "应有朝 +X 的面（顶盖）");
    }
}
