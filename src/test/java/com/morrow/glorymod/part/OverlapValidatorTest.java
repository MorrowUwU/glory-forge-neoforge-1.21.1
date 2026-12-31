package com.morrow.glorymod.part;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.PartTemplateDef;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OverlapValidatorTest {

    private static final ResourceLocation TPL = ResourceLocation.fromNamespaceAndPath("glory_forge", "test_cube");

    @BeforeEach
    void setUp() {
        GloryData.setPartTemplates(Map.of(TPL,
                new PartTemplateDef("Test", "blade", false, List.of(1000), List.of(1.0f, 1.0f, 1.0f), List.of())));
    }

    private static PartState cube(String id, float x, float y, float z) {
        TransformData t = new TransformData(x, y, z, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
        return new PartState(id, "blade", TPL, "cube", 1000, List.of(), List.of(), t, false);
    }

    @Test
    void identicalPositionOverlapsFully() {
        assertEquals(1.0, OverlapValidator.overlapRatio(cube("a", 0, 0, 0), cube("b", 0, 0, 0)), 1e-9);
        assertNotNull(OverlapValidator.findTooMuchOverlap(
                List.of(cube("a", 0, 0, 0), cube("b", 0, 0, 0)), 0.15));
    }

    @Test
    void separatedPartsDoNotOverlap() {
        assertEquals(0.0, OverlapValidator.overlapRatio(cube("a", 0, 0, 0), cube("b", 2, 0, 0)), 1e-9);
        assertNull(OverlapValidator.findTooMuchOverlap(
                List.of(cube("a", 0, 0, 0), cube("b", 2, 0, 0)), 0.15));
    }

    @Test
    void partialOverlapRespectsThreshold() {
        // A: [-0.5,0.5]^3, B: [0,1]x[-0.5,0.5]^2 → 相交 0.5 → ratio 0.5
        double ratio = OverlapValidator.overlapRatio(cube("a", 0, 0, 0), cube("b", 0.5f, 0, 0));
        assertEquals(0.5, ratio, 1e-6);
        assertNotNull(OverlapValidator.findTooMuchOverlap(
                List.of(cube("a", 0, 0, 0), cube("b", 0.5f, 0, 0)), 0.4));
        assertNull(OverlapValidator.findTooMuchOverlap(
                List.of(cube("a", 0, 0, 0), cube("b", 0.5f, 0, 0)), 0.5));
    }

    @Test
    void scaleAffectsOverlap() {
        TransformData scaled = new TransformData(0.8f, 0f, 0f, 0f, 0f, 0f, 1f, 2f, 2f, 2f);
        PartState b = new PartState("b", "blade", TPL, "cube", 1000, List.of(), List.of(), scaled, false);
        // B 尺寸 2：[-0.2,1.8] 与 A [-0.5,0.5] 相交 0.7（x）×1×1 = 0.7；minVol = 1 → ratio 0.7
        assertEquals(0.7, OverlapValidator.overlapRatio(cube("a", 0, 0, 0), b), 1e-6);
    }
}
