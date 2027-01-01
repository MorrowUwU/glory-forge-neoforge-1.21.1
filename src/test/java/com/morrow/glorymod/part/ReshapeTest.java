package com.morrow.glorymod.part;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.geometry.MeshOps;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.weapon.WeaponReach;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** docs/60 M3：改形（同拓扑缩放/锥度、fills 按体积比缩放、补料只取放大增量）。 */
class ReshapeTest {

    private static final ResourceLocation IRON = ResourceLocation.parse("glory_forge:iron");

    private static MaterialDef iron() {
        return new MaterialDef("铁", Map.of("ingot", 144, "block", 1296),
                Map.of("ingot", ResourceLocation.parse("minecraft:iron_ingot"), "block", ResourceLocation.parse("minecraft:iron_block")),
                Map.of("attack", 2.0, "durability", 250.0), List.of(), false, Optional.empty(),
                List.of(1f, 1f, 1f, 1f), List.of("metal"), MaterialDef.MiningSpec.DEFAULT,
                new MaterialDef.AttributeBasis(288, Map.of("attack", 2.0, "durability", 250.0)), 7.87);
    }

    @Test
    void reshapeScalesAboutCenterAndKeepsTopology() {
        PartMeshData cube = PartMeshData.cube(0.2f, 1.0f, 0.1f, "atlas");
        PartMeshData out = MeshOps.reshape(cube, 1.1f, 1.2f, 0.9f, 0f).orElseThrow();
        assertEquals(cube.vertices().size(), out.vertices().size(), "顶点数不变");
        assertEquals(cube.faces().size(), out.faces().size(), "面数不变");
        for (int i = 0; i < cube.faces().size(); i++) {
            assertEquals(cube.faces().get(i).indices(), out.faces().get(i).indices(), "面索引不变（同拓扑）");
            assertEquals(cube.faces().get(i).uvFace(), out.faces().get(i).uvFace(), "UV 指向不变");
        }
        float[] b = out.bounds();
        assertEquals(0.22f, b[3] - b[0], 1e-3f, "宽 X ×1.1");
        assertEquals(1.2f, b[4] - b[1], 1e-3f, "长 Y ×1.2");
        assertEquals(0.09f, b[5] - b[2], 1e-3f, "厚 Z ×0.9");
        // 以包围盒中心为基准：中心仍在原点
        assertEquals(0f, (b[0] + b[3]) / 2f, 1e-4f);
        assertEquals(0f, (b[1] + b[4]) / 2f, 1e-4f);
        // 体积比 ≈ 三轴系数乘积
        double ratio = MeshOps.volume(out) / MeshOps.volume(cube);
        assertEquals(1.1 * 1.2 * 0.9, ratio, 1e-3, "体积比近似 sx·sy·sz");

        // 不变形 / 非法参数
        assertEquals(cube.vertices().size(), MeshOps.reshape(cube, 1f, 1f, 1f, 0f).orElseThrow().vertices().size());
        assertTrue(MeshOps.reshape(cube, 0f, 1f, 1f, 0f).isEmpty());
        assertTrue(MeshOps.reshape(cube, Float.NaN, 1f, 1f, 0f).isEmpty());
        assertTrue(MeshOps.reshape(cube, 1f, 1f, 1f, 2f).isEmpty());
    }

    @Test
    void taperActsAlongLongestAxis() {
        // 最长轴为 Y（1.0）：起端 Y=-0.5 系数 1.0、末端 Y=+0.5 系数 1+taper
        PartMeshData cube = PartMeshData.cube(0.2f, 1.0f, 0.1f, "atlas");
        PartMeshData out = MeshOps.reshape(cube, 1f, 1f, 1f, 0.4f).orElseThrow();
        assertEquals(cube.vertices().size(), out.vertices().size());
        assertEquals(cube.faces().get(0).indices(), out.faces().get(0).indices());
        for (int i = 0; i < cube.vertices().size(); i++) {
            float[] v = cube.vertices().get(i);
            float[] n = out.vertices().get(i);
            assertEquals(v[1], n[1], 1e-5f, "锥度不改变主轴坐标");
            float f = v[1] < 0f ? 1.0f : 1.0f + 0.4f;
            assertEquals(v[0] * f, n[0], 1e-4f, "末端截面横向放大 1+taper");
            assertEquals(v[2] * f, n[2], 1e-4f);
        }
        assertTrue(MeshOps.volume(out) > MeshOps.volume(cube), "正向锥度使体积变大");
        PartMeshData thin = MeshOps.reshape(cube, 1f, 1f, 1f, -0.4f).orElseThrow();
        assertTrue(MeshOps.volume(thin) < MeshOps.volume(cube), "负向锥度使体积变小");

        // 最长轴为 X 时沿 X 收束（Y/Z 缩放）
        PartMeshData flat = PartMeshData.cube(2.0f, 0.4f, 0.2f, "atlas");
        PartMeshData out2 = MeshOps.reshape(flat, 1f, 1f, 1f, 0.5f).orElseThrow();
        for (int i = 0; i < flat.vertices().size(); i++) {
            float[] v = flat.vertices().get(i);
            float[] n = out2.vertices().get(i);
            assertEquals(v[0], n[0], 1e-5f);
            float f = v[0] < 0f ? 1.0f : 1.5f;
            assertEquals(v[1] * f, n[1], 1e-4f);
            assertEquals(v[2] * f, n[2], 1e-4f);
        }
    }

