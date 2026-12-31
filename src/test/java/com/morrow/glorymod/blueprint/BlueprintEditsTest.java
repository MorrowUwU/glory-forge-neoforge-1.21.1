package com.morrow.glorymod.blueprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.geometry.MeshOps;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartSizes;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BlueprintEditsTest {

    private static final ResourceLocation IRON = id("glory_forge:iron");
    private static final ResourceLocation GOLD = id("glory_forge:gold");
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
                        Optional.empty(), List.of(1f, 1f, 1f, 1f), List.of("metal")),
                GOLD, new MaterialDef("Gold", Map.of("ingot", 144), Map.of(), Map.of(), List.of(), false,
                        Optional.empty(), List.of(1f, 1f, 1f, 1f), List.of("soft"))));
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

    @Test
    void starterBlueprintIsValidAndRoundTripsZip() throws Exception {
        Blueprint bp = BlueprintEdits.createStarter(id("glory_forge:test_sword"), "Test Sword", id("glory_forge:sword"));
        assertEquals("Test Sword", bp.manifest().name());
        assertTrue(bp.parts().size() >= 2);
        BlueprintValidator.Result r = BlueprintValidator.validate(bp);
        assertTrue(r.ok(), () -> "issues=" + r.issues());

        // 内嵌会话 JSON 往返
        String json = BlueprintIO.toJsonString(bp);
        Blueprint back = BlueprintIO.fromJsonString(json).orElseThrow();
        assertEquals(bp.partIds(), back.partIds());

        // 标准 ZIP 往返
        byte[] zip = BlueprintIO.write(bp);
        Blueprint fromZip = BlueprintIO.read(zip);
        assertEquals(bp.partIds(), fromZip.partIds());
    }

    @Test
    void addPartChildFolderAndRenameKeepsReferencesIntact() {
        Blueprint bp = BlueprintEdits.createStarter(id("glory_forge:bp"), "BP", id("glory_forge:sword"));
        String rootId = bp.parts().get(0).part().id();

        // 子部件放在父部件文件夹下
        Blueprint childAdded = BlueprintEdits.addPart(bp, "sub_guard", "guard", TPL_GRIP, 800,
                Optional.of(rootId), new float[]{0.3f, 0.06f, 0.12f}, Optional.empty()).orElseThrow();
        BlueprintPart guard = childAdded.partById("sub_guard").orElseThrow();
        assertEquals(Optional.of(rootId), guard.parent());
        // 自动链接到父部件 → 全部非浮空部件保持连通
        List<PartState> states = BlueprintEdits.toPartStates(childAdded, List.of());
        assertTrue(com.morrow.glorymod.part.ConnectivityValidator.isConnected(states));
        assertTrue(BlueprintValidator.validate(childAdded).ok());

        // 重命名父部件 → 子部件 parent、links.to、path 同步更新
        Blueprint renamed = BlueprintEdits.renamePart(childAdded, rootId, "main_blade").orElseThrow();
        assertEquals(Optional.of("main_blade"), renamed.partById("sub_guard").orElseThrow().parent());
        assertTrue(renamed.manifest().parts().contains("parts/main_blade.json"));
        boolean linkFound = renamed.parts().stream()
                .flatMap(e -> e.part().links().stream())
                .anyMatch(l -> l.to().equals("main_blade"));
        assertTrue(linkFound || renamed.partById("main_blade").orElseThrow().links().stream().anyMatch(l -> l.to().equals("sub_guard")));
        assertTrue(BlueprintValidator.validate(renamed).ok());

        // 非法 id / 重复 id 拒绝
        assertTrue(BlueprintEdits.renamePart(renamed, "main_blade", "bad id!").isEmpty());
        assertTrue(BlueprintEdits.renamePart(renamed, "main_blade", "sub_guard").isEmpty());
    }

    @Test
    void setParentPreventsCyclesAndRemovePartReparentsChildren() {
        Blueprint bp = BlueprintEdits.createStarter(id("glory_forge:bp"), "BP", id("glory_forge:sword"));
        String root = bp.parts().get(0).part().id();
        String second = bp.parts().get(1).part().id();

        bp = BlueprintEdits.setParent(bp, second, Optional.of(root)).orElseThrow();
        // 父设为子（形成环）应拒绝
        assertTrue(BlueprintEdits.setParent(bp, root, Optional.of(second)).isEmpty());

        // 删除父 → 子部件提升到被删部件的父级（根级，即 empty）
        Blueprint afterRemove = BlueprintEdits.removePart(bp, root).orElseThrow();
        assertTrue(afterRemove.partById(root).isEmpty());
        assertEquals(Optional.empty(), afterRemove.partById(second).orElseThrow().parent());
        assertTrue(afterRemove.parts().stream().flatMap(e -> e.part().links().stream()).noneMatch(l -> l.to().equals(root)));
    }

    @Test
    void meshEditFlowsToPartStateMeshSizeAndBudgetAndWhitelistWork() {
        Blueprint bp = BlueprintEdits.createStarter(id("glory_forge:bp"), "BP", id("glory_forge:sword"));
        PartState first = BlueprintEdits.toPartStates(bp, List.of()).get(0);

        // 拉伸出顶面后 meshSize 增大，PartSizes 使用 meshSize
        PartMeshData mesh = BlueprintEdits.partMesh(bp, first.partId()).orElseThrow();
        PartMeshData extruded = MeshOps.extrudeFace(mesh, 0, 0.5f).orElseThrow();
        Blueprint edited = BlueprintEdits.withPartMesh(bp, first.partId(), extruded).orElseThrow();
        PartState ps = BlueprintEdits.toPartStates(edited, List.of()).get(0);
        float[] size = PartSizes.scaledCubeSize(ps);
        float[] expected = extruded.size();
        assertEquals(expected[0], size[0], 1e-3f);
        assertEquals(expected[2], size[2], 1e-3f);
        assertTrue(size[2] > 0.5f, "拉伸后 Z 厚度应包含新增的 0.5 段，实际=" + size[2]);

        // 材料白名单
        PartTemplateDef bladeTpl = GloryData.partTemplate(TPL_BLADE);
        assertTrue(bladeTpl.allowsMaterial(IRON, GloryData.material(IRON)));
        assertFalse(bladeTpl.allowsMaterial(GOLD, GloryData.material(GOLD)));
        assertTrue(GloryData.partTemplate(TPL_GRIP).allowsMaterial(GOLD, GloryData.material(GOLD))); // 空白名单不限
    }

    @Test
    void partStatesPreserveFillsAndPolishAcrossBlueprintEdits() {
        Blueprint bp = BlueprintEdits.createStarter(id("glory_forge:bp"), "BP", id("glory_forge:sword"));
        String pid = bp.parts().get(0).part().id();
        List<PartState> initial = BlueprintEdits.toPartStates(bp, List.of());
        PartState filled = initial.get(0).withFills(List.of(new MaterialFill(IRON, 864, null, "ingot")));
        PartState polished = filled.withPolish(new com.morrow.glorymod.polish.PolishState(0.25f, 0.25f, 0.25f, 0.25f, 1, 2, 2, true));

        Blueprint bp2 = BlueprintEdits.renamePart(bp, pid, "renamed").orElseThrow();
        // 重命名 partId 改变 id，因此旧 id 不再匹配（合理）；同 id 修改 UV 时则保留
        Blueprint bp3 = BlueprintEdits.withPartBudget(bp, pid, 800).orElseThrow();
        List<PartState> synced = BlueprintEdits.toPartStates(bp3, List.of(polished, initial.get(1)));
        PartState kept = synced.get(0);
        assertEquals(864, kept.filledMb());
        assertNotNull(kept.polish());
        assertTrue(kept.polished());
        assertEquals(0.25f, kept.polish().edge(), 1e-6f);

        // 导入工作台时剥离蓝图 fills（防复制）
        // 握柄已是核心槽位（只允许一个），额外子部件使用非核心槽位 guard
        Blueprint withDeclaredFill = BlueprintEdits.addPart(bp, "extra", "guard", TPL_GUARD, 800, Optional.empty(),
                new float[]{0.1f, 0.3f, 0.1f}, Optional.empty()).orElseThrow();
        List<PartState> imported = BlueprintEdits.freshPartStatesForImport(withDeclaredFill);
        assertTrue(imported.stream().allMatch(p -> p.fills().isEmpty() && p.polish() == null));
    }

    @Test
    void linkClearFormsAndSnapshotJsonWork() throws Exception {
        Blueprint bp = BlueprintEdits.createStarter(id("glory_forge:bp"), "BP", id("glory_forge:sword"));
        String a = bp.parts().get(0).part().id();
        String b = bp.parts().get(1).part().id();

        bp = BlueprintEdits.clearLinks(bp, a).orElseThrow();
        assertTrue(bp.partById(a).orElseThrow().links().isEmpty());
        bp = BlueprintEdits.linkParts(bp, a, "base", b, "custom_port").orElseThrow();
        assertTrue(BlueprintValidator.validate(bp).ok());

        // 增加斧形态并生成合法动画
        Blueprint withAxe = BlueprintEdits.addForm(bp, id("glory_forge:axe_form"), id("glory_forge:axe")).orElseThrow();
        assertEquals(2, withAxe.manifest().forms().size());
        assertTrue(BlueprintValidator.validate(withAxe).ok());
        assertTrue(BlueprintEdits.removeForm(withAxe, id("glory_forge:axe_form")).isPresent());

        // 主形态（forms[0]）不允许删除；forms[0] 的武器类型必须与 primaryWeaponType 一致
        BlueprintFormRef firstForm = withAxe.manifest().forms().get(0);
        assertTrue(BlueprintEdits.removeForm(withAxe, firstForm.formId()).isEmpty(),
                "primary form must not be removable");
        List<BlueprintFormRef> wrongForms = new java.util.ArrayList<>(withAxe.manifest().forms());
        wrongForms.set(0, new BlueprintFormRef(firstForm.formId(), id("glory_forge:axe"), firstForm.switchAnimation()));
        BlueprintManifest bm = withAxe.manifest();
        BlueprintManifest wrongPrimary = new BlueprintManifest(bm.formatVersion(), bm.id(), bm.name(), bm.author(),
                bm.primaryWeaponType(), List.copyOf(wrongForms), bm.slotTemplates(), bm.requiredSlots(), bm.parts(), bm.iconPng());
        BlueprintValidator.Result badForm = BlueprintValidator.validate(
                new Blueprint(wrongPrimary, withAxe.parts(), withAxe.meshes(), withAxe.animations()));
        assertFalse(badForm.ok());
        assertTrue(badForm.issues().stream().anyMatch(i -> i.code() == BlueprintError.INVALID_FORM));

        // 编辑中间态（删掉必需槽位之一）可存会话 JSON，但 BlueprintValidator 报 REQUIRED_SLOT_MISSING
        String otherSlotPart = bp.partById(b).isPresent() ? b : a;
        Blueprint missingReq = BlueprintEdits.withRequiredSlot(bp, "nonexistent_slot", true);
        String s = BlueprintIO.toJsonString(missingReq);
        assertTrue(BlueprintIO.fromJsonString(s).isPresent(), "草稿允许必需槽位暂缺");
        assertFalse(BlueprintValidator.validate(missingReq).ok());
        assertNull(BlueprintIO.fromJsonString("{\"bad\":1}").orElse(null));
    }

    @Test
    void budgetBelowGeometryIsRejectedByEditValidatorAndImport() throws Exception {
        Blueprint bp = BlueprintEdits.createStarter(id("glory_forge:budget_bp"), "BP", id("glory_forge:sword"));
        String pid = bp.parts().get(0).part().id();
        var mesh = BlueprintEdits.partMesh(bp, pid).orElseThrow();
        int geometric = BlueprintEdits.computeBudgetMb(mesh, 1f, 1f, 1f);
        assertTrue(geometric > 1, "starter cube should have positive geometric volume");
        assertTrue(BlueprintEdits.withPartBudget(bp, pid, geometric).isPresent());
        assertTrue(BlueprintEdits.withPartBudget(bp, pid, geometric - 1).isEmpty(),
                "budget below geometric volume must be rejected");

        Blueprint tampered = new Blueprint(bp.manifest(),
                bp.parts().stream().map(e -> e.part().id().equals(pid)
                        ? new PartEntry(e.path(), e.part().withBudgetMb(1)) : e).toList(),
                bp.meshes(), bp.animations());
        BlueprintValidator.Result result = BlueprintValidator.validate(tampered);
        assertFalse(result.ok());
        assertTrue(result.issues().stream().anyMatch(i -> i.code() == BlueprintError.INVALID_BUDGET));
        BlueprintException ex = org.junit.jupiter.api.Assertions.assertThrows(BlueprintException.class,
                () -> BlueprintIO.read(BlueprintIO.write(tampered)));
        assertEquals(BlueprintError.INVALID_BUDGET, ex.error());
        String json = BlueprintIO.toJsonString(tampered);
        assertTrue(BlueprintIO.fromJsonString(json).isEmpty(), "snapshot JSON import must reject under-budget blueprint");
    }
}
