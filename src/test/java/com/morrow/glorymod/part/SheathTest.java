package com.morrow.glorymod.part;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.assembly.AssemblyRules;
import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.blueprint.BlueprintManifest;
import com.morrow.glorymod.blueprint.BlueprintStowed;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.form.FloatingCheck;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.material.AttributeResolver;
import com.morrow.glorymod.material.SlotRoles;
import com.morrow.glorymod.weapon.SheathState;
import com.morrow.glorymod.weapon.WeaponReach;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** docs/60 M4：刀鞘部件（槽位角色 0、轻量化重量、重叠/连通/浮空豁免、不参与攻击距离、入鞘展示数据）。 */
class SheathTest {

    private static final ResourceLocation SWORD = id("glory_forge:sword");
    private static final ResourceLocation KATANA = id("glory_forge:uchigatana");
    private static final ResourceLocation IRON = id("glory_forge:iron");
    private static final ResourceLocation TPL_BLADE = id("glory_forge:standard_blade");
    private static final ResourceLocation TPL_SHEATH = id("glory_forge:standard_sheath");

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
                        List.of(0.10f, 0.85f, 0.06f), List.of("top", "bottom"), List.of(), List.of("metal", "wood"),
                        Map.of(), 1.0)));
        GloryData.setWeaponTypes(Map.of(
                SWORD, new WeaponTypeDef("Sword", List.of("blade", "guard", "grip", "pommel"),
                        Map.of("attack", 1.0, "attackSpeed", -2.4), List.of("sword_dig", "sword_sweep"),
                        null, false, 1.0f),
                KATANA, new WeaponTypeDef("Uchigatana", List.of("blade", "guard", "grip", "pommel", "sheath"),
                        Map.of("attack", 1.0, "attackSpeed", -2.4), List.of("sword_dig", "sword_sweep"),
                        null, false, 1.0f, null, List.of("blade", "sheath"))));
        GloryData.setWeaponBases(Map.of());
        GloryData.setSamples(Map.of());
    }

    private static PartState part(String id, String slot, ResourceLocation tpl, TransformData tf, List<PartLink> links,
                                  float[] meshSize) {
        return new PartState(id, slot, tpl, "meshes/" + id + ".json", 288,
                List.of(new MaterialFill(IRON, 288, null, "ingot")), links, tf, false, null,
                meshSize == null ? List.of() : List.of(meshSize[0], meshSize[1], meshSize[2]),
                List.of(), PartConfig.DEFAULT);
    }

    private static TransformData at(float x, float y, float z) {
        return new TransformData(x, y, z, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
    }

    @Test
    void sheathSlotRoleIsZeroAttackZeroDurabilityAndNoFixedSpeed() {
        SlotRoles.Role r = SlotRoles.roleFor("sheath");
        assertEquals(0.0, r.attack(), 1e-9);
        assertEquals(0.0, r.durability(), 1e-9);
        assertEquals(0.0, r.flatAttackSpeed(), 1e-9);
        assertTrue(SlotRoles.hasSlotRole("sheath"));
        assertTrue(SlotRoles.isSheath("sheath"));
        assertFalse(SlotRoles.isSheath("blade"));

        PartState blade = part("blade", "blade", TPL_BLADE, at(0, 0, 0), List.of(), null);
        PartState sheath = part("sh", "sheath", TPL_SHEATH, at(0, 0, 0), List.of(), null);
        PartState child = part("sh_edge", "trim", TPL_SHEATH, at(0, 0, 0),
                List.of(new PartLink("base", "sh", "top")), null);
        Map<String, SlotRoles.Role> roles = SlotRoles.resolve(List.of(blade, sheath, child), Set.of("blade", "grip"));
        assertEquals(SlotRoles.SHEATH, roles.get("sh"), "鞘本体零攻击零耐久");
        assertEquals(SlotRoles.SHEATH, roles.get("sh_edge"), "鞘的子部件也沿链继承到 0");
        assertEquals(SlotRoles.MAIN_CORE, roles.get("blade"), "其它部件角色不受影响");
    }

    @Test
    void sheathAddsNoAttackOrDurabilityAndWeighsFactorOnly() {
        PartState blade = part("blade", "blade", TPL_BLADE, at(0, 0, 0), List.of(), null);
        PartState sheath = part("sh", "sheath", TPL_SHEATH, at(0, 0, 0), List.of(), null);

        AttributeResolver.Result onlyBlade = AttributeResolver.resolve(List.of(blade), SWORD, 1f);
        AttributeResolver.Result both = AttributeResolver.resolve(List.of(blade, sheath), SWORD, 1f);
        assertTrue(onlyBlade.ok() && both.ok(), () -> "errors=" + onlyBlade.errors() + both.errors());

        assertEquals(onlyBlade.stats().attribute("attack", 0), both.stats().attribute("attack", 0), 1e-6,
                "鞘材料不提供攻击（也不改变主体材料体积曲线）");
        assertEquals(onlyBlade.stats().attribute("durability", 0), both.stats().attribute("durability", 0), 1e-6,
                "鞘材料不提供耐久");

        // 单独结算鞘的重量：材料重量 × 0.35（轻量化），从而带鞘时总重 = 无鞘 + 鞘重
        AttributeResolver.Result onlySheath = AttributeResolver.resolve(List.of(sheath), SWORD, 1f);
        assertTrue(onlySheath.ok());
        double wBlade = onlyBlade.stats().attribute("weight", 0);
        double wSheath = onlySheath.stats().attribute("weight", 0);
        double wBoth = both.stats().attribute("weight", 0);
        assertTrue(wSheath > 0.0, "鞘有轻量后的重量");
        assertEquals(wBlade + wSheath, wBoth, 0.01, "重量可加且鞘按系数折减");
        // 同样 288mb 铁，鞘的重量应远低于主体部件
        double wIronBladePart = AttributeResolver.resolve(List.of(blade), SWORD, 1f).stats().attribute("weight", 0);
        assertTrue(wSheath < wIronBladePart, "鞘比同体积主体部件轻");
    }

    @Test
    void sheathIsExemptFromOverlapConnectivityAndFloatingChecks() {
        PartState blade = part("blade", "blade", TPL_BLADE, at(0, 0, 0), List.of(), new float[]{0.2f, 1.0f, 0.08f});
        // 鞘与刃完全重叠、无连接、位置也在同一处
        PartState sheath = part("sh", "sheath", TPL_SHEATH, at(0, 0, 0), List.of(), new float[]{0.2f, 1.0f, 0.08f});

        assertTrue(ConnectivityValidator.isConnected(List.of(blade, sheath)), "鞘不要求连通");
        assertTrue(FloatingCheck.physicalFloatingPartIds(List.of(blade, sheath), 0.05).isEmpty(), "鞘不判浮空");
        assertNull(OverlapValidator.findTooMuchOverlap(List.of(blade, sheath), 0.15), "鞘不判重叠");

        AssemblyRules.Validation v = AssemblyRules.validate(List.of(blade, sheath), List.of(), 0.15, 0.05);
        assertTrue(v.ok(), () -> "errors=" + v.errors());

        Map<String, List<String>> probs = PartProblemAnalyzer.analyze(List.of(blade, sheath), null, 0.15, 0.05);
        List<String> shCodes = probs.getOrDefault("sh", List.of());
        assertFalse(shCodes.contains(PartProblemAnalyzer.OVERLAP), "鞘无重叠红框");
        assertFalse(shCodes.contains(PartProblemAnalyzer.DISCONNECTED), "鞘无断连红框");
        assertFalse(shCodes.contains(PartProblemAnalyzer.FLOATING), "鞘无浮空黄框");
    }

    @Test
    void sheathCanBridgeConnectivityAndContactButIsNeverFlagged() {
        // 刃与握柄都只连到刀鞘上（不直接互连）：鞘作为桥梁，连通/接触均应通过（docs/60 M4 修订）
        PartState blade = new PartState("blade", "blade", TPL_BLADE, "m", 288,
                List.of(new MaterialFill(IRON, 288, null, "ingot")),
                List.of(new PartLink("base", "sh", "top")), at(0f, 0f, 0f), false, null,
                List.of(0.2f, 1.0f, 0.08f), List.of(), PartConfig.DEFAULT);
        PartState grip = new PartState("grip", "grip", TPL_SHEATH, "m", 288,
                List.of(new MaterialFill(IRON, 288, null, "ingot")),
                List.of(new PartLink("top", "sh", "top")), at(0f, 1.2f, 0f), false, null,
                List.of(0.16f, 0.45f, 0.16f), List.of(), PartConfig.DEFAULT);
        PartState sheath = new PartState("sh", "sheath", TPL_SHEATH, "m", 288,
                List.of(new MaterialFill(IRON, 288, null, "ingot")),
                List.of(new PartLink("top", "blade", "base"), new PartLink("top", "grip", "top")),
                at(0f, 0.4f, 0.05f), false, null, List.of(0.2f, 1.4f, 0.1f), List.of(), PartConfig.DEFAULT);

        assertTrue(ConnectivityValidator.isConnected(List.of(blade, grip, sheath)),
                "刃与握柄通过刀鞘相连应视为连通");
        assertTrue(FloatingCheck.physicalFloatingPartIds(List.of(blade, grip, sheath), 0.05).isEmpty(),
                "通过刀鞘物理接触也应视为不浮空");
        Map<String, List<String>> probs = PartProblemAnalyzer.analyze(List.of(blade, grip, sheath), null, 0.15, 0.05);
        assertFalse(probs.getOrDefault("blade", List.of()).contains(PartProblemAnalyzer.DISCONNECTED));
        assertFalse(probs.getOrDefault("grip", List.of()).contains(PartProblemAnalyzer.DISCONNECTED));
        assertFalse(probs.getOrDefault("sh", List.of()).contains(PartProblemAnalyzer.DISCONNECTED));

        // 去掉鞘后仍应正确报断连/浮空
        assertFalse(ConnectivityValidator.isConnected(List.of(blade, grip)), "无鞘时刃与握柄不连通");
        assertFalse(FloatingCheck.physicalFloatingPartIds(List.of(blade, grip), 0.05).isEmpty(), "无鞘时刃/握柄应判浮空");
    }

    @Test
    void sheathDoesNotAffectReachOrAnchor() {
        PartState blade = part("blade", "blade", TPL_BLADE, at(0, 0, 0), List.of(), null);
        // 鞘放得很远且很长：若计入攻击距离会被拉到 5+
        PartState sheath = part("sh", "sheath", TPL_SHEATH, at(5, 0, 0), List.of(), null);
        Map<String, TransformData> tf = Map.of("blade", at(0, 0, 0), "sh", at(5, 0, 0));
        java.util.function.Function<PartState, PartMeshData> mesh = p -> "blade".equals(p.partId())
                ? PartMeshData.cube(0.2f, 1.0f, 0.1f, "a")
                : PartMeshData.cube(0.2f, 2.4f, 0.1f, "a");

        double onlyBlade = WeaponReach.computeReach(List.of(blade), Map.of("blade", at(0, 0, 0)), "blade", mesh);
        double withSheath = WeaponReach.computeReach(List.of(blade, sheath), tf, "blade", mesh);
        assertEquals(onlyBlade, withSheath, 1e-9, "刀鞘不影响模型长度/攻击距离");
        double anchorOnSheath = WeaponReach.computeReach(List.of(blade, sheath), tf, "sh", mesh);
        assertEquals(onlyBlade, anchorOnSheath, 1e-9, "锚点声明为鞘时忽略并回退到主体部件");
        assertEquals("blade", WeaponReach.resolveAnchorId(List.of(blade, sheath), "sh"));
    }

    @Test
    void stowedCodecAndManifestRoundTrip() {
        TransformData pose = new TransformData(0.1f, -0.2f, 0.3f, 0f, 0f, 0.3826834f, 0.9238795f, 1f, 1f, 1f);
        BlueprintStowed stowed = new BlueprintStowed(BlueprintStowed.BACK, pose);
        var json = BlueprintStowed.CODEC.encodeStart(JsonOps.INSTANCE, stowed).result().orElseThrow();
        BlueprintStowed back = BlueprintStowed.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow();
        assertEquals(BlueprintStowed.BACK, back.anchor());
        assertEquals(pose.px(), back.transform().px(), 1e-6f);
        assertEquals(pose.qw(), back.transform().qw(), 1e-6f);
        assertEquals(BlueprintStowed.WAIST_LEFT, new BlueprintStowed("nonsense", pose).anchor(), "未知挂点回退左腰");
        assertEquals(BlueprintStowed.WAIST_RIGHT, new BlueprintStowed(BlueprintStowed.WAIST_LEFT, pose).nextAnchor());

        Blueprint bp = BlueprintEdits.createEmpty(id("glory_forge:sheath_bp"), "鞘测试", KATANA);
        assertTrue(bp.manifest().slotTemplates().containsKey("sheath"), "打刀槽位模板表包含 sheath");
        assertTrue(bp.manifest().requiredSlots().contains("sheath"), "打刀刀鞘是必需核心槽");
        assertTrue(bp.manifest().stowed().isEmpty(), "缺省不入鞘");
        Blueprint swordBp = BlueprintEdits.createEmpty(id("glory_forge:sheath_bp_sword"), "剑测试", SWORD);
        assertFalse(swordBp.manifest().slotTemplates().containsKey("sheath"), "普通剑不再自动带刀鞘槽");

        Blueprint with = BlueprintEdits.withStowed(bp, stowed).orElseThrow();
        assertEquals(BlueprintStowed.BACK, with.manifest().stowed().orElseThrow().anchor());
        // 其它编辑保留 stowed（改作者、改图标、改名称）
        assertEquals(BlueprintStowed.BACK, BlueprintEdits.withAuthor(with, "A").orElseThrow().manifest().stowed().orElseThrow().anchor());
        assertEquals(BlueprintStowed.BACK, BlueprintEdits.withStowed(bp, stowed).orElseThrow().manifest().stowed().orElseThrow().anchor());
        // manifest codec 往返 & 旧 JSON 无 stowed 字段兼容
        var mjson = BlueprintManifest.CODEC.encodeStart(JsonOps.INSTANCE, with.manifest()).result().orElseThrow().getAsJsonObject();
        assertTrue(mjson.has("stowed"));
        assertEquals(BlueprintStowed.BACK, BlueprintManifest.CODEC.parse(JsonOps.INSTANCE, mjson).result().orElseThrow()
                .stowed().orElseThrow().anchor());
        mjson.remove("stowed");
        assertTrue(BlueprintManifest.CODEC.parse(JsonOps.INSTANCE, mjson).result().orElseThrow().stowed().isEmpty(),
                "旧蓝图无 stowed 字段仍可解析");
        assertTrue(BlueprintEdits.withStowed(with, null).orElseThrow().manifest().stowed().isEmpty(), "清除入鞘");
    }

    @Test
    void uchigatanaSheathIsCoreUniqueAndRestrictedToKatana() {
        assertTrue(com.morrow.glorymod.material.SheathRules.typeRequiresSheath(KATANA));
        assertFalse(com.morrow.glorymod.material.SheathRules.typeRequiresSheath(SWORD));
        assertTrue(com.morrow.glorymod.material.SheathRules.slotAllowedForType(KATANA, "sheath"));
        assertFalse(com.morrow.glorymod.material.SheathRules.slotAllowedForType(SWORD, "sheath"));

        Blueprint katana = BlueprintEdits.createEmpty(id("glory_forge:katana_bp"), "打刀", KATANA);
        assertTrue(katana.manifest().requiredSlots().containsAll(List.of("blade", "sheath", "grip")),
                "打刀必需槽含 blade/sheath/grip");
        // 普通剑不能添加刀鞘部件
        Blueprint sword = BlueprintEdits.createEmpty(id("glory_forge:sword_bp"), "剑", SWORD);
        assertTrue(BlueprintEdits.addPart(sword, "sh", "sheath", TPL_SHEATH, 288, Optional.empty(),
                new float[]{0.1f, 0.85f, 0.06f}, Optional.empty()).isEmpty(), "普通剑拒绝添加刀鞘");
        // 打刀可以添加一个刀鞘部件，但核心槽唯一，不能添加第二个
        Blueprint withSheath = BlueprintEdits.addPart(katana, "sh", "sheath", TPL_SHEATH, 288, Optional.empty(),
                new float[]{0.1f, 0.85f, 0.06f}, Optional.empty()).orElseThrow();
        assertTrue(withSheath.parts().stream().anyMatch(e -> "sh".equals(e.part().id())));
        assertTrue(BlueprintEdits.addPart(withSheath, "sh2", "sheath", TPL_SHEATH, 288, Optional.empty(),
                new float[]{0.1f, 0.85f, 0.06f}, Optional.empty()).isEmpty(), "刀鞘核心槽只能有一个部件");
        assertTrue(BlueprintEdits.isCoreSlotConflict(withSheath, null, "sheath"));

        // 拔刀状态纯规则
        assertTrue(SheathState.drawnOrDefault(null), "缺省视为出鞘");
        assertFalse(SheathState.drawnOrDefault(false));
        assertTrue(SheathState.hideInHand(true, false), "入鞘时主手隐藏");
        assertFalse(SheathState.hideInHand(true, true));
        assertFalse(SheathState.hideInHand(false, false), "非刃鞘武器不隐藏");
        assertEquals(SheathState.StowedMode.FULL, SheathState.stowedMode(true, false, true), "入鞘：腰间整把带鞘");
        assertEquals(SheathState.StowedMode.SHEATH_ONLY, SheathState.stowedMode(true, true, true), "出鞘：腰间仅空鞘");
        assertEquals(SheathState.StowedMode.NONE, SheathState.stowedMode(false, true, true), "旧式可选鞘武器手持不挂腰");
        assertEquals(SheathState.StowedMode.FULL, SheathState.stowedMode(true, true, false), "背包中始终整把带鞘");
    }
}
