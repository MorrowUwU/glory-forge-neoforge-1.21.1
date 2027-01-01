package com.morrow.glorymod.blueprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponBaseDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.material.AttributeResolver;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.workbench.WorkbenchSession;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * docs/60 M2（修订）：剑胚规则 —— 组装阶段选择、底料以虚拟 fills 注入结算、工艺系数只乘材料派生项。
 */
class WeaponBaseRulesTest {

    private static final ResourceLocation SWORD = id("glory_forge:sword");
    private static final ResourceLocation AXE = id("glory_forge:axe");
    private static final ResourceLocation IRON = id("glory_forge:iron");
    private static final ResourceLocation OAK = id("glory_forge:oak_log");
    private static final ResourceLocation TPL_BLADE = id("glory_forge:standard_blade");
    private static final ResourceLocation TPL_GRIP = id("glory_forge:standard_grip");
    private static final ResourceLocation FINE = id("glory_forge:fine_sword");
    private static final ResourceLocation REFINED = id("glory_forge:refined_sword");
    private static final ResourceLocation ROUGH = id("glory_forge:rough_sword");
    private static final ResourceLocation SAMPLE = id("glory_forge:starter_sword");

    private static ResourceLocation id(String s) {
        return ResourceLocation.parse(s);
    }

    private static MaterialDef basisIron() {
        return new MaterialDef("铁", Map.of("ingot", 144, "block", 1000),
                Map.of("ingot", id("minecraft:iron_ingot"), "block", id("minecraft:iron_block")),
                Map.of("attack", 2.0, "durability", 250.0), List.of(), false, Optional.empty(),
                List.of(1f, 1f, 1f, 1f), List.of("metal"), MaterialDef.MiningSpec.DEFAULT,
                new MaterialDef.AttributeBasis(288, Map.of("attack", 2.0, "durability", 250.0)), 7.87);
    }

    private static MaterialDef legacyOak() {
        return new MaterialDef("橡木", Map.of("log", 1000),
                Map.of("log", id("minecraft:oak_log")),
                Map.of("attack", 2.0, "durability", 250.0, "weight", 1.0),
                List.of(), false, Optional.empty(), List.of(1f, 1f, 1f, 1f), List.of("wood"),
                MaterialDef.MiningSpec.DEFAULT, MaterialDef.AttributeBasis.DEFAULT, 0.0);
    }

    @BeforeEach
    void setup() {
        GloryData.setMaterials(Map.of(IRON, basisIron(), OAK, legacyOak()));
        GloryData.setPartTemplates(Map.of(
                TPL_BLADE, new PartTemplateDef("Standard Blade", "blade", false, List.of(288, 432, 576),
                        List.of(0.16f, 0.9f, 0.06f), List.of("base", "tip"), List.of(IRON), List.of("metal")),
                TPL_GRIP, new PartTemplateDef("Standard Grip", "grip", false, List.of(288, 432),
                        List.of(0.08f, 0.3f, 0.08f), List.of("top", "bottom"), List.of(), List.of("metal", "wood"))));
        GloryData.setWeaponTypes(Map.of(
                SWORD, new WeaponTypeDef("Sword", List.of("blade", "guard", "grip", "pommel"),
                        Map.of("attack", 1.0, "attackSpeed", -2.4), List.of("sword_dig", "sword_sweep"),
                        null, false, 1.0f),
                AXE, new WeaponTypeDef("Axe", List.of("axe_head", "grip"), Map.of(), List.of(), null, false, 1.0f)));
        Map<ResourceLocation, WeaponBaseDef> bases = new LinkedHashMap<>();
        bases.put(ROUGH, new WeaponBaseDef("粗胚", 0, SWORD, 1.00, 0, List.of(), "", ""));
        bases.put(FINE, new WeaponBaseDef("良胚", 1, SWORD, 1.04, 200,
                List.of(new WeaponBaseDef.BaseFill(IRON, 400)), "", "自带铁底料"));
        bases.put(REFINED, new WeaponBaseDef("精胚", 2, SWORD, 1.08, 300,
                List.of(new WeaponBaseDef.BaseFill(IRON, 600)), "", ""));
        bases.put(id("glory_forge:superb_sword"), new WeaponBaseDef("宝胚", 3, SWORD, 1.12, 400,
                List.of(new WeaponBaseDef.BaseFill(IRON, 800)), "", ""));
        bases.put(id("glory_forge:fine_axe"), new WeaponBaseDef("斧胚", 1, AXE, 1.05, 100,
                List.of(new WeaponBaseDef.BaseFill(IRON, 300)), "", ""));
        GloryData.setWeaponBases(Map.copyOf(bases));
        GloryData.setSamples(Map.of());
    }

