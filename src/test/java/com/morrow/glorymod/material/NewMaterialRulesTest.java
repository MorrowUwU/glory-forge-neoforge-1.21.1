package com.morrow.glorymod.material;

import static org.junit.jupiter.api.Assertions.*;

import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.blueprint.BlueprintIO;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartConfig;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 新 288 体积属性基准、材料体积规则、白名单/魔法标签材料规则与空蓝图核心槽位测试。 */
class NewMaterialRulesTest {

    private static final ResourceLocation IRON = ResourceLocation.parse("glory_forge:iron");
    private static final ResourceLocation DIAMOND = ResourceLocation.parse("glory_forge:diamond");
    private static final ResourceLocation NETHERITE = ResourceLocation.parse("glory_forge:netherite");
    private static final ResourceLocation OAK = ResourceLocation.parse("glory_forge:oak_log");
    private static final ResourceLocation END_STONE = ResourceLocation.parse("glory_forge:end_stone");
    private static final ResourceLocation SWORD = ResourceLocation.parse("glory_forge:sword");

    @BeforeEach
    void setup() {
        // 新数值体系：values 为峰值(288mb)贡献，面板攻击 = 基础 1 + 武器类型增益 + 材料贡献；密度(g/cm³)用于重量
        MaterialDef iron = new MaterialDef("铁", Map.of("ingot", 144, "block", 1000),
                Map.of("ingot", ResourceLocation.parse("minecraft:iron_ingot"), "block", ResourceLocation.parse("minecraft:iron_block")),
                Map.of(), List.of(), false, Optional.empty(), List.of(1f, 1f, 1f, 1f), List.of("metal"), MaterialDef.MiningSpec.DEFAULT,
                new MaterialDef.AttributeBasis(288, Map.of("attack", 2.0, "durability", 250.0)), 7.87);
        MaterialDef netherite = new MaterialDef("下界合金", Map.of("ingot", 144, "block", 1000),
                Map.of("ingot", ResourceLocation.parse("minecraft:netherite_ingot"), "block", ResourceLocation.parse("minecraft:netherite_block")),
                Map.of(), List.of(), false, Optional.empty(), List.of(1f, 1f, 1f, 1f), List.of("metal"), MaterialDef.MiningSpec.DEFAULT,
                new MaterialDef.AttributeBasis(288, Map.of("attack", 4.0, "durability", 4062.0)), 16.0);
        MaterialDef diamond = new MaterialDef("钻石", Map.of("ingot", 144, "block", 1000),
                Map.of("ingot", ResourceLocation.parse("minecraft:diamond"), "block", ResourceLocation.parse("minecraft:diamond_block")),
                Map.of(), List.of(), false, Optional.empty(), List.of(1f, 1f, 1f, 1f), List.of("metal"), MaterialDef.MiningSpec.DEFAULT,
                new MaterialDef.AttributeBasis(288, Map.of("attack", 3.0)), 3.52);
        MaterialDef endStone = new MaterialDef("末地石", Map.of("block", 1000),
                Map.of("block", ResourceLocation.parse("minecraft:end_stone")),
                Map.of(), List.of(), false, Optional.empty(), List.of(1f, 1f, 1f, 1f), List.of("magic"), MaterialDef.MiningSpec.DEFAULT,
                new MaterialDef.AttributeBasis(288, Map.of("attack", 2.0, "durability", 320.0)), 2.5);
        GloryData.setMaterials(Map.of(IRON, iron, NETHERITE, netherite, DIAMOND, diamond, END_STONE, endStone));
        GloryData.setWeaponTypes(Map.of(SWORD, new WeaponTypeDef("剑", List.of("blade", "guard", "grip"),
                Map.of("attack", 3.0, "attackSpeed", -1.0), List.of(),
                new WeaponTypeDef.ToolStats(1.5f, 2, "stone"), false, 1.0f,
                new WeaponTypeDef.Mechanics("sword", "", false, "none"), List.of("blade"))));
    }

    private static PartState part(String id, String slot, MaterialFill fill, int budget) {
        return new PartState(id, slot, SWORD, "cube", budget,
                fill != null ? List.of(fill) : List.of(), List.of(), TransformData.IDENTITY, false);
    }

