package com.morrow.glorymod.blueprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.part.PartState;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** docs/54-C：玩家自定义部件模板与模板复制（几何/材料沿用、独立网格、精修槽为空、核心槽拒绝）。 */
class PartTemplateCopyTest {

    private static final ResourceLocation IRON = id("glory_forge:iron");
    private static final ResourceLocation TPL_BLADE = id("glory_forge:standard_blade");
    private static final ResourceLocation TPL_GRIP = id("glory_forge:standard_grip");
    private static final ResourceLocation TPL_GUARD = id("glory_forge:standard_guard");

    private static ResourceLocation id(String s) {
        return ResourceLocation.parse(s);
    }

    @BeforeEach
    void setup() {
        GloryData.setMaterials(Map.of(
                IRON, new MaterialDef("Iron", Map.of("ingot", 144, "block", 1000), Map.of(), Map.of(), List.of(), false,
                        Optional.empty(), List.of(1f, 1f, 1f, 1f), List.of("metal"))));
        GloryData.setPartTemplates(Map.of(
                TPL_BLADE, new PartTemplateDef("Blade", "blade", false, List.of(1000, 800),
                        List.of(0.16f, 0.9f, 0.06f), List.of("base", "tip"), List.of(IRON), List.of("metal")),
                TPL_GRIP, new PartTemplateDef("Grip", "grip", false, List.of(800),
                        List.of(0.08f, 0.3f, 0.08f), List.of("top", "bottom"), List.of(), List.of()),
                TPL_GUARD, new PartTemplateDef("Guard", "guard", false, List.of(288),
                        List.of(0.4f, 0.08f, 0.12f), List.of("top", "bottom"), List.of(), List.of())));
        GloryData.setWeaponTypes(Map.of(
                id("glory_forge:sword"), new WeaponTypeDef("Sword", List.of("blade", "guard", "grip"), Map.of(),
                        List.of(), null, false, 1.0f)));
    }

    private static Blueprint starter() {
        return BlueprintEdits.createStarter(id("glory_forge:tpl_bp"), "Template BP", id("glory_forge:sword"));
    }

    /** starter + 一个非核心槽 guard 部件（blade/grip 都属核心槽，不能多件）。 */
    private static Blueprint withGuardPart() {
        Blueprint bp = starter();
        return BlueprintEdits.addPart(bp, "guard_a", "guard", TPL_GUARD, 288, Optional.empty(),
                new float[]{0.2f, 0.08f, 0.1f}, Optional.empty()).orElseThrow();
    }

    private static String partIdWithSlot(Blueprint bp, String slot) {
        return bp.parts().stream().map(e -> e.part()).filter(p -> slot.equals(p.slot())).map(BlueprintPart::id)
                .findFirst().orElseThrow();
    }

