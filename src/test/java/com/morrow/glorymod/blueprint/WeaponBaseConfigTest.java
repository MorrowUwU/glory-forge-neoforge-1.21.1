package com.morrow.glorymod.blueprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.WeaponBaseDef;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** docs/60 M2（修订二）：config/glory_bases.json 底料/工艺数值配置解析与覆盖。 */
class WeaponBaseConfigTest {

    private static ResourceLocation id(String s) {
        return ResourceLocation.parse(s);
    }

    @Test
    void defaultJsonDefinesFourSwordBasesWithEditableBaseFills() {
        Map<ResourceLocation, WeaponBaseDef> map = WeaponBaseConfig.parse(WeaponBaseConfig.defaultJson());
        assertNotNull(map);
        assertEquals(4, map.size());
        WeaponBaseDef fine = map.get(id("glory_forge:fine_sword"));
        assertNotNull(fine);
        assertEquals("良胚", fine.displayName());
        assertEquals(1, fine.tier());
        assertEquals(id("glory_forge:sword"), fine.weaponType());
        assertEquals(1.04, fine.efficiency(), 1e-9);
        assertEquals(200, fine.extraBudgetMb());
        assertEquals(1, fine.baseFills().size());
        assertEquals(id("glory_forge:iron"), fine.baseFills().get(0).material());
        assertEquals(400, fine.baseFills().get(0).volumeMb());
        assertTrue(fine.baseFills().get(0).slot().isEmpty(), "缺省底料写入主核心槽");

        WeaponBaseDef superb = map.get(id("glory_forge:superb_sword"));
        assertEquals(800, superb.baseFills().get(0).volumeMb());
        assertEquals(1.12, superb.efficiency(), 1e-9);
    }

    @Test
    void parseOverridesSkipsInvalidEntriesAndSanitizesFills() {
        String json = """
                {
                  "bases": [
                    {
                      "id": "glory_forge:refined_sword",
                      "name": "  超精胚  ",
                      "weaponType": "glory_forge:sword",
                      "tier": 4,
                      "efficiency": 1.20,
                      "extraBudgetMb": 350,
                      "baseFills": [
                        { "material": "glory_forge:iron", "volumeMb": 500 },
                        { "material": "glory_forge:iron", "volumeMb": 100, "slot": " grip " },
                        { "material": "not a id!", "volumeMb": 100 },
                        { "material": "glory_forge:iron", "volumeMb": 0 },
                        { "material": "glory_forge:iron" },
                        null
                      ],
                      "description": "  自定义  "
                    },
                    { "id": "pack:my_axe_base", "weaponType": "glory_forge:axe", "baseFills": [ { "material": "glory_forge:iron", "volumeMb": 300 } ] },
                    { "id": "pack:no_type", "baseFills": [ { "material": "glory_forge:iron", "volumeMb": 300 } ] },
                    { "id": "bad id!", "weaponType": "glory_forge:sword" },
                    { "weaponType": "glory_forge:sword" },
                    { "id": "glory_forge:refined_sword", "weaponType": "glory_forge:sword", "efficiency": 1.06 }
                  ]
                }
                """;
        Map<ResourceLocation, WeaponBaseDef> map = WeaponBaseConfig.parse(json);
        assertNotNull(map);
        assertEquals(2, map.size(), "非法条目跳过；重复 id 后者覆盖前者");
        WeaponBaseDef refined = map.get(id("glory_forge:refined_sword"));
        assertNotNull(refined);
        assertEquals("", refined.displayName(), "被后者覆盖的条目没有名称");
        assertEquals(1.06, refined.efficiency(), 1e-9, "以后者为准");
        assertEquals(0, refined.extraBudgetMb(), "后者缺省 extraBudgetMb=0");
        assertTrue(refined.baseFills().isEmpty());

        // 单独验证底料清理与槽位
        Map<ResourceLocation, WeaponBaseDef> single = WeaponBaseConfig.parse("""
                { "bases": [ {
                  "id": "glory_forge:refined_sword", "name": "  超精胚  ", "weaponType": "glory_forge:sword",
                  "tier": 4, "efficiency": 1.20, "extraBudgetMb": 350,
                  "baseFills": [
                    { "material": "glory_forge:iron", "volumeMb": 500 },
                    { "material": "glory_forge:iron", "volumeMb": 100, "slot": " grip " },
                    { "material": "not a id!", "volumeMb": 100 },
                    { "material": "glory_forge:iron", "volumeMb": 0 },
                    null
                  ],
                  "description": "  自定义  "
                } ] }
                """);
        WeaponBaseDef custom = single.get(id("glory_forge:refined_sword"));
        assertNotNull(custom);
        assertEquals("超精胚", custom.displayName());
        assertEquals(4, custom.tier());
        assertEquals(1.20, custom.efficiency(), 1e-9, "工艺系数解析保留，使用时再夹到 1.15");
        assertEquals(350, custom.extraBudgetMb());
        assertEquals("自定义", custom.description());
        assertEquals(2, custom.baseFills().size());
        assertEquals(500, custom.baseFills().get(0).volumeMb());
        assertTrue(custom.baseFills().get(0).slot().isEmpty());
        assertEquals(100, custom.baseFills().get(1).volumeMb());
        assertEquals("grip", custom.baseFills().get(1).slot().orElse(""));

        WeaponBaseDef axeBase = map.get(id("pack:my_axe_base"));
        assertNotNull(axeBase, "配置可追加全新剑胚 id（无需数据包）");
        assertEquals(id("glory_forge:axe"), axeBase.weaponType());
        assertEquals(1.0, axeBase.efficiency(), 1e-9);
        assertEquals(300, axeBase.baseFills().get(0).volumeMb());
    }

