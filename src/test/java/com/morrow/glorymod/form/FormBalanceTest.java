package com.morrow.glorymod.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.material.AttributeResolver;
import com.morrow.glorymod.material.StatFormulas;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.weapon.WeaponStats;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import net.minecraft.resources.ResourceLocation;

/** 变形武器与专精武器 10% 属性差距：以同部件专精主形态为基准，攻击/耐久/面板攻速不超过其 90%。 */
class FormBalanceTest {

    private static final List<String> MATERIALS = List.of("copper", "diamond", "end_stone", "gold", "heavy_core", "iron", "netherite", "oak_log");
    private static final List<String> TEMPLATES = List.of(
            "standard_blade", "heavy_blade", "standard_guard", "heavy_guard",
            "standard_grip", "wrapped_grip", "standard_pommel", "weighted_pommel",
            "standard_axe_head", "heavy_axe_head", "standard_handle", "heavy_handle",
            "standard_pickaxe_head", "heavy_pickaxe_head", "standard_shovel_head", "heavy_shovel_head",
            "standard_hoe_head", "heavy_hoe_head", "standard_mace_head", "heavy_mace_head",
            "standard_trident_head", "heavy_trident_head", "standard_shear_blade", "heavy_shear_blade",
            "standard_bow_limb", "heavy_bow_limb", "standard_crossbow_body", "heavy_crossbow_body",
            "standard_mace_core", "magic_core");
    private static final List<String> TYPES = List.of("axe", "bow", "crossbow", "hoe", "mace", "pickaxe", "shears", "shovel", "sword", "trident");
    private static final ResourceLocation IRON = ResourceLocation.parse("glory_forge:iron");
    private static final ResourceLocation HEAVY_CORE = ResourceLocation.parse("glory_forge:heavy_core");
    private static final ResourceLocation MACE = ResourceLocation.parse("glory_forge:mace");

    @BeforeEach
    void setUp() throws Exception {
        Map<ResourceLocation, MaterialDef> mats = new LinkedHashMap<>();
        for (String n : MATERIALS) {
            mats.put(ResourceLocation.parse("glory_forge:" + n),
                    parse(MaterialDef.CODEC, "/data/glory_forge/glory/materials/" + n + ".json"));
        }
        Map<ResourceLocation, PartTemplateDef> tpls = new LinkedHashMap<>();
        for (String n : TEMPLATES) {
            tpls.put(ResourceLocation.parse("glory_forge:" + n),
                    parse(PartTemplateDef.CODEC, "/data/glory_forge/glory/part_templates/" + n + ".json"));
        }
        Map<ResourceLocation, WeaponTypeDef> types = new LinkedHashMap<>();
        for (String n : TYPES) {
            types.put(ResourceLocation.parse("glory_forge:" + n),
                    parse(WeaponTypeDef.CODEC, "/data/glory_forge/glory/weapon_types/" + n + ".json"));
        }
        GloryData.setMaterials(mats);
        GloryData.setPartTemplates(tpls);
        GloryData.setWeaponTypes(types);
    }

    @AfterEach
    void tearDown() {
        GloryData.setMaterials(Map.of());
        GloryData.setPartTemplates(Map.of());
        GloryData.setWeaponTypes(Map.of());
    }

