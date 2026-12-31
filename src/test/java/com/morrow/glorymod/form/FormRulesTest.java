package com.morrow.glorymod.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** 非主形态规则测试：65%~85% 比例、攻速惩罚降 20%~40%、固定 0.75 类型加成系数（无差异度）。 */
class FormRulesTest {

    private static final FormRules.Params P = FormRules.Params.DEFAULT;

    @Test
    void bonusRatioScalesLinearlyFrom65To85PercentWithQuality() {
        assertEquals(0.65, FormRules.bonusRatio(0.0f, P), 1e-6);
        assertEquals(0.75, FormRules.bonusRatio(0.5f, P), 1e-6);
        assertEquals(0.85, FormRules.bonusRatio(1.0f, P), 1e-6);
        assertEquals(0.65, FormRules.bonusRatio(-0.5f, P), 1e-6, "quality 下限夹到 0");
        assertEquals(0.85, FormRules.bonusRatio(2.0f, P), 1e-6, "quality 上限夹到 1");
        // 自定义参数可覆盖范围
        FormRules.Params custom = new FormRules.Params(0.5, 0.7, 0.1, 0.3);
        assertEquals(0.6, FormRules.bonusRatio(0.5f, custom), 1e-6);
    }

    @Test
    void speedPenaltyReductionScalesFrom20To40PercentWithQuality() {
        assertEquals(0.20, FormRules.speedPenaltyReduction(0.0f, P), 1e-6);
        assertEquals(0.30, FormRules.speedPenaltyReduction(0.5f, P), 1e-6);
        assertEquals(0.40, FormRules.speedPenaltyReduction(1.0f, P), 1e-6);
        assertEquals(0.80, FormRules.speedPenaltyMultiplier(0.0f, P), 1e-6, "惩罚剩余 80%");
        assertEquals(0.70, FormRules.speedPenaltyMultiplier(0.5f, P), 1e-6);
        assertEquals(0.60, FormRules.speedPenaltyMultiplier(1.0f, P), 1e-6, "惩罚剩余 60%");
    }

    @Test
    void typeBonusScaleIsFixedWithoutTransformDifference() {
        assertEquals(0.75, FormRules.NON_PRIMARY_TYPE_BONUS_SCALE, 1e-12);
        assertEquals(0.90, FormRules.NON_PRIMARY_MAX_DEDICATED_RATIO, 1e-12);
    }

    @Test
    void paramsAreSanitizedAndPrimaryIndexRule() {
        FormRules.Params weird = new FormRules.Params(0.9, 0.5, 0.6, 0.1);
        assertTrue(weird.nonPrimaryBonusMin() <= weird.nonPrimaryBonusMax());
        assertEquals(0.5, weird.nonPrimaryBonusMin(), 1e-9);
        assertEquals(0.9, weird.nonPrimaryBonusMax(), 1e-9);
        assertEquals(0.1, weird.speedPenaltyReductionMin(), 1e-9);
        assertEquals(0.6, weird.speedPenaltyReductionMax(), 1e-9);

        assertTrue(FormRules.isPrimaryIndex(0));
        assertTrue(FormRules.isPrimaryIndex(-1));
        assertFalse(FormRules.isPrimaryIndex(1));
        assertFalse(FormRules.isPrimaryIndex(3));
    }
}