    /** 标准正态曲线（σ = 288×0.75 = 216）在 144mb 处的归一化倍数。 */
    private static final double G144 = Math.exp(-0.5 * Math.pow((144.0 - 288.0) / 216.0, 2));
    /** 主核心槽方向：攻击 ×1.35、耐久 ×1.05（docs/52）。 */
    private static final double CORE_ATK = SlotRoles.MAIN_CORE.attack();
    private static final double CORE_DUR = SlotRoles.MAIN_CORE.durability();
    private static final double GUARD_ATK = SlotRoles.GUARD.attack();
    private static final double GUARD_DUR = SlotRoles.GUARD.durability();
    private static final double GRIP_ATK = SlotRoles.GRIP.attack();
    /** 144mb 铁刃（主核心槽 blade）：g144 × 槽位方向 1.35（攻击）/ 1.05（耐久）。 */
    private static final double IRON_BLADE_144 = G144 * CORE_ATK;

    @Test
    void ironVolumeBasisUsesGaussianSlotRoleAndTypeBonus() {
        PartState oneIngot = part("p1", "blade", new MaterialFill(IRON, 144, null, "ingot"), 144);
        PartState twoIngot = part("p1", "blade", new MaterialFill(IRON, 288, null, "block"), 288);
        var r1 = AttributeResolver.resolve(List.of(oneIngot), SWORD, 1.0f);
        assertTrue(r1.ok(), () -> String.valueOf(r1.errors()));
        // 攻击 = 基础 1 + 剑模板 3 + 铁 2×g144×主核心攻 1.35
        assertEquals(1.0 + 3.0 + 2.0 * IRON_BLADE_144, r1.stats().attribute("attack", 0), 1e-3,
                "144mb 铁刃按标准正态曲线(峰值288)与主核心攻击 1.35 结算");
        assertEquals(Math.floor(250.0 * G144 * CORE_DUR), r1.stats().attribute("durability", 0), 1e-6,
                "144mb 铁耐久按正态曲线与主核心耐久 1.05 计算后向下取整");
        // 144mb 铁重量 1.133kg，超出免罚重量 0.25kg → 攻速在剑模板 -1 之外再扣重量惩罚
        double weight144 = StatFormulas.round3(7.87 * 144.0 / 1000.0);
        assertEquals(weight144, r1.stats().attribute("weight", 0), 1e-9, "重量 = 密度×体积/1000");
        assertEquals(StatFormulas.finalAttackSpeedOffset(-1.0, weight144, StatFormulas.Params.DEFAULT),
                r1.stats().attribute("attackSpeed", 0), 1e-6, "攻速偏移来自剑模板(4-1)并按重量扣攻速");

        var r2 = AttributeResolver.resolve(List.of(twoIngot), SWORD, 1.0f);
        assertTrue(r2.ok());
        assertEquals(1.0 + 3.0 + 2.0 * CORE_ATK, r2.stats().attribute("attack", 0), 1e-6,
                "288mb 铁刃位于正态曲线峰值：1 + 3 + 2×1.35 = 6.7");
        assertEquals(Math.floor(250.0 * CORE_DUR), r2.stats().attribute("durability", 0), 1e-6);

        // 两个部件同材料（铁）合计 288mb：g(288)=1，按体积各占 50% 份额 × 各自槽位方向系数
        // blade 50%×1.35 + guard 50%×0.75 → 材料攻击 2×1.0×(0.675+0.375)=2.1
        PartState p2 = part("p2", "guard", new MaterialFill(IRON, 144, null, "ingot"), 144);
        var rSum = AttributeResolver.resolve(List.of(oneIngot, p2), SWORD, 1.0f);
        double expectedSumAtk = 2.0 * 1.0 * (0.5 * CORE_ATK + 0.5 * GUARD_ATK);
        assertEquals(1.0 + 3.0 + expectedSumAtk, rSum.stats().attribute("attack", 0), 1e-3,
                "整武器同材料合计体积 288mb → g=1，按体积份额分摊到 blade/guard 槽位方向");
        assertEquals(Math.floor(250.0 * 1.0 * (0.5 * CORE_DUR + 0.5 * GUARD_DUR)),
                rSum.stats().attribute("durability", 0), 1e-6);

        // 属性区间预览：完美 >= 最差
        var range = AttributeResolver.previewRange(List.of(oneIngot), SWORD, IRON);
        assertTrue(range.best().attribute("attack", 0) >= range.worst().attribute("attack", 0));
        assertTrue(range.best().attribute("attack", 0) > 0);
    }

