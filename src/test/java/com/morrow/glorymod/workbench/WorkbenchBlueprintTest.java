package com.morrow.glorymod.workbench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.blueprint.BlueprintIO;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.geometry.MeshOps;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.weapon.WeaponFactory;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WorkbenchBlueprintTest {

    private static ResourceLocation id(String s) {
        return ResourceLocation.parse(s);
    }

    @BeforeEach
    void setup() {
        GloryData.setPartTemplates(Map.of(
                id("glory_forge:standard_blade"), new PartTemplateDef("Blade", "blade", false,
                        List.of(1000, 800), List.of(0.16f, 0.9f, 0.06f), List.of("base", "tip")),
                id("glory_forge:standard_grip"), new PartTemplateDef("Grip", "grip", false,
                        List.of(800), List.of(0.08f, 0.3f, 0.08f), List.of("top", "bottom"))));
        GloryData.setWeaponTypes(Map.of(
                id("glory_forge:sword"), new WeaponTypeDef("Sword", List.of("blade", "grip"), Map.of(), List.of(), null, false, 1f)));
    }

    @Test
    void sessionCodecRoundTripsEmbeddedBlueprintAndHandAnchor() {
        Blueprint bp = BlueprintEdits.createStarter(id("glory_forge:session_bp"), "Session BP", id("glory_forge:sword"));
        PartMeshData cube = BlueprintEdits.partMesh(bp, bp.parts().get(0).part().id()).orElseThrow();
        PartMeshData extruded = MeshOps.extrudeFace(cube, 0, 0.4f).orElseThrow();
        bp = BlueprintEdits.withPartMesh(bp, bp.parts().get(0).part().id(), extruded).orElseThrow();

        WorkbenchSession s = WorkbenchSession.EMPTY.withBlueprint(bp, BlueprintEdits.toPartStates(bp, List.of()))
                .withHandAnchor(bp.parts().get(0).part().id());

        var encoded = WorkbenchSession.CODEC.encodeStart(JsonOps.INSTANCE, s).resultOrPartial(msg -> {
            throw new AssertionError(msg);
        }).orElseThrow();
        WorkbenchSession decoded = WorkbenchSession.CODEC.parse(JsonOps.INSTANCE, encoded)
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                }).orElseThrow();

        assertEquals(s.blueprintId(), decoded.blueprintId());
        assertEquals(s.handAnchorPartId(), decoded.handAnchorPartId());
        assertTrue(decoded.blueprint().isPresent());
        assertEquals(bp.partIds(), decoded.blueprint().orElseThrow().partIds());
        // 拉伸后的 meshSize 持久化保留
        float[] size = com.morrow.glorymod.part.PartSizes.scaledCubeSize(decoded.parts().get(0));
        assertTrue(size[2] > 0.4f, "沿 +Z 拉伸后 Z 尺寸与 meshSize 应随解码保留: " + size[2]);
    }

    @Test
    void sessionTransformUpdateAlsoSyncsBlueprintDeclaration() {
        Blueprint bp = BlueprintEdits.createStarter(id("glory_forge:bp2"), "BP2", id("glory_forge:sword"));
        WorkbenchSession s = WorkbenchSession.EMPTY.withBlueprint(bp, BlueprintEdits.toPartStates(bp, List.of()));
        String pid = s.parts().get(0).partId();
        var moved = new com.morrow.glorymod.part.TransformData(0.5f, 0.2f, -0.1f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
        WorkbenchSession next = s.withPartTransform(pid, moved).orElseThrow();
        assertEquals(moved, next.part(pid).transform());
        Blueprint bpOut = BlueprintEdits.syncBlueprintFromParts(next.blueprint().orElseThrow(), next.parts());
        assertEquals(0.5f, BlueprintEdits.fromBlueprintTransform(
                bpOut.partById(pid).orElseThrow().transform()).px(), 1e-5f);
    }

    @Test
    void blueprintFormsUseAnimationEndKeyframeWhenProvided() throws Exception {
        Blueprint bp = BlueprintEdits.createStarter(id("glory_forge:bp3"), "BP3", id("glory_forge:sword"));
        bp = BlueprintEdits.addForm(bp, id("glory_forge:axe_form"), id("glory_forge:axe")).orElseThrow();

        // 给 blade 写一个自定义末端关键帧：pos [1, 2, 3], rot [0, 0, 0, 1], scale [2, 2, 2]
        String pid = bp.parts().get(0).part().id();
        for (var f : bp.manifest().forms()) {
            if (f.switchAnimation().isPresent()) {
                JsonObject anim = bp.animations().get(f.switchAnimation().get()).deepCopy();
                com.google.gson.JsonArray tracks = new com.google.gson.JsonArray();
                JsonObject tr = new JsonObject();
                tr.addProperty("part", pid);
                com.google.gson.JsonArray keys = new com.google.gson.JsonArray();
                JsonObject k0 = new JsonObject();
                k0.addProperty("tick", 0);
                keys.add(k0);
                JsonObject k1 = new JsonObject();
                k1.addProperty("tick", 14);
                com.google.gson.JsonArray pos = new com.google.gson.JsonArray();
                pos.add(1f); pos.add(2f); pos.add(3f);
                k1.add("pos", pos);
                com.google.gson.JsonArray rot = new com.google.gson.JsonArray();
                rot.add(0f); rot.add(0f); rot.add(0f); rot.add(1f);
                k1.add("rot", rot);
                com.google.gson.JsonArray sc = new com.google.gson.JsonArray();
                sc.add(2f); sc.add(2f); sc.add(2f);
                k1.add("scale", sc);
                keys.add(k1);
                tr.add("keys", keys);
                tracks.add(tr);
                anim.add("tracks", tracks);

                // 构造替换 animations map 的 Blueprint
                Map<String, JsonObject> anims = new java.util.HashMap<>(bp.animations());
                anims.put(f.switchAnimation().get(), anim);
                bp = new Blueprint(bp.manifest(), bp.parts(), bp.meshes(), anims);
            }
        }

        com.morrow.glorymod.weapon.WeaponStats stats = new com.morrow.glorymod.weapon.WeaponStats(
                Map.of(), List.of(), id("glory_forge:sword"), 1f);
        var forms = WeaponFactory.buildBlueprintForms(stats, BlueprintEdits.toPartStates(bp, List.of()), bp);
        assertEquals(2, forms.forms().size());
        assertEquals(id("glory_forge:axe"), forms.forms().get(1).weaponType());
        com.morrow.glorymod.part.TransformData target = forms.forms().get(1).partTransforms().get(pid);
        assertEquals(1f, target.px(), 1e-4f);
        assertEquals(2f, target.py(), 1e-4f);
        assertEquals(3f, target.pz(), 1e-4f);
        assertEquals(2f, target.sx(), 1e-4f);
        // 非轨道部件使用演示旋转兜底（非 identity）
        assertTrue(forms.forms().get(1).partTransforms().size() == 2);
    }

    @Test
    void emptyBlueprintFormsOnlyYieldsPrimaryForm() {
        com.morrow.glorymod.blueprint.BlueprintManifest m =
                new com.morrow.glorymod.blueprint.BlueprintManifest(1, id("glory_forge:bp_no_forms"),
                        "No Forms", "player", id("glory_forge:sword"), List.of(), Map.of(), List.of(), List.of(), "");
        Blueprint bp = new Blueprint(m, List.of(), Map.of(), Map.of());
        com.morrow.glorymod.weapon.WeaponStats stats = new com.morrow.glorymod.weapon.WeaponStats(
                Map.of(), List.of(), id("glory_forge:sword"), 1f);
        var forms = WeaponFactory.buildForms(stats, List.of(), Optional.of(bp));
        assertEquals(1, forms.forms().size(), "蓝图未声明形态时不得免费获得其他武器形态");
        assertEquals(id("glory_forge:sword"), forms.forms().get(0).weaponType());
    }
}
