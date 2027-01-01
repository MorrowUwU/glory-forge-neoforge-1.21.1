package com.morrow.glorymod.weapon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.blueprint.BlueprintFormRef;
import com.morrow.glorymod.blueprint.BlueprintManifest;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.form.FormRules;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartConfig;
import com.morrow.glorymod.part.PartLink;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** docs/60 M5：双持形态数据结构、校验、攻击距离只取右手组、攻速/追击参数。 */
class DualWieldTest {

    private static final ResourceLocation SWORD = id("glory_forge:sword");
    private static final ResourceLocation IRON = id("glory_forge:iron");
    private static final ResourceLocation TPL_BLADE = id("glory_forge:standard_blade");
    private static final ResourceLocation TPL_SHEATH = id("glory_forge:standard_sheath");
    private static final ResourceLocation TPL_GUARD = id("glory_forge:standard_guard");

    private static ResourceLocation id(String s) {
        return ResourceLocation.parse(s);
    }

    @BeforeEach
    void setup() {
        MaterialDef iron = new MaterialDef("铁", Map.of("ingot", 144, "block", 1296),
                Map.of("ingot", id("minecraft:iron_ingot"), "block", id("minecraft:iron_block")),
                Map.of("attack", 2.0, "durability", 250.0), List.of(), false, Optional.empty(),
                List.of(1f, 1f, 1f, 1f), List.of("metal"), MaterialDef.MiningSpec.DEFAULT,
                new MaterialDef.AttributeBasis(288, Map.of("attack", 2.0, "durability", 250.0)), 7.87);
        GloryData.setMaterials(Map.of(IRON, iron));
        GloryData.setPartTemplates(Map.of(
                TPL_BLADE, new PartTemplateDef("Standard Blade", "blade", false, List.of(288, 432),
                        List.of(0.16f, 0.9f, 0.06f), List.of("base", "tip"), List.of(), List.of("metal"),
                        Map.of("attack", 0.1), 1.0),
                TPL_SHEATH, new PartTemplateDef("Standard Sheath", "sheath", false, List.of(288, 432),
                        List.of(0.10f, 0.85f, 0.06f), List.of("top", "bottom"), List.of(), List.of("metal"),
                        Map.of(), 1.0),
                TPL_GUARD, new PartTemplateDef("Standard Guard", "guard", false, List.of(288, 432),
                        List.of(0.30f, 0.10f, 0.10f), List.of("left", "right"), List.of(), List.of("metal"),
                        Map.of(), 1.0)));
        GloryData.setWeaponTypes(Map.of(
                SWORD, new WeaponTypeDef("Sword", List.of("blade", "guard", "grip", "pommel"),
                        Map.of("attack", 1.0, "attackSpeed", -2.4), List.of("sword_dig", "sword_sweep"),
                        null, false, 1.0f)));
        GloryData.setWeaponBases(Map.of());
        GloryData.setSamples(Map.of());
    }

