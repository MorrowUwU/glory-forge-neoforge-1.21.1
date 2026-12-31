package com.morrow.glorymod.blueprint;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.form.FormAnimSupport;
import com.morrow.glorymod.geometry.MeshOps;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.weapon.WeaponMeshes;
import com.morrow.glorymod.workbench.WorkbenchSession;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 自动几何体积预算（取整、随缩放/网格更新）、手部姿态偏移持久化与变形动画禁缩放测试。 */
class AutoBudgetAndPoseTest {

    private static final ResourceLocation SWORD = ResourceLocation.parse("glory_forge:sword");
    private static final ResourceLocation TPL = ResourceLocation.parse("glory_forge:standard_blade");

    @Test
    void cubeVolumeAndBudgetRoundToInteger() {
        PartMeshData cube = PartMeshData.cube(0.3f, 0.3f, 0.3f, "");
        assertEquals(0.027, MeshOps.volume(cube), 1e-6);
        assertEquals(270, BlueprintEdits.computeBudgetMb(cube, 1f, 1f, 1f));
        // 仅 Y 轴拉伸 2 倍：体积翻倍 270 -> 540
        assertEquals(540, BlueprintEdits.computeBudgetMb(cube, 1f, 2f, 1f));
        // 三轴 1.5 倍：270 * 3.375 = 911.25 -> 四舍五入取整 911
        assertEquals(911, BlueprintEdits.computeBudgetMb(cube, 1.5f, 1.5f, 1.5f));
        // 非立方体顶点扰动后的网格体积同样为正且有限
        PartMeshData moved = MeshOps.moveVertex(cube, 0, -0.2f, -0.2f, -0.2f).orElseThrow();
        int mb = BlueprintEdits.computeBudgetMb(moved, 1f, 1f, 1f);
        assertTrue(mb >= 1 && mb <= BlueprintEdits.MAX_BUDGET_MB);
        assertEquals(mb, (int) mb);
    }

    @Test
    void addPartKeepsInitialBudgetThenTransformRecomputesIt() {
        Blueprint bp = BlueprintEdits.createEmpty(ResourceLocation.parse("glory_forge:auto_budget"), "auto", SWORD);
        bp = BlueprintEdits.addPart(bp, "blade_a", "blade", TPL, 288, Optional.empty(),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.empty()).orElseThrow();
        assertEquals(288, bp.parts().get(0).part().budgetMb(), "初始 288mb 与初始几何体积一致");
        assertEquals(288, BlueprintEdits.toPartStates(bp, List.of()).get(0).budgetMb());

        TransformData scaled = new TransformData(0f, 0f, 0f, 0f, 0f, 0f, 1f, 2f, 1f, 1f);
        Blueprint scaledBp = BlueprintEdits.withPartTransform(bp, "blade_a", scaled).orElseThrow();
        int expected = BlueprintEdits.computeBudgetMb(BlueprintEdits.partMesh(scaledBp, "blade_a").orElseThrow(), 2f, 1f, 1f);
        assertEquals(expected, scaledBp.parts().get(0).part().budgetMb());
        assertTrue(expected > 500 && expected < 650);

        // 会话 withPartTransform 同步更新 PartState 与 BlueprintPart 预算，并保留已填材料
        PartState basePs = BlueprintEdits.toPartStates(bp, List.of()).get(0);
        PartState filledPs = basePs.withFills(List.of(new com.morrow.glorymod.part.MaterialFill(
                ResourceLocation.parse("glory_forge:iron"), 100, null, "ingot")));
        WorkbenchSession s = WorkbenchSession.EMPTY.withBlueprint(bp, List.of(filledPs));
        WorkbenchSession next = s.withPartTransform("blade_a", scaled).orElseThrow();
        assertEquals(expected, next.part("blade_a").budgetMb());
        assertEquals(expected, next.blueprint().orElseThrow().parts().get(0).part().budgetMb());
        assertEquals(100, next.part("blade_a").filledMb(), "缩放只改预算，不修改已设定材料计划");

        // 网格缩放（整体缩放网格顶点）同样自动重算预算
        PartMeshData m = BlueprintEdits.partMesh(scaledBp, "blade_a").orElseThrow();
        PartMeshData m2 = MeshOps.scaleMesh(m, 1.5f, 1f, 1f).orElseThrow();
        Blueprint meshScaled = BlueprintEdits.withPartMesh(scaledBp, "blade_a", m2).orElseThrow();
        assertEquals(BlueprintEdits.computeBudgetMb(m2, 2f, 1f, 1f), meshScaled.parts().get(0).part().budgetMb());
    }

