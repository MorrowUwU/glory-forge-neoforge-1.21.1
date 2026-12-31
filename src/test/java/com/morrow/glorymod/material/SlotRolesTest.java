package com.morrow.glorymod.material;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.morrow.glorymod.part.PartLink;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 槽位方向系数表回归：不同槽位给不同方向的材料加成（blade 偏攻击、grip 偏攻速等）。 */
class SlotRolesTest {

    @Test
    void directionTableMatchesDesign() {
        assertEquals(1.35, SlotRoles.MAIN_CORE.attack(), 1e-9);
        assertEquals(1.05, SlotRoles.MAIN_CORE.durability(), 1e-9);
        assertEquals(0.0, SlotRoles.MAIN_CORE.flatAttackSpeed(), 1e-9);
        assertEquals(1.10, SlotRoles.MACE_CORE.attack(), 1e-9);
        assertEquals(1.80, SlotRoles.MACE_CORE.durability(), 1e-9);
        assertEquals(0.80, SlotRoles.GRIP.attack(), 1e-9);
        assertEquals(0.80, SlotRoles.GRIP.durability(), 1e-9);
        assertEquals(0.20, SlotRoles.GRIP.flatAttackSpeed(), 1e-9);
        assertEquals(0.75, SlotRoles.GUARD.attack(), 1e-9);
        assertEquals(1.00, SlotRoles.GUARD.durability(), 1e-9);
        assertEquals(0.05, SlotRoles.GUARD.flatAttackSpeed(), 1e-9);
        assertEquals(0.85, SlotRoles.POMMEL.attack(), 1e-9);
        assertEquals(0.75, SlotRoles.POMMEL.durability(), 1e-9);
        assertEquals(0.10, SlotRoles.POMMEL.flatAttackSpeed(), 1e-9);
        assertEquals(0.90, SlotRoles.HANDLE.attack(), 1e-9);
        assertEquals(1.10, SlotRoles.HANDLE.durability(), 1e-9);
        assertEquals(0.05, SlotRoles.HANDLE.flatAttackSpeed(), 1e-9);
        assertEquals(0.70, SlotRoles.AUX.attack(), 1e-9);
        assertEquals(0.80, SlotRoles.AUX.durability(), 1e-9);
        assertEquals(0.0, SlotRoles.AUX.flatAttackSpeed(), 1e-9);
    }

    @Test
    void slotLookupAndDuplicateCoreFallbackToAux() {
        assertEquals(SlotRoles.MAIN_CORE, SlotRoles.roleFor("blade"));
        assertEquals(SlotRoles.MAIN_CORE, SlotRoles.roleFor("trident_head"));
        assertEquals(SlotRoles.MAIN_CORE, SlotRoles.roleFor("bow_limb"));
        assertEquals(SlotRoles.GRIP, SlotRoles.roleFor("grip", true));
        assertEquals(SlotRoles.AUX, SlotRoles.roleFor("grip", false), "同 grip 核心槽的第二个部件按辅助槽");
        assertEquals(SlotRoles.MACE_CORE, SlotRoles.roleFor("mace_core", true));
        assertEquals(SlotRoles.AUX, SlotRoles.roleFor("mace_core", false));
        assertEquals(SlotRoles.GUARD, SlotRoles.roleFor("guard"));
        assertEquals(SlotRoles.POMMEL, SlotRoles.roleFor("pommel"));
        assertEquals(SlotRoles.HANDLE, SlotRoles.roleFor("handle"));
        assertEquals(SlotRoles.AUX, SlotRoles.roleFor("custom_slot"), "自定义槽位按辅助槽");
        assertEquals(SlotRoles.AUX, SlotRoles.roleFor(null));
        // 非核心槽位不受 firstInCoreSlot 影响
        assertEquals(SlotRoles.GUARD, SlotRoles.roleFor("guard", false));
        assertEquals(1.0, SlotRoles.roleFor("blade").multiplier("weight"), 1e-9, "未识别的属性（含重量）不吃方向系数");
    }

    @Test
    void childInheritsParentDirectionAtSixtyPercent() {
        SlotRoles.Role bladeChild = SlotRoles.childOf(SlotRoles.MAIN_CORE);
        assertEquals(1.21, bladeChild.attack(), 1e-9);
        assertEquals(1.03, bladeChild.durability(), 1e-9);
        assertEquals(0.0, bladeChild.flatAttackSpeed(), 1e-9);
        SlotRoles.Role gripChild = SlotRoles.childOf(SlotRoles.GRIP);
        assertEquals(0.88, gripChild.attack(), 1e-9);
        assertEquals(0.88, gripChild.durability(), 1e-9);
        assertEquals(0.12, gripChild.flatAttackSpeed(), 1e-9);
        SlotRoles.Role guardChild = SlotRoles.childOf(SlotRoles.GUARD);
        assertEquals(0.85, guardChild.attack(), 1e-9);
        assertEquals(1.00, guardChild.durability(), 1e-9);
        assertEquals(0.03, guardChild.flatAttackSpeed(), 1e-9);
        SlotRoles.Role pommelChild = SlotRoles.childOf(SlotRoles.POMMEL);
        assertEquals(0.91, pommelChild.attack(), 1e-9);
        assertEquals(0.85, pommelChild.durability(), 1e-9);
        assertEquals(0.06, pommelChild.flatAttackSpeed(), 1e-9);
        SlotRoles.Role handleChild = SlotRoles.childOf(SlotRoles.HANDLE);
        assertEquals(0.94, handleChild.attack(), 1e-9);
        assertEquals(1.06, handleChild.durability(), 1e-9);
        SlotRoles.Role coreChild = SlotRoles.childOf(SlotRoles.MACE_CORE);
        assertEquals(1.06, coreChild.attack(), 1e-9);
        assertEquals(1.48, coreChild.durability(), 1e-9);
        // 再深一层子件继续向 1.0 折减
        SlotRoles.Role grandChild = SlotRoles.childOf(SlotRoles.childOf(SlotRoles.MAIN_CORE));
        assertEquals(1.0 + 0.21 * 0.6, grandChild.attack(), 1e-9);
    }

