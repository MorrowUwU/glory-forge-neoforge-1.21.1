package com.morrow.glorymod.material;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** docs/54-E：复杂度 → 材料品级门槛（所需品级、实际品级、折扣与完整度上限）。 */
class MaterialGradeRulesTest {

    private static final ResourceLocation LOW = ResourceLocation.parse("glory_forge:grade_low");
    private static final ResourceLocation MID = ResourceLocation.parse("glory_forge:grade_mid");
    private static final ResourceLocation HIGH = ResourceLocation.parse("glory_forge:grade_high");
    private static final ResourceLocation TPL = ResourceLocation.parse("glory_forge:standard_blade");

    private static ResourceLocation id(String s) {
        return ResourceLocation.parse(s);
    }

    private static MaterialDef mat(String name, int grade) {
        return new MaterialDef(name, Map.of("ingot", 144), Map.of(), Map.of(), List.of(), false,
                Optional.empty(), List.of(1f, 1f, 1f, 1f), List.of("metal")).withGrade(grade);
    }

    @BeforeEach
    void setup() {
        GloryData.setMaterials(Map.of(LOW, mat("低品", 1), MID, mat("中品", 3), HIGH, mat("高品", 5)));
    }

    private static PartState part(String id, MaterialFill... fills) {
        return new PartState(id, "blade", TPL, "m", 288, List.of(fills), List.of(), TransformData.IDENTITY, false);
    }

    @Test
    void requiredGradeMapsComplexityToGrade() {
        // 方块 8/6 → c=1 → 1 品；c=2 → 1 品；c=3~4 → 2 品；c=5~6 → 3 品；c=7~8 → 4 品
        assertEquals(1, MaterialGradeRules.requiredGrade(8, 6));
        assertEquals(1, MaterialGradeRules.requiredGrade(16, 12));
        assertEquals(2, MaterialGradeRules.requiredGrade(24, 18));
        assertEquals(2, MaterialGradeRules.requiredGrade(32, 24));
        assertEquals(3, MaterialGradeRules.requiredGrade(40, 30));
        assertEquals(4, MaterialGradeRules.requiredGrade(64, 48));
        // 材料品级：未声明(0)按 1 品；上限 5
        assertEquals(1, MaterialGradeRules.materialGrade(mat("默认", 0)));
        assertEquals(5, MaterialGradeRules.materialGrade(mat("神品", 5)));
        assertEquals(1, MaterialGradeRules.materialGrade(null));
    }

    @Test
    void actualGradeIsVolumeWeightedAndRounds() {
        // 品质 3 的材料占同样体积：平均 2 → 2
        PartState mixed = part("blade", new MaterialFill(LOW, 144, null, "ingot"), new MaterialFill(MID, 144, null, "ingot"));
        assertEquals(2, MaterialGradeRules.actualGrade(mixed));
        // 高品质占比更大时按体积加权
        PartState mostlyHigh = part("blade", new MaterialFill(LOW, 100, null, "ingot"), new MaterialFill(HIGH, 300, null, "ingot"));
        assertEquals(4, MaterialGradeRules.actualGrade(mostlyHigh));
        // 未填材料记 0（视为不足）
        assertEquals(0, MaterialGradeRules.actualGrade(part("bare")));
    }

    @Test
    void factorAndIntegrityPenalty() {
        assertEquals(1f, MaterialGradeRules.factor(2, 2), 1e-6f);
        assertEquals(1f, MaterialGradeRules.factor(1, 5), 1e-6f, "超出要求不额外加成");
        assertEquals(0.85f, MaterialGradeRules.factor(2, 1), 1e-6f);
        assertEquals(0.70f, MaterialGradeRules.factor(3, 1), 1e-6f);
        assertEquals(0.55f, MaterialGradeRules.factor(4, 1), 1e-6f);
        assertEquals(0.50f, MaterialGradeRules.factor(5, 1), 1e-6f, "封底 0.50");
        // c=4（需 2 品）的材料只有 1 品 → 0.85，完整度上限下调
        PartState p = part("blade", new MaterialFill(LOW, 288, null, "ingot"));
        var check = MaterialGradeRules.evaluate(32, 24, p);
        assertEquals(2, check.requiredGrade());
        assertEquals(1, check.actualGrade());
        assertTrue(check.penalized());
        assertEquals(0.85f, check.factor(), 1e-6f);
        var adjusted = MaterialGradeRules.applyIntegrity(List.of(p), List.of(check)).get(0);
        assertEquals(0.85f, adjusted.finish().integrity(), 1e-6f);
        // 低复杂度方块（c=1，需 1 品）用 1 品材料 → 不惩罚
        var ok = MaterialGradeRules.evaluate(8, 6, p);
        assertFalse(ok.penalized());
        assertEquals(1f, ok.factor(), 1e-6f);
        // 蓝图缺失时按默认方块 8/6 处理
        var viaNull = MaterialGradeRules.evaluate(null, p);
        assertEquals(1, viaNull.requiredGrade());
        assertFalse(viaNull.penalized());
        // 汇总明细包含部件与折扣
        String detail = MaterialGradeRules.penaltyDetail(List.of(check));
        assertTrue(detail.contains("blade") && detail.contains("−15%"), detail);
    }
}
