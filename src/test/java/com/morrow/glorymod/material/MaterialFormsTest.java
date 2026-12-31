package com.morrow.glorymod.material;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.MaterialDef;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 材料形态换算：工作台不再存库存，填充时按 block/ingot 直接算物品数量。 */
class MaterialFormsTest {

    private static final ResourceLocation IRON_INGOT = ResourceLocation.fromNamespaceAndPath("minecraft", "iron_ingot");
    private static final ResourceLocation IRON_BLOCK = ResourceLocation.fromNamespaceAndPath("minecraft", "iron_block");

    private static final MaterialDef IRON = new MaterialDef(
            "Iron",
            Map.of("ingot", 144, "block", 1000),
            Map.of("ingot", IRON_INGOT, "block", IRON_BLOCK),
            Map.of("attack", 2.0),
            List.of(), false, Optional.empty(), List.of(1f, 1f, 1f, 1f));

    /** 有体积但没有 items 映射的材料：无法确定消耗什么物品，应拒绝。 */
    private static final MaterialDef NO_ITEMS = new MaterialDef(
            "Mystery",
            Map.of("ingot", 144, "block", 1000),
            Map.of(),
            Map.of(), List.of(), false, Optional.empty(), List.of(1f, 1f, 1f, 1f));

    @Test
    void blockFillConsumesOneBlockForFullBudget() {
        MaterialForms.Quote q = MaterialForms.fillQuote(IRON, MaterialForms.BLOCK, 1000).orElseThrow();
        assertEquals(IRON_BLOCK, q.itemId());
        assertEquals("block", q.form());
        assertEquals(1, q.units());
        assertEquals(1000, q.volumeMb());
        assertEquals(1000, q.unitMb());
    }

    @Test
    void blockFillRejectedWhenBudgetSmallerThanOneBlock() {
        // 800mb 预算无法用铁块填充（不足 1 个方块），只能用锭
        assertTrue(MaterialForms.fillQuote(IRON, MaterialForms.BLOCK, 800).isEmpty());
        assertTrue(MaterialForms.fillQuote(IRON, MaterialForms.BLOCK, 999).isEmpty());
    }

    @Test
    void ingotFillFloorsToWholeIngots() {
        // 1000mb → 6 个锭 = 864mb（剩余 136mb 不计入）
        MaterialForms.Quote q = MaterialForms.fillQuote(IRON, MaterialForms.INGOT, 1000).orElseThrow();
        assertEquals(IRON_INGOT, q.itemId());
        assertEquals("ingot", q.form());
        assertEquals(6, q.units());
        assertEquals(864, q.volumeMb());
        assertEquals(144, q.unitMb());
        // 800mb → 5 个锭 = 720mb
        MaterialForms.Quote small = MaterialForms.fillQuote(IRON, MaterialForms.INGOT, 800).orElseThrow();
        assertEquals(5, small.units());
        assertEquals(720, small.volumeMb());
        // 不足 1 个锭
        assertTrue(MaterialForms.fillQuote(IRON, MaterialForms.INGOT, 143).isEmpty());
    }

    @Test
    void fillRejectedForUnknownFormMissingItemsOrNonPositiveBudget() {
        assertTrue(MaterialForms.fillQuote(IRON, "nugget", 1000).isEmpty());
        assertTrue(MaterialForms.fillQuote(IRON, null, 1000).isEmpty());
        assertTrue(MaterialForms.fillQuote(IRON, " ", 1000).isEmpty());
        assertTrue(MaterialForms.fillQuote(NO_ITEMS, MaterialForms.BLOCK, 1000).isEmpty());
        assertTrue(MaterialForms.fillQuote(IRON, MaterialForms.BLOCK, 0).isEmpty());
        assertTrue(MaterialForms.fillQuote(IRON, MaterialForms.BLOCK, -1000).isEmpty());
        assertTrue(MaterialForms.fillQuote(null, MaterialForms.BLOCK, 1000).isEmpty());
    }

    @Test
    void exactQuoteForBlueprintFillsRequiresWholeUnits() {
        MaterialForms.Quote block = MaterialForms.exactQuote(IRON, MaterialForms.BLOCK, 1000).orElseThrow();
        assertEquals(1, block.units());
        assertEquals(IRON_BLOCK, block.itemId());
        MaterialForms.Quote ingots = MaterialForms.exactQuote(IRON, MaterialForms.INGOT, 864).orElseThrow();
        assertEquals(6, ingots.units());
        assertEquals(IRON_INGOT, ingots.itemId());
        // 蓝图精确体积必须整除单位体积：900mb 既不是 1 个方块也不是整数个锭 → 拒绝
        assertTrue(MaterialForms.exactQuote(IRON, MaterialForms.INGOT, 900).isEmpty());
        assertTrue(MaterialForms.exactQuote(IRON, MaterialForms.INGOT, 1000).isEmpty());
        assertTrue(MaterialForms.exactQuote(IRON, MaterialForms.BLOCK, 864).isEmpty());
        assertTrue(MaterialForms.exactQuote(IRON, MaterialForms.BLOCK, 0).isEmpty());
        assertTrue(MaterialForms.exactQuote(IRON, "nugget", 144).isEmpty());
        assertTrue(MaterialForms.exactQuote(NO_ITEMS, MaterialForms.BLOCK, 1000).isEmpty());
    }

    @Test
    void fillQuoteWithMaxUnitsSupportsPerGroupSplit() {
        // 旧行为（maxUnits <= 0）：尽量填满剩余预算
        assertEquals(6, MaterialForms.fillQuote(IRON, MaterialForms.INGOT, 1000, 0).orElseThrow().units());
        assertEquals(6, MaterialForms.fillQuote(IRON, MaterialForms.INGOT, 1000, -1).orElseThrow().units());

        // 每次 1 锭：第一次只写 144mb 到 body，剩余预算足够给 edge 组再填金/铁
        MaterialForms.Quote one = MaterialForms.fillQuote(IRON, MaterialForms.INGOT, 1000, 1).orElseThrow();
        assertEquals(1, one.units());
        assertEquals(144, one.volumeMb());
        int remaining = 1000 - one.volumeMb();
        assertEquals(5, MaterialForms.fillQuote(IRON, MaterialForms.INGOT, remaining, 99).orElseThrow().units());
        // 剩余预算不足 1 单位时仍返回 empty
        assertTrue(MaterialForms.fillQuote(IRON, MaterialForms.INGOT, 143, 1).isEmpty());
    }
}
