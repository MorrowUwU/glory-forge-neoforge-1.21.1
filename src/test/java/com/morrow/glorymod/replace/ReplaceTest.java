package com.morrow.glorymod.replace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.SpecialBonusDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.material.AttributeResolver;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartLink;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.polish.PolishState;
import com.morrow.glorymod.workbench.WorkbenchSession;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import net.minecraft.resources.ResourceLocation;

/** M5 替换流程纯逻辑：材料替换、属性对比、会话写入。 */
class ReplaceTest {

    private static final ResourceLocation IRON = ResourceLocation.fromNamespaceAndPath("glory_forge", "iron");
    private static final ResourceLocation GOLD = ResourceLocation.fromNamespaceAndPath("glory_forge", "gold");
    private static final ResourceLocation SWORD = ResourceLocation.fromNamespaceAndPath("glory_forge", "sword");
    private static final ResourceLocation STANDARD_BLADE = ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_blade");
    private static final TransformData MOVED = new TransformData(0.25f, 0.1f, -0.3f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);

    @BeforeEach
    void setUp() {
        GloryData.setMaterials(Map.of(
                IRON, new MaterialDef(
                        "Iron",
                        Map.of("ingot", 144, "block", 1000),
                        Map.of("ingot", ResourceLocation.fromNamespaceAndPath("minecraft", "iron_ingot"),
                                "block", ResourceLocation.fromNamespaceAndPath("minecraft", "iron_block")),
                        Map.of("attack", 2.0, "durability", 250.0, "weight", 1.0),
                        List.of(new SpecialBonusDef(ResourceLocation.fromNamespaceAndPath("glory_forge", "sturdy"),
                                "durability", 0.05, "full")),
                        false, Optional.empty(), List.of(1f, 1f, 1f, 1f)),
                GOLD, new MaterialDef(
                        "Gold",
                        Map.of("ingot", 144, "block", 1000),
                        Map.of("ingot", ResourceLocation.fromNamespaceAndPath("minecraft", "gold_ingot"),
                                "block", ResourceLocation.fromNamespaceAndPath("minecraft", "gold_block")),
                        Map.of("attack", 1.2, "durability", 90.0, "weight", 1.35, "attackSpeed", 0.2),
                        List.of(), false,
                        Optional.of(ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/gold_block.png")),
                        List.of(1f, 1f, 1f, 1f))));
        GloryData.setWeaponTypes(Map.of(SWORD, new WeaponTypeDef(
                "Sword", List.of("blade"),
                Map.of("attack", 1.0, "attackSpeed", -2.4),
                List.of("sword_dig"), new WeaponTypeDef.ToolStats(1.5f, 2, "stone"), false, 1.0f)));
    }

    @Test
    void diffCoversUnionSortedAndComputesDelta() {
        Map<String, Double> before = new HashMap<>();
        before.put("weight", 1.0);
        before.put("attack", 2.4);
        before.put("durability", 100.0);
        Map<String, Double> after = new HashMap<>();
        after.put("attack", 2.57157);
        after.put("durability", 100.0);
        after.put("attackSpeed", -2.4);

        List<AttrDiff> diffs = ReplaceDiff.diff(before, after);
        assertEquals(List.of("attack", "attackSpeed", "durability", "weight"),
                diffs.stream().map(AttrDiff::attribute).toList());

        AttrDiff attack = diffs.stream().filter(d -> d.attribute().equals("attack")).findFirst().orElseThrow();
        assertEquals(2.4, attack.before(), 1e-9);
        assertEquals(2.572, attack.after(), 1e-9);
        assertEquals(0.172, attack.delta(), 1e-9);

        // 只在 before 的属性（被移除）→ after=0、delta 为负
        AttrDiff weight = diffs.stream().filter(d -> d.attribute().equals("weight")).findFirst().orElseThrow();
        assertEquals(1.0, weight.before(), 1e-9);
        assertEquals(0.0, weight.after(), 1e-9);
        assertEquals(-1.0, weight.delta(), 1e-9);

        // 只在 after 的属性（新增）→ before=0、delta 为正
        AttrDiff speed = diffs.stream().filter(d -> d.attribute().equals("attackSpeed")).findFirst().orElseThrow();
        assertEquals(0.0, speed.before(), 1e-9);
        assertEquals(-2.4, speed.after(), 1e-9);
        assertEquals(-2.4, speed.delta(), 1e-9);

        // 空 map / null 安全
        assertTrue(ReplaceDiff.diff(Map.of(), Map.of()).isEmpty());
        assertTrue(ReplaceDiff.diff(null, null).isEmpty());
    }

    @Test
    void buildReplacementPartKeepsTemplateAndBudgetAndResetsPolishByConfig() {
        PartState old = new PartState("blade", "blade", STANDARD_BLADE, "cube", 1000,
                List.of(new MaterialFill(IRON, 1000, null, "block")),
                List.of(new PartLink("base", "grip", "top")),
                MOVED, false)
                .withPolish(new PolishState(0.10f, 0.10f, 0f, 0f, 1, 3, 3, true));

        List<MaterialFill> newFills = List.of(new MaterialFill(GOLD, 864, null, "ingot"));
        PartState reset = ReplaceService.buildReplacementPart(old, newFills, true);
        // 只换材料：partId/slot/template/mesh/budget/links/transform/allowFloating 全部不变
        assertEquals("blade", reset.partId());
        assertEquals("blade", reset.slot());
        assertEquals(STANDARD_BLADE, reset.templateId());
        assertEquals("cube", reset.meshId());
        assertEquals(1000, reset.budgetMb());
        assertEquals(old.links(), reset.links());
        assertEquals(MOVED, reset.transform());
        assertFalse(reset.allowFloating());
        assertEquals(newFills, reset.fills()); // 旧材料（1000mb 铁块）不保留、不返还
        assertNull(reset.polish()); // resetPolish=true → 清空
        assertFalse(reset.polished());

        PartState keep = ReplaceService.buildReplacementPart(old, newFills, false);
        assertEquals(old.polish(), keep.polish()); // resetPolish=false → 保留旧打磨
        assertTrue(keep.polished());
        // 不得修改原部件
        assertEquals(IRON, old.fills().get(0).materialId());
        assertEquals(1000, old.fills().get(0).volumeMb());
    }

    @Test
    void replacePartSwapsOnlyTargetAndKeepsListImmutable() {
        PartState blade = new PartState("blade", "blade", STANDARD_BLADE, "cube", 1000,
                List.of(), List.of(), TransformData.IDENTITY, false);
        PartState grip = new PartState("grip", "grip", STANDARD_BLADE, "cube", 800,
                List.of(), List.of(), TransformData.IDENTITY, false);
        PartState replacement = new PartState("blade", "blade", STANDARD_BLADE, "cube", 1000,
                List.of(), List.of(), MOVED, false);
        List<PartState> parts = List.of(blade, grip);

        List<PartState> next = ReplaceService.replacePart(parts, "blade", replacement);
        assertEquals(List.of(replacement, grip), next);
        // 原列表不可变、不受影响
        assertEquals(List.of(blade, grip), parts);
        // 找不到目标时原样返回
        assertEquals(parts, ReplaceService.replacePart(parts, "missing", replacement));
    }

    @Test
    void sessionWithReplacedPartUpdatesTargetAndRejectsInvalid() {
        WorkbenchSession s = WorkbenchSession.EMPTY.withDemoPart()
                .withPartFill("blade", IRON, 1000, null, "block").orElseThrow();
        PartState old = s.part("blade");
        PartState replacement = ReplaceService.buildReplacementPart(old,
                List.of(new MaterialFill(GOLD, 864, null, "ingot")), true);

        WorkbenchSession replaced = s.withReplacedPart("blade", replacement).orElseThrow();
        assertEquals(replacement, replaced.part("blade"));
        assertEquals(s.revision() + 1, replaced.revision());
        assertNull(replaced.part("blade").polish());
        // 原会话不变
        assertEquals(1000, s.part("blade").filledMb());
        assertEquals(IRON, s.part("blade").fills().get(0).materialId());

        // partId 不一致 / 部件不存在 / null → empty
        assertTrue(s.withReplacedPart("blade", replacement).isPresent());
        assertTrue(s.withReplacedPart("grip", replacement).isEmpty());
        assertTrue(s.withReplacedPart("blade", null).isEmpty());
        assertTrue(s.withReplacedPart(null, replacement).isEmpty());
    }

    @Test
    void ironToGoldReplacementChangesAttributesAndDiffMatchesResolvers() {
        // 旧：铁块 1000mb 满填 + 打磨锋锐/致密 0.15（攻击/耐久 ×1.15，重量不变）；新：6 个金锭 864mb + 打磨重置为 null
        PartState old = new PartState("blade", "blade", STANDARD_BLADE, "cube", 1000,
                List.of(new MaterialFill(IRON, 1000, null, "block")),
                List.of(), TransformData.IDENTITY, false)
                .withPolish(new PolishState(0.15f, 0.15f, 0f, 0f, 1, 3, 3, true));
        PartState replacement = ReplaceService.buildReplacementPart(old,
                List.of(new MaterialFill(GOLD, 864, null, "ingot")), true);

        WorkbenchSession beforeSession = WorkbenchSession.EMPTY.withDemoPart()
                .withPartFill("blade", IRON, 1000, null, "block").orElseThrow()
                .withPartPolish("blade", old.polish()).orElseThrow();
        WorkbenchSession afterSession = beforeSession.withReplacedPart("blade", replacement).orElseThrow();

        AttributeResolver.Result before = AttributeResolver.resolve(beforeSession.parts(), SWORD, 1.0f);
        AttributeResolver.Result after = AttributeResolver.resolve(afterSession.parts(), SWORD, 1.0f);
        assertTrue(before.ok());
        assertTrue(after.ok());

        List<AttrDiff> diffs = ReplaceDiff.diff(before.stats().attributes(), after.stats().attributes());
        // 铁 → 金：攻击、耐久、重量、攻速都应有变化（金材料自带 attackSpeed 0.2）
        AttrDiff attack = diffs.stream().filter(d -> d.attribute().equals("attack")).findFirst().orElseThrow();
        AttrDiff durability = diffs.stream().filter(d -> d.attribute().equals("durability")).findFirst().orElseThrow();
        AttrDiff weight = diffs.stream().filter(d -> d.attribute().equals("weight")).findFirst().orElseThrow();
        assertEquals(round3(after.stats().attributes().get("attack")), attack.after(), 1e-9);
        assertEquals(round3(attack.after() - attack.before()), attack.delta(), 1e-9);
        assertEquals(round3(after.stats().attributes().get("durability")), durability.after(), 1e-9);
        assertEquals(round3(durability.after() - durability.before()), durability.delta(), 1e-9);
        assertEquals(round3(after.stats().attributes().get("weight")), weight.after(), 1e-9);
        assertTrue(Math.abs(attack.delta()) > 1e-6, "换材料后攻击应有变化");
        assertTrue(durability.delta() < 0, "金耐久低于铁：耐久应下降");
        // 新材料按自身属性与体积比例计重（无损耗系数）：金 1.35×(864/1000) = 1.1664 → 1.166；
        // 旧铁块重量 1.0（新打磨方向不改重量，仅轻化方向降重）
        assertEquals(round3(1.35 * 0.864), weight.after(), 1e-9);
        assertEquals(1.0, weight.before(), 1e-3);
        assertTrue(weight.delta() > 0, "换材后重量按新规则重算");
        // 武器类型加成保留
        AttrDiff speed = diffs.stream().filter(d -> d.attribute().equals("attackSpeed")).findFirst().orElseThrow();
        assertTrue(speed.after() > -2.4, "金材料攻速加成应作用在武器类型 -2.4 之上");
    }

    private static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
