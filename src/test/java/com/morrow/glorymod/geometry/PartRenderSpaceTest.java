package com.morrow.glorymod.geometry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.part.RunePattern;
import com.morrow.glorymod.part.TransformData;
import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 部件渲染空间工具（docs/71）：缩放/旋转变换烘焙进顶点后，铭文贴花在非均匀缩放部件上保持正方形。 */
class PartRenderSpaceTest {

    private static int[] full(int color) {
        int[] cells = new int[RunePattern.CELLS];
        Arrays.fill(cells, color);
        return cells;
    }

    /** 取铭文核心贴片在根面切平面内的 X/Y 包围盒尺寸（根面为 +Z 时即世界 x/y）。 */
    private static float[] runeExtents(RuneWrap.Layout layout) {
        float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y0 = Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (RuneWrap.Poly p : layout.polys()) {
            float[] xyz = p.xyz();
            for (int i = 0; i < xyz.length; i += 3) {
                x0 = Math.min(x0, xyz[i]);
                x1 = Math.max(x1, xyz[i]);
                y0 = Math.min(y0, xyz[i + 1]);
                y1 = Math.max(y1, xyz[i + 1]);
            }
        }
        return new float[]{x1 - x0, y1 - y0};
    }

    @Test
    void scaleMeshBakesAxesAndKeepsTopologyAndTextures() {
        PartMeshData raw = PartMeshData.cube(0.4f, 0.2f, 0.1f, "atlas")
                .withTextures(Map.of("body", "iVBORw0KGgo="));
        PartMeshData scaled = PartRenderSpace.scaleMesh(raw, 2f, 3f, 0.5f);
        assertFalse(scaled == raw, "非单位缩放应生成新网格");
        float[] b = raw.bounds();
        float[] s = scaled.bounds();
        assertEquals(b[0] * 2f, s[0], 1e-5f);
        assertEquals(b[3] * 2f, s[3], 1e-5f);
        assertEquals(b[1] * 3f, s[1], 1e-5f);
        assertEquals(b[4] * 3f, s[4], 1e-5f);
        assertEquals(b[2] * 0.5f, s[2], 1e-5f);
        assertEquals(b[5] * 0.5f, s[5], 1e-5f);
        assertEquals(raw.faces().size(), scaled.faces().size(), "拓扑不变");
        assertEquals(raw.faces().get(0).indices(), scaled.faces().get(0).indices(), "面索引不变");
        assertEquals(raw.activeUvSet(), scaled.activeUvSet(), "UV 集不变");
        assertEquals(raw.textures(), scaled.textures(), "内嵌贴图不变");
        assertTrue(PartRenderSpace.scaleMesh(raw, 1f, 1f, 1f) == raw, "单位缩放返回原实例");
    }

    @Test
    void bakeDisplayRotatesThenScales() {
        // 2×2×2 方块：第 0 个顶点 (-1,-1,-1)；绕 Z 转 +90° → (1,-1,-1)；再按 (2,1,1) 缩放 → (2,-1,-1)
        PartMeshData raw = PartMeshData.cube(2f, 2f, 2f, "");
        float a = (float) (Math.PI / 4.0);
        TransformData tf = new TransformData(0f, 0f, 0f, 0f, 0f, (float) Math.sin(a), (float) Math.cos(a),
                2f, 1f, 1f);
        PartMeshData baked = PartRenderSpace.bakeDisplay(raw, tf);
        float[] v0 = baked.vertices().get(0);
        assertEquals(2f, v0[0], 1e-4f);
        assertEquals(-1f, v0[1], 1e-4f);
        assertEquals(-1f, v0[2], 1e-4f);
        assertEquals(raw.faces().size(), baked.faces().size());
        assertTrue(PartRenderSpace.bakeDisplay(raw, TransformData.IDENTITY) == raw, "单位变换返回原实例");
        assertTrue(PartRenderSpace.bakeDisplay(raw, new TransformData(1f, 2f, 3f, 0f, 0f, 0f, 1f, 1f, 1f, 1f)) == raw,
                "仅平移不影响显示网格");
    }