    private static PartState part(String id, String slot, ResourceLocation material, int mb) {
        return new PartState(id, slot, TPL_BLADE, "meshes/" + id + ".json", 288,
                material == null ? List.of() : List.of(new MaterialFill(material, mb, null, "ingot")),
                List.of(), TransformData.IDENTITY, false);
    }

    @Test
    void efficiencyClampsAndFiltersBasesByWeaponType() {
        assertEquals(1.0, WeaponBaseRules.clampEfficiency(0.5), 1e-9);
        assertEquals(1.15, WeaponBaseRules.clampEfficiency(9.0), 1e-9);
        assertEquals(1.0, WeaponBaseRules.clampEfficiency(Double.NaN), 1e-9);
        assertEquals(1.08, WeaponBaseRules.clampEfficiency(1.08), 1e-9);

        List<Map.Entry<ResourceLocation, WeaponBaseDef>> swordBases = WeaponBaseRules.availableFor(SWORD);
        assertEquals(4, swordBases.size(), "四档剑胚");
        assertEquals(ROUGH, swordBases.get(0).getKey(), "按 tier 排序：粗胚在最前");
        assertEquals(id("glory_forge:superb_sword"), swordBases.get(3).getKey());
        assertEquals(1, WeaponBaseRules.availableFor(AXE).size(), "只返回类型匹配的剑胚");
        assertTrue(WeaponBaseRules.availableFor(id("glory_forge:bow")).isEmpty());
        assertTrue(WeaponBaseRules.matchesType(GloryData.weaponBase(FINE), SWORD));
        assertFalse(WeaponBaseRules.matchesType(GloryData.weaponBase(FINE), AXE));

        // 产物快照（WEAPON_BASE 组件用）
        BlueprintBase snap = WeaponBaseRules.snapshot(FINE, GloryData.weaponBase(FINE));
        assertNotNull(snap);
        assertEquals("glory_forge:fine_sword", snap.id());
        assertEquals("良胚", snap.name());
        assertEquals(1.04, snap.efficiency(), 1e-9);
        assertEquals(1, snap.baseFills().size());
        assertEquals(IRON, snap.baseFills().get(0).material());
        assertEquals(400, snap.baseFills().get(0).volumeMb());
        assertNull(WeaponBaseRules.snapshot(FINE, null));

        // 快照 Codec 往返
        var json = BlueprintBase.CODEC.encodeStart(JsonOps.INSTANCE, snap).result().orElseThrow();
        BlueprintBase back = BlueprintBase.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow();
        assertEquals(snap, back);

        // 组装阶段选择解析
        assertNotNull(WeaponBaseRules.resolveSelected(Optional.of(FINE), SWORD));
        assertNull(WeaponBaseRules.resolveSelected(Optional.of(FINE), AXE), "类型不符返回 null");
        assertNull(WeaponBaseRules.resolveSelected(Optional.of(id("glory_forge:nope")), SWORD));
        assertNull(WeaponBaseRules.resolveSelected(Optional.empty(), SWORD));
        assertNull(WeaponBaseRules.resolveSelected(null, SWORD));
    }

    @Test
    void withBaseFillsAddsVirtualFillsAndRaisesBudgetWithoutTouchingSessionParts() {
        List<PartState> parts = List.of(
                part("blade", "blade", IRON, 100),
                part("grip", "grip", IRON, 200));
        WeaponBaseDef refined = GloryData.weaponBase(REFINED);
        List<PartState> eff = WeaponBaseRules.withBaseFills(parts, refined, SWORD);
        PartState blade = eff.get(0);
        PartState grip = eff.get(1);
        // 刃：自选 100 铁 + 底料 600 铁；预算 = max(原 288, max(fills 700, 底料 600+300=900)) = 900
        assertEquals(2, blade.fills().size());
        assertEquals(100, blade.fills().get(0).volumeMb());
        assertEquals(600, blade.fills().get(1).volumeMb());
        assertEquals(IRON, blade.fills().get(1).materialId());
        assertEquals(700, blade.filledMb());
        assertEquals(900, blade.budgetMb());
        // 握柄不承底料：原样保留
        assertEquals(1, grip.fills().size());
        assertEquals(200, grip.filledMb());
        assertEquals(288, grip.budgetMb());
        // 原会话部件不被修改
        assertEquals(100, parts.get(0).filledMb());
        assertEquals(288, parts.get(0).budgetMb());
        assertEquals(1, parts.get(0).fills().size());

        // 粗胚（无底料）原样返回
        assertTrue(WeaponBaseRules.withBaseFills(parts, GloryData.weaponBase(ROUGH), SWORD) == parts);
        // 空剑胚/null 原样返回
        assertTrue(WeaponBaseRules.withBaseFills(parts, null, SWORD) == parts);

        // 显式槽位：底料写进握柄
        WeaponBaseDef gripDef = new WeaponBaseDef("握柄胚", 1, SWORD, 1.02, 50,
                List.of(new WeaponBaseDef.BaseFill(IRON, 300, Optional.of("grip"))), "", "");
        List<PartState> eff2 = WeaponBaseRules.withBaseFills(parts, gripDef, SWORD);
        assertEquals(1, eff2.get(0).fills().size(), "刃不吃底料");
        assertEquals(288, eff2.get(0).budgetMb());
        assertEquals(2, eff2.get(1).fills().size(), "握柄：自选 200 + 底料 300");
        assertEquals(500, eff2.get(1).filledMb());
        assertEquals(500, eff2.get(1).budgetMb(), "预算 = max(原 288, max(现有 fills 500, 底料 300+额外 50)) = 500");

        // 空 fills 部件也能靠底料成为可结算部件
        List<PartState> empty = List.of(part("blade", "blade", null, 0));
        List<PartState> eff3 = WeaponBaseRules.withBaseFills(empty, GloryData.weaponBase(FINE), SWORD);
        assertEquals(1, eff3.get(0).fills().size());
        assertEquals(400, eff3.get(0).filledMb());
        assertEquals(600, eff3.get(0).budgetMb(), "底料 400 + 额外 200");
    }

