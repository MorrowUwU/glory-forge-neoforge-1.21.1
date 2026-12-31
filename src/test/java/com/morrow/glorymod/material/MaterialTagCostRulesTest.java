package com.morrow.glorymod.material;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 按材料标签统一配置的消耗规则：metal 阈值 / wood 原木每 1000 / other 每 144 / magic 独立、向上取整与逐部件独立。 */
class MaterialTagCostRulesTest {

    private static final ResourceLocation IRON_INGOT = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation IRON_BLOCK = ResourceLocation.parse("minecraft:iron_block");
    private static final ResourceLocation OAK_LOG = ResourceLocation.parse("minecraft:oak_log");
    private static final ResourceLocation END_STONE = ResourceLocation.parse("minecraft:end_stone");
    private static final ResourceLocation DIAMOND = ResourceLocation.parse("minecraft:diamond");
    private static final ResourceLocation WEIRD = ResourceLocation.parse("minecraft:amethyst_shard");

    private static MaterialDef metal() {
        return new MaterialDef("铁", Map.of("ingot", 144, "block", 1000),
                Map.of("ingot", IRON_INGOT, "block", IRON_BLOCK),
                Map.of(), List.of(), false, Optional.empty(), List.of(), List.of("metal"));
    }

    private static MaterialDef wood() {
        return new MaterialDef("橡木原木", Map.of("block", 1000), Map.of("block", OAK_LOG),
                Map.of(), List.of(), false, Optional.empty(), List.of(), List.of("wood"));
    }

    private static MaterialDef magic() {
        return new MaterialDef("末地石", Map.of("block", 1000), Map.of("block", END_STONE),
                Map.of(), List.of(), false, Optional.empty(), List.of(), List.of("magic"));
    }

    private static MaterialDef other(String tag) {
        return new MaterialDef("晶石", Map.of("gem", 1000), Map.of("gem", DIAMOND),
                Map.of(), List.of(), false, Optional.empty(), List.of(), List.of(tag));
    }

    @Test
    void tagKindsClassifyMaterialsWithMagicIndependent() {
        assertEquals(MaterialCostRules.Kind.METAL, MaterialCostRules.kindOf(metal()));
        assertEquals(MaterialCostRules.Kind.WOOD, MaterialCostRules.kindOf(wood()));
        assertEquals(MaterialCostRules.Kind.MAGIC, MaterialCostRules.kindOf(magic()));
        assertEquals(MaterialCostRules.Kind.OTHER, MaterialCostRules.kindOf(other("gem")), "自定义标签归入 other");
        assertEquals(MaterialCostRules.Kind.OTHER, MaterialCostRules.kindOf(other("crystal")));
        // 无标签材料也回退到 other
        MaterialDef untagged = new MaterialDef("无标签", Map.of("gem", 1000), Map.of("gem", WEIRD),
                Map.of(), List.of(), false, Optional.empty(), List.of());
        assertEquals(MaterialCostRules.Kind.OTHER, MaterialCostRules.kindOf(untagged));
        // magic 可以与其他标签并存：同时带 metal + magic 时按 metal 规则消耗，magic 仍作为魔法材料标签生效
        MaterialDef dualMetalMagic = new MaterialDef("魔法金属", Map.of("ingot", 144, "block", 1000),
                Map.of("ingot", IRON_INGOT, "block", IRON_BLOCK),
                Map.of(), List.of(), false, Optional.empty(), List.of(), List.of("metal", "magic"));
        assertEquals(MaterialCostRules.Kind.METAL, MaterialCostRules.kindOf(dualMetalMagic));
        assertTrue(com.morrow.glorymod.material.PartMaterialRules.isMagicMaterial(dualMetalMagic),
                "magic 标签仍保留（可同时用于魔法部件白名单）");
        var dual288 = MaterialCostRules.quoteForVolume(dualMetalMagic, "ingot", 288).orElseThrow();
        assertEquals(IRON_INGOT, dual288.itemId());
        assertEquals(2, dual288.units(), "metal+magic 并存按 metal 阈值规则 288mb = 2 锭");
        var dual289 = MaterialCostRules.quoteForVolume(dualMetalMagic, "ingot", 289).orElseThrow();
        assertEquals(IRON_INGOT, dual289.itemId(), "metal+magic 按 metal 规则统一用锭");
        assertEquals(3, dual289.units(), "289mb → ceil(289/144)=3 锭");

        // magic 与 wood 并存：按 wood 规则（每 1000mb 1 个原木）
        MaterialDef dualWoodMagic = new MaterialDef("魔法原木", Map.of("block", 1000), Map.of("block", OAK_LOG),
                Map.of(), List.of(), false, Optional.empty(), List.of(), List.of("wood", "magic"));
        assertEquals(MaterialCostRules.Kind.WOOD, MaterialCostRules.kindOf(dualWoodMagic));
        assertEquals(1000, MaterialCostRules.unitMb(dualWoodMagic, 288), "wood+magic 并存按 wood 规则");

        // magic 与自定义 other 标签并存（无 metal/wood）：按 magic 独立规则，不落入 other 的 144
        MaterialDef dualOtherMagic = new MaterialDef("魔法晶石", Map.of("gem", 1000), Map.of("gem", DIAMOND),
                Map.of(), List.of(), false, Optional.empty(), List.of(), List.of("gem", "magic"));
        assertEquals(MaterialCostRules.Kind.MAGIC, MaterialCostRules.kindOf(dualOtherMagic));
        assertEquals(1000, MaterialCostRules.unitMb(dualOtherMagic, 288), "magic+other 并存按 magic 1000 规则");
    }

