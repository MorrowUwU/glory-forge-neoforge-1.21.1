package com.morrow.glorymod.geometry;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.util.List;
import org.junit.jupiter.api.Test;

class MeshOpsTest {

    @Test
    void cubeHasEightVerticesSixFacesAndSixUvSlots() {
        PartMeshData cube = PartMeshData.cube(0.2f, 0.8f, 0.1f, "minecraft:textures/block/iron_block.png");
        assertEquals(8, cube.vertices().size());
        assertEquals(6, cube.faces().size());
        assertEquals(6, cube.activeUv().faces().size());
        float[] size = cube.size();
        assertEquals(0.2f, size[0], 1e-4f);
        assertEquals(0.8f, size[1], 1e-4f);
        assertEquals(0.1f, size[2], 1e-4f);
        assertTrue(MeshJson.isValid(cube));
    }

    @Test
    void jsonRoundTripPreservesGeometryAndUv() {
        PartMeshData cube = PartMeshData.cube(0.3f, 0.5f, 0.2f, "atlas");
        JsonObject json = MeshJson.toJson("blade", cube);
        assertTrue(json.getAsJsonObject("mesh").getAsJsonArray("vertices").size() == 8);
        assertTrue(json.getAsJsonObject("materials").getAsJsonObject("groups").size() > 0);
        PartMeshData parsed = MeshJson.fromJson(json).orElseThrow();
        assertEquals(cube.vertices().size(), parsed.vertices().size());
        assertEquals(cube.faces(), parsed.faces());
        assertEquals(cube.activeUv().faces(), parsed.activeUv().faces());
    }

    @Test
    void standardCubeShorthandIsExpanded() {
        JsonObject root = new JsonObject();
        com.google.gson.JsonObject mesh = new com.google.gson.JsonObject();
        mesh.addProperty("kind", "standard_cube");
        com.google.gson.JsonArray size = new com.google.gson.JsonArray();
        size.add(0.2f);
        size.add(1.0f);
        size.add(0.1f);
        mesh.add("size", size);
        root.add("mesh", mesh);
        PartMeshData data = MeshJson.fromJson(root).orElseThrow();
        assertEquals(8, data.vertices().size());
        assertEquals(6, data.faces().size());
    }

    @Test
    void extrudeQuadAddsFourVerticesAndFourSideFacesAndKeepsCapUv() {
        PartMeshData cube = PartMeshData.cube(1f, 1f, 1f, "atlas");
        PartMeshData after = MeshOps.extrudeFace(cube, 0, 0.5f).orElseThrow();
        assertEquals(12, after.vertices().size());
        assertEquals(10, after.faces().size());
        assertEquals(10, after.activeUv().faces().size());
        assertTrue(MeshJson.isValid(after));
        // 原顶面 UV rect 保留在顶盖上
        PartMeshData.UvFace capUv = after.uvOf(after.faces().get(0));
        assertEquals(cube.activeUv().faces().get(0).rect(), capUv.rect());
        // 法线偏移距离正确：新顶盖离原面沿 +Z 0.5
        float[] b0 = cube.bounds();
        float[] b1 = after.bounds();
        assertEquals(b0[5], b1[5] - 0.5f, 1e-4f);
    }

    @Test
    void removeFaceCompactsUnusedVerticesAndKeepsUvAligned() {
        PartMeshData cube = PartMeshData.cube(1f, 1f, 1f, "atlas");
        PartMeshData m = MeshOps.extrudeFace(cube, 0, 0.5f).orElseThrow();
        // 找到拉伸生成的侧面并删除（删除一个顶盖外的面）
        PartMeshData removed = MeshOps.removeFace(m, 7).orElseThrow();
        assertEquals(m.faces().size() - 1, removed.faces().size());
        assertEquals(removed.faces().size(), removed.activeUv().faces().size());
        assertTrue(MeshJson.isValid(removed));

        // 不能删到最后 0 个面
        PartMeshData single = m;
        for (int i = 0; i < 20 && single.faces().size() > 1; i++) {
            single = MeshOps.removeFace(single, 0).orElseThrow();
        }
        assertEquals(1, single.faces().size());
        assertTrue(MeshOps.removeFace(single, 0).isEmpty());
    }

