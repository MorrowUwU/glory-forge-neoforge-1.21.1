package com.morrow.glorymod.craft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** 复杂度（顶点+面数+部件/填充组）→ 锤数/摆速/窗口；追加锤单独计分叠加超 1.0 品质（上限 maxQuality）。 */
class ComplexityAndOverchargeTest {

    @Test
    void itemComplexityUsesVerticesAndFacesWithCubeBaseline() {
        assertEquals(1, Complexity.itemComplexity(8, 6), "8 顶点 6 面方块 = 1");
        assertEquals(1, Complexity.itemComplexity(0, 0), "空网格按 1（下限）");
        assertEquals(4, Complexity.itemComplexity(32, 24), "顶点 4 倍、面数 4 倍 → 0.5×4 + 0.5×4 = 4");
        assertEquals(2, Complexity.itemComplexity(8, 18), "面数多但顶点少：0.5×1 + 0.5×3 = 2");
        assertEquals(8, Complexity.itemComplexity(512, 1024), "单件复杂度封顶 8");
    }

    @Test
    void weaponComplexityDrivesBaseHits() {
        Rules r = new Rules();
        // 4 件标准方块（每件 1 填充组）：C=4，C_eff = 4 + 0.5×3 = 5.5
        var cubes = List.of(new Complexity.Part(8, 6, 1), new Complexity.Part(8, 6, 1),
                new Complexity.Part(8, 6, 1), new Complexity.Part(8, 6, 1));
        var ci = Complexity.info(cubes, r.baseHits, r.complexityPerHit, r.partsPerHit, r.maxBaseHits);
        assertEquals(5.5, ci.complexity(), 1e-9);
        assertEquals(6, ci.baseHits(), "原位 4 部件方块剑仍为 6 锤（2 + ceil(5.5/4) + ceil(4/3)）");

        // 4 件 32 顶点 24 面（每件复杂度 4）：C=16，C_eff = 16 + 1.5 = 17.5 → 2 + 5 + 2 = 9 锤
        var complex = List.of(new Complexity.Part(32, 24, 1), new Complexity.Part(32, 24, 1),
                new Complexity.Part(32, 24, 1), new Complexity.Part(32, 24, 1));
        var ci2 = Complexity.info(complex, r.baseHits, r.complexityPerHit, r.partsPerHit, r.maxBaseHits);
        assertEquals(17.5, ci2.complexity(), 1e-9);
        assertEquals(9, ci2.baseHits(), "复杂网格更多锤");
        assertTrue(ci2.baseHits() > ci.baseHits());

        // 单件方块：C_eff=1 → 2 + ceil(1/4)=1 + ceil(1/3)=1 = 4 锤
        var single = Complexity.info(List.of(new Complexity.Part(8, 6, 1)), r.baseHits, r.complexityPerHit, r.partsPerHit, r.maxBaseHits);
        assertEquals(4, single.baseHits());

        // 同部位多层材料（fills=3）：额外组 G=2 → C_eff = 2 + 0.5 + 0.25×2 = 3.0；P+G=4 → 2 + 1 + 2 = 5
        var layered = List.of(new Complexity.Part(8, 6, 3), new Complexity.Part(8, 6, 1));
        var ci3 = Complexity.info(layered, r.baseHits, r.complexityPerHit, r.partsPerHit, r.maxBaseHits);
        assertEquals(3.0, ci3.complexity(), 1e-9);
        assertEquals(2, ci3.extraFillGroups());
        assertEquals(5, ci3.baseHits());

        // 封顶：大量复杂部件不超过 maxBaseHits
        var many = new java.util.ArrayList<Complexity.Part>();
        for (int i = 0; i < 10; i++) many.add(new Complexity.Part(64, 128, 2));
        assertEquals(r.maxBaseHits, Complexity.info(many, r.baseHits, r.complexityPerHit, r.partsPerHit, r.maxBaseHits).baseHits());
    }

