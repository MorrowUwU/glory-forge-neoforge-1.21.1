package com.morrow.glorymod.polish;

import com.morrow.glorymod.part.PartState;

/** 打磨结算纯函数（docs/54-A）：无次数限制、每次选方向累积加成（递减至上限）、按品质消除 1~3 处瑕疵。 */
public final class PolishRules {

    private PolishRules() {
    }

    /**
     * 单方向加成增量：{@code quality × gainPerFull × (1 − current/max)}，封顶到 max。
     * 当前加成越高增量越小（递减收益），达到 max 后为 0。
     */
    public static float directionGain(float current, float quality, float gainPerFull, float max) {
        if (max <= 0f || gainPerFull <= 0f) {
            return 0f;
        }
        float q = Math.max(0f, Math.min(1f, quality));
        float cur = Math.max(0f, Math.min(max, current));
        return Math.max(0f, Math.min(max - cur, q * gainPerFull * Math.max(0f, 1f - cur / max)));
    }

    /** 本次打磨消除的瑕疵数：质量 1.0 → 3 处，≥0.5 → 2 处，其余 → 1 处；不超过剩余数量。 */
    public static int spotsCleared(int remaining, float quality) {
        if (remaining <= 0) {
            return 0;
        }
        float q = Math.max(0f, Math.min(1f, quality));
        return Math.min(remaining, 1 + (int) Math.floor(q * 2f));
    }

    /** 在旧状态基础上执行一次打磨：更新方向加成、瑕疵消除数与抛光标记。 */
    public static PolishState apply(PartState part, PolishState old, int direction, float quality,
                                    float gainPerFull, float max) {
        int dir = Math.max(0, Math.min(3, direction));
        int total = Blemishes.total(part);
        int before = old == null ? 0 : Math.max(0, Math.min(total, old.cleared()));
        int cleared = Math.min(total, before + spotsCleared(total - before, quality));
        boolean polished = total <= 0 || cleared >= total;
        float cur = old == null ? 0f : old.bonus(dir);
        float gain = directionGain(cur, quality, gainPerFull, max);
        PolishState base = old == null ? PolishState.EMPTY : old;
        PolishState with = base.withBonus(dir, Math.min(max, cur + gain));
        return new PolishState(with.edge(), with.dense(), with.swift(), with.lightness(),
                (old == null ? 0 : old.sessions()) + 1, cleared, total, polished);
    }
}