    @Test
    void uvEditNeverTouchesGeometryVerticesOrFaces() {
        PartMeshData cube = PartMeshData.cube(0.2f, 0.8f, 0.1f, "atlas");
        PartMeshData after = MeshOps.setUvFace(cube, 2, 0.2f, 0.3f, 0.6f, 0.9f, 90).orElseThrow();
        // mesh 块（vertices + faces）JSON 完全相等
        assertEquals(MeshJson.toJson("cube", cube).getAsJsonObject("mesh"),
                MeshJson.toJson("cube", after).getAsJsonObject("mesh"));
        assertEquals(List.of(0.2f, 0.3f, 0.6f, 0.9f), after.activeUv().faces().get(2).rect());
        assertEquals(90, after.activeUv().faces().get(2).rot());
        // 其他面的 UV 不变
        assertEquals(cube.activeUv().faces().get(0), after.activeUv().faces().get(0));

        PartMeshData withAtlas = MeshOps.setUvAtlas(after, "glory_forge:textures/material/gold.png");
        assertEquals(MeshJson.toJson("cube", cube).getAsJsonObject("mesh"),
                MeshJson.toJson("cube", withAtlas).getAsJsonObject("mesh"));
        assertEquals("glory_forge:textures/material/gold.png", withAtlas.activeUv().atlas());
    }

    @Test
    void uvOpsNormalizeMoveAndHitCorners() {
        PartMeshData.UvFace r = UvOps.rect(0.8f, 0.9f, 0.2f, 0.4f, 400);
        assertEquals(List.of(0.2f, 0.4f, 0.8f, 0.9f), r.rect());
        assertEquals(0, r.rot());

        PartMeshData.UvFace moved = UvOps.move(r, 0.9f, -0.5f);
        assertTrue(moved.u0() >= 0f && moved.u1() <= 1f);
        assertTrue(moved.v0() >= 0f && moved.v1() <= 1f);
        assertEquals(0.6f, moved.u1() - moved.u0(), 1e-3f);

        int corner = UvOps.hitCorner(r, 0.21f, 0.41f, 0.03f);
        assertEquals(0, corner);
        assertEquals(-1, UvOps.hitCorner(r, 0.5f, 0.65f, 0.05f));
        PartMeshData.UvFace resized = UvOps.resizeCorner(r, 0, 0.1f, 0.2f);
        assertEquals(0.1f, resized.u0(), 1e-4f);
        assertEquals(0.2f, resized.v0(), 1e-4f);
    }

    @Test
    void rejectsOutOfBoundsAndNaNInputs() {
        PartMeshData cube = PartMeshData.cube(1f, 1f, 1f, "atlas");
        assertTrue(MeshOps.moveVertex(cube, 99, 0, 0, 0).isEmpty());
        assertTrue(MeshOps.moveVertex(cube, 0, Float.NaN, 0, 0).isEmpty());
        assertTrue(MeshOps.moveVertex(cube, 0, 100f, 0, 0).isEmpty());
        assertTrue(MeshOps.extrudeFace(cube, 0, 0f).isEmpty());
        assertTrue(MeshOps.extrudeFace(cube, 0, 100f).isEmpty());
        assertTrue(MeshOps.addFace(cube, List.of(0, 0, 1), "body").isEmpty());
        assertTrue(MeshOps.setUvFace(cube, 0, Float.NaN, 0, 1, 1, 0).isEmpty());
    }

