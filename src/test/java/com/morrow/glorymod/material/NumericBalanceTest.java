package com.morrow.glorymod.material;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.form.AttrInheritance;
import com.morrow.glorymod.form.FormSwitcher;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartLink;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.weapon.WeaponStats;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 数值体系测试：逐部件独立扣料、标准正态体积曲线、核心 1.2 倍、密度重量、重量扣攻速与攻速下限、模板增益与模板切换。 */
class NumericBalanceTest {

    private static final ResourceLocation IRON = ResourceLocation.parse("glory_forge:iron");
    private static final ResourceLocation WOOD = ResourceLocation.parse("glory_forge:oak_log");
    private static final ResourceLocation SWORD = ResourceLocation.parse("glory_forge:sword");
    private static final ResourceLocation AXE = ResourceLocation.parse("glory_forge:axe");
    private static final ResourceLocation TPL_NONE = ResourceLocation.parse("glory_forge:no_template");
    private static final ResourceLocation TPL_STD_BLADE = ResourceLocation.parse("glory_forge:standard_blade");
    private static final ResourceLocation TPL_HEAVY_BLADE = ResourceLocation.parse("glory_forge:heavy_blade");
    private static final ResourceLocation TPL_STD_GUARD = ResourceLocation.parse("glory_forge:standard_guard");
    private static final ResourceLocation TPL_HEAVY_GUARD = ResourceLocation.parse("glory_forge:heavy_guard");
    private static final ResourceLocation TPL_STD_POMMEL = ResourceLocation.parse("glory_forge:standard_pommel");
    private static final ResourceLocation TPL_STD_GRIP = ResourceLocation.parse("glory_forge:standard_grip");
    private static final ResourceLocation IRON_INGOT = ResourceLocation.parse("minecraft:iron_ingot");

    @BeforeEach
    void setUp() {
        GloryData.setMaterials(Map.of());
        GloryData.setWeaponTypes(Map.of());
        GloryData.setPartTemplates(Map.of());
    }

    @AfterEach
    void tearDown() {
        GloryData.setMaterials(Map.of());
        GloryData.setWeaponTypes(Map.of());
        GloryData.setPartTemplates(Map.of());
    }

    // ------------------------------------------------------------------ helpers

    private static MaterialDef mat(String name, double attack, double durability, double density) {
        return new MaterialDef(name, Map.of("ingot", 144, "block", 1000),
                Map.of("ingot", ResourceLocation.parse("minecraft:iron_ingot"),
                        "block", ResourceLocation.parse("minecraft:iron_block")),
                Map.of(), List.of(), false, Optional.empty(), List.of(1f, 1f, 1f, 1f), List.of("metal"),
                MaterialDef.MiningSpec.DEFAULT,
                new MaterialDef.AttributeBasis(288, Map.of("attack", attack, "durability", durability)), density);
    }

    private static WeaponTypeDef sword() {
        return new WeaponTypeDef("剑", List.of("blade", "guard", "grip", "pommel"),
                Map.of("attack", 3.0, "attackSpeed", -1.0), List.of(),
                new WeaponTypeDef.ToolStats(1.5f, 2, "stone"), false, 1.0f,
                WeaponTypeDef.Mechanics.DEFAULT, List.of("blade"));
    }

    private static WeaponTypeDef axe() {
        return new WeaponTypeDef("斧", List.of("axe_head", "handle", "grip"),
                Map.of("attack", 6.0, "attackSpeed", -3.2), List.of(),
                new WeaponTypeDef.ToolStats(1.8f, 2, "stone"), true, 1.0f,
                WeaponTypeDef.Mechanics.DEFAULT, List.of("axe_head"));
    }

    private static PartState part(String id, String slot, ResourceLocation template, ResourceLocation matId,
                                  int volumeMb, int budgetMb) {
        return new PartState(id, slot, template, "cube", budgetMb,
                List.of(new MaterialFill(matId, volumeMb, null, "ingot")),
                List.of(), TransformData.IDENTITY, false);
    }

    private static PartState part(String id, String slot, ResourceLocation matId, int volumeMb, int budgetMb) {
        return part(id, slot, TPL_NONE, matId, volumeMb, budgetMb);
    }