    @Test
    void metalTagIsPricedInIngotsLinearlyWithoutBlockCliff() {
        MaterialDef iron = metal();
        MaterialCostRules.Params p = MaterialCostRules.Params.DEFAULT;
        assertEquals("ingot", MaterialCostRules.effectiveForm(iron, "ingot", 288, p));
        assertEquals("ingot", MaterialCostRules.effectiveForm(iron, "ingot", 289, p), "超过 288mb 仍按锭，无跳块");
        assertEquals("ingot", MaterialCostRules.effectiveForm(iron, "block", 1000, p), "指定块也统一按锭计价");

        var q288 = MaterialCostRules.quoteForVolume(iron, "ingot", 288, p).orElseThrow();
        assertEquals(IRON_INGOT, q288.itemId());
        assertEquals(144, q288.unitMb());
        assertEquals(2, q288.units(), "288mb 铁 = 2 锭");

        var q289 = MaterialCostRules.quoteForVolume(iron, "ingot", 289, p).orElseThrow();
        assertEquals(IRON_INGOT, q289.itemId());
        assertEquals(144, q289.unitMb());
        assertEquals(3, q289.units(), "289mb 铁 = ceil(289/144)=3 锭");

        var q432 = MaterialCostRules.quoteForVolume(iron, "ingot", 432, p).orElseThrow();
        assertEquals(3, q432.units(), "432mb = 3 锭");

        var q1000 = MaterialCostRules.quoteForVolume(iron, "block", 1000, p).orElseThrow();
        assertEquals(IRON_INGOT, q1000.itemId());
        assertEquals(7, q1000.units(), "1000mb 铁 = ceil(1000/144)=7 锭");

        var q1296 = MaterialCostRules.quoteForVolume(iron, "block", 1296, p).orElseThrow();
        assertEquals(9, q1296.units(), "1296mb = 9 锭 = 1 块铁（块与 9 锭等量）");
    }

    @Test
    void woodTagIsOneLogPer1000mbWithCeil() {
        MaterialDef oak = wood();
        MaterialCostRules.Params p = MaterialCostRules.Params.DEFAULT;
        assertEquals(MaterialCostRules.Kind.WOOD, MaterialCostRules.kindOf(oak));
        assertEquals("block", MaterialCostRules.effectiveForm(oak, "ingot", 1000, p), "仅原木 block 形态（忽略 ingot 偏好）");
        assertEquals(1000, MaterialCostRules.unitMb(oak, 500, p));

        var q288 = MaterialCostRules.quoteForVolume(oak, "ingot", 288, p).orElseThrow();
        assertEquals(OAK_LOG, q288.itemId());
        assertEquals(1, q288.units(), "288mb 原木向上取整 = 1 个原木");
        var q1000 = MaterialCostRules.quoteForVolume(oak, null, 1000, p).orElseThrow();
        assertEquals(1, q1000.units());
        var q1001 = MaterialCostRules.quoteForVolume(oak, null, 1001, p).orElseThrow();
        assertEquals(2, q1001.units(), "1001mb → ceil(1001/1000)=2 个原木");
        var q2500 = MaterialCostRules.quoteForVolume(oak, null, 2500, p).orElseThrow();
        assertEquals(3, q2500.units(), "2500mb → 3 个原木");
    }

