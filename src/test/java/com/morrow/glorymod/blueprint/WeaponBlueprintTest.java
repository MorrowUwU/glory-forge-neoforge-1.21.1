package com.morrow.glorymod.blueprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.material.AttributeResolver;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.weapon.AssemblyProgress;
import com.morrow.glorymod.weapon.PresetWeapons;
import com.morrow.glorymod.weapon.WeaponFactory;
import com.morrow.glorymod.weapon.WeaponForms;
import com.morrow.glorymod.weapon.WeaponMeshes;
import com.morrow.glorymod.weapon.WeaponStats;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** docs/60 M1：武器拓本（成品武器组件 → 蓝图）与内置样本。 */
class WeaponBlueprintTest {

    private static final ResourceLocation SWORD = id("glory_forge:sword");
    private static final ResourceLocation AXE = id("glory_forge:axe");
    private static final ResourceLocation IRON = id("glory_forge:iron");
    private static final ResourceLocation TPL_BLADE = id("glory_forge:standard_blade");
    private static final ResourceLocation TPL_GRIP = id("glory_forge:standard_grip");
    private static final ResourceLocation SAMPLE = id("glory_forge:starter_sword");

    private static ResourceLocation id(String s) {
        return ResourceLocation.parse(s);
    }

    @BeforeEach
    void setup() {
        GloryData.setMaterials(Map.of(
                IRON, new MaterialDef("Iron", Map.of("ingot", 144, "block", 1000), Map.of(), Map.of(), List.of(), false,
                        Optional.empty(), List.of(1f, 1f, 1f, 1f), List.of("metal"))));
        GloryData.setPartTemplates(Map.of(
                TPL_BLADE, new PartTemplateDef("Standard Blade", "blade", false, List.of(288, 432, 576),
                        List.of(0.16f, 0.9f, 0.06f), List.of("base", "tip"), List.of(IRON), List.of("metal")),
                TPL_GRIP, new PartTemplateDef("Standard Grip", "grip", false, List.of(288, 432),
                        List.of(0.08f, 0.3f, 0.08f), List.of("top", "bottom"), List.of(), List.of("metal", "wood"))));
        GloryData.setWeaponTypes(Map.of(
                SWORD, new WeaponTypeDef("Sword", List.of("blade", "guard", "grip", "pommel"),
                        Map.of("attack", 3.0, "attackSpeed", -1.0), List.of(), null, false, 1.0f),
                AXE, new WeaponTypeDef("Axe", List.of("axe_head", "grip"), Map.of(), List.of(), null, false, 1.0f)));
    }

    /** 与内置样本一致的入门剑蓝图：刃/握柄各填 288mb 铁。 */
    private static Blueprint sampleBlueprint() {
        Blueprint bp = BlueprintEdits.createStarter(SAMPLE, "入门剑", SWORD);
        List<PartEntry> entries = new ArrayList<>();
        for (PartEntry e : bp.parts()) {
            BlueprintPart p = e.part();
            List<BlueprintFill> fills = "blade".equals(p.slot()) || "grip".equals(p.slot())
                    ? List.of(new BlueprintFill(IRON, 288, Optional.empty(), Optional.of("ingot")))
                    : List.of();
            entries.add(new PartEntry(e.path(), p.withFills(fills)));
        }
        return new Blueprint(bp.manifest(), entries, bp.meshes(), bp.animations());
    }

    private static WeaponMeshes meshesOf(Blueprint bp, List<PartState> parts) {
        return WeaponMeshes.fromBlueprint(bp, parts, "grip", GloryData::material);
    }

