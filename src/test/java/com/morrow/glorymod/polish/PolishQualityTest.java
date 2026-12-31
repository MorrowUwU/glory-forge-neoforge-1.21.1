package com.morrow.glorymod.polish;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PolishQualityTest {

    /** 默认配置：优 1.0 ≤ 1200ms；良 0.7 ≤ 2500ms；其余差 0.4。 */
    private static final PolishQuality.Params DEFAULT =
            new PolishQuality.Params(1.0f, 0.7f, 0.4f, 1200, 2500);

    @Test
    void zeroAndThresholdBoundaryAreFullQuality() {
        assertResult(PolishQuality.evaluate(0, DEFAULT), 3, 1.0f);
        assertResult(PolishQuality.evaluate(1199, DEFAULT), 3, 1.0f);
        assertResult(PolishQuality.evaluate(1200, DEFAULT), 3, 1.0f);
    }

    @Test
    void justAboveFullThresholdIsGoodQuality() {
        assertResult(PolishQuality.evaluate(1201, DEFAULT), 2, 0.7f);
        assertResult(PolishQuality.evaluate(2500, DEFAULT), 2, 0.7f);
    }

    @Test
    void aboveGoodThresholdIsPoorQuality() {
        assertResult(PolishQuality.evaluate(2501, DEFAULT), 1, 0.4f);
        assertResult(PolishQuality.evaluate(3_600_000L, DEFAULT), 1, 0.4f);
    }

    @Test
    void negativeElapsedIsClampedToZero() {
        assertResult(PolishQuality.evaluate(-500, DEFAULT), 3, 1.0f);
    }

    @Test
    void customParamsAreRespected() {
        PolishQuality.Params custom = new PolishQuality.Params(0.9f, 0.6f, 0.3f, 500, 1000);
        assertResult(PolishQuality.evaluate(500, custom), 3, 0.9f);
        assertResult(PolishQuality.evaluate(501, custom), 2, 0.6f);
        assertResult(PolishQuality.evaluate(1001, custom), 1, 0.3f);
    }

    private static void assertResult(PolishQuality.Result r, int tier, float quality) {
        assertEquals(tier, r.tier());
        assertEquals(quality, r.quality(), 1e-6f);
    }
}