    private static <T> T parse(Codec<T> codec, String path) throws Exception {
        String json;
        try (java.io.InputStream in = NumericBalanceTest.class.getResourceAsStream(path)) {
            assertTrue(in != null, path + " should be on the test classpath");
            json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .resultOrPartial(msg -> {
                    throw new AssertionError(path + ": " + msg);
                })
                .orElseThrow();
    }

    // ------------------------------------------------------------------ 1. 逐部件独立扣料

    @Test
    void materialCostIsAggregatedByMaterialAcrossParts() {
        GloryData.setMaterials(Map.of(IRON, mat("铁", 2.0, 250.0, 7.87)));
        PartState a = part("a", "blade", IRON, 50, 144);
        PartState b = part("b", "grip", IRON, 50, 144);
        Map<ResourceLocation, Integer> cost = MaterialCostCalculator.compute(List.of(a, b), GloryData::material);
        assertEquals(1, cost.size());
        assertEquals(1, cost.get(IRON_INGOT).intValue(),
                "两个部件各 50mb 铁：整把合计 100mb → ceil(100/144)=1 个铁锭");

        // 同一部件内的多次同材料填充同样合并：50+50=100mb → 1 个铁锭
        PartState mergedInPart = new PartState("c", "blade", TPL_NONE, "cube", 144,
                List.of(new MaterialFill(IRON, 50, "body", "ingot"), new MaterialFill(IRON, 50, "edge", "ingot")),
                List.of(), TransformData.IDENTITY, false);
        assertEquals(1, MaterialCostCalculator.compute(List.of(mergedInPart), GloryData::material)
                .get(IRON_INGOT).intValue(), "同一部件内同物品体积合并后再取整");

        // 跨部件 4×144mb 与单个 576mb 同价 4 锭：拆分不再省料
        PartState p1 = part("p1", "blade", IRON, 144, 144);
        PartState p2 = part("p2", "guard", IRON, 144, 144);
        PartState p3 = part("p3", "grip", IRON, 144, 144);
        PartState p4 = part("p4", "pommel", IRON, 144, 144);
        assertEquals(4, MaterialCostCalculator.compute(List.of(p1, p2, p3, p4), GloryData::material)
                .get(IRON_INGOT).intValue(), "4×144mb 合计 576mb → 4 锭");
        assertEquals(4, MaterialCostCalculator.compute(List.of(part("big", "blade", IRON, 576, 576)), GloryData::material)
                .get(IRON_INGOT).intValue(), "单个 576mb → 4 锭，同价");
    }

    // ------------------------------------------------------------------ 2. 标准正态体积分布

    @Test
    void volumeCurveDecaysBelowBasisAndGrowsLinearlyAbove() {
        assertEquals(1.0, StatFormulas.gaussianFactor(288, 288, 0.0, 0.75), 1e-12, "basisMb 处为拐点 1");
        double low = StatFormulas.gaussianFactor(144, 288, 0.0, 0.75);
        assertTrue(low < 1.0 && low > 0.5, "288mb 以下按正态曲线递减");
        assertEquals(Math.exp(-2.0 / 9.0), low, 1e-12, "σ=288×0.75=216 时 144mb → z=-2/3 → exp(-2/9)");
        // 288mb 以上不再衰减：线性增加 g(V)=V/288（部件越大属性越高，由重量与消耗限制）
        assertEquals(432.0 / 288.0, StatFormulas.gaussianFactor(432, 288, 0.0, 0.75), 1e-12, "432mb = 1.5 倍");
        assertEquals(576.0 / 288.0, StatFormulas.gaussianFactor(576, 288, 0.0, 0.75), 1e-12, "576mb = 2 倍");
        assertEquals(1000.0 / 288.0, StatFormulas.gaussianFactor(1000, 288, 0.0, 0.75), 1e-12, "1000mb ≈ 3.472 倍");
        assertTrue(StatFormulas.gaussianFactor(1000, 288, 0.0, 0.75) > 1.0, "超过 288mb 后属性高于峰值");
        // 材料可单独覆盖 sigmaMb：只影响 288 以下的衰减，峰值仍在 basisMb
        assertEquals(1.0, StatFormulas.gaussianFactor(288, 288, 100.0, 0.75), 1e-12);
        assertTrue(StatFormulas.gaussianFactor(200, 288, 400.0, 0.75) > StatFormulas.gaussianFactor(200, 288, 0.0, 0.75),
                "更大的 sigmaMb（400 > 默认 216）在 288 以下曲线更平缓");
        assertEquals(StatFormulas.gaussianFactor(600, 288, 0.0, 0.75), StatFormulas.gaussianFactor(600, 288, 400.0, 0.75),
                "288 以上线性段不受 sigma 影响");
    }

    // ------------------------------------------------------------------ 3. 核心部件 1.2 倍

    @Test
    void slotRolesDirectMaterialAttributesPerSlotAndAggregateByMaterial() {
        GloryData.setMaterials(Map.of(IRON, mat("铁", 2.0, 250.0, 7.87)));
        GloryData.setWeaponTypes(Map.of(SWORD, sword()));
        SlotRoles.Role coreRole = SlotRoles.MAIN_CORE;
        SlotRoles.Role guardRole = SlotRoles.GUARD;
        SlotRoles.Role gripRole = SlotRoles.GRIP;
        SlotRoles.Role pommelRole = SlotRoles.POMMEL;
        SlotRoles.Role auxRole = SlotRoles.AUX;
        PartState core = part("blade", "blade", IRON, 288, 288);
        PartState nonCore = part("guard", "guard", IRON, 288, 288);
        var rCore = AttributeResolver.resolve(List.of(core), SWORD, 1.0f);
        var rNon = AttributeResolver.resolve(List.of(nonCore), SWORD, 1.0f);
        assertTrue(rCore.ok() && rNon.ok());
        // 主核心 blade：攻击 ×1.35、耐久 ×1.05；护手 guard：攻击 ×0.75、耐久 ×1.00
        assertEquals(1.0 + 3.0 + 2.0 * coreRole.attack(), rCore.stats().attribute("attack", 0), 1e-6,
                "主核心 blade 材料攻击 ×" + coreRole.attack());
        assertEquals(1.0 + 3.0 + 2.0 * guardRole.attack(), rNon.stats().attribute("attack", 0), 1e-6,
                "护手 guard 材料攻击 ×" + guardRole.attack());
        assertEquals(Math.floor(250.0 * coreRole.durability()), rCore.stats().attribute("durability", 0), 1e-6);
        assertEquals(Math.floor(250.0 * guardRole.durability()), rNon.stats().attribute("durability", 0), 1e-6);

        double expectedWeight = StatFormulas.round3(7.87 * 288.0 / 1000.0);
        assertEquals(expectedWeight, rCore.stats().attribute("weight", 0), 1e-9, "重量 = 密度×体积/1000，不受槽位系数影响");
        assertEquals(expectedWeight, rNon.stats().attribute("weight", 0), 1e-9, "槽位系数不作用于重量");

        // 握柄 grip：材料攻/耐 ×0.80，另加固定攻速 +0.20（偏攻速的槽位）
        PartState grip = part("grip", "grip", IRON, 288, 288);
        var rGrip = AttributeResolver.resolve(List.of(grip), SWORD, 1.0f);
        assertEquals(1.0 + 3.0 + 2.0 * gripRole.attack(), rGrip.stats().attribute("attack", 0), 1e-6);
        assertEquals(Math.floor(250.0 * gripRole.durability()), rGrip.stats().attribute("durability", 0), 1e-6);
        assertEquals(expectedWeight, rGrip.stats().attribute("weight", 0), 1e-9);
        assertEquals(StatFormulas.finalAttackSpeedOffset(-1.0 + gripRole.flatAttackSpeed(), expectedWeight,
                StatFormulas.Params.DEFAULT), rGrip.stats().attribute("attackSpeed", 0), 1e-9,
                "握柄固定攻速 +" + gripRole.flatAttackSpeed() + " 与剑类型 -1.0、重量惩罚共同结算");

        // blade + grip 各 288mb：同材料合计 576mb → g=2，各 50% 份额，按各自槽位方向系数加权
        var rBoth = AttributeResolver.resolve(List.of(core, grip), SWORD, 1.0f);
        double bothAtk = 2.0 * 2.0 * (0.5 * coreRole.attack() + 0.5 * gripRole.attack());
        assertEquals(1.0 + 3.0 + bothAtk, rBoth.stats().attribute("attack", 0), 1e-6,
                "同材料合计 576mb → g=2，blade/grip 各占 50% 份额并乘各自槽位系数");
        assertEquals(Math.floor(250.0 * 2.0 * (0.5 * coreRole.durability() + 0.5 * gripRole.durability())),
                rBoth.stats().attribute("durability", 0), 1e-6);

        // 核心槽位只允许第一个部件享受核心方向：同槽位第二个 blade 按辅助系数 0.70/0.80
        PartState coreChild = part("blade_child", "blade", IRON, 288, 288);
        var rTwo = AttributeResolver.resolve(List.of(core, coreChild), SWORD, 1.0f);
        assertTrue(rTwo.ok());
        double twoAtk = 2.0 * 2.0 * (0.5 * coreRole.attack() + 0.5 * auxRole.attack());
        assertEquals(1.0 + 3.0 + twoAtk, rTwo.stats().attribute("attack", 0), 1e-6,
                "只有第一个 blade 按主核心，同槽位第二个部件按辅助槽 0.70");
        assertEquals(Math.floor(250.0 * 2.0 * (0.5 * coreRole.durability() + 0.5 * auxRole.durability())),
                rTwo.stats().attribute("durability", 0), 1e-6);

        // 非核心槽位的子部件（挂在核心部件下的 pommel）按剑首方向 0.85/0.75 并给固定攻速 +0.10
        PartState subUnderCore = part("pommel_a", "pommel", IRON, 288, 288);
        var rSub = AttributeResolver.resolve(List.of(core, subUnderCore), SWORD, 1.0f);
        double subAtk = 2.0 * 2.0 * (0.5 * coreRole.attack() + 0.5 * pommelRole.attack());
        assertEquals(1.0 + 3.0 + subAtk, rSub.stats().attribute("attack", 0), 1e-6);
        assertEquals(Math.floor(250.0 * 2.0 * (0.5 * coreRole.durability() + 0.5 * pommelRole.durability())),
                rSub.stats().attribute("durability", 0), 1e-6);
        assertEquals(StatFormulas.finalAttackSpeedOffset(-1.0 + pommelRole.flatAttackSpeed(),
                        rSub.stats().attribute("weight", 0), StatFormulas.Params.DEFAULT),
                rSub.stats().attribute("attackSpeed", 0), 1e-9, "剑首固定攻速 +" + pommelRole.flatAttackSpeed());

        // 同 grip 槽位重复的第二个握柄不享受握柄方向与固定攻速，按辅助槽
        PartState gripChild = part("grip_b", "grip", IRON, 288, 288);
        var rGripTwo = AttributeResolver.resolve(List.of(grip, gripChild), SWORD, 1.0f);
        double gripTwoAtk = 2.0 * 2.0 * (0.5 * gripRole.attack() + 0.5 * auxRole.attack());
        assertEquals(1.0 + 3.0 + gripTwoAtk, rGripTwo.stats().attribute("attack", 0), 1e-6);
    }

    @Test
    void subPartInheritsDirectionFromItsParentPart() {
        GloryData.setMaterials(Map.of(IRON, mat("铁", 2.0, 250.0, 7.87)));
        GloryData.setWeaponTypes(Map.of(SWORD, sword()));
        PartState blade = part("blade", "blade", IRON, 288, 288);
        PartState spike = new PartState("spike", "spike", TPL_NONE, "cube", 144,
                List.of(new MaterialFill(IRON, 144, null, "ingot")),
                List.of(new PartLink("base", "blade", "tip")), TransformData.IDENTITY, false);
        PartState grip = part("grip", "grip", IRON, 288, 288);
        PartState wrap = new PartState("wrap", "wrap_custom", TPL_NONE, "cube", 144,
                List.of(new MaterialFill(IRON, 144, null, "ingot")),
                List.of(new PartLink("base", "grip", "top")), TransformData.IDENTITY, false);

        // 挂在主核心上的子件：主核心 1.35 + 子件 1.21；铁合计 432mb → g=1.5，份额 2/3 与 1/3
        var underBlade = AttributeResolver.resolve(List.of(blade, spike), SWORD, 1.0f);
        assertTrue(underBlade.ok());
        double expBlade = 1.0 + 3.0 + 2.0 * 1.5 * ((288.0 / 432.0) * 1.35 + (144.0 / 432.0) * 1.21);
        assertEquals(expBlade, underBlade.stats().attribute("attack", 0), 1e-3,
                "挂在刃上的自定义子件继承攻击向（1.21）");

        // 挂在握柄上的子件：握柄 0.80 + 子件 0.88，并额外给固定攻速 +0.12（握柄 0.20 + 子件 0.12 = 0.32）
        var underGrip = AttributeResolver.resolve(List.of(grip, wrap), SWORD, 1.0f);
        assertTrue(underGrip.ok());
        double expGrip = 1.0 + 3.0 + 2.0 * 1.5 * ((288.0 / 432.0) * 0.80 + (144.0 / 432.0) * 0.88);
        assertEquals(expGrip, underGrip.stats().attribute("attack", 0), 1e-3,
                "挂在握柄上的自定义子件继承攻速向（0.88）");
        assertEquals(StatFormulas.finalAttackSpeedOffset(-1.0 + 0.32, underGrip.stats().attribute("weight", 0),
                        StatFormulas.Params.DEFAULT),
                underGrip.stats().attribute("attackSpeed", 0), 1e-9, "握柄与子件固定攻速叠加 0.20+0.12");

        assertTrue(underBlade.stats().attribute("attack", 0) > underGrip.stats().attribute("attack", 0) + 0.5,
                "同样是子件，挂主核心比挂握柄攻击高得多（父部件不同加成不同）");
    }

    @Test
    void coreSlotAllowsOnlyOnePartButMultipleSubPartsAndArbitraryBudget() {
        GloryData.setWeaponTypes(Map.of(SWORD, sword()));
        GloryData.setPartTemplates(Map.of(
                TPL_STD_BLADE, new PartTemplateDef("Blade", "blade", false, List.of(1000), List.of(0.16f, 0.9f, 0.06f), List.of("base", "tip")),
                TPL_STD_GUARD, new PartTemplateDef("Guard", "guard", false, List.of(288), List.of(0.4f, 0.08f, 0.12f), List.of("top", "bottom"))));
        Blueprint bp = BlueprintEdits.createEmpty(ResourceLocation.parse("glory_forge:core_unique_bp"), "核心唯一", SWORD);
        assertEquals(List.of("blade", "grip"), bp.manifest().requiredSlots(), "必需槽位 = 主核心槽位 blade + 核心握柄 grip");
        bp = BlueprintEdits.addPart(bp, "blade_a", "blade", TPL_STD_BLADE, 73, Optional.empty(),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.empty()).orElseThrow();
        assertEquals(73, bp.partById("blade_a").orElseThrow().budgetMb(), "允许任意初始体积（不再限制 144/1000 整数倍）");
        // 第二个 blade 核心槽位部件被拒绝
        assertTrue(BlueprintEdits.addPart(bp, "blade_b", "blade", TPL_STD_BLADE, 288, Optional.empty(),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.empty()).isEmpty(), "核心槽位只允许一个部件");
        // grip 也是核心槽位（只允许一个），但可以作为部件正常加入
        bp = BlueprintEdits.addPart(bp, "grip_a", "grip", TPL_STD_GRIP, 137, Optional.empty(),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.empty()).orElseThrow();
        assertTrue(BlueprintEdits.addPart(bp, "grip_b", "grip", TPL_STD_GRIP, 137, Optional.empty(),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.empty()).isEmpty(), "grip 核心槽位同样只允许一个部件");
        // 核心的子部件可以有多个（使用其它槽位）
        bp = BlueprintEdits.addPart(bp, "guard_a", "guard", TPL_STD_GUARD, 288, Optional.of("blade_a"),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.of("blade_a")).orElseThrow();
        bp = BlueprintEdits.addPart(bp, "guard_b", "guard", TPL_STD_GUARD, 288, Optional.of("blade_a"),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.of("blade_a")).orElseThrow();
        assertEquals(4, bp.parts().size(), "核心槽位子部件可以有多个");
        // 子部件不能改槽位占用已被占用的核心槽位；其它非核心槽位可自由设置
        assertTrue(BlueprintEdits.withPartSlot(bp, "guard_a", "blade").isEmpty(), "已占用核心槽位拒绝其它部件占用");
        assertTrue(BlueprintEdits.withPartSlot(bp, "guard_a", "grip").isEmpty(), "已占用 grip 槽位拒绝其它部件占用");
        assertTrue(BlueprintEdits.withPartSlot(bp, "guard_a", "pommel").isPresent(), "非核心槽位可自由设置");
    }

    // ------------------------------------------------------------------ 4. 重量与攻速惩罚

    @Test
    void weightIsDensityTimesVolumeAndHeavierWeaponsLoseMoreAttackSpeed() {
        GloryData.setMaterials(Map.of(
                IRON, mat("铁", 2.0, 250.0, 7.87),
                WOOD, mat("橡木原木", 0.0, 50.0, 0.7)));
        GloryData.setWeaponTypes(Map.of(SWORD, sword()));
        PartState wood = part("blade", "blade", WOOD, 288, 288);
        PartState iron = part("blade", "blade", IRON, 288, 288);
        var rWood = AttributeResolver.resolve(List.of(wood), SWORD, 1.0f);
        var rIron = AttributeResolver.resolve(List.of(iron), SWORD, 1.0f);
        assertTrue(rWood.ok() && rIron.ok());

        double woodWeight = StatFormulas.round3(0.7 * 288.0 / 1000.0);
        double ironWeight = StatFormulas.round3(7.87 * 288.0 / 1000.0);
        assertEquals(woodWeight, rWood.stats().attribute("weight", 0), 1e-9);
        assertEquals(ironWeight, rIron.stats().attribute("weight", 0), 1e-9);
        assertTrue(ironWeight > woodWeight, "铁比木重");

        // 木剑重量 0.202kg <= 免罚 0.25kg → 攻速偏移恰为模板值 -1.0（4-1=3.0）
        assertEquals(-1.0, rWood.stats().attribute("attackSpeed", 0), 1e-9);
        assertEquals(4.0 - 1.0, StatFormulas.panelAttackSpeed(rWood.stats().attribute("attackSpeed", 0), StatFormulas.Params.DEFAULT), 1e-9);
        // 铁剑 2.267kg 超出免罚重量 → 额外扣攻速
        double expectedIronOffset = StatFormulas.finalAttackSpeedOffset(-1.0, ironWeight, StatFormulas.Params.DEFAULT);
        assertEquals(expectedIronOffset, rIron.stats().attribute("attackSpeed", 0), 1e-9);
        assertTrue(rIron.stats().attribute("attackSpeed", 0) < rWood.stats().attribute("attackSpeed", 0),
                "武器越重，扣的攻速越多");
    }

    @Test
    void attackSpeedIsClampedToMinimumHalfForVeryHeavyWeapons() {
        MaterialDef heavy = mat("重铅", 1.0, 100.0, 100.0);
        GloryData.setMaterials(Map.of(IRON, heavy));
        GloryData.setWeaponTypes(Map.of(AXE, axe()));
        PartState head = part("axe_head", "axe_head", IRON, 1000, 1000);
        var r = AttributeResolver.resolve(List.of(head), AXE, 1.0f);
        assertTrue(r.ok());
        // 重量 100kg，斧模板 -3.2，重量惩罚远超基础攻速 → 攻速下限 0.5（偏移 = 0.5 - baseAttackSpeed = -3.5）
        assertEquals(-3.5, r.stats().attribute("attackSpeed", 0), 1e-9, "攻速最低为 0.5");
        assertEquals(0.5, StatFormulas.panelAttackSpeed(r.stats().attribute("attackSpeed", 0), StatFormulas.Params.DEFAULT), 1e-9);
        assertEquals(-3.5, StatFormulas.finalAttackSpeedOffset(-3.2 - 50.0, 100.0, StatFormulas.Params.DEFAULT), 1e-9);
    }

    // ------------------------------------------------------------------ 5. 武器模板数值增益（原版木剑/木斧）

    @Test
    void weaponTypesProvideDistinctBonusesLikeVanillaWoodenSwordAndAxe() {
        GloryData.setMaterials(Map.of(WOOD, mat("橡木原木", 0.0, 50.0, 0.7)));
        GloryData.setWeaponTypes(Map.of(SWORD, sword(), AXE, axe()));
        PartState blade = part("blade", "blade", WOOD, 288, 288);
        PartState axeHead = part("axe_head", "axe_head", WOOD, 288, 288);
        var rSword = AttributeResolver.resolve(List.of(blade), SWORD, 1.0f);
        var rAxe = AttributeResolver.resolve(List.of(axeHead), AXE, 1.0f);
        assertTrue(rSword.ok() && rAxe.ok());
        assertEquals(1.0 + 3.0, rSword.stats().attribute("attack", 0), 1e-6, "木剑攻击 1+3");
        assertEquals(4.0 - 1.0, StatFormulas.panelAttackSpeed(rSword.stats().attribute("attackSpeed", 0), StatFormulas.Params.DEFAULT), 1e-6, "木剑攻速 4-1");
        assertEquals(1.0 + 6.0, rAxe.stats().attribute("attack", 0), 1e-6, "木斧攻击 1+6");
        assertEquals(4.0 - 3.2, StatFormulas.panelAttackSpeed(rAxe.stats().attribute("attackSpeed", 0), StatFormulas.Params.DEFAULT), 1e-6, "木斧攻速 4-3.2");
    }

    // ------------------------------------------------------------------ 6. 部件模板数值差异与模板切换

    @Test
    void partTemplateBonusesAndWeightMultiplierChangeStats() {
        GloryData.setMaterials(Map.of(WOOD, mat("橡木原木", 0.0, 50.0, 0.7)));
        GloryData.setWeaponTypes(Map.of(SWORD, sword()));
        GloryData.setPartTemplates(Map.of(
                TPL_STD_BLADE, new PartTemplateDef("标准剑刃", "blade", false, List.of(1000), List.of(0.16f, 0.9f, 0.06f),
                        List.of("base", "tip"), List.of(), List.of("metal"), Map.of(), 1.0),
                TPL_HEAVY_BLADE, new PartTemplateDef("重型剑刃", "blade", false, List.of(1000), List.of(0.24f, 1.05f, 0.1f),
                        List.of("base", "tip"), List.of(), List.of("metal"), Map.of("attack", 1.0, "attackSpeed", -0.2), 1.25)));
        PartState std = part("blade", "blade", TPL_STD_BLADE, WOOD, 288, 288);
        PartState heavy = part("blade", "blade", TPL_HEAVY_BLADE, WOOD, 288, 288);
        var rStd = AttributeResolver.resolve(List.of(std), SWORD, 1.0f);
        var rHeavy = AttributeResolver.resolve(List.of(heavy), SWORD, 1.0f);
        assertTrue(rStd.ok() && rHeavy.ok());
        assertEquals(1.0 + 3.0, rStd.stats().attribute("attack", 0), 1e-6);
        assertEquals(1.0 + 3.0 + 1.0, rHeavy.stats().attribute("attack", 0), 1e-6, "重型剑刃模板 +1 攻击");
        assertEquals(0.202, rStd.stats().attribute("weight", 0), 1e-9);
        assertEquals(0.252, rHeavy.stats().attribute("weight", 0), 1e-9, "重型剑刃自重倍率 1.25");
        assertEquals(-1.0, rStd.stats().attribute("attackSpeed", 0), 1e-6);
        assertEquals(-1.2, rHeavy.stats().attribute("attackSpeed", 0), 1e-6, "重型剑刃模板 -0.2 攻速");
    }

    @Test
    void templateSwitchUpdatesPartTemplateSlotAndSlotTemplates() {
        GloryData.setWeaponTypes(Map.of(SWORD, sword()));
        GloryData.setPartTemplates(Map.of(
                TPL_STD_BLADE, new PartTemplateDef("Blade", "blade", false, List.of(1000), List.of(0.16f, 0.9f, 0.06f), List.of("base", "tip")),
                TPL_STD_GUARD, new PartTemplateDef("Guard", "guard", false, List.of(288), List.of(0.4f, 0.08f, 0.12f), List.of("top", "bottom")),
                TPL_HEAVY_GUARD, new PartTemplateDef("Heavy Guard", "guard", false, List.of(288), List.of(0.46f, 0.1f, 0.16f), List.of("top", "bottom")),
                TPL_STD_POMMEL, new PartTemplateDef("Pommel", "pommel", false, List.of(144), List.of(0.12f, 0.12f, 0.12f), List.of("top", "bottom"))));
        assertEquals(TPL_STD_GUARD, BlueprintEdits.findTemplateForSlot("guard"), "护手槽位默认匹配 standard_guard");
        assertEquals(TPL_STD_POMMEL, BlueprintEdits.findTemplateForSlot("pommel"), "剑首槽位默认匹配 standard_pommel");
        assertEquals(List.of(TPL_STD_GUARD, TPL_HEAVY_GUARD), BlueprintEdits.templatesForSlot("guard"),
                "护手可用模板：standard_guard 优先，其后为其他护手模板");

        Blueprint bp = BlueprintEdits.createEmpty(ResourceLocation.parse("glory_forge:guard_bp"), "护手测试", SWORD);
        bp = BlueprintEdits.addPart(bp, "guard_a", "guard", TPL_STD_GUARD, 288, Optional.empty(),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.empty()).orElseThrow();
        assertEquals(TPL_STD_GUARD, bp.partById("guard_a").orElseThrow().template());

        Blueprint switched = BlueprintEdits.withPartTemplate(bp, "guard_a", TPL_HEAVY_GUARD).orElseThrow();
        assertEquals(TPL_HEAVY_GUARD, switched.partById("guard_a").orElseThrow().template(), "模板可切换");
        assertEquals("guard", switched.partById("guard_a").orElseThrow().slot(), "切换模板保持/同步模板槽位");
        assertEquals(TPL_HEAVY_GUARD, switched.manifest().slotTemplates().get("guard"), "manifest 槽位模板表同步更新");
        assertTrue(BlueprintEdits.withPartTemplate(bp, "guard_a", ResourceLocation.parse("glory_forge:missing")).isEmpty(),
                "未知模板拒绝");
        assertNotEquals(bp.partById("guard_a").orElseThrow().template(), switched.partById("guard_a").orElseThrow().template());
    }

    // ------------------------------------------------------------------ 7. 形态切换沿用新体系

    @Test
    void modernNonPrimaryFormSwitchUsesQualityRatioFixedScaleAndReducedPenalty() {
        GloryData.setWeaponTypes(Map.of(SWORD, sword(), AXE, axe()));
        WeaponStats old = new WeaponStats(Map.of("attack", 5.4, "attackSpeed", -1.3, "durability", 300.0, "weight", 2.267),
                List.of(), SWORD, 1.0f);
        Map<String, Map<String, Double>> partBase = Map.of(
                "blade", Map.of("attack", 2.4, "durability", 300.0, "weight", 2.267));
        FormSwitcher.Result r = FormSwitcher.switchForm(old, partBase, partBase, AXE,
                false, 1.0f, true);
        assertTrue(r.ok());
        // 非主形态：quality=1 → ratio 0.85，类型加成固定 ×0.75；攻击 = 基础 1 + 2.4×0.85 + 6×0.85×0.75
        assertEquals(1.0 + 2.4 * 0.85 + 6.0 * 0.85 * 0.75, r.stats().attribute("attack", 0), 1e-6);
        assertEquals(2.267, r.stats().attribute("weight", 0), 1e-9, "重量不随形态继承衰减");
        double expectedOffset = StatFormulas.finalAttackSpeedOffset(-3.2 * 0.85 * 0.75, 2.267,
                0.60, StatFormulas.Params.DEFAULT);
        assertEquals(expectedOffset, r.stats().attribute("attackSpeed", 0), 1e-9,
                "切换后按降低 40% 的重量惩罚与按比例×0.75 计入的斧类型攻速重算");
        assertEquals(Math.floor(300.0 * 0.85), r.stats().attribute("durability", 0), 1e-6);
        // 旧体系（basisModel=false）适用同样的非主形态比例，仅不额外加基础攻击/重量惩罚
        FormSwitcher.Result legacy = FormSwitcher.switchForm(old, partBase, partBase, AXE,
                false, 1.0f, false);
        assertTrue(legacy.ok());
        assertEquals(2.4 * 0.85 + 6.0 * 0.85 * 0.75, legacy.stats().attribute("attack", 0), 1e-6);
        assertEquals(-3.2 * 0.85 * 0.75, legacy.stats().attribute("attackSpeed", 0), 1e-6);
    }

    @Test
    void rawPartBaseExcludesCoreSlotMultiplierAndTemplateBonuses() {
        GloryData.setMaterials(Map.of(IRON, mat("铁", 2.0, 250.0, 7.87)));
        GloryData.setWeaponTypes(Map.of(SWORD, sword()));
        GloryData.setPartTemplates(Map.of(
                TPL_STD_BLADE, new PartTemplateDef("Blade", "blade", false, List.of(1000),
                        List.of(0.16f, 0.9f, 0.06f), List.of("base", "tip"), List.of(), List.of(),
                        Map.of("attack", 1.0, "attackSpeed", -0.2), 1.25),
                TPL_STD_GUARD, new PartTemplateDef("Guard", "guard", false, List.of(288),
                        List.of(0.4f, 0.08f, 0.12f), List.of("top", "bottom"))));
        PartState core = part("blade", "blade", TPL_STD_BLADE, IRON, 288, 288);
        PartState guard = part("guard", "guard", TPL_STD_GUARD, IRON, 288, 288);
        var full = AttributeResolver.resolvePartBase(List.of(core, guard), SWORD, 1.0f);
        var raw = AttributeResolver.resolvePartBaseRaw(List.of(core, guard), SWORD, 1.0f);
        // 同材料合计 576mb → g=2，各 50% 份额：
        // blade 满基础 = 2×2×0.5×主核心1.35 + 模板攻击 1.0 = 3.7；raw 只保留材料 2×2×0.5 = 2.0（无槽位方向/模板）
        // guard 满基础 = 2×2×0.5×护手0.75 = 1.5；raw = 2.0
        assertEquals(3.7, full.get("blade").get("attack"), 1e-6);
        assertEquals(2.0, raw.get("blade").get("attack"), 1e-6);
        assertEquals(1.5, full.get("guard").get("attack"), 1e-6);
        assertEquals(2.0, raw.get("guard").get("attack"), 1e-6);
        // 主形态模板攻速 -0.2 与模板自重倍率 1.25 仅主形态基础包含；原始基础不含模板攻速但重量仍按物理自重倍率
        assertEquals(-0.2, full.get("blade").get("attackSpeed"), 1e-6);
        assertTrue(!raw.get("blade").containsKey("attackSpeed"), "原始基础不含部件模板攻速加成");
        assertEquals(StatFormulas.round3(7.87 * 288.0 / 1000.0 * 1.25), full.get("blade").get("weight"), 1e-6);
        assertEquals(full.get("blade").get("weight"), raw.get("blade").get("weight"), 1e-9, "重量不因原始基础而改变");
    }

    // ------------------------------------------------------------------ 8. 出厂 JSON 配置

    @Test
    void shippedTemplatesCoverGuardPommelAndCarryDistinctNumbers() throws Exception {
        String base = "/data/glory_forge/glory/part_templates/";
        List<String> names = new ArrayList<>(List.of("standard_blade", "heavy_blade", "standard_grip", "wrapped_grip",
                "magic_core", "standard_guard", "heavy_guard", "standard_pommel", "weighted_pommel",
                "standard_axe_head", "heavy_axe_head", "standard_handle"));
        Map<String, PartTemplateDef> tpls = new java.util.LinkedHashMap<>();
        for (String n : names) {
            tpls.put(n, parse(PartTemplateDef.CODEC, base + n + ".json"));
        }
        assertEquals("guard", tpls.get("standard_guard").slot());
        assertEquals("guard", tpls.get("heavy_guard").slot());
        assertEquals("pommel", tpls.get("standard_pommel").slot());
        assertEquals("pommel", tpls.get("weighted_pommel").slot());
        assertEquals("axe_head", tpls.get("standard_axe_head").slot());
        assertEquals("handle", tpls.get("standard_handle").slot());
        // 护手/剑首不再回退到 standard_blade：存在专属模板且数值有差异
        assertTrue(tpls.get("heavy_guard").attributeBonuses().get("attack") > 0);
        assertTrue(tpls.get("heavy_guard").weightMultiplier() > tpls.get("standard_guard").weightMultiplier());
        assertTrue(tpls.get("weighted_pommel").attributeBonuses().get("attack") > 0);
        assertTrue(tpls.get("weighted_pommel").weightMultiplier() > tpls.get("standard_pommel").weightMultiplier());
        assertTrue(tpls.get("heavy_blade").attributeBonuses().get("attack") > 0);
        assertTrue(tpls.get("heavy_blade").weightMultiplier() > tpls.get("standard_blade").weightMultiplier());
        assertFalse(tpls.get("wrapped_grip").attributeBonuses().equals(tpls.get("standard_grip").attributeBonuses()));

        // 出厂材料均配置密度与正态基准属性（峰值贡献，weight 不再写在 attributeBasis.values）
        for (String m : List.of("iron", "copper", "gold", "diamond", "netherite", "oak_log", "end_stone")) {
            MaterialDef def = parse(MaterialDef.CODEC, "/data/glory_forge/glory/materials/" + m + ".json");
            assertTrue(def.density() > 0.0, m + " 应配置 density");
            assertTrue(def.attributeBasis().enabled(), m + " 应配置 attributeBasis");
            assertEquals(288, def.attributeBasis().basisMb());
            assertFalse(def.attributeBasis().values().containsKey("weight"), m + " 重量改由 density 计算");
        }
        assertEquals(7.87, parse(MaterialDef.CODEC, "/data/glory_forge/glory/materials/iron.json").density(), 1e-9);
        assertEquals(2.0, parse(MaterialDef.CODEC, "/data/glory_forge/glory/materials/iron.json").attributeBasis().values().get("attack"), 1e-9);

        // 武器模板数值：木剑 1+3 / 4-1，木斧 1+6 / 4-3.2
        WeaponTypeDef sword = parse(WeaponTypeDef.CODEC, "/data/glory_forge/glory/weapon_types/sword.json");
        WeaponTypeDef axe = parse(WeaponTypeDef.CODEC, "/data/glory_forge/glory/weapon_types/axe.json");
        assertEquals(3.0, sword.attributeBonuses().get("attack"), 1e-9);
        assertEquals(-1.0, sword.attributeBonuses().get("attackSpeed"), 1e-9);
        assertEquals(6.0, axe.attributeBonuses().get("attack"), 1e-9);
        assertEquals(-3.2, axe.attributeBonuses().get("attackSpeed"), 1e-9);
    }
}
