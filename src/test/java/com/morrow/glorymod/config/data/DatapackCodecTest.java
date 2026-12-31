package com.morrow.glorymod.config.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class DatapackCodecTest {

    private static <T> T parse(Codec<T> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                })
                .orElseThrow();
    }

    @Test
    void parsesMaterialDefinition() {
        String json = """
                {
                  "displayName": "Iron",
                  "volumes": { "ingot": 144, "block": 1000 },
                  "items": { "ingot": "minecraft:iron_ingot", "block": "minecraft:iron_block" },
                  "attributes": { "attack": 2.0, "durability": 250.0, "weight": 1.0 },
                  "specialBonuses": [
                    { "id": "glory_forge:sturdy", "attribute": "durability", "value": 0.05, "appliesFrom": "full" }
                  ],
                  "allowFloating": false,
                  "texture": "glory_forge:textures/material/iron.png",
                  "tint": [1.0, 1.0, 1.0, 1.0]
                }
                """;
        MaterialDef def = parse(MaterialDef.CODEC, json);

        assertEquals("Iron", def.displayName());
        assertEquals(144, def.volumes().get("ingot"));
        assertEquals(1000, def.volumes().get("block"));
        assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "iron_ingot"), def.items().get("ingot"));
        assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "iron_block"), def.items().get("block"));
        assertEquals(250.0, def.attribute("durability", 0), 1e-9);
        assertEquals(1, def.specialBonuses().size());
        assertEquals("durability", def.specialBonuses().get(0).attribute());
        assertFalse(def.allowFloating());
        assertEquals(ResourceLocation.fromNamespaceAndPath("glory_forge", "textures/material/iron.png"), def.textureOrNull());
        assertEquals(4, def.tint().size());
    }

    @Test
    void materialToleratesMissingOptionalFields() {
        MaterialDef def = parse(MaterialDef.CODEC, "{ \"displayName\": \"Mystery\", \"attributes\": { \"attack\": 1.5 } }");
        assertEquals("Mystery", def.displayName());
        assertTrue(def.volumes().isEmpty());
        assertTrue(def.items().isEmpty());
        assertEquals(1.5, def.attribute("attack", 0), 1e-9);
        assertTrue(def.texture().isEmpty());
        assertEquals(4, def.tint().size());
        assertFalse(def.allowFloating());
    }

    @Test
    void shippedIronMaterialFileParsesWithItemMapping() throws Exception {
        // 读构建输出的真实数据包文件（测试运行目录不是工程根目录，用 classpath 资源）
        String json;
        try (java.io.InputStream in = DatapackCodecTest.class.getResourceAsStream("/data/glory_forge/glory/materials/iron.json")) {
            assertTrue(in != null, "iron.json should be on the test classpath");
            json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        MaterialDef def = parse(MaterialDef.CODEC, json);
        assertEquals(144, def.volumes().get("ingot"));
        assertEquals(1296, def.volumes().get("block"), "金属块体积 = 9 锭 × 144mb = 1296mb（与锭计价一致）");
        assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "iron_ingot"), def.items().get("ingot"));
        assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "iron_block"), def.items().get("block"));
    }

    @Test
    void shippedGoldMaterialFileParsesWithItemMappingAndTexture() throws Exception {
        String json;
        try (java.io.InputStream in = DatapackCodecTest.class.getResourceAsStream(
                "/data/glory_forge/glory/materials/gold.json")) {
            assertTrue(in != null, "gold.json should be on the test classpath");
            json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        MaterialDef def = parse(MaterialDef.CODEC, json);
        assertEquals("Gold", def.displayName());
        assertEquals(144, def.volumes().get("ingot"));
        assertEquals(1296, def.volumes().get("block"), "金属块体积 = 9 锭 × 144mb = 1296mb");
        assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "gold_ingot"), def.items().get("ingot"));
        assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "gold_block"), def.items().get("block"));
        assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/gold_block.png"), def.textureOrNull());
        assertEquals(90.0, def.attribute("durability", 0), 1e-9);
    }

    @Test
    void shippedEndStoneMaterialIsMagicTaggedAndUsesBlockForm() throws Exception {
        String json;
        try (java.io.InputStream in = DatapackCodecTest.class.getResourceAsStream(
                "/data/glory_forge/glory/materials/end_stone.json")) {
            assertTrue(in != null, "end_stone.json should be on the test classpath");
            json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        MaterialDef def = parse(MaterialDef.CODEC, json);
        assertEquals("末地石", def.displayName());
        assertTrue(def.tags().contains("magic"), "末地石带 magic 标签");
        assertEquals(1000, def.volumes().get("block"));
        assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "end_stone"), def.items().get("block"));
    }

    @Test
    void everyShippedWeaponTypeHasGripAsSlotAndCoreSlot() throws Exception {
        for (String type : List.of("sword", "axe", "bow", "crossbow", "hoe", "mace", "pickaxe", "shears", "shovel", "trident")) {
            String json;
            try (java.io.InputStream in = DatapackCodecTest.class.getResourceAsStream(
                    "/data/glory_forge/glory/weapon_types/" + type + ".json")) {
                assertTrue(in != null, type + ".json should be on the test classpath");
                json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
            WeaponTypeDef def = parse(WeaponTypeDef.CODEC, json);
            assertTrue(def.slots().contains("grip"), type + " slots should contain grip");
            if ("mace".equals(type)) {
                assertEquals(2, def.coreSlots().size(), "重锤声明主核心槽 mace_head 与核心槽 mace_core");
                assertEquals(3, def.effectiveCoreSlots().size(), "重锤核心槽 = mace_head + mace_core + grip");
                assertTrue(def.effectiveCoreSlots().contains("mace_core"), "重锤必须要求重锤核心槽");
            } else {
                assertEquals(1, def.coreSlots().size(), type + " should declare exactly one primary core slot");
                assertEquals(2, def.effectiveCoreSlots().size(), type + " effective core slots = primary core slot + grip");
            }
            assertTrue(def.effectiveCoreSlots().contains("grip"), type + " grip must remain a core slot/part");
            assertTrue(def.slots().contains(def.effectiveCoreSlot()), type + " core slot must be one of its slots");
            for (String cs : def.effectiveCoreSlots()) {
                assertTrue(def.slots().contains(cs), type + " core slot " + cs + " must be declared in slots");
            }
        }
    }

    @Test
    void everyShippedWeaponSlotHasStandardTemplateAndEveryUsedSlotOffersChoices() throws Exception {
        List<String> names = List.of(
                "standard_blade", "heavy_blade", "standard_guard", "heavy_guard",
                "standard_grip", "wrapped_grip", "standard_pommel", "weighted_pommel",
                "standard_axe_head", "heavy_axe_head", "standard_handle", "heavy_handle",
                "standard_pickaxe_head", "heavy_pickaxe_head", "standard_shovel_head", "heavy_shovel_head",
                "standard_hoe_head", "heavy_hoe_head", "standard_mace_head", "heavy_mace_head",
                "standard_trident_head", "heavy_trident_head", "standard_shear_blade", "heavy_shear_blade",
                "standard_bow_limb", "heavy_bow_limb", "standard_crossbow_body", "heavy_crossbow_body",
                "standard_mace_core", "magic_core");
        java.util.Map<String, PartTemplateDef> tpls = new java.util.LinkedHashMap<>();
        for (String name : names) {
            String json;
            try (java.io.InputStream in = DatapackCodecTest.class.getResourceAsStream(
                    "/data/glory_forge/glory/part_templates/" + name + ".json")) {
                assertTrue(in != null, name + ".json should be on the test classpath");
                json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
            PartTemplateDef def = parse(PartTemplateDef.CODEC, json);
            if ("standard_mace_core".equals(name)) {
                assertEquals("mace_core", def.slot());
                assertEquals(List.of(ResourceLocation.parse("glory_forge:heavy_core")), def.allowedMaterials(),
                        "重锤核心模板只允许沉重核心材料");
                assertEquals(List.of(144), def.budgetOptionsMb(), "重锤核心默认预算 144mb（1 个沉重核心）");
            }
            assertFalse(def.displayName().isBlank(), name + " 应有显示名");
            assertEquals(3, def.defaultCubeSize().size(), name + " 默认尺寸应为三维");
            assertTrue(def.defaultCubeSize().stream().allMatch(v -> v > 0), name + " 默认尺寸应为正");
            tpls.put(name, def);
        }
        java.util.Map<String, Integer> perSlot = new java.util.HashMap<>();
        for (PartTemplateDef def : tpls.values()) perSlot.merge(def.slot(), 1, Integer::sum);
        for (String type : List.of("sword", "axe", "bow", "crossbow", "hoe", "mace", "pickaxe", "shears", "shovel", "trident")) {
            String json;
            try (java.io.InputStream in = DatapackCodecTest.class.getResourceAsStream(
                    "/data/glory_forge/glory/weapon_types/" + type + ".json")) {
                json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
            WeaponTypeDef def = parse(WeaponTypeDef.CODEC, json);
            for (String slot : def.effectiveSlots()) {
                PartTemplateDef std = tpls.get("standard_" + slot);
                assertTrue(std != null, type + " 的槽位 " + slot + " 缺少标准模板");
                assertEquals(slot, std.slot(), "standard_" + slot + " 的 slot 应匹配");
                if ("mace_core".equals(slot)) {
                    assertEquals(1, perSlot.getOrDefault(slot, 0), "重锤核心是固定材料的专属槽位，仅 1 个模板");
                } else {
                    assertTrue(perSlot.getOrDefault(slot, 0) >= 2, type + " 的槽位 " + slot + " 至少应有 2 个模板可选");
                }
            }
        }
    }

    @Test
    void shippedStandardBladeTemplateDeclaresMetalWhitelist() throws Exception {
        String json;
        try (java.io.InputStream in = DatapackCodecTest.class.getResourceAsStream(
                "/data/glory_forge/glory/part_templates/standard_blade.json")) {
            assertTrue(in != null, "standard_blade.json should be on the test classpath");
            json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        PartTemplateDef def = parse(PartTemplateDef.CODEC, json);
        assertEquals(List.of("metal"), def.allowedMaterialTags());
    }

    @Test
    void shippedHeavyBladeTemplateParses() throws Exception {
        String json;
        try (java.io.InputStream in = DatapackCodecTest.class.getResourceAsStream(
                "/data/glory_forge/glory/part_templates/heavy_blade.json")) {
            assertTrue(in != null, "heavy_blade.json should be on the test classpath");
            json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        PartTemplateDef def = parse(PartTemplateDef.CODEC, json);
        assertEquals("Heavy Blade", def.displayName());
        assertEquals("blade", def.slot());
        assertFalse(def.allowFloating());
        assertEquals(List.of(432, 576, 288), def.budgetOptionsMb(), "预算预设以 288 为中心：重型主件默认 432mb");
        assertEquals(0.24f, def.defaultCubeSize().get(0), 1e-6);
        assertEquals(List.of("base", "tip"), def.ports());
    }

    @Test
    void parsesWeaponTypeDefinition() {
        String json = """
                {
                  "displayName": "Axe",
                  "slots": ["axe_head", "handle"],
                  "attributeBonuses": { "attack": 2.0, "attackSpeed": -2.9 },
                  "abilities": ["axe_dig", "axe_strip", "axe_scrape", "axe_wax_off"],
                  "tool": { "miningSpeed": 1.8, "damagePerBlock": 2, "level": "stone" },
                  "canFellTree": true,
                  "durabilityMultiplier": 1.25
                }
                """;
        WeaponTypeDef def = parse(WeaponTypeDef.CODEC, json);
        assertEquals("Axe", def.displayName());
        assertEquals(2, def.slots().size());
        assertEquals(2.0, def.attributeBonuses().get("attack"), 1e-9);
        assertTrue(def.abilities().contains("axe_dig"));
        assertTrue(def.canFellTree());
        assertEquals(1.25f, def.durabilityMultiplier(), 1e-6);
        assertEquals(1.8f, def.tool().miningSpeed(), 1e-6);
        assertEquals(2, def.tool().damagePerBlock());
        assertEquals("stone", def.tool().level());
    }

    @Test
    void weaponTypeHasDefaults() {
        WeaponTypeDef def = parse(WeaponTypeDef.CODEC, "{}");
        assertEquals(1.0f, def.durabilityMultiplier(), 1e-6);
        assertFalse(def.canFellTree());
        assertTrue(def.abilities().isEmpty());
        assertEquals("stone", def.tool().level());
    }

    @Test
    void parsesPartTemplate() {
        String json = """
                {
                  "displayName": "Magic Core", "slot": "core", "allowFloating": true,
                  "budgetOptionsMb": [1000], "defaultCubeSize": [0.15, 0.15, 0.15], "ports": []
                }
                """;
        PartTemplateDef def = parse(PartTemplateDef.CODEC, json);
        assertEquals("Magic Core", def.displayName());
        assertEquals("core", def.slot());
        assertTrue(def.allowFloating());
        assertEquals(1000, def.budgetOptionsMb().get(0));
        assertEquals(0.15f, def.defaultCubeSize().get(0), 1e-6);
    }
}