    private static TransformData at(float x, float y, float z) {
        return new TransformData(x, y, z, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
    }

    private static PartState part(String id, String slot, ResourceLocation tpl, TransformData tf, List<PartLink> links) {
        return new PartState(id, slot, tpl, "meshes/" + id + ".json", 288,
                List.of(new MaterialFill(IRON, 288, null, "ingot")), links, tf, false, null,
                List.of(0.2f, 1.0f, 0.1f), List.of(), PartConfig.DEFAULT);
    }

    @Test
    void dualCodecRoundTripsAndOldReferenceDefaultsToSingle() {
        TransformData pose = new TransformData(0.1f, -0.2f, 0.3f, 0f, 0f, 0.3826834f, 0.9238795f, 1f, 1f, 1f);
        DualWield dual = new DualWield(List.of("left_blade", "left_grip"), "left_grip", pose);
        var json = DualWield.CODEC.encodeStart(JsonOps.INSTANCE, dual).result().orElseThrow();
        DualWield back = DualWield.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow();
        assertEquals(dual, back);
        assertEquals(List.of("left_blade", "left_grip"), back.offhandParts());
        assertEquals("left_grip", back.offhandAnchorPartId());
        assertEquals(pose.px(), back.offhandPoseOffset().px(), 1e-6f);

        // 旧 3 参 BlueprintFormRef（无 dual 字段）→ dual 为空 Optional
        BlueprintFormRef old = new BlueprintFormRef(id("glory_forge:form_1"), SWORD, Optional.empty());
        assertTrue(old.dual().isEmpty());
        JsonObject refJson = BlueprintFormRef.CODEC.encodeStart(JsonOps.INSTANCE, old).result().orElseThrow().getAsJsonObject();
        assertFalse(refJson.has("dual"));
        BlueprintFormRef parsed = BlueprintFormRef.CODEC.parse(JsonOps.INSTANCE, refJson).result().orElseThrow();
        assertTrue(parsed.dual().isEmpty());

        // 带 dual 的引用往返
        BlueprintFormRef withDual = new BlueprintFormRef(id("glory_forge:form_1"), SWORD, Optional.empty(), Optional.of(dual));
        var refJson2 = BlueprintFormRef.CODEC.encodeStart(JsonOps.INSTANCE, withDual).result().orElseThrow();
        assertEquals(dual, BlueprintFormRef.CODEC.parse(JsonOps.INSTANCE, refJson2).result().orElseThrow().dual().orElseThrow());

        // WeaponForm 旧 3 参构造单持；4 参往返保留 dual
        WeaponForm wfOld = new WeaponForm(SWORD, "switch", Map.of("blade", TransformData.IDENTITY));
        assertTrue(wfOld.dual().isEmpty());
        WeaponForm wfDual = new WeaponForm(SWORD, "switch", Map.of("blade", TransformData.IDENTITY), Optional.of(dual));
        var wfJson = WeaponForm.CODEC.encodeStart(JsonOps.INSTANCE, wfDual).result().orElseThrow();
        assertEquals(Optional.of(dual), WeaponForm.CODEC.parse(JsonOps.INSTANCE, wfJson).result().orElseThrow().dual());
        // 旧 JSON 无 dual 字段
        JsonObject wfObj = wfJson.getAsJsonObject();
        wfObj.remove("dual");
        assertTrue(WeaponForm.CODEC.parse(JsonOps.INSTANCE, wfObj).result().orElseThrow().dual().isEmpty());
    }

    @Test
    void validationRejectsIllegalGroups() {
        List<String> all = List.of("a", "b", "c", "d");
        assertNull(DualWield.of(List.of("c", "d"), "c", TransformData.IDENTITY).validate(all), "合法分组");
        assertEquals("empty_offhand", new DualWield(List.of(), "c", TransformData.IDENTITY).validate(all));
        assertEquals("no_main_hand", new DualWield(List.of("a", "b", "c", "d"), "a", TransformData.IDENTITY).validate(all),
                "全部部件归左手则右手组为空");
        assertTrue(new DualWield(List.of("c", "ghost"), "c", TransformData.IDENTITY).validate(all).startsWith("unknown_part"));
        assertEquals("anchor_not_in_offhand", new DualWield(List.of("c", "d"), "a", TransformData.IDENTITY).validate(all),
                "锚点必须属于左手组");
        assertEquals("no_main_hand", new DualWield(List.of("a", "b", "c", "d"), "a", TransformData.IDENTITY).validate(all));
        // 非法姿态在构造时回退为单位姿态（仍为合法双持）
        assertNull(new DualWield(List.of("c"), "c",
                new TransformData(0, 0, 0, 0, 0, 0, 0, 1, 1, 1)).validate(all));
        // of() 对非法组合直接返回 null
        assertNull(DualWield.of(List.of("c"), "a", TransformData.IDENTITY));
        assertNull(DualWield.of(List.of(), "c", TransformData.IDENTITY));

        // BlueprintEdits.withFormDual 拒绝非法分组；合法时写入并保留其它字段
        Blueprint bp = BlueprintEdits.createEmpty(id("glory_forge:dual_bp"), "双持测试", SWORD);
        BlueprintFormRef baseRef = bp.manifest().forms().get(0);
        assertTrue(BlueprintEdits.withFormDual(bp, baseRef.formId(),
                new DualWield(List.of("ghost"), "ghost", TransformData.IDENTITY)).isEmpty());
        DualWield ok = DualWield.of(List.of("blade"), "blade", TransformData.IDENTITY);
        assertNotNull(ok, "空部件蓝图里 blade 不存在，下面的 withFormDual 应拒绝");
        assertTrue(BlueprintEdits.withFormDual(bp, baseRef.formId(), ok).isEmpty(),
                "蓝图没有该部件时应拒绝");
    }

    @Test
    void withFormDualWorksForExistingParts() {
        Blueprint bp = addTwoParts();
        ResourceLocation formId = bp.manifest().forms().get(0).formId();
        // 两部件时左手组只能取一个且不能占满
        assertTrue(BlueprintEdits.withFormDual(bp, formId,
                new DualWield(List.of("p_right", "p_left"), "p_left", TransformData.IDENTITY)).isEmpty());
        DualWield dual = DualWield.of(List.of("p_left"), "p_left", TransformData.IDENTITY);
        Blueprint updated = BlueprintEdits.withFormDual(bp, formId, dual).orElseThrow();
        assertEquals(dual, updated.manifest().forms().get(0).dual().orElseThrow());
        assertEquals(1, updated.manifest().forms().get(0).dual().get().offhandParts().size());
        // 清除
        Blueprint cleared = BlueprintEdits.withFormDual(updated, formId, null).orElseThrow();
        assertTrue(cleared.manifest().forms().get(0).dual().isEmpty());
        // 改回后保留 dual 于其它重建路径（setPrimaryWeaponType 等）
        Blueprint again = BlueprintEdits.withFormDual(bp, formId, dual).orElseThrow();
        Blueprint retyped = BlueprintEdits.setPrimaryWeaponType(again, SWORD).orElseThrow();
        assertEquals(dual, retyped.manifest().forms().get(0).dual().orElseThrow());
    }

    private static Blueprint addTwoParts() {
        Blueprint bp = BlueprintEdits.createEmpty(id("glory_forge:dual_parts_bp"), "双持两部件", SWORD);
        bp = BlueprintEdits.addPart(bp, "p_right", "blade", TPL_BLADE, 288, Optional.empty(),
                new float[]{0.2f, 1.0f, 0.1f}, Optional.empty()).orElseThrow();
        bp = BlueprintEdits.addPart(bp, "p_left", "guard", TPL_GUARD, 288, Optional.empty(),
                new float[]{0.3f, 0.2f, 0.1f}, Optional.empty()).orElseThrow();
        return bp;
    }

    @Test
    void reachUsesRightHandGroupOnlyAndIgnoresLeftAnchor() {
        PartState right = part("right_blade", "blade", TPL_BLADE, at(0f, 0f, 0f), List.of());
        PartState left = part("left_long", "blade", TPL_BLADE, at(6f, 0f, 0f), List.of());
        Map<String, TransformData> tf = Map.of("right_blade", at(0f, 0f, 0f), "left_long", at(6f, 0f, 0f));
        java.util.function.Function<PartState, PartMeshData> mesh = p -> "left_long".equals(p.partId())
                ? PartMeshData.cube(0.2f, 5.0f, 0.1f, "a")
                : PartMeshData.cube(0.2f, 2.0f, 0.1f, "a");
        double onlyRight = WeaponReach.computeReach(List.of(right), Map.of("right_blade", at(0f, 0f, 0f)),
                "right_blade", mesh);
        double whole = WeaponReach.computeReach(List.of(right, left), tf, "right_blade", mesh);
        DualWield dual = new DualWield(List.of("left_long"), "left_long", TransformData.IDENTITY);
        double dualReach = WeaponReach.computeReach(List.of(right, left), tf, "right_blade", mesh, dual.offhandSet());
        assertEquals(onlyRight, dualReach, 1e-9, "双持攻击距离只按右手组计算");
        assertTrue(whole > onlyRight + 1.0, "单持整把测量时左手大部件会被计入");
        // 主锚点意外声明为左手组部件时，忽略并回退到右手组候选
        double fallback = WeaponReach.computeReach(List.of(right, left), tf, "left_long", mesh, dual.offhandSet());
        assertEquals(onlyRight, fallback, 1e-9);
        assertEquals("right_blade", WeaponReach.resolveAnchorId(List.of(right, left), "left_long", dual.offhandSet()));
        assertEquals(List.of(right), dual.rightParts(List.of(right, left)));
        assertEquals(List.of(left), dual.leftParts(List.of(right, left)));
    }

    @Test
    void dualFormulaireRulesDefaultAndClamp() {
        FormRules.Params p = FormRules.Params.DEFAULT;
        assertEquals(0.20, p.dualSpeedBonus(), 1e-9);
        assertEquals(0.35, p.dualSecondStrike(), 1e-9);
        // 旧 4 参构造保持默认双持参数
        FormRules.Params legacy = new FormRules.Params(0.5, 0.7, 0.1, 0.3);
        assertEquals(0.20, legacy.dualSpeedBonus(), 1e-9);
        assertEquals(0.35, legacy.dualSecondStrike(), 1e-9);
        // 6 参越界夹紧
        FormRules.Params clamped = new FormRules.Params(0.6, 0.8, 0.2, 0.4, 9.0, -3.0);
        assertEquals(4.0, clamped.dualSpeedBonus(), 1e-9);
        assertEquals(0.0, clamped.dualSecondStrike(), 1e-9);
        FormRules.Params low = new FormRules.Params(0.6, 0.8, 0.2, 0.4, -9.0, 9.0);
        assertEquals(-1.0, low.dualSpeedBonus(), 1e-9);
        assertEquals(2.0, low.dualSecondStrike(), 1e-9);
    }

    @Test
    void weaponFactoryPassesDualIntoWeaponForms() {
        PartState p = part("p_left", "blade", TPL_BLADE, TransformData.IDENTITY, List.of());
        WeaponStats stats = new WeaponStats(Map.of("attack", 3.0, "durability", 250.0), List.of(), SWORD, 1.0f);
        DualWield dual = new DualWield(List.of("p_left"), "p_left", TransformData.IDENTITY);
        BlueprintManifest m = new BlueprintManifest(1, id("glory_forge:factory_dual"), "工厂双持", "",
                SWORD, List.of(new BlueprintFormRef(id("glory_forge:form_0"), SWORD, Optional.empty(), Optional.of(dual))),
                Map.of("blade", TPL_BLADE), List.of(), List.of("part_1"), "", List.of(), Optional.empty());
        // 注意：BlueprintFormRef 主构造参数顺序 (formId, weaponType, switchAnimation, dual)
        Blueprint bp = new Blueprint(m, List.of(), Map.of(), Map.of());
        WeaponForms forms = WeaponFactory.buildBlueprintForms(stats, List.of(p), bp, 1.0);
        assertTrue(forms.forms().get(0).dual().isPresent(), "工厂构建形态表应透传 dual");
        assertEquals(dual, forms.forms().get(0).dual().get());
    }
}
