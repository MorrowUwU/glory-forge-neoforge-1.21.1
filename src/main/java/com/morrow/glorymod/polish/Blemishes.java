package com.morrow.glorymod.polish;

import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import java.util.ArrayList;
import java.util.List;

/**
 * 部件表面「瑕疵」的确定性生成（docs/54-A2）：
 * 由部件自身（id/mesh/槽位/填充材料）派生种子，在若干面上生成现实锻造常见的小瑕疵：
 * 氧化斑、锤印、划痕、砂眼、夹渣（小凸点）与少量毛刺；全部为叠加渲染层，不修改部件原几何。
 * 打磨逐次消除 {@code PolishState.cleared} 处，全部消除即抛光。
 */
public final class Blemishes {

    /** 瑕疵类型（顺序即索引）。 */
    public static final int SCRATCH = 0; // 划痕（细长暗线）
    public static final int OXIDE = 1;   // 氧化斑（深色不规则薄斑）
    public static final int DENT = 2;    // 锤印（浅凹印，深色圆斑+亮边）
    public static final int PIT = 3;     // 砂眼/气孔（几颗微小暗点）
    public static final int SLAG = 4;    // 夹渣（低矮不规则小凸点）
    public static final int BURR = 5;    // 毛刺（少量、小尺寸尖刺）
    public static final String[] KIND_NAMES = {"划痕", "氧化斑", "锤印", "砂眼", "夹渣", "毛刺"};

    /**
     * 单个瑕疵：所在面、面内归一化位置 (u,v)、相对面短边的尺寸/高度/长度系数、
     * 类型、边数、自转角与明暗（用于贴合表面绘制与后续小游戏匹配）。
     */
    public record Spot(int face, float u, float v, float size, float height, int kind,
                       int sides, float twist, float length, int shade) {
        public String kindName() {
            return kind >= 0 && kind < KIND_NAMES.length ? KIND_NAMES[kind] : "瑕疵";
        }
    }

    private static final int MIN_COUNT = 3;
    static final int MAX_COUNT = 6;
    /** 类型牌堆：保证一组瑕疵有变化、毛刺只占约 1/14。 */
    static final int[] DECK = {
            OXIDE, DENT, SCRATCH, OXIDE, PIT, DENT, OXIDE,
            SCRATCH, SLAG, DENT, PIT, SCRATCH, SLAG, BURR
    };

    private Blemishes() {
    }

    private static long mix(long h, long v) {
        h ^= v;
        h *= 0x9E3779B97F4A7C15L;
        h ^= (h >>> 29);
        return h;
    }

    private static long mixString(long h, String s) {
        if (s == null) {
            return mix(h, -1L);
        }
        for (int i = 0; i < s.length(); i++) {
            h = mix(h, s.charAt(i));
        }
        return mix(h, s.length());
    }

    /** 部件种子（FNV 风格混合，跨端一致）。 */
    public static long seed(PartState part) {
        if (part == null) {
            return 0L;
        }
        long h = 0xcbf29ce484222325L;
        h = mixString(h, part.partId());
        h = mixString(h, part.meshId());
        h = mixString(h, part.slot());
        List<MaterialFill> fills = part.fills();
        if (fills != null) {
            for (MaterialFill f : fills) {
                if (f == null) {
                    continue;
                }
                h = mixString(h, f.materialId() == null ? "" : f.materialId().toString());
                h = mix(h, f.volumeMb());
            }
        }
        return h;
    }

    private static long next(long[] state) {
        state[0] += 0x9E3779B97F4A7C15L;
        long z = state[0];
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static float unit(long[] state) {
        return (next(state) >>> 11) * (1f / (1L << 53));
    }

    /** 未填材料的部件（如蓝图绘制草稿）不生成瑕疵。 */
    public static int total(PartState part) {
        if (part == null || part.fills() == null || part.fills().isEmpty() || part.filledMb() <= 0) {
            return 0;
        }
        long s = seed(part);
        return MIN_COUNT + (int) Math.floorMod(s >>> 17, (long) (MAX_COUNT - MIN_COUNT + 1));
    }

    /** 已消除的瑕疵数（PolishState.cleared 截断到 total）。 */
    public static int cleared(PartState part) {
        int total = total(part);
        if (total <= 0 || part == null || part.polish() == null) {
            return 0;
        }
        return Math.max(0, Math.min(total, part.polish().cleared()));
    }

    public static boolean allCleared(PartState part) {
        int total = total(part);
        return total <= 0 || cleared(part) >= total;
    }

    /** 生成 total(part) 个瑕疵；面数不足时循环复用面。 */
    public static List<Spot> spots(PartState part, int faceCount) {
        int total = total(part);
        if (total <= 0 || faceCount <= 0) {
            return List.of();
        }
        long[] st = {seed(part)};
        List<Spot> out = new ArrayList<>(total);
        int faceCursor = (int) Math.floorMod(next(st), faceCount);
        int deckOffset = (int) Math.floorMod(next(st), (long) DECK.length);
        for (int i = 0; i < total; i++) {
            faceCursor = (faceCursor + 1 + (int) Math.floorMod(next(st), Math.max(1, faceCount - 1))) % faceCount;
            float u = 0.20f + unit(st) * 0.60f;
            float v = 0.20f + unit(st) * 0.60f;
            // 小尺寸：半径 2.0%~4.8% 面短边，凸起高度 0.8%~2.0%，划痕长度 9%~18%
            float size = 0.020f + unit(st) * 0.028f;
            float height = 0.008f + unit(st) * 0.012f;
            float length = 0.09f + unit(st) * 0.09f;
            int kind = DECK[(deckOffset + i) % DECK.length];
            int sides = 4 + (int) (unit(st) * 2.999f);
            float twist = unit(st) * 6.2831853f;
            int shade = 150 + (int) (unit(st) * 65f);
            out.add(new Spot(faceCursor, u, v, size, height, kind, sides, twist, length, shade));
        }
        return out;
    }
}