    @Test
    void workbenchSessionKeepsSelectedBaseAcrossEditsAndFiltersOnBlueprintChange() {
        Blueprint bp = BlueprintEdits.createStarter(SAMPLE, "剑图", SWORD);
        List<PartState> parts = BlueprintEdits.toPartStates(bp, List.of());
        WorkbenchSession s = WorkbenchSession.EMPTY.withBlueprint(bp, parts);
        assertTrue(s.baseId().isEmpty());
        WorkbenchSession withBase = s.withBaseId(FINE);
        assertEquals(Optional.of(FINE), withBase.baseId());
        // 其他会话修改保留剑胚选择
        assertEquals(Optional.of(FINE), withBase.withPhase(WorkbenchSession.Phase.EDITING).baseId());
        assertEquals(Optional.of(FINE), withBase.withClearedFills().baseId());
        assertEquals(Optional.of(FINE), withBase.withHandAnchor("grip").baseId());
        // 同类型新蓝图保留选择；不同类型蓝图清除选择
        Blueprint sword2 = BlueprintEdits.createStarter(SAMPLE, "剑图2", SWORD);
        assertEquals(Optional.of(FINE), withBase.withBlueprint(sword2, parts).baseId());
        Blueprint axe = BlueprintEdits.createStarter(SAMPLE, "斧图", AXE);
        assertTrue(withBase.withBlueprint(axe, BlueprintEdits.toPartStates(axe, List.of())).baseId().isEmpty(),
                "切换武器类型后剑胚选择失效并清除");
        // 清除选择
        assertTrue(withBase.withBaseId(null).baseId().isEmpty());

        // Codec 往返（旧会话缺 base 字段 → 空）
        var enc = WorkbenchSession.CODEC.encodeStart(JsonOps.INSTANCE, withBase).result().orElseThrow();
        WorkbenchSession decoded = WorkbenchSession.CODEC.parse(JsonOps.INSTANCE, enc).result().orElseThrow();
        assertEquals(Optional.of(FINE), decoded.baseId());
        var json = enc.getAsJsonObject();
        json.remove("base");
        WorkbenchSession legacy = WorkbenchSession.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow();
        assertTrue(legacy.baseId().isEmpty(), "旧会话无 base 字段 → 空剑胚");
    }

