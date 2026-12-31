package com.morrow.glorymod.material;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class MaterialCostCalculatorTest {

    private static final ResourceLocation IRON = ResourceLocation.fromNamespaceAndPath("glory_forge", "iron");
    private static final ResourceLocation COPPER = ResourceLocation.fromNamespaceAndPath("glory_forge", "copper");
    private static final ResourceLocation INGOT = ResourceLocation.withDefaultNamespace("iron_ingot");
    private static final ResourceLocation BLOCK = ResourceLocation.withDefaultNamespace("iron_block");
    private static final ResourceLocation COPPER_INGOT = ResourceLocation.withDefaultNamespace("copper_ingot");

    private static MaterialDef ironDef() {
        return new MaterialDef("铁", Map.of("ingot", 144, "block", 1000),
                Map.of("ingot", INGOT, "block", BLOCK), Map.of(), List.of(), false,
                Optional.empty(), List.of(), List.of("metal"));
    }

    private static PartState partWithFills(String id, List<MaterialFill> fills) {
        return new PartState(id, "blade", IRON, "cube", 2000, fills, List.of(), TransformData.IDENTITY, false);
    }

    private static FunctionLookup lookup() {
        return id -> id.equals(IRON) ? ironDef() : id.equals(COPPER)
                ? new MaterialDef("铜", Map.of("ingot", 144), Map.of("ingot", COPPER_INGOT),
                        Map.of(), List.of(), false, Optional.empty(), List.of(), List.of("metal"))
                : null;
    }

    @FunctionalInterface
    interface FunctionLookup extends java.util.function.Function<ResourceLocation, MaterialDef> {
    }

    @Test
    void mergesSameItemAcrossPartsAndRoundsUpFractionalUnits() {
        PartState a = partWithFills("a", List.of(new MaterialFill(IRON, 145, null, "ingot"))); // ceil(145/144)=2
        PartState b = partWithFills("b", List.of(new MaterialFill(IRON, 144, null, "ingot")));  // 1
        Map<ResourceLocation, Integer> cost = MaterialCostCalculator.compute(List.of(a, b), lookup());
        assertEquals(1, cost.size());
        assertEquals(3, cost.get(INGOT).intValue());
    }

    @Test
    void nonPositiveVolumeAndUnknownMaterialAreIgnored() {
        PartState a = partWithFills("a", List.of(
                new MaterialFill(IRON, 0, null, "ingot"),
                new MaterialFill(IRON, -50, null, "ingot"),
                new MaterialFill(ResourceLocation.fromNamespaceAndPath("glory_forge", "missing"), 200, null, "ingot")));
        assertEquals(Map.of(), MaterialCostCalculator.compute(List.of(a), lookup()));
        assertEquals(Map.of(), MaterialCostCalculator.compute(null, lookup()));
    }

    @Test
    void fallsBackToBlockOrIngotWhenPreferredFormInvalid() {
        assertEquals("block", MaterialCostCalculator.resolveForm(ironDef(), "nugget"));
        assertEquals("block", MaterialCostCalculator.resolveForm(ironDef(), null));
        // 铜只有 ingot：偏好 block 不存在时回落 ingot
        MaterialDef copper = lookup().apply(COPPER);
        assertEquals("ingot", MaterialCostCalculator.resolveForm(copper, "block"));

        PartState p = partWithFills("p", List.of(new MaterialFill(IRON, 2500, null, "unknown_form")));
        Map<ResourceLocation, Integer> cost = MaterialCostCalculator.compute(List.of(p), lookup());
        assertEquals(18, cost.get(INGOT).intValue(), "金属统一按锭计价：ceil(2500/144)=18 锭");
    }

    @Test
    void multipleFormsProduceSeparateItemEntries() {
        PartState p = partWithFills("p", List.of(
                new MaterialFill(IRON, 144, null, "ingot"),
                new MaterialFill(COPPER, 300, null, "ingot")));
        Map<ResourceLocation, Integer> cost = MaterialCostCalculator.compute(List.of(p), lookup());
        assertEquals(1, cost.get(INGOT).intValue());
        assertEquals(3, cost.get(COPPER_INGOT).intValue(), "ceil(300/144)=3");
    }

    @Test
    void metalCostIsLinearInIngotsAndAggregatesAcrossParts() {
        MaterialDef iron = ironDef();
        FunctionLookup th = id -> id.equals(IRON) ? iron : null;

        PartState at288 = partWithFills("a", List.of(new MaterialFill(IRON, 288, null, "ingot")));
        Map<ResourceLocation, Integer> c288 = MaterialCostCalculator.compute(List.of(at288), th);
        assertEquals(2, c288.get(INGOT).intValue(), "288mb = 2 个铁锭");
        assertEquals(null, c288.get(BLOCK));

        PartState at289 = partWithFills("b", List.of(new MaterialFill(IRON, 289, null, "ingot")));
        Map<ResourceLocation, Integer> c289 = MaterialCostCalculator.compute(List.of(at289), th);
        assertEquals(3, c289.get(INGOT).intValue(), "289mb = ceil(289/144)=3 个铁锭（无跳块断崖）");
        assertEquals(null, c289.get(BLOCK));

        // 同一部件内多次同材料填充合并后再取整
        PartState splitPart = partWithFills("c", List.of(
                new MaterialFill(IRON, 144, "body", "ingot"),
                new MaterialFill(IRON, 145, "edge", "ingot")));
        assertEquals(3, MaterialCostCalculator.compute(List.of(splitPart), th).get(INGOT).intValue(),
                "144+145=289mb 合并 → 3 锭");

        // 跨部件按整把武器同材料总量合并取整：两个部件各 289 → 578mb → ceil(578/144)=5 锭
        PartState other = partWithFills("d", List.of(new MaterialFill(IRON, 289, null, "ingot")));
        assertEquals(5, MaterialCostCalculator.compute(List.of(at289, other), th).get(INGOT).intValue(),
                "跨部件同材料合计 578mb → 5 锭（不再逐部件各自取整）");

        // 拆成多个 144mb 小件与单个大件同价：4×144=576mb → 4 锭，不再因拆分省料
        PartState s1 = partWithFills("s1", List.of(new MaterialFill(IRON, 144, null, "ingot")));
        PartState s2 = partWithFills("s2", List.of(new MaterialFill(IRON, 144, null, "ingot")));
        PartState s3 = partWithFills("s3", List.of(new MaterialFill(IRON, 144, null, "ingot")));
        PartState s4 = partWithFills("s4", List.of(new MaterialFill(IRON, 144, null, "ingot")));
        assertEquals(4, MaterialCostCalculator.compute(List.of(s1, s2, s3, s4), th).get(INGOT).intValue());
    }

    @Test
    void oakLogUsesOneLogPer1000RoundedUp() {
        MaterialDef oak = new MaterialDef("橡木原木", Map.of("block", 1000),
                Map.of("block", ResourceLocation.parse("minecraft:oak_log")),
                Map.of(), List.of(), false, Optional.empty(), List.of(), List.of("wood"));
        ResourceLocation oakId = ResourceLocation.parse("glory_forge:oak_log");
        FunctionLookup oakLookup = id -> id.equals(oakId) ? oak : null;
        ResourceLocation oakItem = ResourceLocation.parse("minecraft:oak_log");

        PartState small = new PartState("blade", "blade", IRON, "cube", 288,
                List.of(new MaterialFill(oakId, 288, null, "block")), List.of(), TransformData.IDENTITY, false);
        Map<ResourceLocation, Integer> smallCost = MaterialCostCalculator.compute(List.of(small), oakLookup);
        assertEquals(1, smallCost.get(oakItem).intValue(), "288mb 橡木原木向上取整 = 1 个原木");

        PartState exact = new PartState("b", "blade", IRON, "cube", 1000,
                List.of(new MaterialFill(oakId, 1000, null, "block")), List.of(), TransformData.IDENTITY, false);
        assertEquals(1, MaterialCostCalculator.compute(List.of(exact), oakLookup).get(oakItem).intValue(),
                "1000mb = 1 个原木");

        PartState over = new PartState("c", "blade", IRON, "cube", 1001,
                List.of(new MaterialFill(oakId, 1001, null, "block")), List.of(), TransformData.IDENTITY, false);
        assertEquals(2, MaterialCostCalculator.compute(List.of(over), oakLookup).get(oakItem).intValue(),
                "1001mb 向上取整 = 2 个原木");

        // 同部件内多次同材料累计 500+500=1000 → 1 个原木；两个部件各 1000 → 2 个原木
        PartState merged = new PartState("d", "blade", IRON, "cube", 1000,
                List.of(new MaterialFill(oakId, 500, "body", "block"), new MaterialFill(oakId, 500, "edge", "block")),
                List.of(), TransformData.IDENTITY, false);
        assertEquals(1, MaterialCostCalculator.compute(List.of(merged), oakLookup).get(oakItem).intValue());
    }
}