    @Test
    void splittingSameMaterialAcrossPartsDoesNotFarmVolumeCurve() {
        // 同一材料拆成 4 个 144mb 部件与单个 576mb 部件：总体验证采用整武器合计（g(576)=2），不按部件各自吃峰值
        MaterialDef diamond = GloryData.material(DIAMOND);
        assertEquals(144, diamond.volumes().get("ingot"));
        PartState blade = part("blade", "blade", new MaterialFill(IRON, 144, null, "ingot"), 144);
        PartState guard = part("guard", "guard", new MaterialFill(IRON, 144, null, "ingot"), 144);
        PartState grip = part("grip", "grip", new MaterialFill(IRON, 144, null, "ingot"), 144);
        PartState pommel = part("pommel", "pommel", new MaterialFill(IRON, 144, null, "ingot"), 144);
        var split = AttributeResolver.resolve(List.of(blade, guard, grip, pommel), SWORD, 1.0f);
        PartState big = part("blade", "blade", new MaterialFill(IRON, 576, null, "ingot"), 576);
        var single = AttributeResolver.resolve(List.of(big), SWORD, 1.0f);
        assertTrue(split.ok() && single.ok());
        // 4 部件合计 576mb：g=2，份额各 0.25 → 铁刃(1.35)+护手(0.75)+握柄(0.8)+剑首(0.85)
        double expectedSplit = 2.0 * 2.0 * 0.25 * (CORE_ATK + GUARD_ATK + GRIP_ATK + SlotRoles.POMMEL.attack());
        // 单件 576mb：g=2 全额在主核心 ×1.35
        double expectedSingle = 2.0 * 2.0 * CORE_ATK;
        assertEquals(1.0 + 3.0 + expectedSplit, split.stats().attribute("attack", 0), 1e-3);
        // 拆分不再获得比单件更高的材料效率（各槽位方向系数平均低于主核心时反而更低）
        assertTrue(split.stats().attribute("attack", 0) - 4.0 < single.stats().attribute("attack", 0) - 4.0 + 1e-6,
                "拆分小件不再优于单件");
    }

    @Test
    void previewRangeUsesPerPartPreviewMaterialsAndKeepsRealFills() {
        PartState p1 = part("p1", "blade", null, 288);
        PartState p2 = part("p2", "guard", null, 288);
        var allIron = AttributeResolver.previewRange(List.of(p1, p2), SWORD, Map.of("p1", IRON, "p2", IRON));
        var mixed = AttributeResolver.previewRange(List.of(p1, p2), SWORD, Map.of("p1", IRON, "p2", DIAMOND));
        var allDiamond = AttributeResolver.previewRange(List.of(p1, p2), SWORD, Map.of("p1", DIAMOND, "p2", DIAMOND));
        // 两件同材料 288mb：整武器合计 576mb → g=2，各占 50% 份额；blade 1.35 + guard 0.75 → 2×2×(0.5×1.35+0.5×0.75)=4.2
        assertEquals(1.0 + 3.0 + 2.0 * 2.0 * (0.5 * CORE_ATK + 0.5 * GUARD_ATK),
                allIron.best().attribute("attack", 0), 1e-6, "两件 288mb 铁合计 576mb，按份额分摊槽位方向");
        // 异种材料各自独立吃自己的总量曲线：p1 铁 288(g=1)×1.35 + p2 钻石 288(g=1)×0.75
        assertEquals(1.0 + 3.0 + 2.0 * CORE_ATK + 3.0 * GUARD_ATK, mixed.best().attribute("attack", 0), 1e-6,
                "p1 铁(核心)+p2 钻石(非核心)");
        // 两件钻石合计 576mb → g=2，各 50% 份额
        assertEquals(1.0 + 3.0 + 3.0 * 2.0 * (0.5 * CORE_ATK + 0.5 * GUARD_ATK),
                allDiamond.best().attribute("attack", 0), 1e-6, "两件钻石合计 576mb");

        // 已有真实 fills 的部件不套用预览材料，仍按实际填充计算；grip 材料攻击 ×0.80（非主核心）
        PartState filled = part("p3", "grip", new MaterialFill(IRON, 144, null, "ingot"), 144);
        var real = AttributeResolver.previewRange(List.of(filled), SWORD, Map.of("p3", DIAMOND));
        assertEquals(1.0 + 3.0 + 2.0 * G144 * GRIP_ATK, real.best().attribute("attack", 0), 1e-3,
                "真实填充优先于预览材料且 grip 按握柄方向系数 0.80");
    }

    @Test
    void netheriteOneIngotUsesGaussianCurveCoreMultiplierAndTypeBonus() {
        PartState n = part("blade", "blade", new MaterialFill(NETHERITE, 144, null, "ingot"), 144);
        var r = AttributeResolver.resolve(List.of(n), SWORD, 1.0f);
        assertTrue(r.ok());
        assertEquals(1.0 + 3.0 + 4.0 * IRON_BLADE_144, r.stats().attribute("attack", 0), 1e-3,
                "下界合金 1 锭(144mb) 攻击 = 1 + 3 + 4×g144×1.35");
        assertEquals(Math.floor(4062.0 * G144 * CORE_DUR), r.stats().attribute("durability", 0), 1e-6);
    }