    @Test
    void invalidJsonReturnsNullAndEmptyBasesAreSafe() {
        assertNull(WeaponBaseConfig.parse("not a json"));
        assertNull(WeaponBaseConfig.parse("{ \"bases\": [ { \"id\": \"glory_forge:x\", \"weaponType\": \"glory_forge:sword\", \"efficiency\": \"high\" } ] }"),
                "字段类型错误按整体非法处理（保留旧配置）");
        assertTrue(WeaponBaseConfig.parse("{}").isEmpty());
        assertTrue(WeaponBaseConfig.parse("{ \"bases\": [] }").isEmpty());
        assertTrue(WeaponBaseConfig.parse("").isEmpty());
    }

    @Test
    void mergeLetsConfigOverrideSameIdAndAppendNewOnes() {
        ResourceLocation fineId = id("glory_forge:fine_sword");
        ResourceLocation customId = id("pack:my_base");
        WeaponBaseDef builtinFine = new WeaponBaseDef("良胚", 1, id("glory_forge:sword"), 1.04, 200,
                java.util.List.of(new WeaponBaseDef.BaseFill(id("glory_forge:iron"), 400)), "", "");
        WeaponBaseDef builtinRough = new WeaponBaseDef("粗胚", 0, id("glory_forge:sword"), 1.0, 0,
                java.util.List.of(), "", "");
        Map<ResourceLocation, WeaponBaseDef> builtin = new LinkedHashMap<>();
        builtin.put(fineId, builtinFine);
        builtin.put(id("glory_forge:rough_sword"), builtinRough);

        WeaponBaseDef overrideFine = new WeaponBaseDef("良胚·改", 1, id("glory_forge:sword"), 1.06, 250,
                java.util.List.of(new WeaponBaseDef.BaseFill(id("glory_forge:iron"), 450)), "", "");
        WeaponBaseDef custom = new WeaponBaseDef("自定义胚", 2, id("glory_forge:sword"), 1.10, 0,
                java.util.List.of(new WeaponBaseDef.BaseFill(id("glory_forge:iron"), 300)), "", "");
        Map<ResourceLocation, WeaponBaseDef> overrides = Map.of(fineId, overrideFine, customId, custom);

        Map<ResourceLocation, WeaponBaseDef> merged = WeaponBaseConfig.merge(builtin, overrides);
        assertEquals(3, merged.size(), "同 id 覆盖 + 新 id 追加，未覆盖的内置保留");
        assertEquals("良胚·改", merged.get(fineId).displayName());
        assertEquals(450, merged.get(fineId).baseFills().get(0).volumeMb());
        assertEquals(1.06, merged.get(fineId).efficiency(), 1e-9);
        assertEquals("粗胚", merged.get(id("glory_forge:rough_sword")).displayName());
        assertEquals("自定义胚", merged.get(customId).displayName());
        // 空覆盖返回内置表本身
        assertTrue(WeaponBaseConfig.merge(builtin, Map.of()) == builtin);
        assertTrue(WeaponBaseConfig.merge(null, Map.of()).isEmpty());
    }
}