    @Test
    void raycastPicksExpectedPartAndFace() {
        PartMeshData cube = PartMeshData.cube(2f, 2f, 2f, "atlas");
        // 从 +Z 朝 -Z 发射线，应命中 +Z 面（下标 0）与包围盒
        float[] o = {0f, 0f, 5f}, d = {0f, 0f, -1f};
        assertEquals(0, MeshRaycast.pickFace(cube, o, d));
        double t = MeshRaycast.intersectBounds(cube, o, d);
        assertTrue(t > 3.9 && t < 4.1);
        // 偏离包围盒则都不命中
        assertTrue(Double.isNaN(MeshRaycast.intersectBounds(cube, new float[]{10f, 0f, 5f}, d)));
        assertEquals(-1, MeshRaycast.pickFace(cube, new float[]{10f, 0f, 5f}, d));
    }

    @Test
    void bakedMeshProducesQuadsWithNormalsUvsAndTints() {
        PartMeshData cube = PartMeshData.cube(0.2f, 0.4f, 0.1f, "atlas");
        BakedPartMesh baked = BakedPartMesh.bake(cube);
        assertEquals(6, baked.quads().size());
        BakedPartMesh.BakedQuad q = baked.quads().get(0);
        assertEquals(4, q.xs().length);
        assertEquals(4, q.us().length);
        assertEquals(4, q.tint().length);
        assertEquals(1f, Math.abs(q.nz()), 1e-4f);
        assertArrayEquals(new float[]{1f, 1f, 1f, 1f}, q.tint(), 1e-4f);
        assertNotNull(baked.uvAtlas());
    }

    @Test
    void insertVertexOnEdgeSubdividesSharedFacesAndKeepsUvValid() {
        PartMeshData cube = PartMeshData.cube(1.0f, 1.0f, 1.0f, "atlas");
        // 找第一条真实边 v0->v1
        List<Integer> f0 = cube.faces().get(0).indices();
        int v0 = f0.get(0), v1 = f0.get(1);
        assertTrue(MeshOps.isMeshEdge(cube, v0, v1));

        PartMeshData out = MeshOps.insertVertexOnEdge(cube, v0, v1, 0.5f).orElseThrow();
        assertEquals(9, out.vertices().size());
        int newIdx = 8;
        float[] va = cube.vertices().get(v0), vb = cube.vertices().get(v1), vn = out.vertices().get(newIdx);
        assertEquals((va[0] + vb[0]) * 0.5f, vn[0], 1e-4f);
        assertEquals((va[1] + vb[1]) * 0.5f, vn[1], 1e-4f);
        assertEquals((va[2] + vb[2]) * 0.5f, vn[2], 1e-4f);

        // 恰好两个相邻面被细分（立方体一条边属于两个面），每个从 4 顶点变为 5 顶点且包含新顶点，其余 4 面仍为 4 顶点
        long splitCount = out.faces().stream().filter(f -> f.indices().contains(newIdx)).count();
        assertEquals(2, splitCount);
        for (PartMeshData.MeshFace f : out.faces()) {
            assertEquals(f.indices().contains(newIdx) ? 5 : 4, f.indices().size());
        }
        assertEquals(6, out.faces().size());
        assertEquals(6, out.activeUv().faces().size());
        assertTrue(MeshJson.isValid(out));

        // 自定义位置偏移边外（自由造型），随后序列化往返仍合法
        PartMeshData out2 = MeshOps.insertVertexOnEdgeAt(cube, v0, v1, vn[0] + 0.2f, vn[1], vn[2]).orElseThrow();
        JsonObject json = MeshJson.toJson("edge_test", out2);
        assertTrue(MeshJson.fromJson(json).isPresent());
    }

