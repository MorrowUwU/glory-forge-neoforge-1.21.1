package com.morrow.glorymod.form;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import net.minecraft.resources.ResourceLocation;

/** 端点浮空校验：仅校验端点静态位置；魔法部件豁免；容差生效。 */
class FloatingCheckTest {

    private static final ResourceLocation TEMPLATE = ResourceLocation.fromNamespaceAndPath("glory_forge", "missing_tpl");

    @BeforeEach
    void setUp() {
        // 模板不存在 → PartSizes 回落 [0.1, 0.5, 0.1]（半宽 0.05）
        com.morrow.glorymod.config.data.GloryData.setPartTemplates(java.util.Map.of());
    }

    private static PartState part(String id, float x, boolean allowFloating) {
        return new PartState(id, "blade", TEMPLATE, "cube", 1000, List.of(), List.of(),
                new TransformData(x, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f), allowFloating);
    }

    @Test
    void singlePartIsAlwaysValid() {
        assertTrue(FloatingCheck.isEndpointValid(List.of(part("a", 0f, false)), 0.0));
        assertTrue(FloatingCheck.isEndpointValid(List.of(), 0.0));
    }

    @Test
    void farApartNonMagicPartFails() {
        List<PartState> parts = List.of(part("a", 0f, false), part("b", 5f, false));
        assertFalse(FloatingCheck.isEndpointValid(parts, 0.05));
    }

    @Test
    void touchingPartsPassAndToleranceAllowsSmallGap() {
        // 半宽之和 0.1：x=0.05 时接触
        assertTrue(FloatingCheck.isEndpointValid(List.of(part("a", 0f, false), part("b", 0.05f, false)), 0.0));
        // 间距 0.2：无容差时脱离，容差 0.15 时通过（dx 0.1 <= 0.15）
        List<PartState> gap = List.of(part("a", 0f, false), part("b", 0.2f, false));
        assertFalse(FloatingCheck.isEndpointValid(gap, 0.0));
        assertTrue(FloatingCheck.isEndpointValid(gap, 0.15));
    }

    @Test
    void magicFloatingPartIsExempt() {
        // a 与 c 相邻，b 是魔法部件浮空远离
        List<PartState> parts = List.of(part("a", 0f, false), part("c", 0.05f, false), part("b", 5f, true));
        assertTrue(FloatingCheck.isEndpointValid(parts, 0.05));
        // 若 b 不是魔法部件则失败
        List<PartState> nonMagic = List.of(part("a", 0f, false), part("c", 0.05f, false), part("b", 5f, false));
        assertFalse(FloatingCheck.isEndpointValid(nonMagic, 0.05));
    }
}