    @Test
    void complexityNarrowsWindowAndSpeedsUpPendulum() {
        Rules r = new Rules();
        Trial simple = new Trial("forge", "blade", "", 0, 0, 0, 7L, 4, 0, 0.0, 1, false, r);
        Trial complex = new Trial("forge", "blade", "", 0, 0, 0, 7L, 9, 0, 17.5, 1, false, r);
        assertEquals(r.periodMs - r.periodPerLevel, simple.period(r), "无复杂度时摆锤周期 = periodMs − 等级修正");
        assertEquals(r.periodMs - r.periodPerLevel - Math.round(17.5 * r.complexityPeriodMs), complex.period(r),
                "复杂度缩短摆锤周期（−C_eff × complexityPeriodMs）");
        assertTrue(complex.period(r) < simple.period(r));
        assertEquals(1.0 / (1.0 + Math.max(0, r.hardnessFactor)), simple.window(r), 1e-6, "无复杂度时窗口仅受等级影响");
        assertEquals(1.0 / (1.0 + Math.max(0, r.hardnessFactor) + 17.5 * r.complexityWindowFactor),
                complex.window(r), 1e-6, "复杂度收窄判定窗口");
        assertTrue(complex.window(r) < simple.window(r));
        // 周期不低于下限
        Trial huge = new Trial("forge", "blade", "", 2, 0, 0, 7L, 9, 0, 10000.0, 16, false, r);
        assertEquals(r.minPeriodMs, huge.period(r));
    }

    private static void strike(Trial t, Rules r, boolean perfect) {
        int ms = t.time + 200;
        if (perfect) {
            while (Math.abs(t.swing(ms, r)) > 0.01) {
                ms++;
            }
        } else {
            while (Math.abs(t.swing(ms, r)) < 0.98) {
                ms++;
            }
        }
        assertTrue(t.accept(0, ms, r), "strike accepted: " + t.feedback);
        assertEquals(perfect, "完美".equals(t.feedback), "feedback=" + t.feedback);
    }

    @Test
    void extraHammersAddOverchargeAboveOneAndCapAtMaxQuality() {
        Rules r = new Rules();
        // 极限难度 4 基础锤全完美 = 1.0；追加 1 组（2 锤）全完美 +0.5 → 1.5（maxQuality 封顶）
        Trial t = new Trial("forge", "blade", "", 2, 0, 0, 7L, 4, 1, 0.0, 1, false, r);
        assertEquals(6, t.hits, "4 基础 + 1 组×2 追加");
        for (int i = 0; i < 4; i++) strike(t, r, true);
        for (int i = 0; i < 2; i++) strike(t, r, true);
        assertTrue(t.done);
        assertEquals(1.5f, t.quality(r), 1e-6f, "超过 1.0 并由 maxQuality 封顶");

        // 普通难度上限 0.7，但追加锤可以把品质抬过 1.0：0.7 + 0.5 = 1.2
        Trial normal = new Trial("forge", "blade", "", 0, 0, 0, 7L, 4, 1, 0.0, 1, false, r);
        for (int i = 0; i < 6; i++) strike(normal, r, true);
        assertEquals(1.2f, normal.quality(r), 1e-6f, "基础 0.7（普通上限）+ 追加完美 0.5");

        // 追加良好：每锤 +0.65×0.25=0.1625，2 锤 +0.325
        Trial good = new Trial("forge", "blade", "", 0, 0, 0, 7L, 4, 1, 0.0, 1, false, r);
        for (int i = 0; i < 4; i++) strike(good, r, true);
        for (int i = 0; i < 2; i++) {
            int ms = good.time + 200;
            // 良好：|swing|/window 介于 perfect 与 good 之间
            double lo = r.perfect * good.window(r) + 0.01;
            double hi = r.good * good.window(r) - 0.01;
            while (Math.abs(good.swing(ms, r)) < lo || Math.abs(good.swing(ms, r)) > hi) {
                ms++;
            }
            assertTrue(good.accept(0, ms, r), "good strike accepted");
            assertEquals("良好", good.feedback);
        }
        assertEquals(0.7f + 2 * r.goodScore * r.overchargePerHit, good.quality(r), 1e-5f);

        // 追加失误不给也不扣：基础保持 1.0
        Trial miss = new Trial("forge", "blade", "", 2, 0, 0, 7L, 4, 1, 0.0, 1, false, r);
        for (int i = 0; i < 4; i++) strike(miss, r, true);
        for (int i = 0; i < 2; i++) strike(miss, r, false);
        assertEquals(1.0f, miss.quality(r), 1e-6f, "追加失误不叠加超品质也不扣基础品质");

        // 基础锤失误仍按平均分拉低基础，追加完美再加成：基础 (3×1 + 0.05)/4 = 0.7625，+0.5 = 1.2625
        Trial baseMiss = new Trial("forge", "blade", "", 2, 0, 0, 7L, 4, 1, 0.0, 1, false, r);
        strike(baseMiss, r, true);
        strike(baseMiss, r, false);
        strike(baseMiss, r, true);
        strike(baseMiss, r, true);
        strike(baseMiss, r, true);
        strike(baseMiss, r, true);
        assertTrue(baseMiss.done);
        assertEquals(0.7625f + 0.5f, baseMiss.quality(r), 1e-5f);
        assertNotEquals(1.0f, baseMiss.quality(r));

        // 2 组追加全完美：1.0 + 1.0 → 被 maxQuality(1.5) 封顶
        Trial two = new Trial("forge", "blade", "", 2, 0, 0, 7L, 4, 2, 0.0, 1, false, r);
        assertEquals(8, two.hits);
        for (int i = 0; i < 8; i++) strike(two, r, true);
        assertEquals(1.5f, two.quality(r), 1e-6f, "多组追加也不超过 maxQuality");
    }