    @Test
    void insertVertexOnEdgeRejectsInvalidOrDegenerateInputs() {
        PartMeshData cube = PartMeshData.cube(1f, 1f, 1f, "atlas");
        // 对角线 (0, 2 或跨面非共边点) 不是边：找一对确实不构成边的顶点
        int nonEdgeA = -1, nonEdgeB = -1;
        for (int i = 0; i < cube.vertices().size() && nonEdgeA < 0; i++) {
            for (int j = i + 1; j < cube.vertices().size(); j++) {
                if (!MeshOps.isMeshEdge(cube, i, j)) {
                    nonEdgeA = i;
                    nonEdgeB = j;
                    break;
                }
            }
        }
        assertFalse(MeshOps.insertVertexOnEdge(cube, nonEdgeA, nonEdgeB, 0.5f).isPresent());
        // t 越界或与端点重合拒绝
        assertFalse(MeshOps.insertVertexOnEdge(cube, 0, cube.faces().get(0).indices().get(1), 0f).isPresent());
        assertFalse(MeshOps.insertVertexOnEdge(cube, 0, cube.faces().get(0).indices().get(1), 1f).isPresent());
        // 原网格不被修改
        assertEquals(8, cube.vertices().size());
    }

    @Test
    void uniqueEdgesAndHandleRaycastWork() {
        PartMeshData cube = PartMeshData.cube(1f, 1f, 1f, "atlas");
        java.util.List<int[]> edges = MeshOps.uniqueEdges(cube);
        assertEquals(12, edges.size(), "立方体应有 12 条不重复网格边");
        for (int[] e : edges) {
            assertTrue(e[0] < e[1] && MeshOps.isMeshEdge(cube, e[0], e[1]));
        }
        // 细分一条边后：新增 2 条半边并去掉原边，总数 +1
        int[] first = edges.get(0);
        PartMeshData sub = MeshOps.insertVertexOnEdge(cube, first[0], first[1], 0.5f).orElseThrow();
        java.util.List<int[]> after = MeshOps.uniqueEdges(sub);
        assertEquals(13, after.size());
        assertFalse(after.stream().anyMatch(e -> e[0] == first[0] && e[1] == first[1]));

        // 射线拾取顶点：从远离原点的位置朝顶点中心发射（只打手柄半径内，不打到面拾取也可以）
        float[] vp = cube.vertices().get(0);
        float[] origin = new float[]{vp[0], vp[1] - 2f, vp[2]};
        float[] dir = new float[]{0f, 1f, 0f};
        assertEquals(0, MeshRaycast.pickVertex(cube, origin, dir, 0.08), "正对顶点射线应命中顶点 #0");

        // 射线从边中点附近擦过（偏离边 0.04，在 maxPerpDist=0.06 内、远离顶点）
        float[] pa = cube.vertices().get(first[0]);
        float[] pb = cube.vertices().get(first[1]);
        float mx = (pa[0] + pb[0]) * 0.5f, my = (pa[1] + pb[1]) * 0.5f, mz = (pa[2] + pb[2]) * 0.5f;
        // 选择一个垂直于该边、且不偏向其它顶点的偏移方向
        double ex = pb[0] - pa[0], ey = pb[1] - pa[1], ez = pb[2] - pa[2];
        double el = Math.sqrt(ex * ex + ey * ey + ez * ez);
        float ox = (float) (ey / el), oy = (float) (-ex / el), oz = 0f;
        if (Math.abs(ox) + Math.abs(oy) < 1e-3) {
            ox = 0f; oy = (float) (ez / el); oz = (float) (-ey / el);
        }
        float[] eOrigin = new float[]{mx + ox * 2f, my + oy * 2f, mz};
        int[] hitEdge = MeshRaycast.pickEdge(cube, eOrigin, dir, 0.05);
        assertTrue(hitEdge != null && MeshOps.isMeshEdge(cube, hitEdge[0], hitEdge[1]),
                "沿边中段偏移射入应命中某条边");
        assertEquals(-1, MeshRaycast.pickVertex(cube, new float[]{mx + 5f, my - 5f, mz}, dir, 0.05), "偏远射线不应误中顶点");
    }
}
