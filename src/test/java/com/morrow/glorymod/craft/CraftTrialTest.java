package com.morrow.glorymod.craft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.part.Finish;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.polish.PolishState;
import java.util.Arrays;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 工艺小游戏确定性规则与部件能力倍率（完整度 / 打磨加成 / 减重）回归。 */
class CraftTrialTest {

    private static void check(boolean ok, String message) {
        assertTrue(ok, message);
    }

    private static void move(Trial t, int dir, Rules r) {
        check(t.accept(dir, t.time + 150, r), "rune step should be accepted: " + t.feedback);
    }

    /** 按最短主路走完迷宫（经由每段的宽绕行通道）。 */
    private static void walk(Trial t, Rules r, boolean shortcut) {
        for (int row = 0; row < t.rows; row++) {
            int dir = row % 2 == 0 ? 1 : 3;
            int sign = row % 2 == 0 ? 1 : -1;
            for (int col = 0; col < 12; col++) {
                if (!shortcut && t.grid[t.position + sign] == 2) {
                    move(t, 2, r);
                    move(t, 2, r);
                    move(t, dir, r);
                    move(t, dir, r);
                    move(t, 0, r);
                    move(t, 0, r);
                    col++;
                } else {
                    move(t, dir, r);
                }
            }
            check(t.next == row + 1, "node lit in order");
            if (row + 1 < t.rows) {
                for (int i = 0; i < 4; i++) {
                    move(t, 2, r);
                }
            }
        }
        check(t.done && t.errors == 0 && t.quality(r) == r.caps[t.difficulty], "clean run caps quality");
    }

    private static Trial trial(String game, int d, long seed, Rules r) {
        return new Trial(game, "blade", "", d, 12, 0, seed, 10, (int) (seed % 17), false, r);
    }