    @Test
    void otherTagsConsumeOneItemPer144mb() {
        MaterialDef gem = other("gem");
        MaterialCostRules.Params p = MaterialCostRules.Params.DEFAULT;
        assertEquals(MaterialCostRules.Kind.OTHER, MaterialCostRules.kindOf(gem));
        assertEquals(144, MaterialCostRules.unitMb(gem, 1000, p), "其他标签统一 144mb/个，不受材料 JSON volumes(1000) 影响");
        assertEquals(DIAMOND, MaterialCostRules.quoteForVolume(gem, null, 1, p).orElseThrow().itemId());
        assertEquals(1, MaterialCostRules.quoteForVolume(gem, null, 144, p).orElseThrow().units());
        assertEquals(2, MaterialCostRules.quoteForVolume(gem, null, 145, p).orElseThrow().units(), "145mb 向上取整 = 2");
        assertEquals(2, MaterialCostRules.quoteForVolume(gem, null, 288, p).orElseThrow().units());
        assertEquals(3, MaterialCostRules.quoteForVolume(gem, null, 289, p).orElseThrow().units());

        // 无标签材料同样按其他标签 144 规则
        MaterialDef untagged = new MaterialDef("无标签", Map.of("gem", 1000), Map.of("gem", WEIRD),
                Map.of(), List.of(), false, Optional.empty(), List.of());
        var q = MaterialCostRules.quoteForVolume(untagged, null, 300, p).orElseThrow();
        assertEquals(WEIRD, q.itemId());
        assertEquals(3, q.units(), "300mb → ceil(300/144)=3");
    }

    @Test
    void magicTagIsConfiguredIndependentlyAndNotGroupedWithOther() {
        MaterialDef endStone = magic();
        MaterialCostRules.Params p = MaterialCostRules.Params.DEFAULT;
        assertEquals(MaterialCostRules.Kind.MAGIC, MaterialCostRules.kindOf(endStone));
        assertEquals(1000, MaterialCostRules.unitMb(endStone, 288, p), "magic 默认 1000mb/个，不走 other 的 144");
        var q288 = MaterialCostRules.quoteForVolume(endStone, "ingot", 288, p).orElseThrow();
        assertEquals(END_STONE, q288.itemId());
        assertEquals(1, q288.units(), "288mb 末地石按 magic 独立规则 = 1 个（非 other 的 2 个）");
        assertEquals(2, MaterialCostRules.quoteForVolume(endStone, null, 1001, p).orElseThrow().units());

        // magic 独立参数可单独覆盖，不影响 metal/wood/other
        MaterialCostRules.Params customMagic = new MaterialCostRules.Params(288, 144, 1000, 1000, 144, 200);
        assertEquals(200, MaterialCostRules.unitMb(endStone, 288, customMagic));
        assertEquals(2, MaterialCostRules.quoteForVolume(endStone, null, 288, customMagic).orElseThrow().units(),
                "magicUnitMb=200 时 288mb → ceil(288/200)=2 个");
        assertEquals(1000, MaterialCostRules.unitMb(wood(), 288, customMagic), "wood 规则不受 magic 参数影响");
        assertEquals(144, MaterialCostRules.unitMb(other("gem"), 288, customMagic), "other 规则不受 magic 参数影响");
        assertEquals(144, MaterialCostRules.unitMb(metal(), 288, customMagic), "metal 锭单位不受 magic 参数影响");
    }

    @Test
    void paramsAllowPerTagConfigOverrides() {
        MaterialDef iron = metal();
        // 金属锭 72（不再有阈值跳块）；木材 500；其他 100；魔法 2000
        MaterialCostRules.Params p = new MaterialCostRules.Params(300, 72, 2000, 500, 100, 2000);
        assertEquals("ingot", MaterialCostRules.effectiveForm(iron, "ingot", 300, p));
        assertEquals("ingot", MaterialCostRules.effectiveForm(iron, "ingot", 301, p), "金属仍按锭，不受阈值/块参数影响");
        var ingot = MaterialCostRules.quoteForVolume(iron, "ingot", 145, p).orElseThrow();
        assertEquals(72, ingot.unitMb());
        assertEquals(3, ingot.units(), "145mb / 72 → ceil=3 锭");
        var big = MaterialCostRules.quoteForVolume(iron, "block", 3001, p).orElseThrow();
        assertEquals(IRON_INGOT, big.itemId());
        assertEquals(72, big.unitMb());
        assertEquals(42, big.units(), "3001mb / 72 → ceil=42 锭");
        assertEquals(1, MaterialCostRules.quoteForVolume(wood(), null, 100, p).orElseThrow().units(),
                "woodUnitMb=500 时 100mb → 1 个原木");
        assertEquals(2, MaterialCostRules.quoteForVolume(other("gem"), null, 101, p).orElseThrow().units(),
                "otherUnitMb=100 时 101mb → 2 个");
        assertEquals(1, MaterialCostRules.quoteForVolume(magic(), null, 1900, p).orElseThrow().units(),
                "magicUnitMb=2000 时 1900mb → 1 个");
    }

