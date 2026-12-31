package com.morrow.glorymod.weapon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.joml.Vector3f;

/** 攻击距离（模型实际长度）：以握持锚点中部为起点量到最远顶点，保留一位小数。 */
class WeaponReachTest {

    private static final ResourceLocation TPL = ResourceLocation.parse("glory_forge:standard_blade");

    private static PartState part(String id, String slot, TransformData tf, float... meshSize) {
        List<Float> ms = meshSize == null || meshSize.length != 3
                ? List.of() : List.of(meshSize[0], meshSize[1], meshSize[2]);
        return new PartState(id, slot, TPL, "mesh_" + id, 144, List.of(), List.of(), tf, false, null, ms, List.of());
    }

    private static TransformData move(float x, float y, float z) {
        return new TransformData(x, y, z, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
    }

    @Test
    void reachIsFarthestVertexDistanceFromAnchorCenterRoundedToOneDecimal() {
        PartState grip = part("grip", "grip", TransformData.IDENTITY);
        PartState blade = part("blade", "blade", move(0f, 0.6f, 0f));
        Map<String, PartMeshData> meshes = new HashMap<>();
        meshes.put("grip", PartMeshData.cube(0.2f, 0.2f, 0.2f, ""));
        meshes.put("blade", PartMeshData.cube(0.2f, 1.0f, 0.2f, ""));
        Map<String, TransformData> transforms = Map.of(
                "grip", TransformData.IDENTITY,
                "blade", move(0f, 0.6f, 0f));

        double reach = WeaponReach.computeReach(List.of(grip, blade), transforms, "",
                p -> meshes.get(p.partId()));
        // 最远顶点：blade 顶角 (0.1, 1.1, 0.1) → sqrt(0.01+1.21+0.01)=1.109 → 1.1
        assertEquals(1.1, reach, 1e-9);
        assertEquals(1.1, WeaponReach.round1(Math.sqrt(1.23)), 1e-9);
    }

    @Test
    void declaredAnchorOverridesGripAndUsesAnchorMeshCenter() {
        PartState grip = part("grip", "grip", TransformData.IDENTITY);
        PartState blade = part("blade", "blade", move(0f, 0.6f, 0f));
        Map<String, PartMeshData> meshes = new HashMap<>();
        meshes.put("grip", PartMeshData.cube(0.2f, 0.2f, 0.2f, ""));
        meshes.put("blade", PartMeshData.cube(0.2f, 1.0f, 0.2f, ""));
        Map<String, TransformData> transforms = Map.of(
                "grip", TransformData.IDENTITY,
                "blade", move(0f, 0.6f, 0f));
        // 以 blade 中部（0,0.6,0）为起点：到 grip 底角距离 sqrt(0.1²+0.7²+0.1²)=0.714 → 0.7
        double reach = WeaponReach.computeReach(List.of(grip, blade), transforms, "blade",
                p -> meshes.get(p.partId()));
        assertEquals(0.7, reach, 1e-9);
        assertEquals("blade", WeaponReach.resolveAnchorId(List.of(grip, blade), "blade"));
        assertEquals("grip", WeaponReach.resolveAnchorId(List.of(blade, grip), "missing"));
    }

    @Test
    void fallbackMeshSizeBoundsUsedWhenMeshMissing() {
        PartState grip = part("grip", "grip", TransformData.IDENTITY, 0.2f, 0.2f, 0.2f);
        PartState blade = part("blade", "blade", move(0f, 0.6f, 0f), 0.2f, 1.0f, 0.2f);
        Map<String, TransformData> transforms = Map.of(
                "grip", TransformData.IDENTITY,
                "blade", move(0f, 0.6f, 0f));
        double reach = WeaponReach.computeReach(List.of(grip, blade), transforms, "", p -> null);
        assertEquals(1.1, reach, 1e-9, "无网格时回退 meshSize 包围盒角点");
    }

    @Test
    void transformedVerticesRespectScaleRotationAndTranslation() {
        PartState grip = part("grip", "grip", TransformData.IDENTITY);
        // blade 缩放 2 倍（0.2×1.0×0.2 → 0.4×2.0×0.4），平移 y=1.2 → 顶端 y=2.2，角点 (0.2,2.2,0.2) → sqrt(0.04+4.84+0.04)=2.218 → 2.2
        TransformData scaled = new TransformData(0f, 1.2f, 0f, 0f, 0f, 0f, 1f, 2f, 2f, 2f);
        PartState blade = part("blade", "blade", scaled);
        Map<String, PartMeshData> meshes = Map.of(
                "grip", PartMeshData.cube(0.2f, 0.2f, 0.2f, ""),
                "blade", PartMeshData.cube(0.2f, 1.0f, 0.2f, ""));
        double reach = WeaponReach.computeReach(List.of(grip, blade), Map.of("grip", TransformData.IDENTITY, "blade", scaled),
                "", p -> meshes.get(p.partId()));
        assertEquals(2.2, reach, 1e-9);

        // 旋转 90° 绕 Z：blade 长轴从 +Y 变 -X：0.1*? 立方体局部顶角 (0.1,0.5,0.1) → 旋转后 (-0.5,0.1,0.1) → 距离 sqrt(0.25+0.01+0.01)=0.5196 → 0.5
        float s = (float) Math.sin(Math.PI / 4.0);
        float c = (float) Math.cos(Math.PI / 4.0);
        TransformData rotated = new TransformData(0f, 0f, 0f, 0f, 0f, s, c, 1f, 1f, 1f);
        double rotatedReach = WeaponReach.computeReach(List.of(grip, part("blade", "blade", rotated)),
                Map.of("grip", TransformData.IDENTITY, "blade", rotated), "", p -> meshes.get(p.partId()));
        assertEquals(0.5, rotatedReach, 1e-9);
    }

    @Test
    void withReachRoundsToOneDecimalAndPreservesOtherFields() {
        WeaponStats stats = new WeaponStats(Map.of("attack", 5.0, "weight", 1.2), List.of("sword_dig"),
                ResourceLocation.parse("glory_forge:sword"), 0.8f);
        WeaponStats out = WeaponReach.withReach(stats, 1.24);
        assertEquals(1.2, out.attribute("reach", -1), 1e-9);
        assertEquals(1.3, WeaponReach.withReach(stats, 1.25).attribute("reach", -1), 1e-9, "四舍五入保留一位小数");
        assertEquals(5.0, out.attribute("attack", 0), 1e-9);
        assertEquals(List.of("sword_dig"), out.abilities());
        assertEquals(stats.weaponType(), out.weaponType());
        assertEquals(0.8f, out.quality(), 1e-6f);
        assertEquals(0.0, WeaponReach.withReach(stats, -3.0).attribute("reach", -1), 1e-9, "负值夹到 0");
    }

    @Test
    void effectiveReachAddsOnlyLengthBeyondReferenceToVanillaBase() {
        // 原版基础 3.0 + max(0, 模型长度 − 参考 1.0)
        assertEquals(3.1, WeaponReach.effectiveReach(1.1), 1e-9, "标准剑 1.1 格 → 3.1 格");
        assertEquals(3.0, WeaponReach.effectiveReach(1.0), 1e-9, "参考长度 = 原版 3.0");
        assertEquals(3.0, WeaponReach.effectiveReach(0.4), 1e-9, "短武器不再低于原版 3.0");
        assertEquals(4.2, WeaponReach.effectiveReach(2.2), 1e-9, "2.2 格长武器 → 4.2 格");
        assertEquals(0.1, WeaponReach.reachModifierAmount(1.1), 1e-9);
        assertEquals(0.0, WeaponReach.reachModifierAmount(0.4), 1e-9);
    }

    @Test
    void transformPointMatchesScaleRotateTranslateOrder() {
        TransformData tf = new TransformData(1f, 2f, 3f, 0f, 0f, 1f, 0f, 2f, 3f, 4f); // 绕 Z 180°，缩放 (2,3,4)
        Vector3f p = WeaponReach.transformPoint(tf, 1f, 1f, 1f);
        // 先缩放 (2,3,4) → 绕 Z 180° ((-2, -3, 4)) → 平移 (1,2,3) = (-1, -1, 7)
        assertEquals(-1f, p.x, 1e-5);
        assertEquals(-1f, p.y, 1e-5);
        assertEquals(7f, p.z, 1e-5);
        assertTrue(WeaponReach.round1(0.04) == 0.0, "极小值取 0");
    }
}
