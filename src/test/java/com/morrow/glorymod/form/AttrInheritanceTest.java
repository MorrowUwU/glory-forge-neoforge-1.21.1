package com.morrow.glorymod.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.part.TransformData;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AttrInheritanceTest {

    private static final AttrInheritance.Params DEFAULTS = new AttrInheritance.Params(0.5, 1.0, 0.02);

    private static TransformData tf(float px, float py, float pz, float qz, float qw, float sx, float sy, float sz) {
        return new TransformData(px, py, pz, 0f, 0f, qz, qw, sx, sy, sz);
    }

    @Test
    void isMovedDetectsPositionRotationOrScaleChanges() {
        TransformData base = TransformData.IDENTITY;
        assertFalse(AttrInheritance.isMoved(base, TransformData.IDENTITY, 0.02));
        // 位置移动超过阈值
        assertTrue(AttrInheritance.isMoved(base, tf(0f, 0.03f, 0f, 0f, 1f, 1f, 1f, 1f), 0.02));
        assertFalse(AttrInheritance.isMoved(base, tf(0f, 0.01f, 0f, 0f, 1f, 1f, 1f, 1f), 0.02));
        // 旋转 35°（1-|dot| ≈ 0.046 > 0.02）
        double half = Math.toRadians(17.5);
        TransformData rotated = tf(0f, 0f, 0f, (float) Math.sin(half), (float) Math.cos(half), 1f, 1f, 1f);
        assertTrue(AttrInheritance.isMoved(base, rotated, 0.02));
        // 缩放变化
        assertTrue(AttrInheritance.isMoved(base, tf(0f, 0f, 0f, 0f, 1f, 1.0f, 1.05f, 1.0f), 0.02));
        assertFalse(AttrInheritance.isMoved(base, tf(0f, 0f, 0f, 0f, 1f, 1.0f, 1.01f, 1.0f), 0.02));
        // null 安全
        assertFalse(AttrInheritance.isMoved(null, base, 0.02));
    }

    @Test
    void inheritScalesMovedAndStaticPartsDifferently() {
        Map<String, Map<String, Double>> partBase = Map.of(
                "blade", Map.of("attack", 2.0, "durability", 100.0),
                "grip", Map.of("attack", 4.0));
        Map<String, Boolean> moved = Map.of("blade", true, "grip", false);

        Map<String, Double> result = AttrInheritance.inherit(partBase, moved, DEFAULTS);
        // blade 移动 → ×1.0；grip 静止 → ×0.5
        assertEquals(2.0 + 4.0 * 0.5, result.get("attack"), 1e-9);
        assertEquals(100.0, result.get("durability"), 1e-9);
    }

    @Test
    void paramsAreClampedAndMissingMovedFlagCountsAsStatic() {
        AttrInheritance.Params weird = new AttrInheritance.Params(-1.0, 2.0, -5.0);
        assertEquals(0.0, weird.staticInherit(), 1e-9);
        assertEquals(1.0, weird.movedInherit(), 1e-9);
        assertEquals(0.0, weird.movedEpsilon(), 1e-9);

        AttrInheritance.Params half = new AttrInheritance.Params(0.4, 0.8, 0.02);
        Map<String, Double> result = AttrInheritance.inherit(Map.of("a", Map.of("attack", 10.0)), Map.of(), half);
        assertEquals(4.0, result.get("attack"), 1e-9); // 缺失标记 → 静止 0.4
        assertTrue(AttrInheritance.inherit(null, Map.of(), half).isEmpty());
        assertTrue(AttrInheritance.inherit(java.util.Map.of(), null, half).isEmpty());
    }
}
