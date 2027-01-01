package com.morrow.glorymod.weapon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** docs/62：预设武器配置文件解析与属性覆盖纯函数。 */
class PresetConfigTest {

    private static ResourceLocation id(String s) {
        return ResourceLocation.parse(s);
    }

    @Test
    void parsesPresetsClampsAndSanitizesEntries() {
        String json = """
                {
                  "presets": [
                    {
                      "id": "glory_forge:starter_sword",
                      "sample": "glory_forge:starter_sword",
                      "name": "  入门剑·橙  ",
                      "quality": 1.5,
                      "attributes": { "attack": 12.5, "reach": 4.2, "weight": 2.0 },
                      "abilities": ["sword_dig", " sword_sweep ", "sword_dig", " "]
                    },
                    { "id": "pack:relic", "attributes": { "attack": 20.0 } },
                    { "id": "bad id!", "sample": "glory_forge:starter_sword" },
                    { "sample": "glory_forge:starter_sword" },
                    { "id": "pack:bad_sample", "sample": "not a id!" },
                    { "id": "glory_forge:starter_sword", "quality": 0.5, "attributes": { "attack": 7.0, "": 1.0 } }
                  ]
                }
                """;
        Map<ResourceLocation, PresetConfig.Preset> map = PresetConfig.parse(json);
        assertNotNull(map);
        // 重复 id 后者覆盖前者；非法条目跳过
        assertEquals(2, map.size());
        PresetConfig.Preset starter = map.get(id("glory_forge:starter_sword"));
        assertNotNull(starter);
        assertEquals(id("glory_forge:starter_sword"), starter.sample());
        assertEquals(0.5f, starter.quality(), 1e-6f);
        assertEquals("", starter.name(), "被后者覆盖的条目没有名称");
        assertEquals(Map.of("attack", 7.0), starter.attributes(), "空白键被忽略");
        assertNull(starter.abilities(), "未提供 abilities 表示沿用武器类型能力");

        PresetConfig.Preset relic = map.get(id("pack:relic"));
        assertNotNull(relic);
        assertEquals(id("pack:relic"), relic.sample(), "缺省 sample = id");
        assertEquals(1.0f, relic.quality(), 1e-6f, "缺省品质为 1.0");
        assertEquals("", relic.name());
        assertEquals(Map.of("attack", 20.0), relic.attributes());

        // 单独验证裁剪/清理（不与重复 id 覆盖冲突）
        Map<ResourceLocation, PresetConfig.Preset> single = PresetConfig.parse("""
                { "presets": [ {
                  "id": "glory_forge:starter_sword", "name": "  入门剑·橙  ", "quality": 1.5,
                  "attributes": { "attack": 12.5, "reach": 4.2 },
                  "abilities": ["sword_dig", " sword_sweep ", "sword_dig", " "]
                } ] }
                """);
        PresetConfig.Preset p = single.get(id("glory_forge:starter_sword"));
        assertNotNull(p);
        assertEquals("入门剑·橙", p.name());
        assertEquals(1.0f, p.quality(), 1e-6f, "quality 上限夹到 1");
        assertEquals(Map.of("attack", 12.5, "reach", 4.2), p.attributes());
        assertEquals(List.of("sword_dig", "sword_sweep"), p.abilities());
    }

    @Test
    void invalidJsonReturnsNullAndEmptyPresetsAreSafe() {
        assertNull(PresetConfig.parse("not a json"));
        assertNull(PresetConfig.parse("{ \"presets\": [ { \"id\": \"glory_forge:x\", \"attributes\": { \"attack\": \"high\" } } ] }"),
                "字段类型错误按整体非法处理（保留旧配置）");
        assertTrue(PresetConfig.parse("{}").isEmpty());
        assertTrue(PresetConfig.parse("{ \"presets\": [] }").isEmpty());
        assertTrue(PresetConfig.parse("").isEmpty());
    }

    @Test
    void statOverridesMergeAttributesAndAbilitiesButLeaveReachForPostStep() {
        WeaponStats base = new WeaponStats(
                Map.of("attack", 5.0, "durability", 100.0, "attackSpeed", -1.0, "weight", 1.2, "reach", 1.5),
                List.of("sword_dig", "sword_sweep"), id("glory_forge:sword"), 0.9f);
        Map<String, Double> overrides = new LinkedHashMap<>();
        overrides.put("attack", 9.5);
        overrides.put("reach", 4.25);
        overrides.put("weight", 2.0);
        overrides.put("", 3.0);
        overrides.put("bad", Double.NaN);

        WeaponStats merged = PresetWeapons.applyStatOverrides(base, overrides, null);
        assertEquals(9.5, merged.attribute("attack", 0), 1e-9);
        assertEquals(2.0, merged.attribute("weight", 0), 1e-9);
        assertEquals(1.5, merged.attribute("reach", 0), 1e-9, "reach 由成品生成后换算，不在此处直接覆盖");
        assertEquals(100.0, merged.attribute("durability", 0), 1e-9);
        assertFalse(merged.attributes().containsKey("bad"));
        assertFalse(merged.attributes().containsKey(""));
        assertEquals(List.of("sword_dig", "sword_sweep"), merged.abilities(), "abilities=null 沿用原能力");
        assertEquals(0.9f, merged.quality(), 1e-6f);
        assertEquals(base.weaponType(), merged.weaponType());

        // 显式 abilities 覆盖（空列表 = 清空）
        assertEquals(List.of("custom_ability"),
                PresetWeapons.applyStatOverrides(base, Map.of(), List.of("custom_ability")).abilities());
        assertTrue(PresetWeapons.applyStatOverrides(base, null, List.of()).abilities().isEmpty());
        // null 覆盖不改属性
        assertEquals(base.attributes(), PresetWeapons.applyStatOverrides(base, null, null).attributes());
    }

    @Test
    void panelReachOverrideRoundTripsThroughStoredModelReach() {
        double base = WeaponReach.entityRangeBase();
        double ref = WeaponReach.referenceLength();
        for (double panel : new double[]{base + 1.7, base, base - 1.0, base + 0.4}) {
            double stored = PresetWeapons.storedReachForPanel(panel);
            double effective = WeaponReach.effectiveReach(stored);
            assertEquals(Math.max(base, panel), effective, 0.05, "面板攻击距离覆盖往返，输入 " + panel);
        }
        // 低于原版基准距离的输入被钳到原版基础
        assertEquals(ref, PresetWeapons.storedReachForPanel(base - 5.0), 1e-9);
        assertTrue(Double.isFinite(PresetWeapons.storedReachForPanel(Double.NaN)));
    }
}