    private static <T> T parse(Codec<T> codec, String path) throws Exception {
        String json;
        try (java.io.InputStream in = FormBalanceTest.class.getResourceAsStream(path)) {
            assertNotNull(in, path + " should be on the test classpath");
            json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .resultOrPartial(msg -> {
                    throw new AssertionError(path + ": " + msg);
                })
                .orElseThrow();
    }

    private static List<PartState> standardParts(WeaponTypeDef type) {
        List<PartState> parts = new ArrayList<>();
        for (String slot : type.effectiveSlots()) {
            ResourceLocation tpl = ResourceLocation.parse("glory_forge:standard_" + slot);
            boolean coreSlot = "mace_core".equals(slot);
            parts.add(new PartState("p_" + slot, slot, tpl, "cube", coreSlot ? 144 : 1000,
                    List.of(new MaterialFill(coreSlot ? HEAVY_CORE : IRON, coreSlot ? 144 : 288, null, "ingot")),
                    List.of(), TransformData.IDENTITY, false));
        }
        return parts;
    }

    @Test
    void relevantPartsKeepTargetSlotsAndMapPrimaryCore() {
        ResourceLocation sword = ResourceLocation.parse("glory_forge:sword");
        ResourceLocation trident = ResourceLocation.parse("glory_forge:trident");
        ResourceLocation axe = ResourceLocation.parse("glory_forge:axe");
        List<PartState> swordParts = standardParts(GloryData.weaponType(sword));

        List<PartState> forTrident = FormBalance.relevantParts(swordParts, sword, trident);
        assertEquals(List.of("trident_head", "handle", "grip"), forTrident.stream().map(PartState::slot).toList(),
                "三叉戟完整槽位：剑的 blade 映射为 trident_head，缺失的 handle 合成，握柄保留");
        List<PartState> forAxe = FormBalance.relevantParts(swordParts, sword, axe);
        assertEquals(List.of("axe_head", "handle", "grip"), forAxe.stream().map(PartState::slot).toList(),
                "斧的完整槽位：剑的 blade 映射为 axe_head，handle 用主导材料合成，握柄保留");
        assertEquals(List.of("blade", "guard", "grip", "pommel"), FormBalance.relevantParts(
                standardParts(GloryData.weaponType(axe)), axe, sword).stream().map(PartState::slot).toList(),
                "剑的完整槽位：斧的 axe_head 映射为 blade，缺失的 guard/pommel 合成补齐");
        List<PartState> forMace = FormBalance.relevantParts(swordParts, sword, MACE);
        assertEquals(List.of("mace_head", "mace_core", "handle", "grip"), forMace.stream().map(PartState::slot).toList(),
                "重锤完整槽位：mace_core 必须补入专精基准");
        PartState maceCore = forMace.stream().filter(p -> "mace_core".equals(p.slot())).findFirst().orElseThrow();
        assertEquals(HEAVY_CORE, maceCore.fills().get(0).materialId(), "重锤核心槽的基准材料固定为沉重核心");
        assertEquals(144, maceCore.fills().get(0).volumeMb(), "重锤核心默认预算 144mb（1 个沉重核心）");
    }

    @Test
    void allShippedTypePairsKeepAtLeastTenPercentGapToDedicatedReference() {
        StatFormulas.Params sp = StatFormulas.params();
        List<String> failures = new ArrayList<>();
        for (String s : TYPES) {
            ResourceLocation src = ResourceLocation.parse("glory_forge:" + s);
            WeaponTypeDef srcDef = GloryData.weaponType(src);
            List<PartState> parts = standardParts(srcDef);
            Map<String, Map<String, Double>> primaryBase = AttributeResolver.resolvePartBase(parts, src, 1.0f);
            Map<String, Map<String, Double>> rawBase = AttributeResolver.resolvePartBaseRaw(parts, src, 1.0f);
            for (String t : TYPES) {
                if (s.equals(t)) {
                    continue;
                }
                ResourceLocation tgt = ResourceLocation.parse("glory_forge:" + t);
                WeaponStats dedicated = FormBalance.dedicatedReference(parts, src, tgt, 1.0f, true);
                assertNotNull(dedicated, s + "->" + t + " 应有专精基准");
                // 专精基准必须等于「完整目标类型槽位的专精武器」正常结算属性（独立构造 target 标准部件对照）
                WeaponStats real = AttributeResolver.resolve(standardParts(GloryData.weaponType(tgt)), tgt, 1.0f).stats();
                WeaponStats old = new WeaponStats(Map.of(), List.of(), src, 1.0f);
                FormSwitcher.Result r = FormSwitcher.switchForm(old, primaryBase, rawBase, tgt,
                        false, 1.0f, true, FormRules.params(), dedicated);
                assertTrue(r.ok(), s + "->" + t + " 切换应成功");
                WeaponStats st = r.stats();
                double atk = st.attribute("attack", 0);
                double refAtk = real.attribute("attack", 0);
                double dur = st.attribute("durability", 0);
                double refDur = real.attribute("durability", 0);
                double panel = sp.baseAttackSpeed() + st.attribute("attackSpeed", 0);
                double refPanel = sp.baseAttackSpeed() + real.attribute("attackSpeed", 0);
                double capPanel = Math.max(sp.minAttackSpeed(), refPanel * FormRules.NON_PRIMARY_MAX_DEDICATED_RATIO);
                if (Math.abs(dedicated.attribute("attack", 0) - refAtk) > 0.02
                        || Math.abs(dedicated.attribute("durability", 0) - refDur) > 1e-6
                        || Math.abs(dedicated.attribute("attackSpeed", 0) - real.attribute("attackSpeed", 0)) > 0.02) {
                    failures.add(String.format("%s->%s 基准与真实专精不一致 ref atk %.3f/%.3f dur %.0f/%.0f spd %.3f/%.3f",
                            s, t, dedicated.attribute("attack", 0), refAtk, dedicated.attribute("durability", 0), refDur,
                            sp.baseAttackSpeed() + dedicated.attribute("attackSpeed", 0), refPanel));
                }
                if (atk > refAtk * FormRules.NON_PRIMARY_MAX_DEDICATED_RATIO + 1e-6
                        || dur > Math.floor(refDur * FormRules.NON_PRIMARY_MAX_DEDICATED_RATIO) + 1e-9
                        || panel > capPanel + 1e-6) {
                    failures.add(String.format("%s->%s atk %.3f/%.3f dur %.0f/%.0f spd %.3f/%.3f",
                            s, t, atk, refAtk, dur, refDur, panel, refPanel));
                }
            }
        }
        assertTrue(failures.isEmpty(), "以下类型对未保持 10% 差距: " + failures);
    }

    @Test
    void capAppliesOnlyWhenAboveNinetyPercentOfReferenceAndKeepsLowerValues() {
        WeaponStats ref = new WeaponStats(Map.of("attack", 10.0, "durability", 100.0, "attackSpeed", -3.0), List.of(), null, 1.0f);
        WeaponStats over = new WeaponStats(Map.of("attack", 12.0, "durability", 150.0, "attackSpeed", -2.0), List.of(), null, 1.0f);
        // 直接验证纯封顶函数：攻击 12→9（90%），耐久 150→90（90%），攻速面板 4-2=2.0→0.9（基准面板 1.0 的 90% → 偏移 -3.1）
        WeaponStats capped = FormSwitcher.capToDedicatedReference(over, ref, 0.90, true);
        assertEquals(9.0, capped.attribute("attack", 0), 1e-9);
        assertEquals(90.0, capped.attribute("durability", 0), 1e-9);
        assertEquals(-3.1, capped.attribute("attackSpeed", 0), 1e-9,
                "基准面板 4-3=1.0，90% = 0.9 → 偏移 = 0.9 - 4.0 = -3.1");
        // 下限 0.5：基准面板 0.6 → 90% = 0.54 > 0.5，封顶到 0.54；基准本身已是 0.5 时封顶为 0.5
        WeaponStats slowRef = new WeaponStats(Map.of("attackSpeed", -3.5), List.of(), null, 1.0f);
        WeaponStats slowOver = new WeaponStats(Map.of("attackSpeed", 1.0), List.of(), null, 1.0f);
        WeaponStats slowCapped = FormSwitcher.capToDedicatedReference(slowOver, slowRef, 0.90, true);
        assertEquals(-3.5, slowCapped.attribute("attackSpeed", 0), 1e-9, "基准面板 0.5（下限）→ 封顶仍为 0.5");
        // 已经低于 90% 的属性保持不变（返回同一对象）
        WeaponStats under = new WeaponStats(Map.of("attack", 5.0, "durability", 50.0, "attackSpeed", -3.6), List.of(), null, 1.0f);
        assertTrue(FormSwitcher.capToDedicatedReference(under, ref, 0.90, true) == under);
    }
}
