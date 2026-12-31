package com.morrow.glorymod.material;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.SpecialBonusDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.polish.PolishState;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AttributeResolverTest {

    private static final ResourceLocation IRON = ResourceLocation.fromNamespaceAndPath("glory_forge", "iron");
    private static final ResourceLocation SWORD = ResourceLocation.fromNamespaceAndPath("glory_forge", "sword");
    private static final ResourceLocation AXE = ResourceLocation.fromNamespaceAndPath("glory_forge", "axe");
    private static final ResourceLocation TEMPLATE = ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_blade");

    @BeforeEach
    void setUp() {
        GloryData.setMaterials(Map.of(IRON, new MaterialDef(
                "Iron",
                Map.of("ingot", 144, "block", 1000),
                Map.of("ingot", ResourceLocation.fromNamespaceAndPath("minecraft", "iron_ingot"),
                        "block", ResourceLocation.fromNamespaceAndPath("minecraft", "iron_block")),
                Map.of("attack", 2.0, "durability", 250.0, "weight", 1.0),
                List.of(new SpecialBonusDef(ResourceLocation.fromNamespaceAndPath("glory_forge", "sturdy"), "durability", 0.05, "full")),
                false,
                Optional.of(ResourceLocation.fromNamespaceAndPath("glory_forge", "textures/material/iron.png")),
                List.of(1f, 1f, 1f, 1f))));
        GloryData.setWeaponTypes(Map.of(
                SWORD, new WeaponTypeDef("Sword", List.of("blade", "guard", "grip", "pommel"),
                        Map.of("attack", 1.0, "attackSpeed", -2.4),
                        List.of("sword_dig", "sword_sweep"),
                        new WeaponTypeDef.ToolStats(1.5f, 2, "stone"), false, 1.0f),
                AXE, new WeaponTypeDef("Axe", List.of("axe_head", "handle"),
                        Map.of(),
                        List.of("axe_dig"),
                        new WeaponTypeDef.ToolStats(1.8f, 2, "stone"), true, 1.25f)));
    }

    private static PartState part(ResourceLocation material, int filledMb) {
        return new PartState("blade", "blade", TEMPLATE, "cube", 1000,
                List.of(new MaterialFill(material, filledMb, null)),
                List.of(), TransformData.IDENTITY, false);
    }

    @Test
    void fullFillGetsSpecialBonusAndTypeBonus() {
        AttributeResolver.Result r = AttributeResolver.resolve(List.of(part(IRON, 1000)), SWORD, 1.0f);
        assertTrue(r.ok(), () -> "errors=" + r.errors());
        // attack: 2.0 * 1.0 + type +1.0 = 3.0
        assertEquals(3.0, r.stats().attribute("attack", 0), 1e-6);
        // durability: 250 * 1.05 (sturdy) = 262.5 → floor 262
        assertEquals(262.0, r.stats().attribute("durability", 0), 1e-6);
        assertEquals(1.0, r.stats().attribute("weight", 0), 1e-6);
        // 武器类型加成照搬（attackSpeed 只来自类型）
        assertEquals(-2.4, r.stats().attribute("attackSpeed", 0), 1e-6);
        assertEquals(List.of("sword_dig", "sword_sweep"), r.stats().abilities());
        assertEquals(1.0f, r.stats().quality(), 1e-6);
    }

    @Test
    void mazeQualityScalesMaterialContributionButNotTypeBonus() {
        AttributeResolver.Result r = AttributeResolver.resolve(List.of(part(IRON, 1000)), SWORD, 0.5f);
        assertTrue(r.ok());
        assertEquals(2.0, r.stats().attribute("attack", 0), 1e-6);       // 2.0*0.5 + 1.0
        // 品质 < 1 不享受材料特殊加成（sturdy 1.05 仅在品质满分时生效）：250*0.5=125
        assertEquals(125.0, r.stats().attribute("durability", 0), 1e-6);
        assertEquals(-2.4, r.stats().attribute("attackSpeed", 0), 1e-6);
        assertEquals(0.5f, r.stats().quality(), 1e-6);
    }

    @Test
    void partialFillScalesByActualVolumeAndSkipsFullBonus() {
        // 损耗设定已移除：800/1000 部分填充按实际比例 0.8 计入材料属性，但不满填不享特殊加成 1.05
        AttributeResolver.Result r = AttributeResolver.resolve(List.of(part(IRON, 800)), SWORD, 1.0f);
        assertTrue(r.ok());
        assertEquals(2.0 * 0.8 + 1.0, r.stats().attribute("attack", 0), 1e-6);
        assertEquals(200.0, r.stats().attribute("durability", 0), 1e-6); // floor(250*0.8)=200
    }

    @Test
    void heavilyPartialFillStillResolvesWithoutLossPenalty() {
        // 600/1000 不再被“超过 35% 拒绝成型”拦截：按实际比例 0.6 结算材料属性
        AttributeResolver.Result r = AttributeResolver.resolve(List.of(part(IRON, 600)), SWORD, 1.0f);
        assertTrue(r.ok(), () -> "errors=" + r.errors());
        assertEquals(2.0 * 0.6 + 1.0, r.stats().attribute("attack", 0), 1e-6);
        assertEquals(150.0, r.stats().attribute("durability", 0), 1e-6); // floor(250*0.6)=150
    }

    @Test
    void unfilledPartStillRejectedForMissingMaterial() {
        PartState empty = new PartState("blade", "blade", TEMPLATE, "cube", 1000,
                List.of(), List.of(), TransformData.IDENTITY, false);
        AttributeResolver.Result r = AttributeResolver.resolve(List.of(empty), SWORD, 1.0f);
        assertFalse(r.ok());
        assertTrue(r.errors().stream().anyMatch(e -> e.startsWith("missing_material:blade")));
    }

    @Test
    void durabilityMultiplierAppliesAndFloors() {
        AttributeResolver.Result r = AttributeResolver.resolve(List.of(part(IRON, 1000)), AXE, 1.0f);
        assertTrue(r.ok());
        // 262.5 * 1.25 = 328.125 → floor 328
        assertEquals(328.0, r.stats().attribute("durability", 0), 1e-6);
        assertEquals(2.0, r.stats().attribute("attack", 0), 1e-6);
    }

    @Test
    void polishDirectionScalesOnlyItsOwnAttribute() {
        // docs/54-A：打磨按方向作用于材料贡献（锋锐→攻击 1.10、致密→耐久 1.08、轻化 0.05→重量 ×0.95）；不再整体放大
        PartState polished = part(IRON, 1000).withPolish(new PolishState(0.10f, 0.08f, 0f, 0.05f, 1, 3, 3, true));
        AttributeResolver.Result r = AttributeResolver.resolve(List.of(polished), SWORD, 1.0f);
        assertTrue(r.ok());
        // attack: 2.0*1.10 + 类型加成 1.0 = 3.2
        assertEquals(3.2, r.stats().attribute("attack", 0), 1e-6);
        // durability: floor(250*1.05*1.08) = floor(283.5) = 283
        assertEquals(283.0, r.stats().attribute("durability", 0), 1e-6);
        // weight: 1.0 × (1−0.05) = 0.95
        assertEquals(0.95, r.stats().attribute("weight", 0), 1e-6);
        // 武器类型加成不受打磨影响
        assertEquals(-2.4, r.stats().attribute("attackSpeed", 0), 1e-6);
        assertEquals(1.0f, r.stats().quality(), 1e-6);
    }

    @Test
    void poorPolishCombinesWithMazeQuality() {
        // 800/1000 按 0.8 计入；打磨锋锐/致密 0.10、轻化 0.05；结算品质 0.5（不享受特殊加成）
        PartState poor = part(IRON, 800).withPolish(new PolishState(0.10f, 0.10f, 0f, 0.05f, 1, 2, 4, false));
        AttributeResolver.Result r = AttributeResolver.resolve(List.of(poor), SWORD, 0.5f);
        assertTrue(r.ok());
        double expectedAttack = 2.0 * 0.8 * 1.10 * 0.5 + 1.0;
        assertEquals(expectedAttack, r.stats().attribute("attack", 0), 1e-3);
        assertEquals(110.0, r.stats().attribute("durability", 0), 1e-6); // floor(250*0.8*1.10*0.5)
        assertEquals(0.8 * 0.95 * 0.5, r.stats().attribute("weight", 0), 1e-6); // 0.8 × 0.95 × 品质 0.5
        assertEquals(0.5f, r.stats().quality(), 1e-6);
    }

    @Test
    void polishMultiplierAppliesPerPartOnly() {
        PartState polished = part(IRON, 1000).withPolish(new PolishState(0.10f, 0.08f, 0f, 0f, 1, 3, 3, true));
        PartState plain = part(IRON, 1000);
        // 同 partId 不影响求和；两个部件各自按自己的能力倍率（打磨攻击 1.10 / 未打磨 1.0）
        AttributeResolver.Result r = AttributeResolver.resolve(List.of(polished, plain), SWORD, 1.0f);
        assertTrue(r.ok());
        // attack: (2.0*1.10 + 2.0*1.0) + 1.0 = 5.2
        assertEquals(5.2, r.stats().attribute("attack", 0), 1e-6);
        // durability: floor(250*1.05*(1+0.08f) + 250*1.05)（float 方向加成按实际精度进入 double）
        assertEquals(Math.floor(250.0 * 1.05 * (1.0 + 0.08f) + 250.0 * 1.05), r.stats().attribute("durability", 0), 1e-6);
    }

    @Test
    void resolvePartBaseExcludesWeaponTypeBonusAndScalesByVolume() {
        Map<String, Map<String, Double>> base = AttributeResolver.resolvePartBase(List.of(part(IRON, 1000)), 1.0f);
        Map<String, Double> contrib = base.get("blade");
        // 材料属性 + 满填加成，且不含 sword 类型加成（attack +1.0 / attackSpeed -2.4）
        assertEquals(2.0, contrib.get("attack"), 1e-9);
        assertEquals(262.5, contrib.get("durability"), 1e-9);
        assertEquals(1.0, contrib.get("weight"), 1e-9);
        assertFalse(contrib.containsKey("attackSpeed"));

        // 品质系数作用在部件贡献上
        Map<String, Map<String, Double>> half = AttributeResolver.resolvePartBase(List.of(part(IRON, 1000)), 0.5f);
        assertEquals(1.0, half.get("blade").get("attack"), 1e-9);

        // 部分填充按实际体积比例计入（不再有损耗拒算）
        Map<String, Map<String, Double>> partial = AttributeResolver.resolvePartBase(List.of(part(IRON, 100)), 1.0f);
        assertEquals(0.2, partial.get("blade").get("attack"), 1e-9);
        assertEquals(25.0, partial.get("blade").get("durability"), 1e-9);
        assertFalse(partial.get("blade").containsKey("attackSpeed"));
    }

    @Test
    void unknownWeaponTypeOrMaterialFails() {
        AttributeResolver.Result unknownType = AttributeResolver.resolve(List.of(part(IRON, 1000)),
                ResourceLocation.fromNamespaceAndPath("glory_forge", "missing"), 1.0f);
        assertFalse(unknownType.ok());
        assertTrue(unknownType.errors().contains("unknown_weapon_type"));

        AttributeResolver.Result unknownMat = AttributeResolver.resolve(List.of(part(
                ResourceLocation.fromNamespaceAndPath("glory_forge", "missing"), 1000)), SWORD, 1.0f);
        assertFalse(unknownMat.ok());
        assertTrue(unknownMat.errors().stream().anyMatch(e -> e.startsWith("unknown_material:")));
    }

    @Test
    void gemsAddFlatBonusesToTotalAndPartBaseForFormInheritance() {
        PartState plain = part(IRON, 1000);
        PartState socketed = plain.withGems(List.of(
                new com.morrow.glorymod.part.GemInlay(ResourceLocation.withDefaultNamespace("diamond"), "钻石",
                        Map.of("attack", 2.5))));
        AttributeResolver.Result r0 = AttributeResolver.resolve(List.of(plain), SWORD, 1.0f);
        AttributeResolver.Result r1 = AttributeResolver.resolve(List.of(socketed), SWORD, 1.0f);
        assertTrue(r1.ok());
        assertEquals(2.5, r1.stats().attribute("attack", 0) - r0.stats().attribute("attack", 0), 1e-3);

        Map<String, Map<String, Double>> base = AttributeResolver.resolvePartBase(List.of(socketed), 1.0f);
        assertEquals(2.5, base.get(plain.partId()).get("attack") - AttributeResolver.resolvePartBase(List.of(plain), 1.0f).get(plain.partId()).get("attack"), 1e-3);
    }
}