    @Test
    void deterministicAcrossAllDifficultiesAndSeeds() {
        Rules r = new Rules();
        for (int d = 0; d < 3; d++) {
            for (int seed = 0; seed < 256; seed++) {
                Trial a = trial("rune", d, seed, r);
                Trial b = trial("rune", d, seed, r);
                check(Arrays.equals(a.grid, b.grid), "same seed -> same maze");
                walk(a, r, false);
                walk(b, r, true);

                Trial hammer = trial("forge", d, seed, r);
                for (int i = 0; i < 10; i++) {
                    int ms = hammer.time + 200;
                    while (Math.abs(hammer.swing(ms, r)) > 0.01) {
                        ms++;
                    }
                    check(hammer.accept(0, ms, r), "hammer strike accepted");
                }
                check(hammer.done && hammer.quality(r) == r.caps[d], "10 clean strikes reach cap");
                assertFalse(hammer.accept(0, hammer.time + 400, r), "done trial rejects extra input");

                Trial polish = trial("polish", d, seed, r);
                int[] kinds = {com.morrow.glorymod.polish.Blemishes.OXIDE, com.morrow.glorymod.polish.Blemishes.DENT,
                        com.morrow.glorymod.polish.Blemishes.SCRATCH};
                polish.initPolish(0, kinds);
                int pms = 200;
                for (int i = 0; i < kinds.length; i++) {
                    for (int tool : com.morrow.glorymod.polish.PolishTools.requiredSteps(kinds[i])) {
                        pms += 120;
                        check(polish.acceptPolish(tool, i, pms, r), "polish tool step accepted");
                    }
                }
                check(polish.polishPhase == 1, "after spots fixed goes to oiling");
                pms += 120;
                check(polish.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL, -1, pms, r), "oil stroke accepted");
                check(polish.polishPhase == 1, "brush stroke alone does not advance oiling");
                pms += 120;
                check(polish.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL, -2, pms, r), "oil completion advances to wiping");
                check(polish.polishPhase == 2, "wiping phase");
                pms += 120;
                check(polish.acceptPolish(com.morrow.glorymod.polish.PolishTools.CLOTH, -1, pms, r), "cloth stroke accepted");
                pms += 120;
                check(polish.acceptPolish(com.morrow.glorymod.polish.PolishTools.CLOTH, -3, pms, r), "cloth completion finishes");
                check(polish.done && polish.quality(r) >= r.polishQualityMin && polish.quality(r) <= 1f,
                        "clean polish completes with seeded random quality in range");
                assertFalse(polish.acceptPolish(com.morrow.glorymod.polish.PolishTools.COARSE, 0, pms + 200, r),
                        "done polish rejects extra input");
            }
        }
    }

    @Test
    void polishMistakesDoNotPenalizeAndQualityIsSeededGaussian() {
        Rules r = new Rules();
        Trial p = trial("polish", 1, 7, r);
        p.initPolish(0, new int[]{com.morrow.glorymod.polish.Blemishes.OXIDE});
        check(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.PLANISH, 0, 200, r), "wrong tool accepted as feedback");
        check(p.errors == 0 && p.pStage[0] == 0, "wrong tool does not progress and is not counted as error");
        check(!p.lastStepValid, "wrong tool is not a valid step (no material consumed)");
        check(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL, -1, 400, r), "oil before clean rejected as feedback");
        check(p.errors == 0 && p.polishPhase == 0, "oil blocked until spots clean");
        check(!p.lastStepValid, "wrong phase is not a valid step");
        int ms = 600;
        for (int tool : com.morrow.glorymod.polish.PolishTools.requiredSteps(com.morrow.glorymod.polish.Blemishes.OXIDE)) {
            check(p.acceptPolish(tool, 0, ms, r), "correct tool accepted");
            check(p.lastStepValid, "correct step is valid");
            ms += 120;
        }
        check(p.polishPhase == 1, "spot cleaned");
        check(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL, -2, ms, r), "oil completion accepted");
        ms += 120;
        check(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.CLOTH, -3, ms, r), "cloth completion accepted");
        check(p.done, "polish finishes");
        float q = p.quality(r);
        check(q >= r.polishQualityMin && q <= 1f, "quality in range: " + q);
        // 同种子确定性：重复生成/查询结果一致
        Trial again = trial("polish", 1, 7, r);
        again.initPolish(0, new int[]{com.morrow.glorymod.polish.Blemishes.OXIDE});
        check(Math.abs(again.polishQuality(r) - q) < 1e-6f, "same seed -> same random quality");
        // 抛光粉（charm=1）抬高分布均值：同种子不降低品质，多次种子平均更高
        Trial plain = trial("polish", 1, 12345, r);
        plain.initPolish(1, new int[0], 0);
        Trial powder = trial("polish", 1, 12345, r);
        powder.initPolish(1, new int[0], 1);
        check(powder.polishQuality(r) >= plain.polishQuality(r), "powder never lowers same-seed quality");
        double sum0 = 0, sum1 = 0;
        int n = 64;
        for (int i = 0; i < n; i++) {
            Trial a = trial("polish", 1, 1000 + i, r);
            a.initPolish(1, new int[0], 0);
            Trial b = trial("polish", 1, 1000 + i, r);
            b.initPolish(1, new int[0], 1);
            sum0 += a.polishQuality(r);
            sum1 += b.polishQuality(r);
        }
        check(sum1 / n > sum0 / n + 0.05, "powder raises average quality: " + (sum0 / n) + " -> " + (sum1 / n));
        // 提升打磨（mode=1）没有修瑕疵步骤，直接从上油开始；品质同样随机（不再固定为 1）
        Trial up = trial("polish", 1, 9, r);
        up.initPolish(1, new int[0]);
        check(up.polishPhase == 1 && up.pKind.length == 0 && up.polishSpotsLeft() == 0, "improve polish starts at oiling");
        float upQ = up.quality(r);
        check(upQ >= r.polishQualityMin && upQ <= 1f, "improve mode uses random quality too: " + upQ);
        check(up.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL, -2, 200, r) && up.polishPhase == 2, "improve oil advance");
        check(up.lastStepValid, "oil completion consumes and advances");
        check(up.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL, -1, 250, r), "wrong tool in improve is ignored without error");
        check(up.errors == 0 && up.polishPhase == 2 && !up.lastStepValid, "improve wrong tool: no error, no consumption");
        check(up.acceptPolish(com.morrow.glorymod.polish.PolishTools.CLOTH, -3, 350, r) && up.done, "improve cloth finishes");

        Trial wrong = trial("rune", 2, 12, r);
        move(wrong, 0, r);
        check(wrong.errors == 1 && wrong.position == 0, "wall bump counts error and keeps position");
    }

    @Test
    void gemHasNoMazeTrialButRuneKeepsIt() {
        Rules r = new Rules();
        Trial gem = new Trial("gem", "blade", "minecraft:quartz", 0, 0, 0, 7L, 1, 1, false, r);
        assertNull(gem.grid, "gem no longer builds a maze grid");
        assertFalse(gem.accept(0, 100, r), "gem rejects maze movement input");
        Trial rune = new Trial("rune", "blade", "", 0, 0, 0, 7L, 10, 1, false, r);
        assertTrue(rune.grid != null && rune.grid.length > 0, "rune still builds its maze");
    }

    @Test
    void powerCombinesIntegrityAndPolishBonus() {
        Rules rules = Rules.get();
        assertEquals(1.0, PartState.powerOf(Finish.NEW, null), 1e-6);

        Finish worn = Finish.NEW.update(0.5f, 1, true, true);
        assertEquals(Math.pow(0.5, rules.integrityExponent), PartState.powerOf(worn, null), 1e-6);

        // docs/54-A：打磨改为四方向独立加成（锋锐→攻击、致密→耐久、迅捷→攻速、轻化→重量），
        // 能力倍率 = 完整度^exp × (1+对应方向加成)
        PolishState ps = new PolishState(0.12f, 0.06f, 0.03f, 0.05f, 2, 4, 4, true);
        assertEquals(1.0 + 0.12, PartState.powerOf(Finish.NEW, ps), 1e-6);
        assertEquals(Math.pow(0.5, rules.integrityExponent) * 1.12, PartState.powerOf(worn, ps), 1e-6);
        // docs/54：耐久不随完整度下降（修复不再越修越脆），仅受致密方向加成
        assertEquals(1.06, PartState.powerOf(Finish.NEW, ps, "durability"), 1e-6);
        assertEquals(1.06, PartState.powerOf(worn, ps, "durability"), 1e-6);
        assertEquals(1.03, PartState.powerOf(Finish.NEW, ps, "attackSpeed"), 1e-6);
        PartState withPolish = new PartState("blade", "blade",
                ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_blade"), "cube", 1000,
                List.of(), List.of(), TransformData.IDENTITY, false).withPolish(ps);
        assertEquals(0.95, withPolish.weightPolishFactor(), 1e-6);
        assertEquals(1.0, withPolish.integrityPower() * withPolish.polishFactor("attack") - 0.12, 1e-6);

        // 减重属性影响重量：lightness 由 Finish 提供
        Finish light = new Finish(1f, 0, "风羽", "", 2, 0.3f, 0.9f, 22, true, true);
        assertEquals(0.3f, light.lightness(), 1e-6f);
    }

    @Test
    void singleStepScratchSpotCompletesImmediately() {
        Rules r = new Rules();
        Trial p = trial("polish", 0, 3, r);
        p.initPolish(0, new int[]{com.morrow.glorymod.polish.Blemishes.SCRATCH});
        assertEquals(1, p.polishRequiredSteps(0), "scratch needs exactly one fine step");
        assertEquals(1, p.polishSpotsLeft());
        assertTrue(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.FINE, 0, 200, r), "fine tool accepted");
        assertEquals(1, p.pStage[0]);
        assertTrue(p.polishSpotDone(0), "single-step spot is done once its only step is complete");
        assertEquals(0, p.polishSpotsLeft(), "no spot should remain visible/clickable after completion");
        assertEquals(1, p.polishPhase, "cleaning all spots moves straight to oiling");
    }
}