    @Test
    void scaleFillsFollowsVolumeRatioAndBudgetGrowsOnEnlargeOnly() {
        List<MaterialFill> fills = List.of(new MaterialFill(IRON, 288, null, "ingot"));
        List<MaterialFill> grown = PartReshape.scaleFills(fills, 1.1);
        assertEquals(317, grown.get(0).volumeMb(), "288 × 1.1 = 316.8 → 317");
        assertEquals(IRON, grown.get(0).materialId());
        assertEquals("ingot", grown.get(0).form(), "保留填充形态");
        List<MaterialFill> shrunk = PartReshape.scaleFills(fills, 0.8);
        assertEquals(230, shrunk.get(0).volumeMb(), "288 × 0.8 = 230.4 → 230");

        assertEquals(317, PartReshape.newBudget(288, grown, 100_000), "放大时预算抬到新填充量");
        assertEquals(288, PartReshape.newBudget(288, shrunk, 100_000), "缩小时预算不回退");
        assertEquals(500, PartReshape.newBudget(500, grown, 100_000), "原预算更大时保留原预算");
        assertEquals(-1, PartReshape.newBudget(288, grown, 300), "超过预算上限返回 -1");

        List<Float> size = PartReshape.scaleMeshSize(List.of(0.2f, 1.0f, 0.1f), 1.1f, 1.2f, 0.9f);
        assertEquals(0.22f, size.get(0), 1e-4f);
        assertEquals(1.2f, size.get(1), 1e-4f);
        assertEquals(0.09f, size.get(2), 1e-4f);
    }

    @Test
    void extraNeedsChargeGrowthOnly() {
        MaterialDef def = iron();
        Map<ResourceLocation, MaterialDef> reg = new LinkedHashMap<>();
        reg.put(IRON, def);
        List<MaterialFill> before = List.of(new MaterialFill(IRON, 288, null, "ingot"));
        List<MaterialFill> grown = List.of(new MaterialFill(IRON, 317, null, "ingot"));
        List<PartReshape.Need> needs = PartReshape.extraNeeds(before, grown, reg::get);
        assertEquals(1, needs.size());
        assertEquals(ResourceLocation.parse("minecraft:iron_ingot"), needs.get(0).item());
        assertEquals(1, needs.get(0).units(), "增量 29mb → 1 锭（ceil(29/144)）");
        assertEquals(IRON, needs.get(0).material());
        assertEquals(29, needs.get(0).extraVolume());

        assertTrue(PartReshape.extraNeeds(before, List.of(new MaterialFill(IRON, 230, null, "ingot")), reg::get).isEmpty(),
                "缩小不退料也不收料");
        assertTrue(PartReshape.extraNeeds(before, before, reg::get).isEmpty(), "未变化不收料");

        // 多材料：只有变大的那条收料
        ResourceLocation oak = ResourceLocation.parse("glory_forge:oak_log");
        MaterialDef wood = new MaterialDef("橡木", Map.of("log", 1000),
                Map.of("log", ResourceLocation.parse("minecraft:oak_log")),
                Map.of("attack", 2.0), List.of(), false, Optional.empty(), List.of(1f, 1f, 1f, 1f),
                List.of("wood"), MaterialDef.MiningSpec.DEFAULT, MaterialDef.AttributeBasis.DEFAULT, 0.0);
        Map<ResourceLocation, MaterialDef> reg2 = new LinkedHashMap<>(reg);
        reg2.put(oak, wood);
        List<MaterialFill> b2 = List.of(new MaterialFill(IRON, 288, null, "ingot"), new MaterialFill(oak, 1000, null, "log"));
        List<MaterialFill> a2 = List.of(new MaterialFill(IRON, 400, null, "ingot"), new MaterialFill(oak, 900, null, "log"));
        List<PartReshape.Need> n2 = PartReshape.extraNeeds(b2, a2, reg2::get);
        assertEquals(1, n2.size(), "只对放大的铁收料");
        assertEquals(1, n2.get(0).units(), "112mb → 1 锭（ceil(112/144)）");
        assertEquals(112, n2.get(0).extraVolume());
    }

    @Test
    void reshapeAmplitudeValidation() {
        assertFalse(PartReshape.valid(1f, 1f, 1f, 0f), "完全未调整视为无效");
        assertTrue(PartReshape.valid(0.75f, 1.25f, 1f, 0.5f), "边界值可用");
        assertTrue(PartReshape.valid(1f, 1.05f, 1f, 0f));
        assertFalse(PartReshape.valid(0.74f, 1f, 1f, 0f), "低于 75% 拒绝");
        assertFalse(PartReshape.valid(1f, 1.26f, 1f, 0f), "高于 125% 拒绝");
        assertFalse(PartReshape.valid(1f, 1f, 1f, 0.51f), "锥度超过 50% 拒绝");
        assertFalse(PartReshape.valid(Float.NaN, 1f, 1f, 0f));
    }

    @Test
    void lengthChangeMovesPanelReach() {
        // 单部件（刃）：长 2.0，周向 0.2/0.1；拉长 20% 后面板攻击距离应提高
        PartMeshData blade = PartMeshData.cube(0.2f, 2.0f, 0.1f, "atlas");
        PartMeshData longer = MeshOps.reshape(blade, 1f, 1.2f, 1f, 0f).orElseThrow();
        PartState part = new PartState("blade", "blade", ResourceLocation.parse("glory_forge:standard_blade"),
                "meshes/blade.json", 288, List.of(new MaterialFill(IRON, 288, null, "ingot")),
                List.of(), TransformData.IDENTITY, false);
        Map<String, TransformData> tf = Map.of("blade", TransformData.IDENTITY);
        double before = WeaponReach.effectiveReach(WeaponReach.computeReach(List.of(part), tf, "blade", p -> blade));
        double after = WeaponReach.effectiveReach(WeaponReach.computeReach(List.of(part), tf, "blade", p -> longer));
        assertNotNull(part);
        assertTrue(after > before + 0.1, "改长后攻击距离 " + before + " → " + after);
    }
}