    @Test
    void efficiencyMultipliesMaterialContributionOnly() {
        // 单刃金属基值体系：288mb 铁 = basis 满额；品质 1.0
        PartState blade = part("blade", "blade", IRON, 288);
        AttributeResolver.Result base = AttributeResolver.resolve(List.of(blade), SWORD, 1.0f, 1.0);
        AttributeResolver.Result boosted = AttributeResolver.resolve(List.of(blade), SWORD, 1.0f, 1.10);
        assertTrue(base.ok() && boosted.ok());
        var role = com.morrow.glorymod.material.SlotRoles.roleFor("blade", true);
        double typeAttack = 1.0;
        double baseAttack = com.morrow.glorymod.material.StatFormulas.params().baseAttack();
        double expectAttackBase = 2.0 * role.attack() + baseAttack + typeAttack;
        double expectAttackBoost = 2.0 * role.attack() * 1.10 + baseAttack + typeAttack;
        assertEquals(expectAttackBase, base.stats().attribute("attack", 0), 2e-3);
        assertEquals(expectAttackBoost, boosted.stats().attribute("attack", 0), 2e-3);
        double expectDurBase = Math.floor(250.0 * role.durability());
        double expectDurBoost = Math.floor(250.0 * role.durability() * 1.10);
        assertEquals(expectDurBase, base.stats().attribute("durability", 0), 1e-3);
        assertEquals(expectDurBoost, boosted.stats().attribute("durability", 0), 1e-3);
        // 重量与（由重量/类型决定的）攻速偏移均不受工艺系数影响
        assertEquals(base.stats().attribute("weight", 0), boosted.stats().attribute("weight", 0), 1e-6);
        assertEquals(base.stats().attribute("attackSpeed", 0), boosted.stats().attribute("attackSpeed", 0), 1e-6);

        // 逐部件基础（形态继承用）同步放大
        Map<String, Map<String, Double>> pbBase = AttributeResolver.resolvePartBase(List.of(blade), SWORD, 1.0f, 1.0);
        Map<String, Map<String, Double>> pbBoost = AttributeResolver.resolvePartBase(List.of(blade), SWORD, 1.0f, 1.10);
        double atk1 = pbBase.get("blade").getOrDefault("attack", 0.0);
        double atk2 = pbBoost.get("blade").getOrDefault("attack", 0.0);
        assertTrue(atk1 > 0.0);
        assertEquals(atk1 * 1.10, atk2, 1e-2);

        // 工艺系数越界被夹紧（>1.15 按 1.15 算）
        AttributeResolver.Result capped = AttributeResolver.resolve(List.of(blade), SWORD, 1.0f, 5.0);
        assertEquals(2.0 * role.attack() * 1.15 + baseAttack + typeAttack,
                capped.stats().attribute("attack", 0), 2e-3);

        // 旧体积线性体系（橡木非基值材料）同样只乘材料派生项
        PartState oak = new PartState("blade", "blade", TPL_BLADE, "meshes/blade.json", 1000,
                List.of(new MaterialFill(OAK, 1000, null, null)), List.of(), TransformData.IDENTITY, false);
        AttributeResolver.Result l1 = AttributeResolver.resolve(List.of(oak), SWORD, 1.0f, 1.0);
        AttributeResolver.Result l2 = AttributeResolver.resolve(List.of(oak), SWORD, 1.0f, 1.10);
        assertTrue(l1.ok() && l2.ok());
        assertEquals(2.0 + 1.0, l1.stats().attribute("attack", 0), 1e-3);
        assertEquals(2.0 * 1.10 + 1.0, l2.stats().attribute("attack", 0), 1e-3);
    }

    @Test
    void baseFillsParticipateInStatsResolutionLikeRealMaterial() {
        // 会话部件完全没填材料：直接结算失败
        List<PartState> empty = List.of(part("blade", "blade", null, 0));
        assertFalse(AttributeResolver.resolve(empty, SWORD, 1.0f).ok(), "无材料不可结算");

        // 选择精胚（底料 600 铁 + 工艺 +8%）后：底料计入属性，工艺系数生效
        WeaponBaseDef refined = GloryData.weaponBase(REFINED);
        List<PartState> eff = WeaponBaseRules.withBaseFills(empty, refined, SWORD);
        AttributeResolver.Result withBase = AttributeResolver.resolve(
                eff, SWORD, 1.0f, WeaponBaseRules.efficiencyOf(refined));
        assertTrue(withBase.ok(), () -> "errors=" + withBase.errors());
        assertTrue(withBase.stats().attribute("attack", 0) > 1.0, "底料提供攻击");
        assertTrue(withBase.stats().attribute("durability", 0) > 1.0, "底料提供耐久");
        assertTrue(withBase.stats().attribute("weight", 0) > 0.0, "底料计入重量");

        // 同样底料、无工艺系数 vs 有工艺系数：只有攻击/耐久变大
        AttributeResolver.Result noEff = AttributeResolver.resolve(eff, SWORD, 1.0f, 1.0);
        assertTrue(noEff.ok());
        assertTrue(withBase.stats().attribute("attack", 0) > noEff.stats().attribute("attack", 0));
        assertEquals(noEff.stats().attribute("weight", 0), withBase.stats().attribute("weight", 0), 1e-6);

        // 粗胚（无底料）不能把空部件变成可结算
        List<PartState> rough = WeaponBaseRules.withBaseFills(empty, GloryData.weaponBase(ROUGH), SWORD);
        assertFalse(AttributeResolver.resolve(rough, SWORD, 1.0f).ok());
    }
}
