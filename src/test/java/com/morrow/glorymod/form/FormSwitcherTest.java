package com.morrow.glorymod.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.material.StatFormulas;
import com.morrow.glorymod.weapon.WeaponStats;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import net.minecraft.resources.ResourceLocation;

/** 形态切换规则：非主形态 65%~85% 比例（完美度）、新模板加成固定 0.75 系数（无差异度）、速度惩罚降 20%~40%、移除原有槽位/模板加成继承、主形态全额恢复。 */
class FormSwitcherTest {

    private static final ResourceLocation SWORD = ResourceLocation.fromNamespaceAndPath("glory_forge", "sword");
    private static final ResourceLocation AXE = ResourceLocation.fromNamespaceAndPath("glory_forge", "axe");
    private static final ResourceLocation TEST_AXE = ResourceLocation.fromNamespaceAndPath("glory_forge", "test_axe");
    private static final FormRules.Params FP = FormRules.Params.DEFAULT;

    @BeforeEach
    void setUp() {
        GloryData.setWeaponTypes(Map.of(
                SWORD, new WeaponTypeDef("Sword", List.of("blade"), Map.of("attack", 1.0, "attackSpeed", -2.4),
                        List.of("sword_dig", "sword_sweep"), new WeaponTypeDef.ToolStats(1.5f, 2, "stone"), false, 1.0f),
                AXE, new WeaponTypeDef("Axe", List.of("blade"), Map.of("attack", 2.0, "attackSpeed", -2.9),
                        List.of("axe_dig", "axe_strip"), new WeaponTypeDef.ToolStats(1.8f, 2, "stone"), true, 1.0f),
                TEST_AXE, new WeaponTypeDef("Test Axe", List.of("blade"), Map.of("durability", 5.0),
                        List.of("axe_dig"), new WeaponTypeDef.ToolStats(1.0f, 1, "stone"), true, 1.25f)));
    }

    private static Map<String, Map<String, Double>> base(Map<String, Double> blade, Map<String, Double> grip) {
        return Map.of("blade", blade, "grip", grip);
    }

    @Test
    void nonPrimaryFormUsesRawBaseAtQualityRatioAndDifferenceScaledTypeBonus() {
        WeaponStats old = new WeaponStats(
                Map.of("attack", 4.75, "attackSpeed", -2.4, "durability", 312.0, "weight", 1.0),
                List.of("sword_dig", "sword_sweep"), SWORD, 1.0f);
        Map<String, Map<String, Double>> primaryBase = base(
                Map.of("attack", 2.0, "durability", 262.5, "weight", 1.0),
                Map.of("attack", 1.5, "durability", 100.0));
        // 原始基础：不含核心槽位倍率与模板加成，数值更低
        Map<String, Map<String, Double>> rawBase = base(
                Map.of("attack", 1.0, "durability", 200.0, "weight", 1.0),
                Map.of("attack", 1.0, "durability", 80.0));

        FormSwitcher.Result result = FormSwitcher.switchForm(old, primaryBase, rawBase, AXE,
                false, 1.0f, true);
        assertTrue(result.ok());
        WeaponStats stats = result.stats();

        // quality=1 → ratio 0.85；typeFactor = 0.85 × 0.75；只继承 rawBase（attack 2.0, durability 280）
        assertEquals(1.0 + 2.0 * 0.85 + 2.0 * 0.85 * 0.75, stats.attribute("attack", 0), 1e-6); // 4.975
        assertEquals(Math.floor(280.0 * 0.85), stats.attribute("durability", 0), 1e-6); // 238
        assertEquals(1.0, stats.attribute("weight", 0), 1e-9, "重量不随形态继承衰减");
        double expectedOffset = StatFormulas.finalAttackSpeedOffset(-2.9 * 0.85 * 0.75, 1.0,
                FormRules.speedPenaltyMultiplier(1.0f, FP), StatFormulas.Params.DEFAULT);
        assertEquals(expectedOffset, stats.attribute("attackSpeed", 0), 1e-9,
                "非主形态：模板攻速加成按比例×0.75，重量惩罚降低 40%");
        assertEquals(AXE, stats.weaponType());
        assertEquals(1.0f, stats.quality(), 1e-6f);
        assertEquals(List.of("axe_dig", "axe_strip"), stats.abilities());
        assertFalse(stats.abilities().contains("sword_dig"));
        assertFalse(stats.abilities().contains("sword_sweep"));

        assertEquals(5, result.trace().size());
        assertTrue(result.trace().get(0).startsWith("1 strip_bonus"));
        assertTrue(result.trace().get(1).startsWith("2 inherit non_primary"));
        assertTrue(result.trace().get(2).startsWith("3 write_form"));
        assertTrue(result.trace().get(3).startsWith("4 apply_bonus"));
        assertTrue(result.trace().get(4).startsWith("5 replace_abilities"));
    }