    @Test
    void noExtraHammersNeverExceedsDifficultyCap() {
        Rules r = new Rules();
        Trial t = new Trial("forge", "blade", "", 0, 0, 0, 7L, 4, 0, 0.0, 1, false, r);
        assertEquals(4, t.hits);
        for (int i = 0; i < 4; i++) strike(t, r, true);
        assertTrue(t.done);
        assertEquals(0.7f, t.quality(r), 1e-6f, "无追加锤普通难度仍封顶 0.70");
        // 非锻造品质仍封顶各自难度上限
        Trial shut = new Trial("rune", "blade", "", 2, 0, 0, 7L, 2, 1, false, r);
        assertTrue(shut.quality(r) <= 1.0f);
    }

    @Test
    void extraFormsCostVirtualFormMechanisms() {
        Rules r = new Rules();
        var cubes = List.of(new Complexity.Part(8, 6, 1), new Complexity.Part(8, 6, 1));
        var b0 = Complexity.info(cubes, 0, r.baseHits, r.complexityPerHit, r.partsPerHit, r.maxBaseHits);
        var b1 = Complexity.info(cubes, 1, r.baseHits, r.complexityPerHit, r.partsPerHit, r.maxBaseHits);
        var b2 = Complexity.info(cubes, 2, r.baseHits, r.complexityPerHit, r.partsPerHit, r.maxBaseHits);
        // 两件方块：C_eff = 2 + 0.5 = 2.5；每个额外形态折算 +2.0 复杂度与 +0.5 虚拟部件相邻项
        assertEquals(2.5, b0.complexity(), 1e-9);
        assertEquals(5.0, b1.complexity(), 1e-9);
        assertEquals(7.5, b2.complexity(), 1e-9);
        assertEquals(0, b0.extraForms());
        assertEquals(1, b1.extraForms());
        assertEquals(2, b2.extraForms());
        assertEquals(2, b1.parts(), "parts 仍记录真实部件数，额外形态只作为虚拟机构计入复杂度与锤数");
        assertEquals(b0.baseHits() + 1, b1.baseHits(), "多一个形态至少多一锤");
        assertEquals(b0.baseHits() + 2, b2.baseHits());
        // 旧无形态签名等价于 extraForms=0
        var legacy = Complexity.info(cubes, r.baseHits, r.complexityPerHit, r.partsPerHit, r.maxBaseHits);
        assertEquals(b0.baseHits(), legacy.baseHits());
        assertEquals(b0.complexity(), legacy.complexity(), 1e-9);
    }
}
