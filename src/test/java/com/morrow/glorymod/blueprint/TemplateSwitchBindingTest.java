package com.morrow.glorymod.blueprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 武器模板切换与必需槽位绑定、核心槽位（主核心槽位+grip，每槽位唯一）/默认锚点规则测试。 */
class TemplateSwitchBindingTest {

    private static final ResourceLocation SWORD = ResourceLocation.parse("glory_forge:sword");
    private static final ResourceLocation AXE = ResourceLocation.parse("glory_forge:axe");
    private static final ResourceLocation TPL_BLADE = ResourceLocation.parse("glory_forge:standard_blade");
    private static final ResourceLocation TPL_GRIP = ResourceLocation.parse("glory_forge:standard_grip");

    @BeforeEach
    void setup() {
        GloryData.setPartTemplates(Map.of(
                TPL_BLADE, new PartTemplateDef("Blade", "blade", false, List.of(1000),
                        List.of(0.16f, 0.9f, 0.06f), List.of("base", "tip")),
                TPL_GRIP, new PartTemplateDef("Grip", "grip", false, List.of(800),
                        List.of(0.08f, 0.3f, 0.08f), List.of("top", "bottom"))));
        GloryData.setWeaponTypes(Map.of(
                SWORD, new WeaponTypeDef("Sword", List.of("blade", "guard", "grip", "pommel"), Map.of(),
                        List.of(), null, false, 1.0f),
                AXE, new WeaponTypeDef("Axe", List.of("axe_head", "handle", "grip"), Map.of(),
                        List.of(), null, false, 1.0f)));
    }

    @Test
    void switchingAxeToSwordDropsAxeRequiredSlotsAndTemplates() {
        Blueprint axeBp = BlueprintEdits.createEmpty(ResourceLocation.parse("glory_forge:axe_bp"), "斧图", AXE);
        assertEquals(List.of("axe_head", "grip"), axeBp.manifest().requiredSlots(), "核心槽位 = 斧核心 axe_head + 握柄 grip");
        assertTrue(axeBp.manifest().slotTemplates().containsKey("axe_head"));
        assertTrue(axeBp.manifest().slotTemplates().containsKey("handle"));

        Blueprint swordBp = BlueprintEdits.setPrimaryWeaponType(axeBp, SWORD).orElseThrow();
        assertEquals(SWORD, swordBp.manifest().primaryWeaponType());
        assertEquals(SWORD, swordBp.manifest().forms().get(0).weaponType());
        assertEquals(SWORD, swordBp.manifest().forms().get(0).formId());
        assertEquals(List.of("blade", "grip"), swordBp.manifest().requiredSlots(), "剑模板核心槽位 = 剑刃 blade + 握柄 grip");
        assertFalse(swordBp.manifest().requiredSlots().contains("axe_head"), "不再要求斧部件");
        assertFalse(swordBp.manifest().requiredSlots().contains("handle"));
        assertFalse(swordBp.manifest().slotTemplates().containsKey("axe_head"), "旧斧槽位模板应移除");
        assertFalse(swordBp.manifest().slotTemplates().containsKey("handle"));
        assertTrue(swordBp.manifest().slotTemplates().containsKey("grip"));
        assertTrue(swordBp.manifest().slotTemplates().containsKey("blade"));

        // 校验错误只应来自缺少核心剑刃/握柄部件，不再出现斧部件
        BlueprintValidator.Result r = BlueprintValidator.validate(swordBp);
        assertTrue(r.issues().stream().allMatch(i -> "blade".equals(extractSlot(i.message()))
                || "grip".equals(extractSlot(i.message()))), "issues=" + r.issues());
        assertTrue(r.issues().stream().noneMatch(i -> i.message().contains("axe_head")));

        // 切回斧模板：必需槽位重新为斧核心 axe_head + grip，不含剑刃
        Blueprint backAxe = BlueprintEdits.setPrimaryWeaponType(swordBp, AXE).orElseThrow();
        assertEquals(List.of("axe_head", "grip"), backAxe.manifest().requiredSlots());
        assertFalse(backAxe.manifest().requiredSlots().contains("blade"));
    }

