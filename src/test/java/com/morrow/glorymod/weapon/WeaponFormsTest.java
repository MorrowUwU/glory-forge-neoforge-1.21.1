package com.morrow.glorymod.weapon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.form.AttrInheritance;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** M6 形态表编解码与演示第二形态变换。 */
class WeaponFormsTest {

    private static final ResourceLocation SWORD = ResourceLocation.fromNamespaceAndPath("glory_forge", "sword");
    private static final ResourceLocation AXE = ResourceLocation.fromNamespaceAndPath("glory_forge", "axe");

    @Test
    void weaponFormsCodecRoundTrips() {
        WeaponForms original = new WeaponForms(
                List.of(
                        new WeaponForm(SWORD, "switch", Map.of("blade", TransformData.IDENTITY)),
                        new WeaponForm(AXE, "switch", Map.of("blade", new TransformData(
                                0f, 0.08f, 0f, 0f, 0f, 0.3007f, 0.9537f, 0.86f, 1.12f, 0.86f)))),
                1,
                Map.of("blade", Map.of("attack", 2.0, "durability", 262.5, "weight", 1.0)));

        JsonElement json = WeaponForms.CODEC.encodeStart(JsonOps.INSTANCE, original)
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                })
                .orElseThrow();
        WeaponForms decoded = WeaponForms.CODEC.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                })
                .orElseThrow();
        assertEquals(original, decoded);
        assertEquals(2, decoded.forms().size());
        assertEquals(AXE, decoded.currentForm().weaponType());
        assertEquals(0, decoded.withIndex(0).currentIndex());
    }

    @Test
    void emptyFormsSafeAndIndexClamped() {
        WeaponForms empty = new WeaponForms(List.of(), 5, Map.of());
        assertEquals(null, empty.currentForm());
        WeaponForms forms = new WeaponForms(List.of(new WeaponForm(SWORD, "switch", Map.of())), 99, Map.of());
        assertEquals(SWORD, forms.currentForm().weaponType());
    }

    @Test
    void alternateTransformIsValidAndCountsAsMoved() {
        TransformData base = TransformData.IDENTITY;
        TransformData alt = WeaponFactory.alternateTransform(base, 35f);
        assertTrue(TransformData.isValid(alt));
        assertTrue(AttrInheritance.isMoved(base, alt, 0.02));
        assertFalse(AttrInheritance.isMoved(base, base, 0.02));
        // 原始部件变换不被修改
        assertEquals(TransformData.IDENTITY, base);
        // 缩放保持合法正值
        assertTrue(alt.sx() > 0f && alt.sy() > 0f && alt.sz() > 0f);
        assertEquals(1.12f, alt.sy(), 1e-5f);
    }

    @Test
    void basePartTransformsStaysOriginalEvenWhenProgressPartsOverwrittenBySwitchCommit() {
        TransformData gripBase = new TransformData(0f, -0.3f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
        TransformData bladeBase = new TransformData(0f, 0.4f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
        List<com.morrow.glorymod.part.PartState> baseParts = List.of(
                makePart("grip", gripBase), makePart("blade", bladeBase));

        TransformData gripForm1 = new TransformData(0.1f, -0.3f, 0f, 0f, 0.2f, 0f, 0.98f, 1f, 1f, 1f);
        TransformData bladeForm1 = new TransformData(0f, 0.9f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
        Map<String, TransformData> f1Map = Map.of("grip", gripForm1, "blade", bladeForm1);
        WeaponForms forms = new WeaponForms(List.of(
                new WeaponForm(SWORD, "switch", Map.of("grip", gripBase, "blade", bladeBase)),
                new WeaponForm(SWORD, "switch", f1Map)), 1, Map.of());

        // 模拟 FormService.apply：提交后 ASSEMBLY_PROGRESS.parts 的 transform 被替换为形态 1 的目标变换
        List<com.morrow.glorymod.part.PartState> overwrittenParts = baseParts.stream()
                .map(p -> p.withTransform(f1Map.get(p.partId()))).toList();

        Map<String, TransformData> baseMap = forms.basePartTransforms(overwrittenParts);
        assertEquals(gripBase, baseMap.get("grip"), "提交覆盖后 grip 基础姿态仍是形态 0 原值");
        assertEquals(bladeBase, baseMap.get("blade"), "提交覆盖后 blade 基础姿态仍是形态 0 原值");
        assertEquals(Map.of("grip", gripBase, "blade", bladeBase), forms.withIndex(0).basePartTransforms(overwrittenParts));
    }

    @Test
    void targetTransformsFromAnimationPicksMaxTickKeyNotLastArrayElement() {
        TransformData base = new TransformData(0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
        // 故意乱序：数组最后一个元素是 tick=5，最大 tick 是 20
        String animJson = "{\"tracks\":[{\"part\":\"blade\",\"keys\":["
                + "{\"tick\":20,\"pos\":[0,1.5,0],\"rot\":[0,0,0,1],\"scale\":[1,1,1]},"
                + "{\"tick\":5,\"pos\":[0,0.2,0],\"rot\":[0,0,0,1],\"scale\":[1,1,1]}"
                + "]}]}";
        com.google.gson.JsonObject anim = com.google.gson.JsonParser.parseString(animJson).getAsJsonObject();
        Map<String, TransformData> baseMap = Map.of("blade", base);
        Map<String, TransformData> out = WeaponFactory.targetTransformsFromAnimation(anim, baseMap, 35f);
        assertEquals(1.5f, out.get("blade").py(), 1e-5f, "目标变换必须取最大 tick=20 的关键帧，与工作台预览一致");
        assertEquals(com.morrow.glorymod.form.FormAnimSupport.target(anim, "blade", base), out.get("blade"));
    }

    private static com.morrow.glorymod.part.PartState makePart(String id, TransformData tf) {
        return new com.morrow.glorymod.part.PartState(id, id, SWORD, "mesh_" + id, 144, List.of(), List.of(),
                tf, false, null, List.of(0.1f, 0.3f, 0.1f), List.of());
    }
}
