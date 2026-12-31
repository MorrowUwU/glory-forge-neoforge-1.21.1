package com.morrow.glorymod.craft;

import java.util.List;

/**
 * 武器复杂度（纯函数，服务端权威；客户端试炼也使用同一套计算）：
 *
 * <ul>
 *   <li>单件复杂度：{@code c = clamp(1, 8, ceil(0.5 × V/8 + 0.5 × F/6))}，
 *       以 8 顶点 6 面的方块为基准 1；顶点与面数各占一半权重；超过 8 封顶；</li>
 *   <li>整器有效复杂度：{@code C_eff = Σc + 0.5 × (P − 1) + 0.25 × G}，
 *       {@code P}=部件数，{@code G}=Σ max(0, 该部件填充条目数 − 1)（同一部件多材料组/分层）；</li>
 *   <li>基础锤数：{@code H0 = clamp(baseHits + ceil(C_eff / complexityPerHit) + ceil((P + G) / partsPerHit), 2, maxBaseHits)}。</li>
 *   <li>额外形态（docs/54-D）：每个比主形态多出的形态折算一个虚拟「变形机构」：计入复杂度
 *       {@code + FORM_MECHANISM_COMPLEXITY} 与虚拟部件数（同时进入 0.5×(P−1) 与 {@code ceil((P+G)/partsPerHit)}），
 *       让「形态多 = 更复杂、更难锻、更贵」，与 {@code FormRules} 的非主形态折扣一起形成取舍。</li>
 * </ul>
 *
 * <p>复杂度同时进入锻造试炼：基础锤数、摆锤周期（{@code −C_eff × complexityPeriodMs}）与判定窗口
 * （{@code 1 / (1 + 难度 + 等级 + C_eff × complexityWindowFactor)}），越复杂越难对准；
 * 追加锤（额外道具）可在此基础上把品质抬过 1.0（见 {@link Trial#quality(Rules)}）。</p>
 */
public final class Complexity {

    private Complexity() {
    }

    /** 每个额外形态折算的虚拟「变形机构」复杂度（介于方块 1 与复杂件 8 之间）。 */
    public static final double FORM_MECHANISM_COMPLEXITY = 2.0;

    /** 单个部件的复杂度输入：顶点数、面数、该部件填充条目数（fills 数量）。 */
    public record Part(int vertices, int faces, int fillGroups) {
        public int complexity() {
            return itemComplexity(vertices, faces);
        }
    }

    /** 整器复杂度汇总结果；extraForms 为额外形态数（不含主形态），已折算进 complexity 与 baseHits。 */
    public record Info(double complexity, int parts, int extraFillGroups, int baseHits, int extraForms) {
        /** 兼容旧构造（无额外形态）。 */
        public Info(double complexity, int parts, int extraFillGroups, int baseHits) {
            this(complexity, parts, extraFillGroups, baseHits, 0);
        }
    }

    /** 单件复杂度：8 顶点 6 面方块 = 1，上限 8。 */
    public static int itemComplexity(int vertices, int faces) {
        int v = Math.max(0, vertices);
        int f = Math.max(0, faces);
        double raw = 0.5 * (v / 8.0) + 0.5 * (f / 6.0);
        if (raw <= 1.0) {
            return 1;
        }
        return (int) Math.min(8.0, Math.ceil(raw - 1e-9));
    }

    /** 整器有效复杂度 C_eff（空部件返回 0）。 */
    public static double effectiveComplexity(List<Part> parts) {
        return effectiveComplexity(parts, 0);
    }

    /** 整器有效复杂度 C_eff（含额外形态折算的虚拟变形机构）。 */
    public static double effectiveComplexity(List<Part> parts, int extraForms) {
        List<Part> safe = parts == null ? List.of() : parts;
        int forms = Math.max(0, extraForms);
        if (safe.isEmpty() && forms == 0) {
            return 0.0;
        }
        double sum = 0.0;
        int extraGroups = 0;
        int realParts = 0;
        for (Part p : safe) {
            if (p == null) {
                continue;
            }
            sum += p.complexity();
            extraGroups += Math.max(0, p.fillGroups() - 1);
            realParts++;
        }
        int effectiveParts = realParts + forms;
        return sum + FORM_MECHANISM_COMPLEXITY * forms
                + 0.5 * Math.max(0, effectiveParts - 1) + 0.25 * extraGroups;
    }

    /** 汇总复杂度、部件数、额外填充组与基础锤数（无额外形态）。 */
    public static Info info(List<Part> parts, int baseHits, int complexityPerHit, int partsPerHit, int maxBaseHits) {
        return info(parts, 0, baseHits, complexityPerHit, partsPerHit, maxBaseHits);
    }

    /** 汇总复杂度、部件数、额外填充组与基础锤数；extraForms 为额外形态数（不含主形态），每个折算一个虚拟变形机构。 */
    public static Info info(List<Part> parts, int extraForms, int baseHits, int complexityPerHit,
                            int partsPerHit, int maxBaseHits) {
        List<Part> safe = parts == null ? List.of() : parts;
        int forms = Math.max(0, extraForms);
        if (safe.isEmpty() && forms == 0) {
            return new Info(0.0, 0, 0, Math.max(2, baseHits), 0);
        }
        double cEff = effectiveComplexity(safe, forms);
        int extraFillGroups = 0;
        int realParts = 0;
        for (Part p : safe) {
            if (p != null) {
                extraFillGroups += Math.max(0, p.fillGroups() - 1);
                realParts++;
            }
        }
        int perC = Math.max(1, complexityPerHit);
        int perP = Math.max(1, partsPerHit);
        int hits = baseHits + ceilDiv(cEff, perC) + ceilDiv(realParts + forms + extraFillGroups, perP);
        hits = Math.max(2, Math.min(Math.max(2, maxBaseHits), hits));
        return new Info(cEff, realParts, extraFillGroups, hits, forms);
    }

    private static int ceilDiv(double value, int divisor) {
        if (!(value > 0.0)) {
            return 0;
        }
        return (int) Math.ceil(value / divisor - 1e-9);
    }
}