    @Test
    void weaponConvertsToBlueprintAndRoundTrips() throws Exception {
        Blueprint bp = sampleBlueprint();
        List<PartState> parts = BlueprintEdits.toPartStates(bp, List.of());
        WeaponStats stats = AttributeResolver.resolve(parts, SWORD, 0.9f).stats();
        WeaponForms forms = WeaponFactory.buildBlueprintForms(stats, parts, bp);
        WeaponMeshes wm = meshesOf(bp, parts);
        assertNotNull(wm);
        AssemblyProgress progress = new AssemblyProgress(Optional.of(SAMPLE), SWORD, parts, 0);

        WeaponBlueprint.Result result = WeaponBlueprint.fromWeaponData(wm, progress, forms, "", "测试剑胚", "relic_test", "Tester");
        assertTrue(result.ok(), () -> "error=" + result.error());
        Blueprint converted = result.blueprint();

        assertEquals("测试剑胚", converted.manifest().name());
        assertEquals("Tester", converted.manifest().author());
        assertEquals(id("glory_forge:relic_test"), converted.manifest().id());
        assertEquals(SWORD, converted.manifest().primaryWeaponType());
        assertEquals(2, converted.parts().size());
        assertEquals(2, converted.meshes().size());
        assertEquals(1, converted.manifest().forms().size());
        assertEquals(SWORD, converted.manifest().forms().get(0).weaponType());

        BlueprintPart blade = converted.partById("blade").orElseThrow();
        assertEquals("blade", blade.slot());
        assertEquals(TPL_BLADE, blade.template());
        assertEquals("meshes/blade.json", blade.mesh());
        assertEquals(288, blade.budgetMb());
        assertEquals(1, blade.fills().size());
        assertEquals(IRON, blade.fills().get(0).material());
        assertEquals(288, blade.fills().get(0).volumeMb());
        assertEquals(Optional.of("ingot"), blade.fills().get(0).form());
        // 端口按模板重建，链接保留（blade.base ↔ grip.top）
        assertTrue(blade.ports().stream().anyMatch(p -> p.id().equals("base")));
        assertTrue(blade.links().stream().anyMatch(l -> l.port().equals("base") && l.to().equals("grip")));

        // 会话内嵌 JSON 往返 + 校验
        String json = BlueprintIO.toJsonString(converted);
        Blueprint back = BlueprintIO.fromJsonString(json).orElseThrow(() -> new AssertionError("roundtrip failed"));
        assertEquals(converted.partIds(), back.partIds());
        assertTrue(BlueprintValidator.validate(back).ok());

        // 导入会话得到空精修部件（不继承打磨/铭文/宝石）
        List<PartState> fresh = BlueprintEdits.freshPartStatesForImport(back);
        for (PartState ps : fresh) {
            assertNull(ps.polish());
            assertTrue(ps.gems().isEmpty());
            assertFalse(ps.finish().hasRune(0));
            assertFalse(ps.finish().hasRune(1));
            assertTrue(ps.fills().isEmpty());
        }
    }

    @Test
    void multipleFormsGetGeneratedSwitchAnimations() throws Exception {
        Blueprint bp = BlueprintEdits.addForm(sampleBlueprint(), id("glory_forge:form_axe"), AXE).orElseThrow();
        List<PartState> parts = BlueprintEdits.toPartStates(bp, List.of());
        WeaponStats stats = AttributeResolver.resolve(parts, SWORD, 1.0f).stats();
        WeaponForms forms = WeaponFactory.buildBlueprintForms(stats, parts, bp);
        assertEquals(2, forms.forms().size());
        WeaponMeshes wm = meshesOf(bp, parts);
        AssemblyProgress progress = new AssemblyProgress(Optional.of(SAMPLE), SWORD, parts, 0);

        WeaponBlueprint.Result result = WeaponBlueprint.fromWeaponData(wm, progress, forms, "", "双形态", "relic_forms", "Tester");
        assertTrue(result.ok(), () -> "error=" + result.error());
        Blueprint converted = result.blueprint();
        assertEquals(2, converted.manifest().forms().size());
        assertEquals(SWORD, converted.manifest().forms().get(0).weaponType());
        assertEquals(AXE, converted.manifest().forms().get(1).weaponType());
        assertTrue(converted.manifest().forms().get(0).switchAnimation().isEmpty(), "主形态不需要切换动画");
        String animPath = converted.manifest().forms().get(1).switchAnimation().orElseThrow();
        assertEquals("animations/switch_form_1.json", animPath);
        assertTrue(converted.animations().containsKey(animPath));
        assertEquals(2, converted.animations().get(animPath).getAsJsonArray("tracks").size());
        assertTrue(BlueprintValidator.validate(converted).ok());
        assertTrue(BlueprintIO.fromJsonString(BlueprintIO.toJsonString(converted)).isPresent());
        // 转换后的蓝图再次驱动形态生成：第二形态目标变换与源形态一致
        WeaponForms rebuilt = WeaponFactory.buildBlueprintForms(stats, parts, converted);
        assertEquals(2, rebuilt.forms().size());
        assertEquals(forms.forms().get(1).weaponType(), rebuilt.forms().get(1).weaponType());
    }