    @Test
    void metalTagConsumesIngotsLinearlyWithoutBlockCliff() {
        MaterialDef iron = GloryData.material(IRON);
        assertEquals("ingot", MaterialCostRules.effectiveForm(iron, "ingot", 144));
        assertEquals("ingot", MaterialCostRules.effectiveForm(iron, "ingot", 288), "288mb 及以下消耗锭");
        assertEquals("ingot", MaterialCostRules.effectiveForm(iron, "block", 288), "指定块也统一按锭计价");
        assertEquals("ingot", MaterialCostRules.effectiveForm(iron, "ingot", 289), "超过 288mb 仍按锭，不再跳块");
        assertEquals("ingot", MaterialCostRules.effectiveForm(iron, "block", 1000));

        var e1 = MaterialCostCalculator.entryForFill(new MaterialFill(IRON, 144, null, "ingot"), GloryData::material);
        assertEquals(ResourceLocation.parse("minecraft:iron_ingot"), e1.getKey());
        assertEquals(1, e1.getValue());
        var e2 = MaterialCostCalculator.entryForFill(new MaterialFill(IRON, 288, null, "block"), GloryData::material);
        assertEquals(ResourceLocation.parse("minecraft:iron_ingot"), e2.getKey(), "288mb 铁扣铁锭（2 个）");
        assertEquals(2, e2.getValue());
        var e3 = MaterialCostCalculator.entryForFill(new MaterialFill(IRON, 289, null, "ingot"), GloryData::material);
        assertEquals(ResourceLocation.parse("minecraft:iron_ingot"), e3.getKey(), "289mb 铁扣 3 个铁锭而非铁块");
        assertEquals(3, e3.getValue());

        // 金属标签统一规则：下界合金同属 metal，288mb 用 2 锭，289mb 用 3 锭，1296mb 用 9 锭
        PartState atLimit = part("p", "blade", new MaterialFill(NETHERITE, 288, null, "ingot"), 288);
        assertTrue(PartMaterialRules.validatePartsForAssembly(List.of(atLimit), GloryData::material).isEmpty());
        PartState over = part("p", "blade", new MaterialFill(NETHERITE, 289, null, "ingot"), 289);
        assertTrue(PartMaterialRules.validatePartsForAssembly(List.of(over), GloryData::material).isEmpty(),
                "下界合金属于 metal 标签，超过 288mb 仍按锭计价且允许");
        var ne = MaterialCostCalculator.entryForFill(new MaterialFill(NETHERITE, 289, null, "ingot"), GloryData::material);
        assertEquals(ResourceLocation.parse("minecraft:netherite_ingot"), ne.getKey());
        assertEquals(3, ne.getValue(), "289mb 下界合金 = 3 锭");
        var neBlock = MaterialCostCalculator.entryForFill(new MaterialFill(NETHERITE, 1296, null, "block"), GloryData::material);
        assertEquals(ResourceLocation.parse("minecraft:netherite_ingot"), neBlock.getKey());
        assertEquals(9, neBlock.getValue(), "1296mb = 1 块 = 9 锭");
    }

    @Test
    void defaultPartsUseTemplateWhitelistAndMagicPartsUseMagicTaggedMaterialsOnly() {
        MaterialDef iron = GloryData.material(IRON), diamond = GloryData.material(DIAMOND), endStone = GloryData.material(END_STONE);
        PartState normal = part("p", "blade", null, 288);
        // 模板未声明白名单时默认允许非魔法材料
        assertTrue(PartMaterialRules.allowsMaterial(normal, null, IRON, iron));
        assertFalse(PartMaterialRules.allowsMaterial(normal, null, END_STONE, endStone), "默认部件不能使用魔法材料");

        // 模板声明了白名单：只允许白名单内材料（旧 PartConfig 过滤字段不再生效）
        PartTemplateDef whitelistTpl = new PartTemplateDef("Blade", "blade", false, List.of(1000),
                List.of(0.16f, 0.9f, 0.06f), List.of("base"), List.of(IRON), List.of());
        assertTrue(PartMaterialRules.allowsMaterial(normal, whitelistTpl, IRON, iron));
        assertFalse(PartMaterialRules.allowsMaterial(normal, whitelistTpl, DIAMOND, diamond), "白名单外材料不可用");
        PartState legacyFiltered = normal.withConfig(new PartConfig(0xFF112233, "whitelist", List.of(DIAMOND.toString())));
        assertFalse(PartMaterialRules.allowsMaterial(legacyFiltered, whitelistTpl, DIAMOND, diamond),
                "旧部件过滤配置不再覆盖模板白名单");

        // 勾选魔法部件后只能由带 magic 标签的材料制作
        PartState magic = normal.withConfig(PartConfig.DEFAULT);
        PartState magicPart = new PartState(magic.partId(), magic.slot(), magic.templateId(), magic.meshId(), magic.budgetMb(),
                List.of(), List.of(), magic.transform(), true, null, magic.meshSize(), magic.gems(), magic.config());
        assertTrue(PartMaterialRules.allowsMaterial(magicPart, whitelistTpl, END_STONE, endStone), "魔法部件允许魔法标签材料");
        assertFalse(PartMaterialRules.allowsMaterial(magicPart, whitelistTpl, IRON, iron), "魔法部件不允许普通材料");
    }

