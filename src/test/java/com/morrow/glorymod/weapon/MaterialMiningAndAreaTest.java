package com.morrow.glorymod.weapon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.material.MaterialMining;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.tool.AreaMiner;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class MaterialMiningAndAreaTest {

    private static Path bundledDir(String sub) {
        try {
            var url = MaterialMiningAndAreaTest.class.getResource("/data/glory_forge/glory/" + sub);
            assertNotNull(url, "Bundled resource folder missing on classpath: " + sub);
            return Path.of(url.toURI());
        } catch (java.net.URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static PartState part(String id, String matId, int mb) {
        ResourceLocation m = ResourceLocation.parse(matId);
        return new PartState(id, "blade", ResourceLocation.parse("glory_forge:standard_blade"), "cube",
                mb, List.of(new MaterialFill(m, mb, null, "block")), List.of(), TransformData.IDENTITY, false);
    }

    private static <T> T parse(com.mojang.serialization.Codec<T> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .resultOrPartial(msg -> { throw new AssertionError(msg); })
                .orElseThrow();
    }

    @Test
    void miningProfileCodecRoundTripAndDefaults() {
        MiningProfile mp = new MiningProfile("iron", 6.0f, 3, "minecraft:mineable/pickaxe", "pickaxe", true);
        JsonObject encoded = MiningProfile.CODEC.encodeStart(JsonOps.INSTANCE, mp).result().orElseThrow().getAsJsonObject();
        MiningProfile decoded = MiningProfile.CODEC.parse(JsonOps.INSTANCE, encoded).result().orElseThrow();
        assertEquals(mp, decoded);

        MiningProfile defaults = parse(MiningProfile.CODEC, "{}");
        assertEquals("stone", defaults.level());
        assertEquals(1, defaults.range());
        assertFalse(defaults.chainMine());
    }

    @Test
    void materialMiningSpecCodecBackwardAndForwardCompatible() {
        MaterialDef legacy = parse(MaterialDef.CODEC, "{\"displayName\":\"Old\",\"volumes\":{\"ingot\":144}}");
        assertEquals("", legacy.mining().level());
        assertEquals(1, legacy.mining().range());

        MaterialDef iron = parse(MaterialDef.CODEC,
                "{\"displayName\":\"Iron\",\"mining\":{\"level\":\"iron\",\"speed\":6.0,\"range\":3}}");
        assertEquals("iron", iron.mining().level());
        assertEquals(6.0f, iron.mining().speed(), 1e-6f);
        assertEquals(3, iron.mining().range());
    }

    @Test
    void weaponTypeMechanicsCodecDefaultsAndCustom() {
        WeaponTypeDef legacy = parse(WeaponTypeDef.CODEC, "{\"displayName\":\"Old\"}");
        assertEquals("", legacy.mechanics().behavior());
        assertFalse(legacy.mechanics().chainMine());

        WeaponTypeDef bow = parse(WeaponTypeDef.CODEC,
                "{\"displayName\":\"Bow\",\"mechanics\":{\"behavior\":\"bow\",\"useAnim\":\"bow\"}}");
        assertEquals("bow", bow.mechanics().behavior());
        assertEquals("bow", bow.mechanics().useAnim());
        assertFalse(bow.mechanics().chainMine());
    }

    @Test
    void dominantMaterialPicksLargestAccumulatedVolume() {
        List<PartState> parts = List.of(
                part("a", "glory_forge:copper", 288),
                part("b", "glory_forge:iron", 300),
                part("c", "glory_forge:copper", 500),
                part("d", "glory_forge:iron", 50));
        assertEquals(ResourceLocation.parse("glory_forge:copper"), MaterialMining.dominantMaterial(parts));
        assertEquals(null, MaterialMining.dominantMaterial(List.of()));
    }

    @Test
    void levelAliasesAndRangeNormalization() {
        assertEquals("wood", MaterialMining.normalizeLevel("wooden", "stone"));
        assertEquals("wood", MaterialMining.normalizeLevel("0", "stone"));
        assertEquals("diamond", MaterialMining.normalizeLevel("3", "stone"));
        assertEquals("copper", MaterialMining.normalizeLevel("copper", "stone"));
        assertEquals("stone", MaterialMining.normalizeLevel("unknown_key", "stone"));

        assertEquals(1, MaterialMining.normalizeRange(1));
        assertEquals(3, MaterialMining.normalizeRange(2));
        assertEquals(3, MaterialMining.normalizeRange(3));
        assertEquals(5, MaterialMining.normalizeRange(4));
        assertEquals(5, MaterialMining.normalizeRange(99));
        assertEquals(Tiers.STONE, MaterialMining.tierByName("copper"));
        assertEquals(Tiers.IRON, MaterialMining.tierByName("iron"));
        assertEquals("铁级", MaterialMining.levelLabel("iron"));
        assertTrue(MaterialMining.levelLabel("copper").contains("铜级"));
    }

    @Test
    void resolveProfileUsesDominantMaterialForLevelSpeedAndRange() {
        Map<ResourceLocation, MaterialDef> mats = new HashMap<>();
        mats.put(ResourceLocation.parse("glory_forge:iron"), parse(MaterialDef.CODEC,
                "{\"displayName\":\"Iron\",\"mining\":{\"level\":\"iron\",\"speed\":6.0,\"range\":3}}"));
        mats.put(ResourceLocation.parse("glory_forge:oak_log"), parse(MaterialDef.CODEC,
                "{\"displayName\":\"Oak Log\",\"mining\":{\"level\":\"wood\",\"speed\":2.0,\"range\":1}}"));

        WeaponTypeDef pickaxe = parse(WeaponTypeDef.CODEC,
                "{\"displayName\":\"Pickaxe\",\"abilities\":[\"pickaxe_dig\"],\"tool\":{\"level\":\"stone\"},"
                        + "\"mechanics\":{\"behavior\":\"pickaxe\",\"chainMine\":true}}");

        ResourceLocation ironId = ResourceLocation.parse("glory_forge:iron");
        ResourceLocation woodId = ResourceLocation.parse("glory_forge:oak_log");
        MiningProfile ironProfile = MaterialMining.resolveProfile(
                List.of(part("a", ironId.toString(), 1000)), mats::get, pickaxe, ironId);
        assertEquals("iron", ironProfile.level());
        assertEquals(6.0f, ironProfile.speed(), 1e-6f);
        assertEquals(3, ironProfile.range());
        assertTrue(ironProfile.chainMine());
        assertEquals("minecraft:mineable/pickaxe", ironProfile.mineTag());

        MiningProfile woodProfile = MaterialMining.resolveProfile(
                List.of(part("a", woodId.toString(), 1000)), mats::get, pickaxe, ironId);
        assertEquals("wood", woodProfile.level());
        assertEquals(2.0f, woodProfile.speed(), 1e-6f);
        assertEquals(1, woodProfile.range());
    }

    @Test
    void areaMinerPlaneOffsetsAndAxisSelection() {
        BlockPos c = new BlockPos(10, 64, -5);
        for (Direction.Axis axis : Direction.Axis.values()) {
            List<BlockPos> offsets = AreaMiner.planeOffsets(c, axis, 3);
            assertEquals(8, offsets.size());
            assertFalse(offsets.contains(c));
        }
        List<BlockPos> yz = AreaMiner.planeOffsets(c, Direction.Axis.X, 3);
        for (BlockPos p : yz) {
            assertEquals(c.getX(), p.getX());
            assertTrue(Math.abs(p.getY() - c.getY()) <= 1 && Math.abs(p.getZ() - c.getZ()) <= 1);
        }
        List<BlockPos> xz = AreaMiner.planeOffsets(c, Direction.Axis.Y, 5);
        assertEquals(24, xz.size());
        for (BlockPos p : xz) {
            assertEquals(c.getY(), p.getY());
        }

        assertEquals(Direction.Axis.X, AreaMiner.lookPlaneAxis(new Vec3(-0.9, 0.2, 0.3)));
        assertEquals(Direction.Axis.Y, AreaMiner.lookPlaneAxis(new Vec3(0.1, -0.95, 0.2)));
        assertEquals(Direction.Axis.Z, AreaMiner.lookPlaneAxis(new Vec3(0.2, 0.3, 0.9)));
    }

    @Test
    void allBundledMaterialAndWeaponTypeJsonsParseAndMeetConstraints() throws IOException {
        Map<ResourceLocation, MaterialDef> mats = new HashMap<>();
        try (var stream = Files.list(bundledDir("materials"))) {
            for (Path p : stream.filter(p -> p.toString().endsWith(".json")).toList()) {
                MaterialDef def = parse(MaterialDef.CODEC, Files.readString(p));
                String name = p.getFileName().toString().replace(".json", "");
                mats.put(ResourceLocation.fromNamespaceAndPath("glory_forge", name), def);
                if ("oak_log".equals(name)) {
                    // 木材标签仅包含原木：只有 block 形态 1000mb -> minecraft:oak_log，不包含旧小单位形态
                    assertEquals(1, def.volumes().size(), "oak_log should only have log(block) form");
                    assertEquals(1000, def.volumes().get("block"));
                    assertEquals(ResourceLocation.parse("minecraft:oak_log"), def.items().get("block"));
                    assertEquals(1, def.items().size(), "oak_log must not reference any plank form/item");
                    assertEquals(List.of("wood"), def.tags(), "oak_log carries wood tag only");
                } else if ("end_stone".equals(name)) {
                    // 魔法标签材料（独立分类）：末地石只有方块形态，映射原版末地石
                    assertEquals(1, def.volumes().size(), "end_stone should only have block form");
                    assertEquals(1000, def.volumes().get("block"));
                    assertEquals(ResourceLocation.parse("minecraft:end_stone"), def.items().get("block"));
                    assertEquals(List.of("magic"), def.tags(), "end_stone should carry only magic tag (not other categories)");
                } else if ("heavy_core".equals(name)) {
                    // 沉重核心：重锤核心槽专属材料，1 个物品 = 144mb，仅 core 标签
                    assertEquals(1, def.volumes().size(), "heavy_core should have one item form");
                    assertEquals(144, def.volumes().get("item"));
                    assertEquals(ResourceLocation.parse("minecraft:heavy_core"), def.items().get("item"));
                    assertEquals(List.of("core"), def.tags(), "heavy_core carries core tag only");
                } else {
                    assertTrue(def.volumes().containsKey("ingot") && def.volumes().containsKey("block"),
                            name + " volumes must contain ingot and block keys");
                    assertTrue(def.items().containsKey("ingot") && def.items().containsKey("block"),
                            name + " items must contain ingot and block keys");
                    assertEquals(List.of("metal"), def.tags(), name + " should carry metal tag");
                }
                assertTrue(def.attributeBasis() != null && def.attributeBasis().enabled(),
                        name + " should define attributeBasis for 288mb-based attributes");
            }
        }
        assertEquals(8, mats.size(), "Expected 8 bundled materials (iron, gold, oak_log, copper, diamond, netherite, end_stone, heavy_core)");
        assertEquals(3, mats.get(ResourceLocation.parse("glory_forge:iron")).mining().range());
        assertEquals("iron", mats.get(ResourceLocation.parse("glory_forge:iron")).mining().level());
        assertEquals(1, mats.get(ResourceLocation.parse("glory_forge:oak_log")).mining().range());
        assertEquals("wood", mats.get(ResourceLocation.parse("glory_forge:oak_log")).mining().level());
        assertEquals("diamond", mats.get(ResourceLocation.parse("glory_forge:diamond")).mining().level());
        assertEquals("netherite", mats.get(ResourceLocation.parse("glory_forge:netherite")).mining().level());

        Map<String, WeaponTypeDef> wts = new HashMap<>();
        try (var stream = Files.list(bundledDir("weapon_types"))) {
            for (Path p : stream.filter(p -> p.toString().endsWith(".json")).toList()) {
                WeaponTypeDef def = parse(WeaponTypeDef.CODEC, Files.readString(p));
                wts.put(p.getFileName().toString().replace(".json", ""), def);
            }
        }
        assertEquals(11, wts.size(), "Expected 11 bundled weapon types (includes uchigatana, docs/67)");
        assertNotNull(wts.get("uchigatana"), "Missing uchigatana weapon type");
        assertTrue(wts.get("uchigatana").requiresSheath(), "uchigatana must declare sheath as core slot");
        assertEquals("sword", wts.get("uchigatana").mechanics().behavior());
        assertFalse(wts.get("sword").requiresSheath(), "普通剑不要求刀鞘核心槽");
        for (String k : List.of("bow", "crossbow", "trident", "mace", "pickaxe", "shovel", "hoe", "shears")) {
            assertNotNull(wts.get(k), "Missing weapon type " + k);
            assertEquals(k, wts.get(k).mechanics().behavior());
        }
        for (String tool : List.of("pickaxe", "shovel", "hoe", "shears")) {
            assertTrue(wts.get(tool).mechanics().chainMine(), tool + " should chain mine by material range");
        }
        assertTrue(wts.get("hoe").abilities().contains("till"), "Hoe must include ItemAbilities 'till' ability name");
        assertEquals("bow", wts.get("bow").mechanics().useAnim());
        assertEquals("crossbow", wts.get("crossbow").mechanics().useAnim());
        assertEquals("spear", wts.get("trident").mechanics().useAnim());
    }

    @Test
    void nonPrimaryFormDisablesChainMineOnly() {
        MiningProfile pick = new MiningProfile("iron", 6.0f, 5, "minecraft:mineable/pickaxe", "pickaxe", true);
        // 主形态允许连锁
        MiningProfile primary = MaterialMining.applyFormChainRule(pick, true);
        assertTrue(primary.chainMine());
        assertEquals(pick, primary);
        // 非主形态强制关闭连锁，其余配置不变
        MiningProfile nonPrimary = MaterialMining.applyFormChainRule(pick, false);
        assertFalse(nonPrimary.chainMine(), "非主形态不享受连锁功能");
        assertEquals(pick.range(), nonPrimary.range());
        assertEquals(pick.speed(), nonPrimary.speed());
        assertEquals(pick.mineTag(), nonPrimary.mineTag());
        assertEquals(pick.behavior(), nonPrimary.behavior());
        // 本来就关闭连锁的保持不变；null 安全
        MiningProfile noChain = pick.withChainMine(false);
        assertFalse(MaterialMining.applyFormChainRule(noChain, false).chainMine());
        assertEquals(null, MaterialMining.applyFormChainRule(null, false));
    }

    @Test
    void reachModifierAmountConvertsModelLengthToEntityInteractionRangeBonus() {
        // 基于原版攻击距离修正：修饰量 = max(0, 模型长度 − 参考长度 1.0)，短于参考不扣原版基准
        assertEquals(0.2, MaterialMining.reachModifierAmount(1.2), 1e-9);
        assertEquals(0.0, MaterialMining.reachModifierAmount(1.0), 1e-9);
        assertEquals(0.0, MaterialMining.reachModifierAmount(0.5), 1e-9, "短于参考长度的武器保持原版 3.0");
        assertEquals(2.0, MaterialMining.reachModifierAmount(3.0), 1e-9);
        assertEquals(4.5, MaterialMining.reachModifierAmount(5.5), 1e-9);
    }
}