    @Test
    void costIsAggregatedAcrossPartsWithUpwardRounding() {
        MaterialDef oak = wood();
        MaterialDef iron = metal();
        ResourceLocation oakId = ResourceLocation.parse("glory_forge:oak_log");
        ResourceLocation ironId = ResourceLocation.parse("glory_forge:iron");
        Map<ResourceLocation, MaterialDef> map = Map.of(oakId, oak, ironId, iron);

        PartState woodA = new PartState("a", "blade", ironId, "cube", 600,
                List.of(new MaterialFill(oakId, 100, null, "block")), List.of(), TransformData.IDENTITY, false);
        PartState woodB = new PartState("b", "blade", ironId, "cube", 600,
                List.of(new MaterialFill(oakId, 100, null, "block")), List.of(), TransformData.IDENTITY, false);
        Map<ResourceLocation, Integer> woodCost = MaterialCostCalculator.compute(List.of(woodA, woodB), map::get);
        assertEquals(1, woodCost.get(OAK_LOG).intValue(), "两个部件各 100mb 原木：整把合计 200mb → ceil(200/1000)=1 个原木");

        PartState mixedPart = new PartState("c", "blade", ironId, "cube", 2000,
                List.of(new MaterialFill(oakId, 600, "body", "block"),
                        new MaterialFill(oakId, 500, "edge", "block")),
                List.of(), TransformData.IDENTITY, false);
        assertEquals(2, MaterialCostCalculator.compute(List.of(mixedPart), map::get).get(OAK_LOG).intValue(),
                "同一部件 600+500=1100mb 合并后 ceil(1100/1000)=2 个原木");

        PartState ironPart = new PartState("d", "blade", ironId, "cube", 1000,
                List.of(new MaterialFill(ironId, 145, null, "ingot")), List.of(), TransformData.IDENTITY, false);
        Map<ResourceLocation, Integer> ironCost = MaterialCostCalculator.compute(List.of(ironPart), map::get);
        assertEquals(2, ironCost.get(IRON_INGOT).intValue(), "145mb 铁 → ceil(145/144)=2 锭");
        assertFalse(ironCost.containsKey(IRON_BLOCK));
    }

    @Test
    void fillQuoteUsesTagRuleUnitsAndForm() {
        var woodQuote = MaterialCostRules.fillQuote(wood(), "ingot", 2000, 1500, 0).orElseThrow();
        assertEquals("block", woodQuote.form());
        assertEquals(OAK_LOG, woodQuote.itemId());
        assertEquals(1000, woodQuote.unitMb());
        assertEquals(2, woodQuote.units(), "剩余 1500mb 原木向上取整 = 2 个原木并填满剩余体积");
        assertEquals(1500, woodQuote.volumeMb());

        var metalQuote = MaterialCostRules.fillQuote(metal(), "ingot", 288, 288, 0).orElseThrow();
        assertEquals("ingot", metalQuote.form());
        assertEquals(IRON_INGOT, metalQuote.itemId());
        assertEquals(144, metalQuote.unitMb());
        assertEquals(2, metalQuote.units());
        assertEquals(288, metalQuote.volumeMb());
        var metalBig = MaterialCostRules.fillQuote(metal(), "block", 289, 289, 0).orElseThrow();
        assertEquals("ingot", metalBig.form(), "金属统一按锭");
        assertEquals(IRON_INGOT, metalBig.itemId());
        assertEquals(144, metalBig.unitMb());
        assertEquals(3, metalBig.units(), "289mb 铁按锭向上取整 3 锭");
        assertEquals(289, metalBig.volumeMb());
    }
}