    @Test
    void rejectsMissingOrInvalidWeaponData() {
        Blueprint bp = sampleBlueprint();
        List<PartState> parts = BlueprintEdits.toPartStates(bp, List.of());
        WeaponStats stats = AttributeResolver.resolve(parts, SWORD, 1.0f).stats();
        WeaponForms forms = WeaponFactory.buildBlueprintForms(stats, parts, bp);
        WeaponMeshes wm = meshesOf(bp, parts);
        AssemblyProgress progress = new AssemblyProgress(Optional.of(SAMPLE), SWORD, parts, 0);

        assertEquals("no_mesh_data", WeaponBlueprint.fromWeaponData(null, progress, forms, "", "x", "a", "b").error());
        assertEquals("no_mesh_data", WeaponBlueprint.fromWeaponData(
                new WeaponMeshes(Map.of(), Map.of(), "grip"), progress, forms, "", "x", "a", "b").error());
        assertEquals("no_parts", WeaponBlueprint.fromWeaponData(wm,
                new AssemblyProgress(Optional.of(SAMPLE), SWORD, List.of(), 0), forms, "", "x", "a", "b").error());
        assertEquals("missing_mesh", WeaponBlueprint.fromWeaponData(
                new WeaponMeshes(Map.of("meshes/other.json", "{}"), Map.of(), "grip"), progress, forms, "", "x", "a", "b").error());
        // 非法部件 id
        PartState bad = new PartState("bad id!", "blade", TPL_BLADE, "meshes/blade.json", 288,
                List.of(new MaterialFill(IRON, 288, null, "ingot")), List.of(),
                com.morrow.glorymod.part.TransformData.IDENTITY, false);
        assertEquals("invalid_part", WeaponBlueprint.fromWeaponData(wm,
                new AssemblyProgress(Optional.of(SAMPLE), SWORD, List.of(bad), 0), forms, "", "x", "a", "b").error());
    }

    @Test
    void bundledStarterSampleIsValidAndUsable() throws Exception {
        String raw;
        try (InputStream in = WeaponBlueprintTest.class.getResourceAsStream(
                "/data/glory_forge/glory/samples/starter_sword.json")) {
            assertNotNull(in, "bundled sample resource missing");
            raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Blueprint bp = BlueprintIO.fromJsonString(raw).orElseThrow(() -> new AssertionError("invalid sample json"));
        assertEquals(SAMPLE, bp.manifest().id());
        assertEquals(SWORD, bp.manifest().primaryWeaponType());
        assertTrue(bp.parts().size() >= 2);
        for (PartEntry e : bp.parts()) {
            assertFalse(e.part().fills().isEmpty(), "sample part should carry recorded material fills: " + e.part().id());
        }
        BlueprintValidator.Result vr = BlueprintValidator.validate(bp);
        assertTrue(vr.ok(), () -> "issues=" + vr.issues());
        // 样本能结算出属性（作为预设武器基础）
        List<PartState> parts = BlueprintEdits.toPartStates(bp, List.of());
        AttributeResolver.Result resolved = AttributeResolver.resolve(parts, SWORD, 1.0f);
        assertTrue(resolved.ok(), () -> "errors=" + resolved.errors());
        assertTrue(resolved.stats().attribute("attack", 0.0) > 0.0);

        // 样本加载进 GloryData 后 PresetWeapons 能枚举并解析
        GloryData.setSamples(Map.of(SAMPLE, raw));
        assertTrue(PresetWeapons.ids().contains(SAMPLE));
        assertTrue(PresetWeapons.blueprint(SAMPLE).isPresent());
        assertTrue(PresetWeapons.blueprint(id("glory_forge:missing")).isEmpty());
        // 多形态样本的蓝图 JSON 也能被样本加载链识别（跳过缺失样本）
        assertEquals(1, PresetWeapons.ids().size());
    }
}
