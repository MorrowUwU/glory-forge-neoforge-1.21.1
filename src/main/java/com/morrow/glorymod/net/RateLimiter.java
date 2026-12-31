package com.morrow.glorymod.net;

import com.morrow.glorymod.config.GloryConfig;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;

/** 每玩家令牌桶限速（服务端 C2S 入口统一调用）。 */
public final class RateLimiter {

    private static final Map<UUID, Bucket> BUCKETS = new ConcurrentHashMap<>();

    private RateLimiter() {
    }

    public static boolean tryAcquire(ServerPlayer player) {
        int limit = Math.max(1, GloryConfig.NETWORK_MAX_REQUESTS_PER_SECOND.get());
        long now = System.nanoTime();
        Bucket bucket = BUCKETS.computeIfAbsent(player.getUUID(), k -> new Bucket(limit, now));
        synchronized (bucket) {
            double elapsed = Math.max(0.0, (now - bucket.lastNanos) / 1_000_000_000.0);
            bucket.tokens = Math.min(limit, bucket.tokens + elapsed * limit);
            bucket.lastNanos = now;
            if (bucket.tokens >= 1.0) {
                bucket.tokens -= 1.0;
                return true;
            }
            return false;
        }
    }

    public static void clear(UUID playerId) {
        BUCKETS.remove(playerId);
    }

    private static final class Bucket {
        double tokens;
        long lastNanos;

        Bucket(int limit, long now) {
            this.tokens = limit;
            this.lastNanos = now;
        }
    }
}