    @Test
    void effectiveCoreSlotsArePrimaryPlusGrip() {
        // 即使自定义类型未显式声明 grip，slots 与核心槽位仍包含 grip（grip 始终是核心部件/浮空基准）
        WeaponTypeDef legacy = new WeaponTypeDef("Custom", List.of("blade", "guard"), Map.of(),
                List.of(), null, false, 1f);
        assertTrue(legacy.effectiveSlots().contains("grip"));
        assertEquals("blade", legacy.effectiveCoreSlot());
        assertEquals(List.of("blade", "grip"), legacy.effectiveCoreSlots());

        // 显式多核心槽：全部声明的 coreSlots 均为核心槽（如重锤 mace_head + mace_core），并自动补 grip
        WeaponTypeDef multi = new WeaponTypeDef("Multi", List.of("mace_head", "mace_core", "handle", "grip"), Map.of(),
                List.of(), null, false, 1f, WeaponTypeDef.Mechanics.DEFAULT, List.of("mace_head", "mace_core"));
        assertEquals("mace_head", multi.effectiveCoreSlot());
        assertEquals(List.of("mace_head", "mace_core", "grip"), multi.effectiveCoreSlots());
    }

    @Test
    void defaultAnchorFollowsGripWhenAddedButKeepsManualChoice() {
        Blueprint bp = BlueprintEdits.createEmpty(ResourceLocation.parse("glory_forge:anchor_bp"), "锚点", SWORD);
        com.morrow.glorymod.workbench.WorkbenchSession s = com.morrow.glorymod.workbench.WorkbenchSession.EMPTY
                .withBlueprint(bp, List.of());
        assertTrue(s.handAnchorPartId().isEmpty(), "空蓝图无锚点");

        Blueprint withBlade = BlueprintEdits.addPart(bp, "blade_a", "blade", TPL_BLADE, 288,
                Optional.empty(), new float[]{0.3f, 0.3f, 0.3f}, Optional.empty()).orElseThrow();
        List<PartState> p1 = BlueprintEdits.toPartStates(withBlade, List.of());
        s = s.withBlueprint(withBlade, p1);
        assertEquals("blade_a", s.handAnchorPartId(), "只有剑刃时默认指向首个部件");

        Blueprint withGrip = BlueprintEdits.addPart(withBlade, "grip_a", "grip", TPL_GRIP, 144,
                Optional.empty(), new float[]{0.1f, 0.3f, 0.1f}, Optional.empty()).orElseThrow();
        List<PartState> p2 = BlueprintEdits.toPartStates(withGrip, p1);
        s = s.withBlueprint(withGrip, p2);
        assertEquals("grip_a", s.handAnchorPartId(), "加入握柄后默认手持锚点跟随到 grip");

        // 玩家手动指定剑刃为锚点后，后续编辑不覆盖手动选择
        s = s.withHandAnchor("blade_a");
        Blueprint withGuard = BlueprintEdits.addPart(withGrip, "guard_a", "guard", TPL_GRIP, 144,
                Optional.empty(), new float[]{0.4f, 0.08f, 0.12f}, Optional.empty()).orElseThrow();
        s = s.withBlueprint(withGuard, BlueprintEdits.toPartStates(withGuard, p2));
        assertEquals("blade_a", s.handAnchorPartId(), "手动指定的锚点应保留");

        // 默认锚点解析：grip > handle > 首个部件
        assertEquals("grip_a", com.morrow.glorymod.workbench.WorkbenchSession.defaultHandAnchorId(List.of(
                part("b", "blade"), part("h", "handle"), part("grip_a", "grip"))));
        assertEquals("h", com.morrow.glorymod.workbench.WorkbenchSession.defaultHandAnchorId(List.of(
                part("b", "blade"), part("h", "handle"))));
        assertEquals("b", com.morrow.glorymod.workbench.WorkbenchSession.defaultHandAnchorId(List.of(part("b", "blade"))));
    }

    private static String extractSlot(String message) {
        int a = message == null ? -1 : message.indexOf('\'');
        int b = a < 0 ? -1 : message.indexOf('\'', a + 1);
        return a >= 0 && b > a ? message.substring(a + 1, b) : "";
    }

    private static PartState part(String id, String slot) {
        return new PartState(id, slot, TPL_BLADE, "cube", 100, List.of(), List.of(), TransformData.IDENTITY, false);
    }
}
