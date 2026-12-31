package com.morrow.glorymod.polish;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 一次成功打磨的结果，永久写入 {@code PartState.polish}（一个部件只有一次打磨槽位，不可恢复）。
 *
 * @param qualityTier 档位：3=优 / 2=良 / 1=差（0 表示未打磨，不会出现在记录里）
 * @param quality     品质乘数（1.0 / 0.7 / 0.4，阈值来自服务端 TOML [polish]）
 * @param elapsedMs   服务端权威用时：提交 tick − 开始 tick，×50ms
 * @param gridSeed    九宫格排列的种子（服务端下发，用于回放校验与复现）
 */
public record PolishRecord(int qualityTier, float quality, int elapsedMs, long gridSeed) {

    public static final int TIER_NONE = 0;
    public static final int TIER_POOR = 1;
    public static final int TIER_GOOD = 2;
    public static final int TIER_FULL = 3;

    public static final Codec<PolishRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("qualityTier").forGetter(PolishRecord::qualityTier),
            Codec.FLOAT.fieldOf("quality").forGetter(PolishRecord::quality),
            Codec.INT.fieldOf("elapsedMs").forGetter(PolishRecord::elapsedMs),
            Codec.LONG.fieldOf("gridSeed").forGetter(PolishRecord::gridSeed)
    ).apply(instance, PolishRecord::new));
}
