package com.morrow.glorymod.polish;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** docs/54-A：打磨状态/方向加成/递减/瑕疵消除/旧格式兼容。 */
class PolishStateTest {

    private static final ResourceLocation TPL = ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_blade");
    private static final ResourceLocation IRON = ResourceLocation.fromNamespaceAndPath("glory_forge", "iron");

    private static PartState part(String id, int mb) {
        return new PartState(id, "blade", TPL, "cube", 1000,
                List.of(new MaterialFill(IRON, mb, null, "ingot")),
                List.of(), TransformData.IDENTITY, false);
    }

    @Test
    void legacySinglePolishJsonDecodesToThreeWayBonusAndPolished() {
        var json = JsonParser.parseString("{\"qualityTier\":2,\"quality\":0.7,\"elapsedMs\":1800,\"gridSeed\":-42}");
        PolishState ps = PolishState.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(0.175f, ps.edge(), 1e-6f);
        assertEquals(0.175f, ps.dense(), 1e-6f);
        assertEquals(0.175f, ps.swift(), 1e-6f);
        assertEquals(0f, ps.lightness(), 1e-6f);
        assertEquals(1, ps.sessions());
        assertEquals(ps.total(), ps.cleared());
        assertTrue(ps.polished());
    }

    @Test
    void newStateRoundTripsThroughCodec() {
        PolishState ps = new PolishState(0.11f, 0.07f, 0.03f, 0.02f, 4, 2, 5, false);
        var json = PolishState.CODEC.encodeStart(JsonOps.INSTANCE, ps).getOrThrow();
        PolishState back = PolishState.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(ps, back);
        assertEquals(0.11f, back.bonus(PolishState.DIR_EDGE), 1e-6f);
        assertEquals(0.07f, back.bonus(PolishState.DIR_DENSE), 1e-6f);
        assertEquals(0.03f, back.bonus(PolishState.DIR_SWIFT), 1e-6f);
        assertEquals(0.02f, back.bonus(PolishState.DIR_LIGHT), 1e-6f);
        assertEquals(4, back.sessions());
        assertEquals(5, back.total());
        assertFalse(back.polished());
    }

    @Test
    void directionGainDiminishesAndCaps() {
        float g0 = PolishRules.directionGain(0f, 1f, 0.12f, 0.25f);
        assertEquals(0.12f, g0, 1e-6f);
        float g1 = PolishRules.directionGain(0.12f, 1f, 0.12f, 0.25f);
        assertEquals(0.12f * (1f - 0.12f / 0.25f), g1, 1e-6f);
        assertTrue(g1 < g0, "current bonus reduces next gain");
        // 品质缩放
        assertEquals(g0 * 0.5f, PolishRules.directionGain(0f, 0.5f, 0.12f, 0.25f), 1e-6f);
        // 到上限后不再增长
        assertEquals(0f, PolishRules.directionGain(0.25f, 1f, 0.12f, 0.25f), 1e-6f);
        // 接近上限时按剩余空间递减（0.12 × (1 − 0.23/0.25) = 0.0096）
        assertEquals(0.12f * (1f - 0.23f / 0.25f), PolishRules.directionGain(0.23f, 1f, 0.12f, 0.25f), 1e-6f);
        // 任何输入都不越过上限
        assertTrue(0.23f + PolishRules.directionGain(0.23f, 1f, 0.12f, 0.25f) <= 0.25f + 1e-6f);
    }

    @Test
    void spotsClearedScalesWithQuality() {
        assertEquals(3, PolishRules.spotsCleared(5, 1.0f));
        assertEquals(2, PolishRules.spotsCleared(5, 0.7f));
        assertEquals(1, PolishRules.spotsCleared(5, 0.2f));
        assertEquals(2, PolishRules.spotsCleared(2, 1.0f), "capped by remaining");
        assertEquals(0, PolishRules.spotsCleared(0, 1.0f));
    }

    @Test
    void unlimitedSessionsClearBlemishesThenKeepRaisingDirectionToCap() {
        PartState p = part("blade", 288);
        int total = Blemishes.total(p);
        assertTrue(total >= 3 && total <= 6, "blemish total in 3..6");
        PolishState s = null;
        int sessions = 0;
        // 完美品质：每次消 3 处、锋锐递增直至接近上限
        while (sessions < 50) {
            s = PolishRules.apply(p, s, PolishState.DIR_EDGE, 1.0f, 0.12f, 0.25f);
            sessions++;
            if (s.polished() && s.edge() >= 0.25f - 1e-4f) {
                break;
            }
        }
        assertTrue(s != null && s.polished());
        assertTrue(s.sessions() >= 2, "requires multiple sessions to clear blemishes");
        assertEquals(total, s.cleared());
        assertEquals(total, s.total());
        assertEquals(0.25f, s.edge(), 1e-3f);
        assertTrue(s.edge() <= 0.25f + 1e-6f);
        assertEquals(0f, s.dense(), 1e-6f);
        // 已清空后继续打磨仍然只加方向收益（不再产生瑕疵）
        PolishState next = PolishRules.apply(p, s, PolishState.DIR_LIGHT, 1.0f, 0.12f, 0.25f);
        assertEquals(s.cleared(), next.cleared());
        assertTrue(next.polished());
        assertTrue(next.lightness() > 0f);
        assertTrue(next.edge() == s.edge());
        assertTrue(next.sessions() == s.sessions() + 1);
    }

