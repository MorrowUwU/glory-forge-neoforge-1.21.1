package com.morrow.glorymod.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 浮空检测以 grip（握柄）所在物理接触分量为基准参照。 */
class FloatingGripReferenceTest {

    private static final ResourceLocation TPL = ResourceLocation.parse("glory_forge:float_test");

    @BeforeEach
    void setup() {
        GloryData.setPartTemplates(Map.of(TPL, new PartTemplateDef("Test", "blade", false, List.of(1000),
                List.of(1f, 1f, 1f), List.of())));
    }

    private static PartState part(String id, String slot, float x) {
        // 边长 1 立方体，中心距 <= 1.05 视为物理接触
        return new PartState(id, slot, TPL, "cube", 1000, List.of(), List.of(),
                new TransformData(x, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f), false);
    }

    @Test
    void gripComponentIsMainBodyEvenWhenAnotherClusterIsLargerAndListedFirst() {
        // 远处有 3 个互相贴合的部件（数量更多且排在列表前面），grip 单独在另一处（基准）
        List<PartState> parts = List.of(
                part("a", "blade", 5f),
                part("b", "guard", 5.95f),
                part("c", "pommel", 6.9f),
                part("g", "grip", 0f));
        Set<String> floating = FloatingCheck.physicalFloatingPartIds(parts, 0.05);
        assertEquals(Set.of("a", "b", "c"), floating, "应以 grip 分量为基准，其它分量都判浮空");
        assertFalse(floating.contains("g"), "grip 本身是基准不标浮空");
        assertFalse(FloatingCheck.isEndpointValid(parts, 0.05), "变形端点校验同样以 grip 为基准");
    }

    @Test
    void allPartsTouchingGripPassEvenIfGripListedLast() {
        List<PartState> parts = List.of(
                part("a", "blade", 0f),
                part("b", "guard", 0.95f),
                part("g", "grip", -0.95f));
        assertTrue(FloatingCheck.physicalFloatingPartIds(parts, 0.05).isEmpty());
        assertTrue(FloatingCheck.isEndpointValid(parts, 0.05));
    }
}