    @Test
    void saveTemplateCopiesGeometryMaterialAndLeavesRefineSlotsEmpty() throws Exception {
        Blueprint bp = withGuardPart();
        String guardId = "guard_a";
        BlueprintPart source = bp.partById(guardId).orElseThrow();
        String sourceMeshJson = bp.meshes().get(source.mesh()).toString();
        List<BlueprintFill> material = List.of(new BlueprintFill(IRON, 288, Optional.empty(), Optional.of("ingot")));

        Blueprint saved = BlueprintEdits.savePartTemplate(bp, guardId, material).orElseThrow();
        assertEquals(1, saved.manifest().partTemplates().size());
        PartTemplateRef tpl = saved.manifest().partTemplates().get(0);
        assertEquals(BlueprintEdits.templateIdFor(guardId), tpl.templateId());
        assertEquals(guardId, tpl.name());
        assertEquals("guard", tpl.slot());
        assertEquals(source.template(), tpl.template());
        assertEquals(sourceMeshJson, tpl.meshJson());
        assertEquals(material, tpl.fills());

        // 蓝图快照 JSON 与 ZIP 导出/导入都保留模板
        String json = BlueprintIO.toJsonString(saved);
        Blueprint fromJson = BlueprintIO.fromJsonString(json).orElseThrow();
        assertEquals(1, fromJson.manifest().partTemplates().size());
        assertEquals(tpl.templateId(), fromJson.manifest().partTemplates().get(0).templateId());
        Blueprint fromZip = BlueprintIO.read(BlueprintIO.write(saved));
        assertEquals(1, fromZip.manifest().partTemplates().size());
        assertEquals(tpl.meshJson(), fromZip.manifest().partTemplates().get(0).meshJson());

        // 批量复制 2 件：几何/材料相同、独立 mesh、不自动连线
        int before = saved.parts().size();
        Blueprint copied = BlueprintEdits.copyPartTemplate(saved, tpl.templateId(), 2).orElseThrow();
        assertEquals(before + 2, copied.parts().size());
        BlueprintValidator.Result validation = BlueprintValidator.validate(copied);
        assertTrue(validation.ok(), () -> "issues=" + validation.issues());
        List<BlueprintPart> copies = copied.parts().stream().map(e -> e.part())
                .filter(p -> !saved.partById(p.id()).isPresent()).toList();
        assertEquals(2, copies.size());
        assertNotSame(tpl.templateId(), copies.get(0).id());
        assertTrue(copies.stream().map(BlueprintPart::id).distinct().count() == 2, "each copy gets a unique id");
        for (BlueprintPart copy : copies) {
            assertEquals("guard", copy.slot());
            assertEquals(source.template(), copy.template());
            assertEquals(material, copy.fills());
            assertEquals(source.transform(), copy.transform());
            assertNotEquals(source.mesh(), copy.mesh(), "copies use their own mesh entry");
            assertNotNull(copied.meshes().get(copy.mesh()));
            assertTrue(copy.links().isEmpty(), "copies are not auto-linked");
        }

        // 进入运行时 PartState：材料继承模板，打磨/铭文/宝石槽均为空
        List<PartState> states = BlueprintEdits.toPartStates(copied, List.of());
        PartState fresh = states.stream().filter(p -> p.partId().equals(copies.get(0).id())).findFirst().orElseThrow();
        assertEquals(1, fresh.fills().size());
        assertEquals(IRON, fresh.fills().get(0).materialId());
        assertEquals(288, fresh.fills().get(0).volumeMb());
        assertFalse(fresh.finish().hasRune(0), "copied part has no rune");
        assertFalse(fresh.finish().hasRune(1), "copied part has no second rune");
        assertTrue(fresh.gems().isEmpty(), "copied part has no gems");
    }

    @Test
    void coreSlotTemplateCannotBeCopiedWhileOccupiedAndDeleteWorks() {
        Blueprint bp = starter();
        String gripId = partIdWithSlot(bp, "grip");
        Blueprint saved = BlueprintEdits.savePartTemplate(bp, gripId, null).orElseThrow();
        String tid = saved.manifest().partTemplates().get(0).templateId();
        assertTrue(BlueprintEdits.copyPartTemplate(saved, tid, 1).isEmpty(),
                "core slot (grip) already occupied by its source part");

        Blueprint cleaned = BlueprintEdits.removePartTemplate(saved, tid).orElseThrow();
        assertTrue(cleaned.manifest().partTemplates().isEmpty());
        assertTrue(BlueprintEdits.removePartTemplate(cleaned, tid).isEmpty(), "removing twice is rejected");
        assertEquals(1, saved.manifest().partTemplates().size(), "saved snapshot is immutable");
    }

    @Test
    void templateCanBeResavedAndSurvivesOtherEdits() {
        Blueprint bp = withGuardPart();
        String guardId = "guard_a";
        Blueprint first = BlueprintEdits.savePartTemplate(bp, guardId, null).orElseThrow();
        String tid = first.manifest().partTemplates().get(0).templateId();
        // 再次保存同名模板：更新快照而不是新增
        List<BlueprintFill> newer = List.of(new BlueprintFill(IRON, 144, Optional.empty(), Optional.of("ingot")));
        Blueprint second = BlueprintEdits.savePartTemplate(first, guardId, newer).orElseThrow();
        assertEquals(1, second.manifest().partTemplates().size());
        assertEquals(newer, second.manifest().partTemplates().get(0).fills());
        // 其他编辑（改名/删除）不丢失模板
        Blueprint renamed = BlueprintEdits.renamePart(second, guardId, "guard_renamed").orElseThrow();
        assertEquals(1, renamed.manifest().partTemplates().size());
        assertEquals(tid, renamed.manifest().partTemplates().get(0).templateId());
        Blueprint removed = BlueprintEdits.removePart(renamed, "guard_renamed").orElseThrow();
        assertEquals(1, removed.manifest().partTemplates().size(),
                "template survives removing its source part (templates hold their own mesh snapshot)");
    }

    private static void assertNotEquals(Object a, Object b, String message) {
        org.junit.jupiter.api.Assertions.assertNotEquals(a, b, message);
    }
}
