package com.morrow.glorymod.assembly;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartLink;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AssemblyRulesTest {

    private static final ResourceLocation TPL = ResourceLocation.fromNamespaceAndPath("glory_forge", "test_cube");
    private static final ResourceLocation IRON = ResourceLocation.fromNamespaceAndPath("glory_forge", "iron");

    @BeforeEach
    void setUp() {
        GloryData.setPartTemplates(Map.of(TPL,
                new PartTemplateDef("Test", "blade", false, List.of(1000), List.of(1.0f, 1.0f, 1.0f), List.of())));
    }

    private static PartState part(String id, String slot, float x, int filledMb, boolean allowFloating, PartLink... links) {
        List<MaterialFill> fills = filledMb > 0 ? List.of(new MaterialFill(IRON, filledMb, null)) : List.of();
        TransformData t = new TransformData(x, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
        return new PartState(id, slot, TPL, "cube", 1000, fills, List.of(links), t, allowFloating);
    }

    @Test
    void emptyPartsRejected() {
        AssemblyRules.Validation v = AssemblyRules.validate(List.of(), List.of("blade"), 0.15);
        assertFalse(v.ok());
        assertTrue(v.errors().contains(AssemblyRules.Error.NO_PARTS));
    }

    @Test
    void singleFilledPartIsValid() {
        AssemblyRules.Validation v = AssemblyRules.validate(
                List.of(part("blade", "blade", 0f, 1000, false)), List.of("blade"), 0.15);
        assertTrue(v.ok(), () -> "errors=" + v.errors());
    }

    @Test
    void requiredSlotMissingRejected() {
        AssemblyRules.Validation v = AssemblyRules.validate(
                List.of(part("blade", "blade", 0f, 1000, false)), List.of("blade", "grip"), 0.15);
        assertFalse(v.ok());
        assertTrue(v.errors().contains(AssemblyRules.Error.REQUIRED_SLOT_MISSING));
    }

    @Test
    void disconnectedNonMagicalPartsRejected() {
        PartState blade = part("blade", "blade", 0f, 1000, false);
        PartState grip = part("grip", "grip", 1.0f, 1000, false); // x=1.0 与边长1立方体刚好接触不重叠
        AssemblyRules.Validation bad = AssemblyRules.validate(List.of(blade, grip), List.of("blade"), 0.15);
        assertFalse(bad.ok());
        assertTrue(bad.errors().contains(AssemblyRules.Error.DISCONNECTED));

        // 加上连接后通过
        PartState linkedBlade = part("blade", "blade", 0f, 1000, false, new PartLink("base", "grip", "top"));
        AssemblyRules.Validation good = AssemblyRules.validate(List.of(linkedBlade, grip), List.of("blade"), 0.15);
        assertTrue(good.ok(), () -> "errors=" + good.errors());
    }

    @Test
    void physicallyFloatingPartRejectedEvenWithLink() {
        // 连接图有 link 但物理间距 2 格（AABB 未接触）→ 必须因浮空拒绝组装
        PartState blade = part("blade", "blade", 0f, 1000, false, new PartLink("base", "grip", "top"));
        PartState grip = part("grip", "grip", 3f, 1000, false, new PartLink("top", "blade", "base"));
        AssemblyRules.Validation v = AssemblyRules.validate(List.of(blade, grip), List.of("blade"), 0.15, 0.05);
        assertFalse(v.ok());
        assertTrue(v.errors().contains(AssemblyRules.Error.FLOATING));

        // 两组各自贴合、但与主组脱离 → 也判物理浮空（不只是单部件零接触）
        PartState b2 = part("b2", "grip", 0.95f, 1000, false, new PartLink("x", "blade", "y"));
        AssemblyRules.Validation twoCluster = AssemblyRules.validate(
                List.of(part("blade", "blade", 0f, 1000, false), b2,
                        part("c1", "grip", 5f, 1000, false), part("c2", "grip", 5.95f, 1000, false)),
                List.of("blade"), 0.15, 0.05);
        assertFalse(twoCluster.ok());
        assertTrue(twoCluster.errors().contains(AssemblyRules.Error.FLOATING));
    }

    @Test
    void magicFloatingPartIsExempt() {
        PartState blade = part("blade", "blade", 0f, 1000, false);
        PartState core = part("core", "core", 3f, 1000, true);
        AssemblyRules.Validation v = AssemblyRules.validate(List.of(blade, core), List.of("blade"), 0.15);
        assertTrue(v.ok(), () -> "errors=" + v.errors());
    }

    @Test
    void overlapAboveThresholdRejected() {
        PartState a = part("blade", "blade", 0f, 1000, false, new PartLink("p", "b", "q"));
        PartState b = part("b", "grip", 0f, 1000, false);
        AssemblyRules.Validation v = AssemblyRules.validate(List.of(a, b), List.of("blade"), 0.15);
        assertFalse(v.ok());
        assertTrue(v.errors().contains(AssemblyRules.Error.OVERLAP_TOO_HIGH));
    }

    @Test
    void partialFillNoLongerRejectedByLossRule() {
        // 损耗设定已移除：部分填充（600/1000）不再被拒绝，属性按实际填入材料结算
        AssemblyRules.Validation v = AssemblyRules.validate(
                List.of(part("blade", "blade", 0f, 600, false)), List.of("blade"), 0.15);
        assertTrue(v.ok(), () -> "errors=" + v.errors());
    }

    @Test
    void unfilledPartRejectedForMissingMaterial() {
        // 保留最基本防呆：完全没填材料的部件不能成型
        AssemblyRules.Validation v = AssemblyRules.validate(
                List.of(part("blade", "blade", 0f, 0, false)), List.of("blade"), 0.15);
        assertFalse(v.ok());
        assertTrue(v.errors().contains(AssemblyRules.Error.MISSING_MATERIAL));
    }
}
