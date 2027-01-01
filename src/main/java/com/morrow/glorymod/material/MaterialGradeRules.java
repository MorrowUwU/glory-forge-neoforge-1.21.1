package com.morrow.glorymod.material;

import com.google.gson.JsonObject;
import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.craft.Complexity;
import com.morrow.glorymod.geometry.MeshJson;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * docs/54-E：复杂度 → 材料品级门槛（纯函数）。
 *
 * <ul>
 *   <li>单件复杂度 c（{@link Complexity#itemComplexity}，1..8）映射到所需材料品级：
 *       c=1~2→1 品，c=3~4→2 品，c=5~6→3 品，c=7~8→4 品；材料品级 1..5（未声明 grade 视为 1）。</li>
 *   <li>部件实际品级 = 各填充材料品级按体积占比加权平均并四舍五入；未填材料记 0。</li>
 *   <li>每缺 1 品，该部件自身完整度上限乘以 0.85（−15%），最低 0.50（缺 4 品以上封底）；
 *       只影响品级不足的该部件，不影响整把武器的全局品质与其它部件（2027-01-01 修订）。</li>
 * </ul>
 */
public final class MaterialGradeRules {

    public static final int MAX_GRADE = 5;
    public static final int MAX_REQUIRED_GRADE = 4;
    public static final float PENALTY_PER_DEFICIT = 0.15f;
    public static final float MIN_FACTOR = 0.50f;

    private MaterialGradeRules() {
    }

    /** 单个部件的品级校验结果；factor 即品质/完整度上限倍率（1=达标）。 */
    public record GradeCheck(String partId, int vertices, int faces, int requiredGrade, int actualGrade,
                             int deficit, float factor) {
        public boolean penalized() {
            return deficit > 0;
        }
    }

    public static int materialGrade(MaterialDef def) {
        if (def == null) {
            return 1;
        }
        int g = def.grade();
        return g <= 0 ? 1 : Math.min(MAX_GRADE, g);
    }

    /** 单件复杂度 c 映射到所需材料品级：c=1~2→1，3~4→2，5~6→3，7~8→4（最高 4；5 品材料始终满足）。 */
    public static int requiredGrade(int vertices, int faces) {
        int c = Complexity.itemComplexity(vertices, faces);
        return Math.min(MAX_REQUIRED_GRADE, 1 + Math.max(0, c - 1) / 2);
    }

    /** 部件实际品级：各填充材料品级按体积占比加权平均并四舍五入；未填材料记 0。 */
    public static int actualGrade(PartState part) {
        if (part == null || part.fills() == null || part.fills().isEmpty()) {
            return 0;
        }
        double sum = 0.0;
        double vol = 0.0;
        for (MaterialFill f : part.fills()) {
            if (f == null || f.volumeMb() <= 0) {
                continue;
            }
            sum += materialGrade(GloryData.material(f.materialId())) * (double) f.volumeMb();
            vol += f.volumeMb();
        }
        if (vol <= 0) {
            return 0;
        }
        return Math.max(1, Math.min(MAX_GRADE, (int) Math.round(sum / vol)));
    }

    /** 该部件完整度上限倍率：缺 1 品 ×0.85、缺 2 品 ×0.70、缺 3 品 ×0.55、缺 4 品 ×0.50（封底）；不影响全局品质。 */
    public static float factor(int requiredGrade, int actualGrade) {
        int d = Math.max(0, requiredGrade - actualGrade);
        if (d <= 0) {
            return 1f;
        }
        return Math.max(MIN_FACTOR, 1f - PENALTY_PER_DEFICIT * d);
    }

    /** 从蓝图网格读取部件顶点/面数（缺省按标准方块 8 顶点 6 面）。 */
    public static int[] meshCounts(Blueprint bp, PartState p) {
        if (bp != null && p != null) {
            JsonObject j = bp.meshes().get(p.meshId());
            if (j == null) {
                j = bp.meshes().get("meshes/" + p.partId() + ".json");
            }
            if (j != null) {
                return MeshJson.fromJson(j).map(m -> new int[]{m.vertices().size(), m.faces().size()})
                        .orElse(new int[]{8, 6});
            }
        }
        return new int[]{8, 6};
    }

    public static GradeCheck evaluate(Blueprint bp, PartState part) {
        int[] vf = meshCounts(bp, part);
        return evaluate(vf[0], vf[1], part);
    }

    public static GradeCheck evaluate(int vertices, int faces, PartState part) {
        int req = requiredGrade(vertices, faces);
        int act = actualGrade(part);
        int d = Math.max(0, req - act);
        return new GradeCheck(part == null ? "" : part.partId(), vertices, faces, req, act, d,
                factor(req, act));
    }

    public static List<GradeCheck> evaluateAll(Blueprint bp, List<PartState> parts) {
        List<GradeCheck> out = new ArrayList<>();
        if (parts == null) {
            return out;
        }
        for (PartState p : parts) {
            if (p != null) {
                out.add(evaluate(bp, p));
            }
        }
        return out;
    }

    public static float minFactor(List<GradeCheck> checks) {
        float f = 1f;
        if (checks != null) {
            for (GradeCheck c : checks) {
                if (c != null) {
                    f = Math.min(f, c.factor());
                }
            }
        }
        return f;
    }

    /** 把品级不足折算到部件完整度上限（只降不升；保留其余 Finish 状态）。 */
    public static List<PartState> applyIntegrity(List<PartState> parts, List<GradeCheck> checks) {
        if (parts == null) {
            return List.of();
        }
        Map<String, Float> byId = new LinkedHashMap<>();
        if (checks != null) {
            for (GradeCheck c : checks) {
                if (c != null) {
                    byId.merge(c.partId(), c.factor(), Math::min);
                }
            }
        }
        List<PartState> out = new ArrayList<>(parts.size());
        for (PartState p : parts) {
            if (p == null) {
                continue;
            }
            Float f = byId.get(p.partId());
            if (f == null || f >= 1f) {
                out.add(p);
                continue;
            }
            var fin = p.finish();
            float integ = Math.min(fin.integrity(), f);
            out.add(p.withFinish(fin.update(integ, fin.uses(), fin.glow(), fin.sparkle())));
        }
        return List.copyOf(out);
    }

    /** 锻造结算提示用的简短明细（中文，直接作为通知 detail）。 */
    public static String penaltyDetail(List<GradeCheck> checks) {
        if (checks == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder("品级不足：");
        int n = 0;
        for (GradeCheck c : checks) {
            if (c == null || !c.penalized()) {
                continue;
            }
            if (n > 0) {
                sb.append("；");
            }
            sb.append(c.partId()).append(" 需 ").append(c.requiredGrade()).append(" 品 / 当前 ")
                    .append(c.actualGrade()).append(" 品（该部件完整度上限 −")
                    .append(Math.round((1f - c.factor()) * 100f)).append("%）");
            n++;
            if (n >= 4) {
                break;
            }
        }
        return n == 0 ? "" : sb.toString();
    }
}
