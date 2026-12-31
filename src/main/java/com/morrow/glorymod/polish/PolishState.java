package com.morrow.glorymod.polish;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 部件打磨状态（docs/54-A）：可无限次打磨，每次选择方向累积收益（递减至上限），
 * 同时「瑕疵」逐次被消除，全部消除后进入抛光状态（光泽层）。
 *
 * <p>四个方向与属性对应：锋锐→攻击、致密→耐久、迅捷→攻速、轻化→重量；
 * 各方向数值为直接加成比例（如 0.12 = +12%），上限来自 {@code Rules.polishMax}。</p>
 *
 * <p>Codec 兼容旧版单次打磨记录 {@code {qualityTier,quality,elapsedMs,gridSeed}}：读入时把旧 quality
 * 折算为三向统一的加成（quality × 0.25），并视为已抛光。</p>
 */
public record PolishState(float edge, float dense, float swift, float lightness,
                          int sessions, int cleared, int total, boolean polished) {

    public static final int DIR_EDGE = 0;
    public static final int DIR_DENSE = 1;
    public static final int DIR_SWIFT = 2;
    public static final int DIR_LIGHT = 3;
    public static final String[] DIR_NAMES = {"锋锐", "致密", "迅捷", "轻化"};
    public static final String[] DIR_ATTRS = {"attack", "durability", "attackSpeed", "weight"};
    public static final String[] DIR_DESC = {"提升攻击", "提升耐久", "提升攻速", "降低重量"};
    /** 旧版打磨品质 → 加成比例的固定折算（旧默认 polishBonus=0.25）。 */
    public static final float LEGACY_BONUS_SCALE = 0.25f;

    public static final PolishState EMPTY = new PolishState(0f, 0f, 0f, 0f, 0, 0, 0, false);

    public static final Codec<PolishState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.FLOAT.optionalFieldOf("edge", 0f).forGetter(PolishState::edge),
            Codec.FLOAT.optionalFieldOf("dense", 0f).forGetter(PolishState::dense),
            Codec.FLOAT.optionalFieldOf("swift", 0f).forGetter(PolishState::swift),
            Codec.FLOAT.optionalFieldOf("lightness", 0f).forGetter(PolishState::lightness),
            Codec.INT.optionalFieldOf("sessions", 0).forGetter(PolishState::sessions),
            Codec.INT.optionalFieldOf("cleared", 0).forGetter(PolishState::cleared),
            Codec.INT.optionalFieldOf("total", 0).forGetter(PolishState::total),
            Codec.BOOL.optionalFieldOf("polished", false).forGetter(PolishState::polished),
            // 旧版单次打磨字段（只读兼容）
            Codec.FLOAT.optionalFieldOf("quality", -1f).forGetter(p -> -1f)
    ).apply(instance, PolishState::fromDecoded));

    private static PolishState fromDecoded(float edge, float dense, float swift, float lightness,
                                           int sessions, int cleared, int total, boolean polished,
                                           float legacyQuality) {
        if (legacyQuality >= 0f && edge == 0f && dense == 0f && swift == 0f && lightness == 0f) {
            float b = legacyQuality * LEGACY_BONUS_SCALE;
            return new PolishState(b, b, b, 0f, Math.max(1, sessions), Math.max(0, total), Math.max(0, total), true);
        }
        return new PolishState(edge, dense, swift, lightness, sessions, cleared, total, polished);
    }

    public float bonus(int dir) {
        return switch (dir) {
            case DIR_EDGE -> edge;
            case DIR_DENSE -> dense;
            case DIR_SWIFT -> swift;
            case DIR_LIGHT -> lightness;
            default -> 0f;
        };
    }

    public PolishState withBonus(int dir, float value) {
        return switch (dir) {
            case DIR_EDGE -> new PolishState(value, dense, swift, lightness, sessions, cleared, total, polished);
            case DIR_DENSE -> new PolishState(edge, value, swift, lightness, sessions, cleared, total, polished);
            case DIR_SWIFT -> new PolishState(edge, dense, value, lightness, sessions, cleared, total, polished);
            case DIR_LIGHT -> new PolishState(edge, dense, swift, value, sessions, cleared, total, polished);
            default -> this;
        };
    }

    /** 是否达到各方向上限（展示用）。 */
    public static String pct(float v) {
        return String.format(java.util.Locale.ROOT, "%.1f%%", v * 100f);
    }
}