    @Test
    void nonPrimaryFormDoesNotInheritOriginalSlotOrTemplateBonuses() {
        // primaryBase 含核心槽位 1.2 倍与部件模板加成（3.0）；rawBase 只剩材料原始贡献（2.0）
        Map<String, Map<String, Double>> primaryBase = Map.of("blade", Map.of("attack", 3.0));
        Map<String, Map<String, Double>> rawBase = Map.of("blade", Map.of("attack", 2.0));
        WeaponStats old = new WeaponStats(Map.of("attack", 5.0), List.of(), SWORD, 0.0f);

        FormSwitcher.Result result = FormSwitcher.switchForm(old, primaryBase, rawBase, AXE,
                false, 0.0f, true);
        assertTrue(result.ok());
        // quality=0 → ratio 0.65；typeFactor 0.65；不含 primaryBase 的 3.0
        assertEquals(1.0 + 2.0 * 0.65 + 2.0 * 0.65 * 0.75, result.stats().attribute("attack", 0), 1e-6); // 4.275
    }

    @Test
    void newTypeBonusUsesFixedScaleRegardlessOfTransformMagnitude() {
        Map<String, Map<String, Double>> rawBase = Map.of("blade", Map.of("attack", 2.0));
        WeaponStats old = new WeaponStats(Map.of("attack", 3.0), List.of(), SWORD, 1.0f);
        FormSwitcher.Result r = FormSwitcher.switchForm(old, rawBase, rawBase, AXE, false, 1.0f, true);
        // ratio 0.85；typeBonus 2.0 固定计入 2.0 × 0.85 × 0.75（差异度已删除）
        assertEquals(1.0 + 2.0 * 0.85 + 2.0 * 0.85 * 0.75, r.stats().attribute("attack", 0), 1e-6);
    }

    @Test
    void switchingBackToPrimaryRestoresFullBaseAndFullTypeBonus() {
        Map<String, Map<String, Double>> primaryBase = Map.of(
                "blade", Map.of("attack", 2.4, "attackSpeed", -1.0, "durability", 300.0, "weight", 2.267));
        Map<String, Map<String, Double>> rawBase = Map.of(
                "blade", Map.of("attack", 1.5, "attackSpeed", -0.6, "durability", 250.0, "weight", 2.267));
        WeaponStats old = new WeaponStats(Map.of("attack", 5.0), List.of("axe_dig"), AXE, 0.7f);
        FormSwitcher.Result back = FormSwitcher.switchForm(old, primaryBase, rawBase, SWORD,
                true, 0.7f, true);
        assertTrue(back.ok());
        WeaponStats stats = back.stats();
        assertEquals(1.0 + 2.4 + 1.0, stats.attribute("attack", 0), 1e-6, "主形态全额基础 + 全额剑模板加成");
        assertEquals(300.0, stats.attribute("durability", 0), 1e-6);
        assertEquals(2.267, stats.attribute("weight", 0), 1e-9);
        double expected = StatFormulas.finalAttackSpeedOffset(-1.0 - 2.4, 2.267, 1.0, StatFormulas.Params.DEFAULT);
        assertEquals(expected, stats.attribute("attackSpeed", 0), 1e-9, "主形态攻速惩罚不降低");
        assertEquals(List.of("sword_dig", "sword_sweep"), stats.abilities());
    }

