package com.morrow.glorymod.polish;

/**
 * 打磨用时 → 品质/档位映射（纯函数）。
 *
 * <p>阈值与三档品质来自服务端 TOML {@code [polish]}；用时必须由服务端按 tick 计算后传入，
 * 客户端上报的用时只用于日志。</p>
 */
public final class PolishQuality {

    private PolishQuality() {
    }

    public record Params(float qualityFull, float qualityGood, float qualityPoor,
                         int fullThresholdMs, int goodThresholdMs) {
    }

    public record Result(int tier, float quality) {
    }

    /**
     * elapsedMs ≤ fullThreshold → 优（tier 3, qualityFull）；
     * 否则 ≤ goodThreshold → 良（tier 2, qualityGood）；其余 → 差（tier 1, qualityPoor）。
     * 负用时按 0 处理。
     */
    public static Result evaluate(long elapsedMs, Params p) {
        long elapsed = Math.max(0L, elapsedMs);
        if (elapsed <= p.fullThresholdMs()) {
            return new Result(PolishRecord.TIER_FULL, p.qualityFull());
        }
        if (elapsed <= p.goodThresholdMs()) {
            return new Result(PolishRecord.TIER_GOOD, p.qualityGood());
        }
        return new Result(PolishRecord.TIER_POOR, p.qualityPoor());
    }
}