    @Test
    void invalidTransformFallsBackToRawMesh() {
        PartMeshData raw = PartMeshData.cube(0.4f, 0.4f, 0.2f, "");
        TransformData badScale = new TransformData(0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 1f);
        assertTrue(PartRenderSpace.bakeDisplay(raw, badScale) == raw, "非法缩放回退原网格");
        TransformData badQuat = new TransformData(0f, 0f, 0f, 0f, 0f, 0f, 0f, 2f, 1f, 1f);
        assertTrue(PartRenderSpace.bakeDisplay(raw, badQuat) == raw, "零四元数回退原网格");
        PartRenderSpace.RenderMesh rm = PartRenderSpace.displayMesh(raw, badScale);
        assertTrue(rm.data() == raw);
        assertFalse(rm.baked().quads().isEmpty());
    }

    @Test
    void runeStaysSquareWhenPartIsNonUniformlyScaled() {
        // 0.4×0.4×0.2 方块，铭文在 +Z 面，铺满 16×16 → 原始面内为正方形（边长 0.22）
        PartMeshData raw = PartMeshData.cube(0.4f, 0.4f, 0.2f, "");
        RuneWrap.Layout rawLayout = RuneWrap.build(raw, 0, 0.5f, 0.5f, full(1), RuneWrap.DEPTH);
        float[] re = runeExtents(rawLayout);
        assertEquals(re[0], re[1], 1e-4f, "未缩放网格上的铭文应是正方形");
        // 旧实现：把部件缩放 (2,1,1) 放在位姿矩阵上 → 铭文被横向拉成 2:1 长方形（变形）
        assertEquals(re[0] * 2f / re[1], 2f, 1e-3f, "位姿非均匀缩放会把铭文拉扁/拉长");

        // 新实现（docs/71）：缩放烘焙进网格顶点，铭文在已缩放网格上重新投影 → 仍是正方形
        PartMeshData scaled = PartRenderSpace.scaleMesh(raw, 2f, 1f, 1f);
        RuneWrap.Layout bakedLayout = RuneWrap.build(scaled, 0, 0.5f, 0.5f, full(1), RuneWrap.DEPTH);
        float[] be = runeExtents(bakedLayout);
        assertEquals(be[0], be[1], 1e-4f, "缩放烘焙进网格后铭文保持正方形（不变形）");
        // 面变为 0.8×0.4：边长 = min(0.55×0.8, 0.9×0.4) = 0.36，X/Y 包围盒均为 0.36
        assertEquals(0.36f, bakedLayout.side(), 1e-4f);
        assertEquals(0.36f, be[0], 1e-4f);
        assertEquals(0.36f, be[1], 1e-4f);
    }

    @Test
    void displayMeshBakesRotationAndScaleForPreview() {
        PartMeshData raw = PartMeshData.cube(0.4f, 0.4f, 0.2f, "");
        float a = (float) (Math.PI / 4.0);
        TransformData tf = new TransformData(5f, 6f, 7f, 0f, 0f, (float) Math.sin(a), (float) Math.cos(a),
                2f, 1f, 1f);
        PartRenderSpace.RenderMesh rm = PartRenderSpace.displayMesh(raw, tf);
        assertEquals(raw.faces().size(), rm.baked().quads().size(), "烘焙网格面数不变");
        float[] b = rm.data().bounds();
        // 绕 Z 旋转 90° 后 X/Y 尺寸互换，再 X×2：原 X/Y 半长 0.2 → 旋转后 X 半长 0.2、Y 半长 0.2 → X×2 → X 0.8、Y 0.4
        assertEquals(0.8f, b[3] - b[0], 1e-4f);
        assertEquals(0.4f, b[4] - b[1], 1e-4f);
        assertEquals(0.2f, b[5] - b[2], 1e-4f);
        // 平移被忽略（预览自行居中）
        assertEquals(0f, (b[0] + b[3]) * 0.5f, 1e-4f);
        assertEquals(0f, (b[1] + b[4]) * 0.5f, 1e-4f);
        assertEquals(0f, (b[2] + b[5]) * 0.5f, 1e-4f);
        // 仅旋转（单位缩放）时尺寸互换而体积不变
        TransformData rotOnly = new TransformData(0f, 0f, 0f, 0f, 0f, (float) Math.sin(a), (float) Math.cos(a), 1f, 1f, 1f);
        assertEquals(0.4f, PartRenderSpace.bakeDisplay(raw, rotOnly).bounds()[3] - PartRenderSpace.bakeDisplay(raw, rotOnly).bounds()[0], 1e-4f);
        assertEquals(0.2f, PartRenderSpace.bakeDisplay(raw, rotOnly).bounds()[5] - PartRenderSpace.bakeDisplay(raw, rotOnly).bounds()[2], 1e-4f);
    }
}
