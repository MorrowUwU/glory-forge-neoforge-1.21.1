package com.morrow.glorymod.blueprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.geometry.MeshJson;
import com.morrow.glorymod.geometry.MeshOps;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.geometry.PartShape;
import com.morrow.glorymod.geometry.PartShapeParams;
import com.morrow.glorymod.geometry.PartShapes;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 新建部件形状（斜角方形/棱锥/平面/圆形/圆柱/圆筒/圆锥/球形/圆环）：无需体积参数，预算由几何自动计算。 */
class AddPartShapeTest {

    private static final ResourceLocation SWORD = ResourceLocation.parse("glory_forge:sword");
    private static final ResourceLocation TPL_BLADE = ResourceLocation.parse("glory_forge:standard_blade");

    @BeforeEach
    void setup() {
        GloryData.setPartTemplates(Map.of(
                TPL_BLADE, new PartTemplateDef("Blade", "blade", false, List.of(1000),
                        List.of(0.16f, 0.9f, 0.06f), List.of("base", "tip"))));
        GloryData.setWeaponTypes(Map.of(
                SWORD, new WeaponTypeDef("Sword", List.of("blade", "guard", "grip", "pommel"), Map.of(),
                        List.of(), null, false, 1.0f)));
    }

    @Test
    void nonCubeShapesIgnoreBudgetAndDeriveBudgetFromGeometry() {
        for (PartShape shape : PartShape.values()) {
            if (shape == PartShape.CUBE) {
                continue;
            }
            Blueprint empty = BlueprintEdits.createEmpty(
                    ResourceLocation.parse("glory_forge:shape_" + shape.id()), "形状", SWORD);
            PartShapeParams params = PartShapeParams.DEFAULT.withShape(shape);
            // 非方形：不传体积预算（budgetMb = 0）也应创建成功，预算由几何自动计算
            Blueprint bp = BlueprintEdits.addPart(empty, "p_" + shape.id(), "blade", TPL_BLADE, 0,
                    Optional.empty(), null, Optional.empty(), params).orElse(null);
            assertNotNull(bp, shape + " should be created without budget");
            // 补上核心握柄（方形），使必需槽位齐备
            bp = BlueprintEdits.addPart(bp, "grip_a", "grip", TPL_BLADE, 144, Optional.empty(),
                    new float[]{0.1f, 0.3f, 0.1f}, Optional.empty()).orElseThrow();
            BlueprintPart part = bp.partById("p_" + shape.id()).orElse(null);
            assertNotNull(part, shape + " part exists");
            PartMeshData mesh = PartShapes.build(params, "").orElseThrow();
            int expected = BlueprintEdits.computeBudgetMb(mesh, 1f, 1f, 1f);
            assertEquals(expected, part.budgetMb(), shape + " budget auto-computed from mesh volume");
            assertTrue(part.budgetMb() > 0, shape + " positive budget");

            String meshPath = "meshes/p_" + shape.id() + ".json";
            assertTrue(bp.meshes().containsKey(meshPath), shape + " mesh json stored");
            assertTrue(MeshJson.fromJson(bp.meshes().get(meshPath)).isPresent(), shape + " mesh json valid");
            assertEquals(mesh.vertices().size(), bp.meshes().get(meshPath).getAsJsonObject()
                    .getAsJsonObject("mesh").getAsJsonArray("vertices").size(), shape + " generated vertices stored");
            BlueprintValidator.Result vr = BlueprintValidator.validate(bp);
            assertTrue(vr.ok(), shape + " blueprint should validate: " + vr.issues());
        }
    }

    @Test
    void cylinderAndTubeBudgetsFollowRadiusThicknessAndSegments() {
        Blueprint empty = BlueprintEdits.createEmpty(ResourceLocation.parse("glory_forge:tube_bp"), "管", SWORD);
        PartShapeParams tube = new PartShapeParams(PartShape.TUBE, 0.3f, 0.3f, 0.3f,
                0.2f, 0.4f, 0.05f, 16, 0.04f);
        Blueprint bp = BlueprintEdits.addPart(empty, "tube", "guard", TPL_BLADE, 0, Optional.empty(), null,
                Optional.empty(), tube).orElseThrow();
        PartMeshData mesh = PartShapes.build(tube, "").orElseThrow();
        assertEquals(BlueprintEdits.computeBudgetMb(mesh, 1f, 1f, 1f),
                bp.partById("tube").orElseThrow().budgetMb(), "圆筒预算=几何体积×10000 四舍五入");
        // 半径更大 / 更厚的圆筒体积更大
        PartShapeParams thicker = new PartShapeParams(PartShape.TUBE, 0.3f, 0.3f, 0.3f,
                0.2f, 0.4f, 0.1f, 16, 0.04f);
        double v1 = MeshOps.volume(PartShapes.build(tube, "").orElseThrow());
        double v2 = MeshOps.volume(PartShapes.build(thicker, "").orElseThrow());
        assertTrue(v2 > v1, "壁厚更大的圆筒体积更大");
        // 段数越多越接近理想圆柱（体积单调增大并趋近解析值 πr²h）
        PartShapeParams seg8 = new PartShapeParams(PartShape.CYLINDER, 0.3f, 0.3f, 0.3f,
                0.15f, 0.3f, 0.04f, 8, 0.04f);
        PartShapeParams seg32 = new PartShapeParams(PartShape.CYLINDER, 0.3f, 0.3f, 0.3f,
                0.15f, 0.3f, 0.04f, 32, 0.04f);
        double ideal = Math.PI * 0.15 * 0.15 * 0.3;
        double v8 = MeshOps.volume(PartShapes.build(seg8, "").orElseThrow());
        double v32 = MeshOps.volume(PartShapes.build(seg32, "").orElseThrow());
        assertTrue(v8 < v32 && v32 < ideal, "段数越多体积越接近解析圆柱");
        assertTrue(v32 > ideal * 0.98, "32 段已非常接近理想圆柱");
    }

    @Test
    void cubeStillUsesExplicitBudgetScaling() {
        Blueprint empty = BlueprintEdits.createEmpty(ResourceLocation.parse("glory_forge:cube_bp"), "方", SWORD);
        PartShapeParams cube = PartShapeParams.DEFAULT.withShape(PartShape.CUBE);
        assertTrue(BlueprintEdits.addPart(empty, "c0", "guard", TPL_BLADE, 0, Optional.empty(), null,
                Optional.empty(), cube).isEmpty(), "方形仍必须给出合法初始体积");
        Blueprint bp = BlueprintEdits.addPart(empty, "c1", "guard", TPL_BLADE, 288, Optional.empty(),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.empty(), cube).orElseThrow();
        assertEquals(288, bp.partById("c1").orElseThrow().budgetMb(), "方形按初始体积缩放后预算回到请求值");
        assertFalse(bp.meshes().isEmpty());
    }
}
