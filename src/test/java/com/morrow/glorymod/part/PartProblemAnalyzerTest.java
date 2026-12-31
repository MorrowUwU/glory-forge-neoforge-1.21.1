package com.morrow.glorymod.part;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintManifest;
import com.morrow.glorymod.blueprint.BlueprintPart;
import com.morrow.glorymod.blueprint.BlueprintTransform;
import com.morrow.glorymod.blueprint.PartEntry;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.util.Vec3f;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PartProblemAnalyzerTest {

    private static final ResourceLocation TPL = ResourceLocation.fromNamespaceAndPath("glory_forge", "prob_cube");

    @BeforeEach
    void setUp() {
        GloryData.setPartTemplates(Map.of(TPL,
                new PartTemplateDef("Test", "blade", false, List.of(1000), List.of(1f, 1f, 1f), List.of())));
    }

    private static PartState part(String id, float x, List<PartLink> links, boolean allowFloating, int filledMb) {
        TransformData t = new TransformData(x, 0, 0, 0, 0, 0, 1, 1, 1, 1);
        List<MaterialFill> fills = filledMb > 0
                ? List.of(new MaterialFill(ResourceLocation.withDefaultNamespace("iron_ingot"), filledMb, null, "ingot"))
                : List.of();
        return new PartState(id, "blade", TPL, "cube", 1000, fills, links, t, allowFloating);
    }

    private static Blueprint blueprintOf(String meshA, String meshB, Map<String, com.google.gson.JsonObject> meshes) {
        BlueprintPart pa = new BlueprintPart("a", "blade", TPL, meshA, 1000, false, List.of(), BlueprintTransform.IDENTITY, List.of(), List.of());
        BlueprintPart pb = new BlueprintPart("b", "blade", TPL, meshB, 1000, false, List.of(), BlueprintTransform.IDENTITY, List.of(), List.of());
        BlueprintManifest m = new BlueprintManifest(1, ResourceLocation.fromNamespaceAndPath("glory_forge", "bp_test"),
                "t", "", ResourceLocation.fromNamespaceAndPath("glory_forge", "sword"), List.of(), Map.of(), List.of(), List.of(), "");
        return new Blueprint(m, List.of(new PartEntry("parts/a.json", pa), new PartEntry("parts/b.json", pb)), meshes, Map.of());
    }

    @Test
    void overlappingPartsBothMarkedOverlap() {
        PartState a = part("a", 0f, List.of(), false, 1000);
        PartState b = part("b", 0.2f, List.of(), false, 1000); // 重叠 ~0.8 > 0.15
        Map<String, List<String>> res = PartProblemAnalyzer.analyze(List.of(a, b), null, 0.15);
        assertTrue(res.get("a").contains(PartProblemAnalyzer.OVERLAP));
        assertTrue(res.get("b").contains(PartProblemAnalyzer.OVERLAP));
    }

    @Test
    void disconnectedNonMagicPartsMarkedButAllowFloatingExempt() {
        // a-b 相连成主分量；c 孤立非魔法 -> DISCONNECTED；d 孤立但 allowFloating -> 不标 DISCONNECTED
        PartState a = part("a", 0f, List.of(new PartLink("p", "b", "p")), false, 1000);
        PartState b = part("b", 1.0f, List.of(new PartLink("p", "a", "p")), false, 1000); // 与 a 物理接触
        PartState c = part("c", 6f, List.of(), false, 1000);
        PartState d = part("d", 9f, List.of(), true, 1000);
        Map<String, List<String>> res = PartProblemAnalyzer.analyze(List.of(a, b, c, d), null, 0.15);
        assertFalse(res.containsKey("a"));
        assertFalse(res.containsKey("b"));
        assertTrue(res.get("c").contains(PartProblemAnalyzer.DISCONNECTED));
        assertFalse(res.getOrDefault("d", List.of()).contains(PartProblemAnalyzer.DISCONNECTED));
    }

    @Test
    void blueprintErrorMapsPreciselyToPartIdAndUnfilledMaterialMarked() {
        // a 的 mesh 存在，b 的 mesh 引用不存在 -> BlueprintValidator MISSING_REF ERROR 落在 parts/b.json -> 映射到 b
        Blueprint bp = blueprintOf("mesh_a.json", "missing_mesh.json",
                Map.of("mesh_a.json", new com.google.gson.JsonObject()));
        PartState a = part("a", 0f, List.of(), false, 1000);
        PartState b = part("b", 5f, List.of(), false, 0); // 未填充任何材料 -> NO_MATERIAL
        Map<String, List<String>> res = PartProblemAnalyzer.analyze(List.of(a, b), bp, 0.15);
        assertFalse(res.containsKey("a"), "healthy part a should have no problem flags: " + res.get("a"));
        assertTrue(res.get("b").contains(PartProblemAnalyzer.BLUEPRINT));
        assertTrue(res.get("b").contains(PartProblemAnalyzer.NO_MATERIAL));
    }

    @Test
    void physicalFloatingMarkedYellowAndOverlapMarkedRedSeparately() {
        // a-b 物理贴合且连通；c 在远处浮空 → c 仅带 FLOATING（黄框），a/b 不带红也不带黄
        PartState a = part("a", 0f, List.of(new PartLink("p", "b", "p")), false, 1000);
        PartState b = part("b", 1.0f, List.of(new PartLink("p", "a", "p")), false, 1000);
        PartState c = part("c", 6f, List.of(new PartLink("p", "a", "p")), false, 1000);
        Map<String, List<String>> res = PartProblemAnalyzer.analyze(List.of(a, b, c), null, 0.15, 0.05);
        assertFalse(res.containsKey("a"));
        assertFalse(res.containsKey("b"));
        assertTrue(PartProblemAnalyzer.hasYellowIssue(res.get("c")));
        assertFalse(PartProblemAnalyzer.hasRedIssue(res.get("c")));

        // 重叠对双方都标红，不标黄
        PartState o1 = part("o1", 0f, List.of(), true, 1000);
        PartState o2 = part("o2", 0.2f, List.of(), true, 1000);
        Map<String, List<String>> ov = PartProblemAnalyzer.analyze(List.of(o1, o2), null, 0.15, 0.05);
        assertTrue(PartProblemAnalyzer.hasRedIssue(ov.get("o1")));
        assertFalse(PartProblemAnalyzer.hasYellowIssue(ov.get("o1")));
    }

    @Test
    void unfilledMaterialIgnoredOnBlueprintDesignPageOnly() {
        // 蓝图绘制台（设计页）未填材料不算问题：过滤后无红框、诊断红/黄计数为 0，与「蓝图检查」通过一致
        List<String> codes = List.of(PartProblemAnalyzer.NO_MATERIAL);
        assertTrue(PartProblemAnalyzer.forPage(codes, true).isEmpty(), "设计页应忽略 NO_MATERIAL");
        assertFalse(PartProblemAnalyzer.hasRedIssue(PartProblemAnalyzer.forPage(codes, true)), "设计页不应标红框");
        // 其它问题码与其他页面不受影响
        List<String> mixed = List.of(PartProblemAnalyzer.NO_MATERIAL, PartProblemAnalyzer.OVERLAP);
        assertTrue(PartProblemAnalyzer.hasRedIssue(PartProblemAnalyzer.forPage(mixed, true)), "真实错误仍标红");
        assertTrue(PartProblemAnalyzer.hasRedIssue(PartProblemAnalyzer.forPage(codes, false)), "组装/精修页仍检查材料");
        assertEquals(codes, PartProblemAnalyzer.forPage(codes, false));
        assertTrue(PartProblemAnalyzer.forPage(null, true).isEmpty());
    }

    @Test
    void invalidTransformMarksBlueprintProblem() {
        TransformData bad = new TransformData(99f, 0f, 0f, 0, 0, 0, 1, 1, 1, 1); // |px|>16 非法
        PartState p = new PartState("x", "blade", TPL, "cube", 1000,
                List.of(new MaterialFill(ResourceLocation.withDefaultNamespace("iron_ingot"), 1000, null, "ingot")),
                List.of(), bad, true);
        Map<String, List<String>> res = PartProblemAnalyzer.analyze(List.of(p), null, 0.15);
        assertTrue(res.get("x").contains(PartProblemAnalyzer.BLUEPRINT));
    }
}
