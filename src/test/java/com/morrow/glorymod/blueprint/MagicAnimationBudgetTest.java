package com.morrow.glorymod.blueprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.morrow.glorymod.form.FormAnimSupport;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 魔法部件变形动画允许缩放：仅魔法部件保留缩放，材料损耗/预算按动画最大体积计算。 */
class MagicAnimationBudgetTest {

    private static final ResourceLocation SWORD = ResourceLocation.parse("glory_forge:sword");
    private static final ResourceLocation TPL = ResourceLocation.parse("glory_forge:standard_blade");
    private static final ResourceLocation FORM2 = ResourceLocation.parse("glory_forge:form_magic");

    private static Blueprint basePart(boolean magic) {
        Blueprint bp = BlueprintEdits.createEmpty(ResourceLocation.parse("glory_forge:magic_anim"), "m", SWORD);
        bp = BlueprintEdits.addPart(bp, "p1", "blade", TPL, 288, Optional.empty(),
                new float[]{0.3f, 0.3f, 0.3f}, Optional.empty()).orElseThrow();
        if (magic) {
            bp = BlueprintEdits.withPartAllowFloating(bp, "p1", true).orElseThrow();
        }
        return bp;
    }

    private static JsonObject animWithScale(boolean magic) {
        JsonObject raw = FormAnimSupport.baseEmptyAnim(10);
        TransformData base = TransformData.IDENTITY;
        TransformData scaled = FormAnimSupport.fromEulerDegrees(0f, 0f, 0f, 0f, 0f, 0f, 2f, 2f, 2f);
        raw = FormAnimSupport.upsertKey(raw, "p1", 0, base);
        raw = FormAnimSupport.upsertKey(raw, "p1", 10, scaled);
        return FormAnimSupport.sanitize(raw, java.util.Map.of("p1", base), FORM2.toString(),
                magic ? Set.of("p1") : Set.of());
    }

    private static Blueprint withSecondForm(Blueprint bp, JsonObject anim) {
        bp = BlueprintEdits.addForm(bp, FORM2, SWORD).orElseThrow();
        var forms = new java.util.ArrayList<>(bp.manifest().forms());
        String animPath = forms.get(forms.size() - 1).switchAnimation().orElseThrow();
        var anims = new java.util.LinkedHashMap<>(bp.animations());
        anims.put(animPath, anim);
        return new Blueprint(bp.manifest(), bp.parts(), bp.meshes(), anims);
    }

    @Test
    void magicPartKeepsAnimatedScaleAndBudgetUsesMaxVolume() {
        Blueprint bp = withSecondForm(basePart(true), animWithScale(true));
        int baseBudget = bp.partById("p1").orElseThrow().budgetMb();
        assertEquals(288, baseBudget, 1e-3);
        // 动画把部件放大到 2x2x2：最大体积 = 8 倍
        assertEquals(288 * 8, BlueprintEdits.computeMaxBudgetMb(bp, "p1",
                BlueprintEdits.partMesh(bp, "p1").orElseThrow(), 1f, 1f, 1f));

        Blueprint synced = BlueprintEdits.syncMagicBudgets(bp);
        assertEquals(2304, synced.partById("p1").orElseThrow().budgetMb(), "魔法部件预算更新为动画最大体积");
        PartState ps = BlueprintEdits.toPartStates(synced, List.of()).get(0);
        assertEquals(2304, ps.budgetMb());
        assertTrue(ps.allowFloating());

        // 预算按动画最大体积（2304mb）计算；填充量只取实际填入的材料体积（损耗设定已移除，不按未填比例惩罚）
        PartState partial = ps.withFills(List.of(new MaterialFill(
                ResourceLocation.parse("glory_forge:iron"), 288, null, "ingot")));
        assertEquals(288, partial.filledMb());
        PartState full = ps.withFills(List.of(new MaterialFill(
                ResourceLocation.parse("glory_forge:iron"), ps.budgetMb(), null, "block")));
        assertEquals(2304, full.filledMb());
    }

    @Test
    void nonMagicPartAnimationScaleIsLockedAndBudgetStaysBase() {
        Blueprint bp = withSecondForm(basePart(false), animWithScale(false));
        JsonObject anim = bp.animations().values().iterator().next();
        TransformData target = FormAnimSupport.target(anim, "p1", TransformData.IDENTITY);
        assertEquals(1f, target.sx(), 1e-5f);
        assertEquals(1f, target.sy(), 1e-5f);
        assertEquals(1f, target.sz(), 1e-5f);

        Blueprint synced = BlueprintEdits.syncMagicBudgets(bp);
        assertEquals(288, synced.partById("p1").orElseThrow().budgetMb(), "非魔法部件预算不变");
    }
}