    @Test
    void resolveAssignsRecognizedSlotsAndInheritsFromLinkedParent() {
        ResourceLocation tpl = ResourceLocation.parse("glory_forge:standard_blade");
        PartState blade = new PartState("blade", "blade", tpl, "m", 288, List.of(), List.of(), TransformData.IDENTITY, false);
        // 自定义槽子部件接在 blade 上（links 双向仅写一侧也能解析，图按无向处理）
        PartState spike = new PartState("spike", "spike", tpl, "m", 144, List.of(),
                List.of(new PartLink("base", "blade", "tip")), TransformData.IDENTITY, false);
        PartState grip = new PartState("grip", "grip", tpl, "m", 288, List.of(), List.of(), TransformData.IDENTITY, false);
        PartState wrap = new PartState("wrap", "wrap_custom", tpl, "m", 144, List.of(),
                List.of(new PartLink("base", "grip", "top")), TransformData.IDENTITY, false);
        PartState loner = new PartState("loner", "mystery", tpl, "m", 144, List.of(), List.of(), TransformData.IDENTITY, false);
        PartState guard = new PartState("guard", "guard", tpl, "m", 144, List.of(), List.of(), TransformData.IDENTITY, false);
        Map<String, SlotRoles.Role> roles = SlotRoles.resolve(List.of(blade, spike, grip, wrap, loner, guard),
                Set.of("blade", "grip"));
        assertEquals(SlotRoles.MAIN_CORE, roles.get("blade"));
        assertEquals(SlotRoles.GRIP, roles.get("grip"));
        assertEquals(SlotRoles.GUARD, roles.get("guard"));
        // 挂在刃上的子件继承攻击向（1.21 / 1.03），挂在握柄上的子件继承攻速向（0.88 / 0.88 + 0.12）
        assertEquals(1.21, roles.get("spike").attack(), 1e-9);
        assertEquals(1.03, roles.get("spike").durability(), 1e-9);
        assertEquals(0.88, roles.get("wrap").attack(), 1e-9);
        assertEquals(0.88, roles.get("wrap").durability(), 1e-9);
        assertEquals(0.12, roles.get("wrap").flatAttackSpeed(), 1e-9);
        // 无连接的孤立自定义槽回退辅助槽
        assertEquals(SlotRoles.AUX, roles.get("loner"));
    }


    @Test
    void assemblyOrderStartsFromCoreThenGripAndFollowsLinks() {
        ResourceLocation tpl = ResourceLocation.parse("glory_forge:standard_blade");
        // 故意打乱顺序：guard 在最前，blade 在最后
        PartState guard = new PartState("guard", "guard", tpl, "m", 144, List.of(), List.of(), TransformData.IDENTITY, false);
        PartState loner = new PartState("loner", "mystery", tpl, "m", 144, List.of(), List.of(), TransformData.IDENTITY, false);
        PartState pommel = new PartState("pommel", "pommel", tpl, "m", 144, List.of(),
                List.of(new PartLink("base", "grip", "bottom")), TransformData.IDENTITY, false);
        PartState grip = new PartState("grip", "grip", tpl, "m", 288, List.of(),
                List.of(new PartLink("top", "blade", "base")), TransformData.IDENTITY, false);
        PartState blade = new PartState("blade", "blade", tpl, "m", 288, List.of(),
                List.of(new PartLink("tip", "guard", "base")), TransformData.IDENTITY, false);
        List<String> order = SlotRoles.assemblyOrder(List.of(guard, loner, pommel, grip, blade), Set.of("blade", "grip"));
        assertEquals(5, order.size());
        assertEquals("blade", order.get(0), "主核心槽部件先装");
        assertEquals("grip", order.get(1), "握柄紧随主核心");
        assertEquals("pommel", order.get(3), "沿握柄连接展开");
        assertEquals("loner", order.get(4), "孤立部件最后按原顺序追加");
        // 核心槽在列表中位于 grip 之前时，主核心仍优先于 grip
        List<String> order2 = SlotRoles.assemblyOrder(List.of(grip, blade), Set.of("blade", "grip"));
        assertEquals("blade", order2.get(0));
        assertEquals("grip", order2.get(1));
    }
}
