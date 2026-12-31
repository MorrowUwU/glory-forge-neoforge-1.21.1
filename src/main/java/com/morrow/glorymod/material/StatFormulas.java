package com.morrow.glorymod.material;

/**
 * 数值体系纯函数（无 Minecraft 依赖，便于单测）：
 *
 * <ul>
 *   <li>材料属性体积曲线：{@code basisMb}（默认 288）及以下按以 {@code basisMb} 为均值、{@code sigmaMb}（缺省时
 *       basisMb × gaussianSigmaRatio）为标准差的标准正态曲线归一到峰值 1：{@code g(v) = exp(-0.5 * ((v - basisMb) / sigma)^2)}；
 *       <b>{@code basisMb} 以上改为线性增加</b>：{@code g(v) = v / basisMb}（288=1、576=2、1000≈3.472）；
 *       曲线按“整把武器同一材料的累计体积”只算一次，再按各部件体积份额分摊（避免拆分小件套利）；</li>
 *   <li>槽位方向系数：由 {@link SlotRoles} 按槽位给出不同的攻/耐/攻速系数与固定攻速（主核心 1.35/1.05、
 *       握柄 0.80/0.80+0.20 攻速等），取代旧的统一 {@code coreAttributeMultiplier}（该配置仅保留兼容）；</li>
 *   <li>武器重量：{@code Σ density(g/cm³) × volumeMb / 1000 × weightScale}（kg）；</li>
 *   <li>重量扣攻速：超过 {@code weightFreeKg} 后每 kg 扣 {@code weightAttackSpeedPenaltyPerKg} 最终攻速；</li>
 *   <li>最终攻速下限：{@code minAttackSpeed}（默认 0.5），stats 中 attackSpeed 保存相对 baseAttackSpeed 的偏移。</li>
 * </ul>
 *
 * <p>全部默认值可通过服务端 TOML {@code [stats]} 段配置；材料 JSON 也可单独配置 {@code density} 与
 * {@code attributeBasis.sigmaMb}，武器类型 JSON 的 {@code attributeBonuses}、部件模板 JSON 的
 * {@code attributeBonuses}/{@code weightMultiplier} 同样可配置。</p>
 */
public final class StatFormulas {

    public static final double DEFAULT_BASE_ATTACK = 1.0;
    public static final double DEFAULT_BASE_ATTACK_SPEED = 4.0;
    public static final double DEFAULT_MIN_ATTACK_SPEED = 0.5;
    public static final double DEFAULT_CORE_ATTRIBUTE_MULTIPLIER = 1.2;
    public static final double DEFAULT_GAUSSIAN_SIGMA_RATIO = 0.75;
    public static final double DEFAULT_WEIGHT_SCALE = 1.0;
    public static final double DEFAULT_WEIGHT_FREE_KG = 0.25;
    public static final double DEFAULT_WEIGHT_ATTACK_SPEED_PENALTY_PER_KG = 0.15;

    private StatFormulas() {
    }

    /** 数值参数（来自 GloryConfig [stats]，测试可直接构造）。 */
    public record Params(
            double baseAttack,
            double baseAttackSpeed,
            double minAttackSpeed,
            double coreAttributeMultiplier,
            double gaussianSigmaRatio,
            double weightScale,
            double weightFreeKg,
            double weightAttackSpeedPenaltyPerKg
    ) {
        public static final Params DEFAULT = new Params(
                DEFAULT_BASE_ATTACK, DEFAULT_BASE_ATTACK_SPEED, DEFAULT_MIN_ATTACK_SPEED,
                DEFAULT_CORE_ATTRIBUTE_MULTIPLIER, DEFAULT_GAUSSIAN_SIGMA_RATIO,
                DEFAULT_WEIGHT_SCALE, DEFAULT_WEIGHT_FREE_KG, DEFAULT_WEIGHT_ATTACK_SPEED_PENALTY_PER_KG);

        public Params {
            baseAttack = Math.max(0.0, finiteOr(baseAttack, DEFAULT_BASE_ATTACK));
            baseAttackSpeed = Math.max(0.01, finiteOr(baseAttackSpeed, DEFAULT_BASE_ATTACK_SPEED));
            minAttackSpeed = finiteOr(minAttackSpeed, DEFAULT_MIN_ATTACK_SPEED);
            coreAttributeMultiplier = Math.max(0.0, finiteOr(coreAttributeMultiplier, DEFAULT_CORE_ATTRIBUTE_MULTIPLIER));
            gaussianSigmaRatio = Math.max(0.01, finiteOr(gaussianSigmaRatio, DEFAULT_GAUSSIAN_SIGMA_RATIO));
            weightScale = Math.max(0.0, finiteOr(weightScale, DEFAULT_WEIGHT_SCALE));
            weightFreeKg = Math.max(0.0, finiteOr(weightFreeKg, DEFAULT_WEIGHT_FREE_KG));
            weightAttackSpeedPenaltyPerKg = Math.max(0.0, finiteOr(weightAttackSpeedPenaltyPerKg,
                    DEFAULT_WEIGHT_ATTACK_SPEED_PENALTY_PER_KG));
        }

        private static double finiteOr(double v, double fallback) {
            return Double.isFinite(v) ? v : fallback;
        }
    }