    @Test
    void sequentialDefaultCubesTouchAndSatisfyCoreSlotWhenFilled() {
        Blueprint empty = BlueprintEdits.createEmpty(ResourceLocation.parse("glory_forge:touch_bp"), "t", SWORD);
        Blueprint bp = BlueprintEdits.addPart(empty, "blade_a", "blade",
                BlueprintEdits.findTemplateForSlot("blade"), 288, Optional.empty(),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.empty()).orElseThrow();
        bp = BlueprintEdits.addPart(bp, "grip_a", "grip",
                BlueprintEdits.findTemplateForSlot("grip"), 144, Optional.empty(),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.empty()).orElseThrow();
        List<PartState> parts = new java.util.ArrayList<>(BlueprintEdits.toPartStates(bp, List.of()));
        assertTrue(com.morrow.glorymod.form.FloatingCheck.physicalFloatingPartIds(parts, 0.05).isEmpty(),
                "连续新建的默认方块必须物理接触不浮空");

        // 只建核心剑刃（不给握柄）且材料按块填满体积：组装校验在核心槽位与材料填充上应通过（铁铜>144自动用块）
        PartState bladeOnly = parts.get(0).withFills(List.of(new MaterialFill(IRON, 288, null, "block")));
        var val = com.morrow.glorymod.assembly.AssemblyRules.validate(
                List.of(bladeOnly), List.of("blade"), 0.25, 0.05);
        assertFalse(val.errors().contains(com.morrow.glorymod.assembly.AssemblyRules.Error.REQUIRED_SLOT_MISSING));
        assertFalse(val.errors().contains(com.morrow.glorymod.assembly.AssemblyRules.Error.MISSING_MATERIAL));
        // 缺核心槽位 blade 时必须报 REQUIRED_SLOT_MISSING
        PartState gripOnly = parts.get(1).withFills(List.of(new MaterialFill(IRON, 144, null, "ingot")));
        var valMissing = com.morrow.glorymod.assembly.AssemblyRules.validate(
                List.of(gripOnly), List.of("blade"), 0.25, 0.05);
        assertTrue(valMissing.errors().contains(com.morrow.glorymod.assembly.AssemblyRules.Error.REQUIRED_SLOT_MISSING));
    }

    @Test
    void createEmptyBlueprintHasZeroPartsCoreSlotsAndConfigRoundTrip() throws Exception {
        Blueprint empty = BlueprintEdits.createEmpty(ResourceLocation.parse("glory_forge:test_empty"), "测试空图", SWORD);
        assertEquals(0, empty.parts().size(), "新建蓝图初始空无一物");
        assertEquals(List.of("blade", "grip"), empty.manifest().requiredSlots(), "必需槽位 = 核心槽位：主核心剑刃 + 握柄 grip");

        Blueprint withPart = BlueprintEdits.addPart(empty, "blade_a", "blade",
                BlueprintEdits.findTemplateForSlot("blade"), 288, Optional.empty(),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.empty()).orElseThrow();
        assertEquals(1, withPart.parts().size());
        assertEquals(288, withPart.parts().get(0).part().budgetMb());
        PartConfig colored = new PartConfig(0xFFABCDEF, "all", List.of());
        Blueprint customized = BlueprintEdits.withPartConfig(withPart, "blade_a", colored).orElseThrow();
        String json = BlueprintIO.toJsonString(customized);
        Blueprint decoded = BlueprintIO.fromJsonString(json).orElseThrow();
        assertEquals(colored, decoded.parts().get(0).part().config(), "颜色 config 随蓝图 JSON 往返保留");
        List<PartState> states = BlueprintEdits.toPartStates(decoded, List.of());
        assertEquals(colored, states.get(0).config(), "转运行时 PartState 保留 config");
    }
}
