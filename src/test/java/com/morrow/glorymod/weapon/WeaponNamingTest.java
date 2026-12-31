package com.morrow.glorymod.weapon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintFormRef;
import com.morrow.glorymod.blueprint.BlueprintManifest;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** docs/54-F：成品银武自动名（品质档 · 主材 · 类型 · 额外形态数）。 */
class WeaponNamingTest {

    private static final ResourceLocation IRON = id("glory_forge:iron");
    private static final ResourceLocation GOLD = id("glory_forge:gold");
    private static final ResourceLocation SWORD = id("glory_forge:sword");
    private static final ResourceLocation AXE = id("glory_forge:axe");
    private static final ResourceLocation TPL = id("glory_forge:standard_blade");

    private static ResourceLocation id(String s) {
        return ResourceLocation.parse(s);
    }

    @BeforeEach
    void setup() {
        GloryData.setMaterials(Map.of(
                IRON, new MaterialDef("铁", Map.of("ingot", 144), Map.of(), Map.of(), List.of(), false,
                        Optional.empty(), List.of(1f, 1f, 1f, 1f), List.of("metal")).withGrade(2),
                GOLD, new MaterialDef("金", Map.of("ingot", 144), Map.of(), Map.of(), List.of(), false,
                        Optional.empty(), List.of(1f, 1f, 1f, 1f), List.of("metal")).withGrade(3)));
        GloryData.setWeaponTypes(Map.of(
                SWORD, new WeaponTypeDef("剑", List.of("blade", "grip"), Map.of(), List.of(), null, false, 1.0f),
                AXE, new WeaponTypeDef("斧", List.of("axe_head", "grip"), Map.of(), List.of(), null, false, 1.0f)));
    }

    private static PartState withFill(String id, ResourceLocation mat, int mb) {
        return new PartState(id, "blade", TPL, "m", 288,
                List.of(new MaterialFill(mat, mb, null, "ingot")), List.of(), TransformData.IDENTITY, false);
    }

    @Test
    void gradeKeyThresholds() {
        assertEquals("perfect", WeaponNaming.gradeKey(1.0f));
        assertEquals("perfect", WeaponNaming.gradeKey(1.25f));
        assertEquals("fine", WeaponNaming.gradeKey(0.95f));
        assertEquals("good", WeaponNaming.gradeKey(0.8f));
        assertEquals("normal", WeaponNaming.gradeKey(0.5f));
    }

    @Test
    void dominantMaterialUsesTotalVolumeAcrossParts() {
        List<PartState> parts = List.of(withFill("blade", IRON, 288), withFill("guard", GOLD, 200),
                withFill("pommel", GOLD, 200));
        assertEquals(GOLD, WeaponNaming.dominantMaterial(parts), "金累计 400mb > 铁 288mb");
        assertEquals(IRON, WeaponNaming.dominantMaterial(List.of(withFill("blade", IRON, 500))));
        assertEquals(null, WeaponNaming.dominantMaterial(List.of(new PartState("bare", "blade", TPL, "m", 288,
                List.of(), List.of(), TransformData.IDENTITY, false))));
    }

    @Test
    void autoNameIncludesGradeAndChangesWithQualityOrExtraForms() {
        List<PartState> parts = List.of(withFill("blade", IRON, 288));
        WeaponStats perfect = new WeaponStats(Map.of(), List.of(), SWORD, 1.0f);
        WeaponStats crude = new WeaponStats(Map.of(), List.of(), SWORD, 0.5f);
        String perfectName = WeaponNaming.autoName(perfect, parts, Optional.empty()).getString();
        String crudeName = WeaponNaming.autoName(crude, parts, Optional.empty()).getString();
        assertTrue(perfectName != null && !perfectName.isEmpty());
        assertNotEquals(perfectName, crudeName, "不同品质档自动名不同");

        // 蓝图声明 2 个形态时名字追加形态后缀
        BlueprintManifest m = new BlueprintManifest(1, id("glory_forge:name_bp"), "两形测试", "作者", SWORD,
                List.of(new BlueprintFormRef(SWORD, SWORD, Optional.empty()),
                        new BlueprintFormRef(id("glory_forge:axe_form"), AXE, Optional.empty())),
                Map.of(), List.of(), List.of(), "");
        Blueprint bp = new Blueprint(m, List.of(), Map.of(), Map.of());
        String twoForms = WeaponNaming.autoName(perfect, parts, Optional.of(bp)).getString();
        assertNotEquals(perfectName, twoForms);
        assertTrue(twoForms.length() > perfectName.length(), twoForms + " vs " + perfectName);
    }
}