    /** 运行期参数：读取 TOML [stats]，配置未加载/单测环境异常时回退默认值。 */
    public static Params params() {
        try {
            return com.morrow.glorymod.config.GloryConfig.statParams();
        } catch (Throwable t) {
            return Params.DEFAULT;
        }
    }

    /**
     * 体积属性系数：basisMb（默认 288）及以下按标准正态曲线递减（峰值 288mb=1）；
     * basisMb 以上线性增加（{@code V / basisMb}，288=1、576=2、1000≈3.472），部件越大属性越高。
     *
     * @param volumeMb   本次参与计算的体积（整把武器内该材料的累计体积）
     * @param basisMb    拐点体积（材料 attributeBasis.basisMb，默认 288）
     * @param sigmaMb    可选自定义标准差；{@code <= 0} 时使用 {@code basisMb × sigmaRatio}（仅对 basisMb 以下起作用）
     * @param sigmaRatio 全局默认标准差比例（TOML gaussianSigmaRatio）
     */
    public static double gaussianFactor(int volumeMb, int basisMb, double sigmaMb, double sigmaRatio) {
        if (basisMb <= 0) {
            return 0.0;
        }
        int v = Math.max(0, volumeMb);
        if (v > basisMb) {
            // 288 以上线性增加：更大部件伤害更高，由重量与材料消耗作为主要限制
            return (double) v / (double) basisMb;
        }
        double sigma = sigmaMb > 1e-9
                ? sigmaMb
                : Math.max(1e-9, basisMb * Math.max(1e-6, sigmaRatio));
        double z = ((double) v - (double) basisMb) / sigma;
        return StrictMath.exp(-0.5 * z * z);
    }

    /** 单份材料重量（kg）：密度(g/cm³) × 体积(mb=c³) / 1000 × weightScale。 */
    public static double weightFor(double density, int volumeMb, double weightScale) {
        if (!(density > 0.0) || volumeMb <= 0) {
            return 0.0;
        }
        return density * (double) volumeMb / 1000.0 * Math.max(0.0, weightScale);
    }

    /** 重量攻速惩罚（正值，单位：攻速点）：超过 freeKg 的部分 × 每 kg 惩罚系数。 */
    public static double weightPenalty(double weightKg, double freeKg, double penaltyPerKg) {
        if (!(penaltyPerKg > 0.0) || !(weightKg > 0.0)) {
            return 0.0;
        }
        double over = weightKg - Math.max(0.0, freeKg);
        return over > 0.0 ? over * penaltyPerKg : 0.0;
    }

    public static double clampAttackSpeed(double rawSpeed, double minSpeed) {
        return Math.max(minSpeed, rawSpeed);
    }

    /**
     * 计算最终攻速偏移（相对 baseAttackSpeed）：raw = base + 材料/模板/类型偏移 − 重量惩罚，再夹到 minAttackSpeed。
     */
    public static double finalAttackSpeedOffset(double materialAndTypeOffset, double weightKg, Params p) {
        return finalAttackSpeedOffset(materialAndTypeOffset, weightKg, 1.0, p);
    }

    /**
     * 形态切换用重载：重量攻速惩罚再乘以 {@code penaltyMultiplier}（非主形态按制作完美度降低 20%~40%，即倍率 0.60~0.80；
     * 主形态传 1.0）。
     */
    public static double finalAttackSpeedOffset(double materialAndTypeOffset, double weightKg,
                                                double penaltyMultiplier, Params p) {
        Params safe = p == null ? Params.DEFAULT : p;
        double mult = Double.isFinite(penaltyMultiplier) ? Math.max(0.0, Math.min(1.0, penaltyMultiplier)) : 1.0;
        double penalty = weightPenalty(weightKg, safe.weightFreeKg(), safe.weightAttackSpeedPenaltyPerKg()) * mult;
        double rawSpeed = safe.baseAttackSpeed() + materialAndTypeOffset - penalty;
        double clamped = clampAttackSpeed(rawSpeed, safe.minAttackSpeed());
        return round3(clamped - safe.baseAttackSpeed());
    }

    /** 面板最终攻速（次数/秒）= baseAttackSpeed + 偏移，且不低于 minAttackSpeed。 */
    public static double panelAttackSpeed(double offset, Params p) {
        Params safe = p == null ? Params.DEFAULT : p;
        return clampAttackSpeed(safe.baseAttackSpeed() + offset, safe.minAttackSpeed());
    }

    public static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