    @Test
    void blemishesAreDeterministicPerPart() {
        PartState a = part("blade", 288);
        PartState b = part("blade", 288);
        PartState c = part("blade", 432);
        PartState other = part("guard", 288);
        assertEquals(Blemishes.seed(a), Blemishes.seed(b));
        assertEquals(Blemishes.total(a), Blemishes.total(b));
        assertEquals(Blemishes.spots(a, 6), Blemishes.spots(b, 6));
        assertNotEquals(Blemishes.seed(a), Blemishes.seed(c));
        assertNotEquals(Blemishes.seed(a), Blemishes.seed(other));
        assertTrue(Blemishes.spots(a, 6).stream().allMatch(sp -> sp.face() >= 0 && sp.face() < 6 && sp.u() > 0f && sp.u() < 1f));
        // 未填材料不生成瑕疵
        PartState empty = new PartState("blade", "blade", TPL, "cube", 1000, List.of(), List.of(), TransformData.IDENTITY, false);
        assertEquals(0, Blemishes.total(empty));
        assertTrue(Blemishes.spots(empty, 6).isEmpty());
        // 打磨只增减 cleared，不改动部件原几何
        PartState polishedState = a.withPolish(PolishRules.apply(a, null, PolishState.DIR_EDGE, 1f, 0.12f, 0.25f));
        assertEquals(a.meshId(), polishedState.meshId());
        assertEquals(a.meshSize(), polishedState.meshSize());
        assertTrue(Blemishes.cleared(polishedState) >= 1);
    }

    @Test
    void partStatePolishFactorsOnlyAffectOwnAttribute() {
        PartState p = part("blade", 288).withPolish(new PolishState(0.10f, 0.20f, 0.30f, 0.15f, 3, 2, 5, false));
        assertEquals(1.10, p.polishFactor("attack"), 1e-6);
        assertEquals(1.20, p.polishFactor("durability"), 1e-6);
        assertEquals(1.30, p.polishFactor("attackSpeed"), 1e-6);
        assertEquals(0.85, p.weightPolishFactor(), 1e-6);
        assertFalse(p.polished(), "blemishes remain → not polished yet");
        PartState done = p.withPolish(new PolishState(0.10f, 0.20f, 0.30f, 0.15f, 3, 5, 5, true));
        assertTrue(done.polished());
    }

    @Test
    void toolStepsMatchBlemishKinds() {
        assertEquals(List.of(PolishTools.COARSE, PolishTools.FINE), toList(PolishTools.requiredSteps(Blemishes.OXIDE)));
        assertEquals(List.of(PolishTools.COARSE, PolishTools.FINE), toList(PolishTools.requiredSteps(Blemishes.SLAG)));
        assertEquals(List.of(PolishTools.COARSE, PolishTools.FINE), toList(PolishTools.requiredSteps(Blemishes.BURR)));
        assertEquals(List.of(PolishTools.PLANISH, PolishTools.FINE), toList(PolishTools.requiredSteps(Blemishes.DENT)));
        assertEquals(List.of(PolishTools.PLANISH, PolishTools.FINE), toList(PolishTools.requiredSteps(Blemishes.PIT)));
        assertEquals(List.of(PolishTools.FINE), toList(PolishTools.requiredSteps(Blemishes.SCRATCH)));
        assertEquals(PolishTools.COUNT, PolishTools.NAMES.length);
        assertEquals(PolishTools.COUNT, PolishTools.HINTS.length);
        assertEquals(PolishTools.COUNT, PolishTools.ITEMS.length);
        // 每种步骤消耗不同材料
        assertEquals(PolishTools.COUNT, java.util.Arrays.stream(PolishTools.ITEMS).distinct().count());
    }

    @Test
    void improveSpotsAreDeterministicAndFaceCountIndependentForKinds() {
        var a = PolishTools.improveSpots(12345L, 6, 3);
        var b = PolishTools.improveSpots(12345L, 6, 3);
        var c = PolishTools.improveSpots(12345L, 1, 3);
        assertEquals(3, a.size());
        assertEquals(a, b);
        for (int i = 0; i < 3; i++) {
            assertEquals(a.get(i).kind(), c.get(i).kind(), "kind sequence independent of faceCount");
            assertTrue(a.get(i).face() >= 0 && a.get(i).face() < 6);
        }
    }

    private static List<Integer> toList(int[] arr) {
        return java.util.Arrays.stream(arr).boxed().toList();
    }
}
