package com.morrow.glorymod.part;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.craft.Rules;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 金部件铭文增幅 / 双铭文槽 / 篆铭笔与玄砂墨规则回归。 */
class RuneTuningTest {

    private static final ResourceLocation GOLD = RuneTuning.GOLD_ID;
    private static final ResourceLocation IRON = ResourceLocation.fromNamespaceAndPath("glory_forge", "iron");

    private static PartState part(String id, String slot, ResourceLocation mat, int mb) {
        return new PartState(id, slot, ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_pommel"), "cube", mb,
                List.of(new MaterialFill(mat, mb, null, "ingot")), List.of(), TransformData.IDENTITY, false);
    }

    @Test
    void goldRuneSlotsAndVolumeCurveExtraLevels() {
        PartState ironPart = part("p1", "pommel", IRON, 288);
        assertEquals(1, RuneTuning.runeSlots(ironPart), "非金部件只有 1 个铭文槽");
        assertEquals(0, RuneTuning.extraRuneLevels(List.of(ironPart)), "无金部件无额外等级");

        PartState gold144 = part("g1", "pommel", GOLD, 144);
        PartState gold288 = part("g2", "pommel", GOLD, 288);
        PartState gold576 = part("g3", "pommel", GOLD, 576);
        PartState gold1000 = part("g4", "pommel", GOLD, 1000);
        assertEquals(2, RuneTuning.runeSlots(gold144), "含金部件有 2 个铭文槽");
        assertEquals(0, RuneTuning.extraRuneLevels(List.of(gold144)), "144mb 金（正态曲线 0.80）向下取整为 0");
        assertEquals(1, RuneTuning.extraRuneLevels(List.of(gold288)), "288mb 金 = 1 级");
        assertEquals(2, RuneTuning.extraRuneLevels(List.of(gold576)), "576mb 金线性 = 2 级");
        assertEquals(3, RuneTuning.extraRuneLevels(List.of(gold1000)), "1000mb 金线性 = 3 级");
        assertEquals(1, RuneTuning.extraRuneLevels(List.of(gold288, ironPart, gold144)), "多部件累加 1.80 向下取整 = 1");
        assertEquals(2, RuneTuning.extraRuneLevels(List.of(gold288, gold288)), "两个 288mb 金部件 = 2 级");
        // 超过上限钳制
        assertEquals(RuneTuning.MAX_EXTRA_LEVELS,
                RuneTuning.extraRuneLevels(List.of(part("g", "pommel", GOLD, 288 * 20))), "额外等级有上限");
        assertTrue(RuneTuning.extraRuneLevels(List.of(gold1000)) > RuneTuning.extraRuneLevels(List.of(gold288)),
                "金体积越大额外等级越高");
    }

    @Test
    void inkGradeAndPenDurabilityCostScaleWithLevel() {
        assertEquals(0, RuneTuning.inkGradeForLevel(1));
        assertEquals(0, RuneTuning.inkGradeForLevel(2));
        assertEquals(1, RuneTuning.inkGradeForLevel(3));
        assertEquals(2, RuneTuning.inkGradeForLevel(4));
        assertEquals(3, RuneTuning.inkGradeForLevel(5));
        assertEquals(4, RuneTuning.inkGradeForLevel(6));
        assertEquals(4, RuneTuning.inkGradeForLevel(9));
        assertEquals(2, RuneTuning.penDurabilityCost(1));
        assertEquals(10, RuneTuning.penDurabilityCost(5));
        assertEquals(14, RuneTuning.penDurabilityCost(7));
        assertTrue(RuneTuning.penDurabilityCost(7) > RuneTuning.penDurabilityCost(3), "等级越高消耗笔耐久越多");
    }

    @Test
    void penSuccessChanceDropsWhenUnderTiered() {
        assertEquals(0.55f, RuneTuning.successChance(0, 0), 1e-6f);
        assertEquals(0.70f, RuneTuning.successChance(1, 1), 1e-6f);
        assertEquals(0.82f, RuneTuning.successChance(2, 2), 1e-6f);
        assertEquals(0.92f, RuneTuning.successChance(3, 3), 1e-6f);
        assertEquals(1.00f, RuneTuning.successChance(4, 4), 1e-6f);
        assertEquals(0.62f, RuneTuning.successChance(2, 3), 1e-6f, "玄品笔绘制灵品墨等级：82% - 20%");
        assertEquals(0.72f, RuneTuning.successChance(3, 4), 1e-6f, "灵品笔越级神品：92% - 20%");
        assertEquals(0.05f, RuneTuning.successChance(0, 3), 1e-6f, "下品笔越三级最低 5%");
        assertTrue(RuneTuning.successChance(3, 3) > RuneTuning.successChance(2, 3), "笔越高级成功率越高");
        assertTrue(RuneTuning.successChance(3, 4) < RuneTuning.successChance(3, 3), "越级绘制成功率变低");
    }

    @Test
    void extraLightnessAppliesToWindRuneByExtraLevels() {
        Rules r = new Rules();
        assertEquals(0f, RuneTuning.extraLightness(r, "风羽", 0), 1e-6f);
        assertEquals(0f, RuneTuning.extraLightness(r, "裂锋", 1), 1e-6f);
        assertEquals(0.45f, RuneTuning.extraLightness(r, "风羽", 2), 1e-6f, "2 级额外 = 风羽最高 45%");
        assertEquals(0.225f, RuneTuning.extraLightness(r, "风羽", 1), 1e-6f);
        Finish wind = new Finish(1f, 0, "风羽", "", 2, 0.45f, 1f, 22, true, true);
        assertEquals(0.9f, RuneTuning.totalLightness(wind, 2), 1e-6f, "双倍增幅封顶 0.9");
        assertEquals(0.45f, RuneTuning.totalLightness(wind, 0), 1e-6f);
    }

    @Test
    void finishSecondRuneSlotRoundTripAndPreserveFirstSlot() {
        Finish base = Finish.NEW.withRuneAt(0, "裂锋", "minecraft:sharpness", 5, 0f, 1f, "", 2, 0.4f, 0.6f, 1.2f);
        Finish both = base.withRuneAt(1, "风羽", "", 2, 0.45f, 0.9f, "AAAA", 3, 0.3f, 0.7f, 0.8f);
        assertEquals(2, both.runeCount());
        assertEquals("裂锋", both.runeAt(0));
        assertEquals("风羽", both.runeAt(1));
        assertEquals(5, both.levelAt(0));
        assertEquals(2, both.levelAt(1));
        assertEquals(0.45f, both.totalLightness(), 1e-6f);

        var json = Finish.CODEC.encodeStart(JsonOps.INSTANCE, both).getOrThrow();
        Finish back = Finish.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals("裂锋", back.rune());
        assertEquals("风羽", back.rune2());
        assertEquals(2, back.level2());
        assertEquals("AAAA", back.runeArt2());
        assertEquals(3, back.runeFace2());
        assertEquals(0.3f, back.runeU2(), 1e-6f);
        assertEquals(0.8f, back.runeSize2(), 1e-6f);
        assertEquals("sharpness", back.effect().replace("minecraft:", ""));

        // 旧数据无 secondRune 字段 → 默认空槽
        var oldJson = Finish.CODEC.encodeStart(JsonOps.INSTANCE, base).getOrThrow().getAsJsonObject();
        oldJson.remove("secondRune");
        Finish legacy = Finish.CODEC.parse(JsonOps.INSTANCE, oldJson).getOrThrow();
        assertFalse(legacy.hasRune(1));
        assertEquals(1, legacy.runeCount());
    }
}
