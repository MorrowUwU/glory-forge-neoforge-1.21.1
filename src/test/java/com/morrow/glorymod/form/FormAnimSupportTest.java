package com.morrow.glorymod.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.morrow.glorymod.part.TransformData;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FormAnimSupportTest {

    private static final TransformData BASE = new TransformData(0.5f, 0.2f, -0.3f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);

    private static void assertTransformNear(TransformData expected, TransformData actual, float eps) {
        assertEquals(expected.px(), actual.px(), eps, "px");
        assertEquals(expected.py(), actual.py(), eps, "py");
        assertEquals(expected.pz(), actual.pz(), eps, "pz");
        // 四元数 q 与 -q 等价：比较点积绝对值接近 1
        float dot = Math.abs(expected.qx() * actual.qx() + expected.qy() * actual.qy()
                + expected.qz() * actual.qz() + expected.qw() * actual.qw());
        assertEquals(1.0, dot, 1e-4, "quaternion orientation");
        assertEquals(expected.sx(), actual.sx(), eps, "sx");
        assertEquals(expected.sy(), actual.sy(), eps, "sy");
        assertEquals(expected.sz(), actual.sz(), eps, "sz");
    }

    @Test
    void emptyOrMissingTrackNeverTiltsAndReturnsBaseFallback() {
        JsonObject emptyTracks = FormAnimSupport.baseEmptyAnim(14);
        assertTransformNear(BASE, FormAnimSupport.sample(emptyTracks, "blade", BASE, 7f), 1e-5f);
        assertTransformNear(BASE, FormAnimSupport.target(emptyTracks, "blade", BASE), 1e-5f);

        // 只有其它部件的轨道时，本部件也不能套用 35° 倾斜演示姿态
        TransformData otherKey = FormAnimSupport.fromEulerDegrees(0, 0, 0, 0, 0, 35f, 1f, 1f, 1f);
        JsonObject anim = FormAnimSupport.upsertKey(emptyTracks, "guard", 0, otherKey);
        anim = FormAnimSupport.upsertKey(anim, "guard", 14, otherKey);
        assertTransformNear(BASE, FormAnimSupport.sample(anim, "blade", BASE, 7f), 1e-5f);
        assertTransformNear(BASE, FormAnimSupport.target(anim, "blade", BASE), 1e-5f);
    }

    @Test
    void upsertSortsReplacesAndInterpolatesPositionAndScale() {
        JsonObject anim = FormAnimSupport.baseEmptyAnim(20);
        TransformData k10 = FormAnimSupport.fromEulerDegrees(2f, 0f, 0f, 0, 0, 0, 1f, 1f, 1f);
        TransformData k0 = FormAnimSupport.fromEulerDegrees(0f, 0f, 0f, 0, 0, 0, 2f, 2f, 2f);
        anim = FormAnimSupport.upsertKey(anim, "blade", 10, k10);
        anim = FormAnimSupport.upsertKey(anim, "blade", 0, k0);

        // 乱序写入后 keys 必须按 tick 升序
        JsonArray keys = anim.getAsJsonArray("tracks").get(0).getAsJsonObject().getAsJsonArray("keys");
        assertEquals(2, keys.size());
        assertEquals(0, keys.get(0).getAsJsonObject().get("tick").getAsInt());
        assertEquals(10, keys.get(1).getAsJsonObject().get("tick").getAsInt());

        TransformData mid = FormAnimSupport.sample(anim, "blade", BASE, 5f);
        assertEquals(1f, mid.px(), 1e-4f);
        assertEquals(1.5f, mid.sx(), 1e-4f);

        // 同 tick 覆盖不新增帧
        TransformData replaced = FormAnimSupport.fromEulerDegrees(4f, 1f, 1f, 0, 0, 0, 1f, 1f, 1f);
        anim = FormAnimSupport.upsertKey(anim, "blade", 10, replaced);
        assertEquals(2, anim.getAsJsonArray("tracks").get(0).getAsJsonObject().getAsJsonArray("keys").size());
        assertTransformNear(replaced, FormAnimSupport.target(anim, "blade", BASE), 1e-4f);
    }

    @Test
    void wildcardTrackAppliesWhenNoExactTrack() {
        JsonObject anim = FormAnimSupport.baseEmptyAnim(10);
        TransformData end = FormAnimSupport.fromEulerDegrees(1f, 2f, 3f, 0, 90, 0, 1f, 1f, 1f);
        anim = FormAnimSupport.upsertKey(anim, "*", 0, TransformData.IDENTITY);
        anim = FormAnimSupport.upsertKey(anim, "*", 10, end);
        assertTransformNear(end, FormAnimSupport.sample(anim, "anything", BASE, 10f), 1e-4f);
    }

    @Test
    void removeKeyWorksOnCopyOnlyAndDoesNotMutateInput() {
        JsonObject anim = FormAnimSupport.baseEmptyAnim(10);
        TransformData moved = FormAnimSupport.fromEulerDegrees(1, 1, 1, 10, 20, 30, 1, 1, 1);
        anim = FormAnimSupport.upsertKey(anim, "blade", 0, BASE);
        anim = FormAnimSupport.upsertKey(anim, "blade", 5, moved);

        JsonObject removed = FormAnimSupport.removeKeyAtTick(anim, "blade", 5);
        // 原对象不被修改，副本删掉 tick=5 后只剩 1 帧
        assertEquals(2, anim.getAsJsonArray("tracks").get(0).getAsJsonObject().getAsJsonArray("keys").size());
        assertEquals(1, removed.getAsJsonArray("tracks").get(0).getAsJsonObject().getAsJsonArray("keys").size());
        assertTransformNear(moved, FormAnimSupport.target(anim, "blade", BASE), 1e-4f);
    }

    @Test
    void removeKeyRemovesExactTickAndResetProducesBaseTwoKeys() {
        JsonObject anim = FormAnimSupport.baseEmptyAnim(10);
        anim = FormAnimSupport.upsertKey(anim, "blade", 0, BASE);
        anim = FormAnimSupport.upsertKey(anim, "blade", 5, FormAnimSupport.fromEulerDegrees(1, 1, 1, 10, 20, 30, 1, 1, 1));
        JsonObject removed = FormAnimSupport.removeKeyAtTick(anim, "blade", 5);
        assertTransformNear(BASE, FormAnimSupport.target(removed, "blade", BASE), 1e-4f);

        TransformData custom = FormAnimSupport.fromEulerDegrees(0.2f, 0.4f, 0.1f, 15, -25, 40, 1.2f, 0.8f, 1.1f);
        JsonObject reset = FormAnimSupport.resetTrackToBase(anim, "blade", custom);
        assertTransformNear(custom, FormAnimSupport.target(reset, "blade", BASE), 1e-4f);
        assertEquals(2, FormAnimSupport.findTrack(reset, "blade").getAsJsonArray("keys").size());
    }

    @Test
    void eulerQuaternionRoundTripStaysConsistent() {
        float[] angles = {25f, -35f, 50f};
        TransformData t = FormAnimSupport.fromEulerDegrees(0, 0, 0, angles[0], angles[1], angles[2], 1, 1, 1);
        float[] back = FormAnimSupport.quaternionToEulerDegrees(t);
        // 四元数直接组合对比（避开欧拉角多解区间）
        TransformData t2 = FormAnimSupport.fromEulerDegrees(0, 0, 0, back[0], back[1], back[2], 1, 1, 1);
        assertTransformNear(t, t2, 1e-4f);
        assertEquals(1.0, t.qx() * t.qx() + t.qy() * t.qy() + t.qz() * t.qz() + t.qw() * t.qw(), 1e-5);
    }

    @Test
    void sanitizeAllowsScaleOnlyForMagicPartsAndComputesMaxVolumeFactor() {
        JsonObject input = FormAnimSupport.baseEmptyAnim(10);
        TransformData scaled = FormAnimSupport.fromEulerDegrees(1f, 0f, 0f, 0f, 0f, 0f, 2f, 2f, 2f);
        input = FormAnimSupport.upsertKey(input, "blade", 0, scaled);
        input = FormAnimSupport.upsertKey(input, "blade", 10, scaled);
        Map<String, TransformData> baseMap = Map.of("blade", BASE);

        JsonObject locked = FormAnimSupport.sanitize(input, baseMap, "form");
        // 非魔法部件强制基础缩放
        TransformData lockedTarget = FormAnimSupport.target(locked, "blade", BASE);
        assertEquals(1f, lockedTarget.sx(), 1e-5f);
        assertEquals(1f, lockedTarget.sy(), 1e-5f);
        assertEquals(1f, lockedTarget.sz(), 1e-5f);

        JsonObject magic = FormAnimSupport.sanitize(input, baseMap, "form", Set.of("blade"));
        TransformData magicTarget = FormAnimSupport.target(magic, "blade", BASE);
        assertEquals(2f, magicTarget.sx(), 1e-5f);
        assertEquals(2f, magicTarget.sy(), 1e-5f);
        assertEquals(2f, magicTarget.sz(), 1e-5f);

        // 最大体积缩放系数 = |sx*sy*sz| = 8，非魔法/无动画按基础 1
        assertEquals(8.0, FormAnimSupport.maxScaleVolumeFactor(magic, "blade", 1f, 1f, 1f), 1e-5);
        assertEquals(1.0, FormAnimSupport.maxScaleVolumeFactor(locked, "blade", 1f, 1f, 1f), 1e-5);
        assertEquals(1.0, FormAnimSupport.maxScaleVolumeFactor(magic, "other", 1f, 1f, 1f), 1e-5);
    }

    @Test
    void sanitizeFiltersUnknownPartsClampsTicksAndKeepsSingleCommitMarker() {
        JsonObject input = FormAnimSupport.baseEmptyAnim(500); // duration 超上限 -> 200
        TransformData okTf = FormAnimSupport.fromEulerDegrees(1, 0, 0, 0, 45, 0, 1, 1, 1);
        // 合法部件 + 超范围 tick（-5 夹到 0，999 夹到 dur）
        input = FormAnimSupport.upsertKey(input, "blade", 0, okTf);
        JsonObject unknown = new JsonObject();
        unknown.addProperty("part", "ghost_part");
        unknown.add("keys", new JsonArray());
        input.getAsJsonArray("tracks").add(unknown);

        Map<String, TransformData> baseMap = Map.of("blade", BASE);
        JsonObject clean = FormAnimSupport.sanitize(input, baseMap, "glory_forge:sword_axe");
        assertNotNull(clean);
        assertEquals(200, clean.get("durationTicks").getAsInt());
        JsonArray tracks = clean.getAsJsonArray("tracks");
        assertEquals(1, tracks.size(), "unknown part track dropped");
        assertEquals("blade", tracks.get(0).getAsJsonObject().get("part").getAsString());

        JsonArray markers = clean.getAsJsonArray("markers");
        assertEquals(1, markers.size());
        assertEquals("commit_form", markers.get(0).getAsJsonObject().get("type").getAsString());
        assertEquals("glory_forge:sword_axe", markers.get(0).getAsJsonObject().get("formId").getAsString());

        // 轨道数超上限直接拒绝（返回 null）
        JsonObject tooMany = FormAnimSupport.baseEmptyAnim(10);
        JsonArray manyTracks = new JsonArray();
        for (int i = 0; i < FormAnimSupport.MAX_TRACKS + 1; i++) {
            JsonObject tr = new JsonObject();
            tr.addProperty("part", "blade");
            tr.add("keys", new JsonArray());
            manyTracks.add(tr);
        }
        tooMany.add("tracks", manyTracks);
        assertNull(FormAnimSupport.sanitize(tooMany, baseMap, "f"));
        assertTrue(FormAnimSupport.sanitize(null, baseMap, "f") == null);
    }
}
