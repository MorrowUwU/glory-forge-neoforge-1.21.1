package com.morrow.glorymod.form;

/**
 * 武器变形（形态切换）数值规则（纯函数，参数来自服务端 TOML {@code [form]}）：
 *
 * <ul>
 *   <li><b>非主形态生效加成比例</b> {@code 65%~85%}：由制作完美度（quality 0..1）线性决定：
 *       {@code ratio = min + (max - min) × quality}；主形态为 1.0（100%）；</li>
 *   <li><b>攻速重量惩罚降低</b> {@code 20%~40%}：由制作完美度线性决定：
 *       {@code reduction = minRed + (maxRed - minRed) × quality} → 惩罚倍率 {@code 1 - reduction}（0.60~0.80）；</li>
 *   <li>非主形态最终新形态加成 = {@code targetBonus × ratio × TYPE_BONUS_SCALE}（固定比例，不再按变形幅度打折）；
 *       {@code TYPE_BONUS_SCALE = 0.75} 进一步压低变形形态的武器类型加成，且最终属性再受
 *       {@link #NON_PRIMARY_MAX_DEDICATED_RATIO} 专精基准上限约束（攻击/耐久/面板攻速至少低 10%）。</li>
 * </ul>
 */
public final class FormRules {

    /** 非主形态武器类型加成的额外系数（0.75 = 再打七五折；防止变形形态借多部件材料与高额类型加成超模）。 */
    public static final double NON_PRIMARY_TYPE_BONUS_SCALE = 0.75;

    /**
     * 非主形态相对「专精基准」的属性上限比例：0.90 表示攻击 / 耐久 / 面板攻速最多为同部件专精主形态的 90%，
     * 即至少保留 10% 的属性差距（专精武器更强）；低于该比例时不额外放大。
     */
    public static final double NON_PRIMARY_MAX_DEDICATED_RATIO = 0.90;

    private FormRules() {
    }

    /** 规则参数（默认值即出厂平衡数值，TOML [form] 可覆盖）。 */
    public record Params(
            double nonPrimaryBonusMin,
            double nonPrimaryBonusMax,
            double speedPenaltyReductionMin,
            double speedPenaltyReductionMax,
            double dualSpeedBonus,
            double dualSecondStrike
    ) {
        public static final double DEF_BONUS_MIN = 0.65;
        public static final double DEF_BONUS_MAX = 0.85;
        public static final double DEF_REDUCTION_MIN = 0.20;
        public static final double DEF_REDUCTION_MAX = 0.40;
        public static final double DEF_DUAL_SPEED_BONUS = 0.20;
        public static final double DEF_DUAL_SECOND_STRIKE = 0.35;

        public static final Params DEFAULT = new Params(
                DEF_BONUS_MIN, DEF_BONUS_MAX, DEF_REDUCTION_MIN, DEF_REDUCTION_MAX,
                DEF_DUAL_SPEED_BONUS, DEF_DUAL_SECOND_STRIKE);

        /** 兼容旧 4 参构造（双持参数用默认值）。 */
        public Params(double nonPrimaryBonusMin, double nonPrimaryBonusMax,
                      double speedPenaltyReductionMin, double speedPenaltyReductionMax) {
            this(nonPrimaryBonusMin, nonPrimaryBonusMax, speedPenaltyReductionMin, speedPenaltyReductionMax,
                    DEF_DUAL_SPEED_BONUS, DEF_DUAL_SECOND_STRIKE);
        }

        public Params {
            nonPrimaryBonusMin = clamp(finiteOr(nonPrimaryBonusMin, DEF_BONUS_MIN), 0.0, 1.0);
            nonPrimaryBonusMax = clamp(finiteOr(nonPrimaryBonusMax, DEF_BONUS_MAX), 0.0, 1.0);
            if (nonPrimaryBonusMax < nonPrimaryBonusMin) {
                double t = nonPrimaryBonusMin;
                nonPrimaryBonusMin = nonPrimaryBonusMax;
                nonPrimaryBonusMax = t;
            }
            speedPenaltyReductionMin = clamp(finiteOr(speedPenaltyReductionMin, DEF_REDUCTION_MIN), 0.0, 1.0);
            speedPenaltyReductionMax = clamp(finiteOr(speedPenaltyReductionMax, DEF_REDUCTION_MAX), 0.0, 1.0);
            if (speedPenaltyReductionMax < speedPenaltyReductionMin) {
                double t = speedPenaltyReductionMin;
                speedPenaltyReductionMin = speedPenaltyReductionMax;
                speedPenaltyReductionMax = t;
            }
            dualSpeedBonus = clamp(finiteOr(dualSpeedBonus, DEF_DUAL_SPEED_BONUS), -1.0, 4.0);
            dualSecondStrike = clamp(finiteOr(dualSecondStrike, DEF_DUAL_SECOND_STRIKE), 0.0, 2.0);
        }

        private static double finiteOr(double v, double fallback) {
            return Double.isFinite(v) ? v : fallback;
        }

        private static double clamp(double v, double min, double max) {
            return v < min ? min : (v > max ? max : v);
        }
    }

    /** 运行期参数（读取 TOML [form]，配置不可用时回退默认值）。 */
    public static Params params() {
        try {
            return com.morrow.glorymod.config.GloryConfig.formRuleParams();
        } catch (Throwable t) {
            return Params.DEFAULT;
        }
    }

    private static double clamp01(double v) {
        if (!Double.isFinite(v)) {
            return 0.0;
        }
        return v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v);
    }

    /** 非主形态生效加成比例（0.65 ~ 0.85，随制作完美度线性提高；quality 夹在 0..1）。 */
    public static double bonusRatio(float quality, Params p) {
        Params q = p == null ? Params.DEFAULT : p;
        double t = clamp01(quality);
        return Math.round((q.nonPrimaryBonusMin() + (q.nonPrimaryBonusMax() - q.nonPrimaryBonusMin()) * t) * 1_000_000.0)
                / 1_000_000.0;
    }

    /** 非主形态攻速重量惩罚降低比例（0.20 ~ 0.40，随制作完美度线性提高）。 */
    public static double speedPenaltyReduction(float quality, Params p) {
        Params q = p == null ? Params.DEFAULT : p;
        double t = clamp01(quality);
        return Math.round((q.speedPenaltyReductionMin()
                + (q.speedPenaltyReductionMax() - q.speedPenaltyReductionMin()) * t) * 1_000_000.0) / 1_000_000.0;
    }

    /** 非主形态攻速重量惩罚倍率 = 1 - 降低比例（0.60 ~ 0.80）。 */
    public static double speedPenaltyMultiplier(float quality, Params p) {
        return 1.0 - speedPenaltyReduction(quality, p);
    }

    /** 主形态判定：形态下标 0 为主形态，其余为非主形态。 */
    public static boolean isPrimaryIndex(int formIndex) {
        return formIndex <= 0;
    }
}
