package com.morrow.glorymod.assembly;

/** 组装小游戏品质乘数：clamp(1 - collisions * collisionPenalty, qualityFloor, 1.0)。零碰撞 = 1.0。 */
public final class QualityMath {

    private QualityMath() {
    }

    public static float quality(int collisions, float collisionPenalty, float qualityFloor) {
        float raw = 1.0f - Math.max(0, collisions) * Math.max(0.0f, collisionPenalty);
        float floor = Math.max(0.0f, Math.min(1.0f, qualityFloor));
        return Math.max(floor, Math.min(1.0f, raw));
    }
}