    @Test
    void speedPenaltyReductionScalesWithCraftingQuality() {
        Map<String, Map<String, Double>> rawBase = Map.of("blade", Map.of("attack", 2.0, "weight", 2.0));
        for (float q : new float[]{0.0f, 0.5f, 1.0f}) {
            FormSwitcher.Result r = FormSwitcher.switchForm(
                    new WeaponStats(Map.of("attack", 1.0), List.of(), SWORD, q),
                    rawBase, rawBase, AXE, false, q, true);
            double ratio = FormRules.bonusRatio(q, FP);
            double reduction = FormRules.speedPenaltyReduction(q, FP);
            assertEquals(0.20 + 0.20 * q, reduction, 1e-6, "降幅 20%~40% 由完美度线性决定");
            double expected = StatFormulas.finalAttackSpeedOffset(-2.9 * ratio * 0.75, 2.0, 1.0 - reduction,
                    StatFormulas.Params.DEFAULT);
            assertEquals(expected, r.stats().attribute("attackSpeed", 0), 1e-9, "q=" + q);
        }
    }

    @Test
    void durabilityMultiplierAndFloorAppliedAfterDifferenceScaledBonus() {
        Map<String, Map<String, Double>> rawBase = Map.of("blade", Map.of("durability", 200.0));
        WeaponStats old = new WeaponStats(Map.of("durability", 250.0), List.of("sword_dig"), SWORD, 0.8f);
        FormSwitcher.Result result = FormSwitcher.switchForm(old, rawBase, rawBase, TEST_AXE,
                false, 0.8f, true);
        assertTrue(result.ok());
        double ratio = FormRules.bonusRatio(0.8f, FP); // 0.81
        // (200×0.81 + 5×0.81) × 1.25 = 207.5625 → floor = 207
        assertEquals(Math.floor((200.0 * ratio + 5.0 * ratio * 0.75) * 1.25), result.stats().attribute("durability", 0), 1e-6);
        assertEquals(0.8f, result.stats().quality(), 1e-6f);
    }

    @Test
    void legacyBasisModelUsesSameNonPrimaryRulesWithoutWeightPenalty() {
        Map<String, Map<String, Double>> rawBase = Map.of("blade", Map.of("attack", 2.4, "attackSpeed", -1.0));
        WeaponStats old = new WeaponStats(Map.of("attack", 3.0, "attackSpeed", -1.0), List.of(), SWORD, 1.0f);
        FormSwitcher.Result legacy = FormSwitcher.switchForm(old, rawBase, rawBase, AXE,
                false, 1.0f, false);
        assertTrue(legacy.ok());
        assertEquals(2.4 * 0.85 + 2.0 * 0.85 * 0.75, legacy.stats().attribute("attack", 0), 1e-6);
        assertEquals(-1.0 * 0.85 - 2.9 * 0.85 * 0.75, legacy.stats().attribute("attackSpeed", 0), 1e-3);
    }

    @Test
    void unknownTargetTypeFails() {
        WeaponStats old = new WeaponStats(Map.of(), List.of(), SWORD, 1.0f);
        FormSwitcher.Result result = FormSwitcher.switchForm(old, Map.of(), Map.of(),
                ResourceLocation.fromNamespaceAndPath("glory_forge", "missing"), false, 1.0f, true);
        assertFalse(result.ok());
        assertTrue(result.stats() == null);
        assertTrue(result.trace().get(0).startsWith("unknown_weapon_type"));
    }
}