    @Test
    void nonMagicToggleRoundTripsIntoPartStates() {
        Blueprint bp = BlueprintEdits.createEmpty(ResourceLocation.parse("glory_forge:magic_test"), "m", SWORD);
        bp = BlueprintEdits.addPart(bp, "part1", "blade", TPL, 144, Optional.empty(),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.empty()).orElseThrow();
        assertFalse(bp.parts().get(0).part().allowFloating(), "默认部件为非魔法部件");
        Blueprint magic = BlueprintEdits.withPartAllowFloating(bp, "part1", true).orElseThrow();
        assertTrue(magic.parts().get(0).part().allowFloating());
        assertTrue(BlueprintEdits.toPartStates(magic, List.of()).get(0).allowFloating());
        Blueprint nonMagic = BlueprintEdits.withPartAllowFloating(magic, "part1", false).orElseThrow();
        assertFalse(BlueprintEdits.toPartStates(nonMagic, List.of()).get(0).allowFloating());
    }

    @Test
    void handPoseOffsetKeepsScaleOneAndSurvivesCodecAndEdits() {
        WorkbenchSession base = WorkbenchSession.EMPTY;
        TransformData withScale = new TransformData(0.05f, 0.12f, -0.03f, 0f, 0f, (float) Math.sin(0.2), (float) Math.cos(0.2), 3f, 3f, 3f);
        WorkbenchSession posed = base.withHandPoseOffset(withScale);
        assertEquals(1f, posed.handPoseOffset().sx(), 1e-6f);
        assertEquals(1f, posed.handPoseOffset().sy(), 1e-6f);
        assertEquals(0.12f, posed.handPoseOffset().py(), 1e-5f);

        JsonElement encoded = WorkbenchSession.CODEC.encodeStart(JsonOps.INSTANCE, posed).result().orElseThrow();
        WorkbenchSession decoded = WorkbenchSession.CODEC.decode(JsonOps.INSTANCE, encoded).result().orElseThrow().getFirst();
        assertEquals(posed.handPoseOffset(), decoded.handPoseOffset());

        // 其他会话变更不丢手部偏移
        assertEquals(posed.handPoseOffset(), posed.withPhase(WorkbenchSession.Phase.MAZE).handPoseOffset());
        assertEquals(TransformData.IDENTITY, WorkbenchSession.sanitizeHandPoseOffset(null));

        WeaponMeshes wm = new WeaponMeshes(Map.of("m", "{}"), Map.of(), "grip", withScale);
        JsonElement wmJson = WeaponMeshes.CODEC.encodeStart(JsonOps.INSTANCE, wm).result().orElseThrow();
        WeaponMeshes wm2 = WeaponMeshes.CODEC.decode(JsonOps.INSTANCE, wmJson).result().orElseThrow().getFirst();
        assertEquals(1f, wm2.handPoseOffset().sx(), 1e-6f);
        assertEquals(0.05f, wm2.handPoseOffset().px(), 1e-5f);
    }

    @Test
    void formAnimSanitizeForcesBaseScaleOnKeyframes() {
        Map<String, TransformData> baseMap = Map.of("blade",
                new TransformData(0f, 0f, 0f, 0f, 0f, 0f, 1f, 1.25f, 0.8f, 1.5f));
        com.google.gson.JsonObject anim = FormAnimSupport.baseEmptyAnim(10);
        com.google.gson.JsonObject badKey = new com.google.gson.JsonObject();
        badKey.addProperty("tick", 5);
        com.google.gson.JsonArray pos = new com.google.gson.JsonArray();
        pos.add(1f); pos.add(2f); pos.add(3f);
        badKey.add("pos", pos);
        com.google.gson.JsonArray sc = new com.google.gson.JsonArray();
        sc.add(4f); sc.add(0.2f); sc.add(9f);
        badKey.add("scale", sc);
        com.google.gson.JsonObject track = new com.google.gson.JsonObject();
        track.addProperty("part", "blade");
        com.google.gson.JsonArray keys = new com.google.gson.JsonArray();
        keys.add(badKey);
        track.add("keys", keys);
        anim.getAsJsonArray("tracks").add(track);

        com.google.gson.JsonObject clean = FormAnimSupport.sanitize(anim, baseMap, "glory_forge:form2");
        assertNotNull(clean);
        TransformData mid = FormAnimSupport.sample(clean, "blade", baseMap.get("blade"), 5f);
        assertEquals(1f, mid.px(), 1e-4f);
        assertEquals(1.25f, mid.sx(), 1e-4f);
        assertEquals(0.8f, mid.sy(), 1e-4f);
        assertEquals(1.5f, mid.sz(), 1e-4f);
        TransformData end = FormAnimSupport.target(clean, "blade", baseMap.get("blade"));
        assertEquals(1.25f, end.sx(), 1e-4f, "变形动画末端也不允许缩放");
    }
}
