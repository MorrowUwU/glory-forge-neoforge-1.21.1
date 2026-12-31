package com.morrow.glorymod.polish;

import java.util.ArrayList;
import java.util.List;

/**
 * 打磨工序工具与交互规则（docs/54-A2-v3）：
 * 步骤名称只是工具名（粗砂纸 / 平锤 / 细油石 / 抛光油 / 抹布），各自消耗不同材料；
 * 每个工具能处理什么写在提示文本里；不同瑕疵需要按顺序用对应工具处理。
 */
public final class PolishTools {

    public static final int COARSE = 0;   // 粗磨：氧化斑 / 夹渣 / 毛刺
    public static final int PLANISH = 1;  // 整平：锤印 / 砂眼
    public static final int FINE = 2;     // 细磨：划痕 / 前两道留下的磨痕
    public static final int OIL = 3;      // 上油：抛光油
    public static final int CLOTH = 4;    // 擦亮：抹布
    public static final int COUNT = 5;

    public static final String[] NAMES = {"粗砂纸", "平锤", "细油石", "抛光油", "抹布"};
    public static final String[] HINTS = {
            "粗磨：去除氧化斑、夹渣与毛刺",
            "整平：压平锤印与砂眼凹痕",
            "细磨：磨平划痕与前道留下的磨痕",
            "上油：把抛光油涂在修好的部件表面",
            "擦亮：用抹布擦亮油膜，完成抛光"
    };
    /** 各步骤消耗的不同材料物品（占位物品，可在资源包里替换外观）。 */
    public static final String[] ITEMS = {
            "glory_forge:coarse_paper",
            "glory_forge:planishing_hammer",
            "glory_forge:fine_whetstone",
            "glory_forge:polishing_oil",
            "glory_forge:cloth"
    };
    /** 油膜 / 擦亮阶段需要连续操作的次数。 */
    public static final int OIL_STEPS = 5;
    public static final int WIPE_STEPS = 5;
    /** 提升打磨（已抛光后再次打磨）每次生成的临时使用磨痕数量。 */
    public static final int IMPROVE_SPOTS = 3;

    private PolishTools() {
    }

    /** 某类瑕疵需要的工序序列（工具索引）。 */
    public static int[] requiredSteps(int kind) {
        return switch (kind) {
            case Blemishes.OXIDE, Blemishes.SLAG, Blemishes.BURR -> new int[]{COARSE, FINE};
            case Blemishes.DENT, Blemishes.PIT -> new int[]{PLANISH, FINE};
            case Blemishes.SCRATCH -> new int[]{FINE};
            default -> new int[]{FINE};
        };
    }

    public static String toolName(int tool) {
        return tool >= 0 && tool < COUNT ? NAMES[tool] : "未知工具";
    }

    /** 提升打磨的临时磨痕：按种子确定性生成（两端一致；faceCount 只影响落点面，不影响其余随机序列）。 */
    public static List<Blemishes.Spot> improveSpots(long seed, int faceCount, int count) {
        if (faceCount <= 0 || count <= 0) {
            return List.of();
        }
        int n = Math.min(count, Blemishes.MAX_COUNT);
        // 与 Blemishes 同款 SplitMix64，保证顺序一致
        long[] st = {seed ^ 0x5DEECE66DL};
        List<Blemishes.Spot> out = new ArrayList<>(n);
        int faceCursor = (int) Math.floorMod(next(st), faceCount);
        int deckOffset = (int) Math.floorMod(next(st), (long) Blemishes.DECK.length);
        for (int i = 0; i < n; i++) {
            faceCursor = (faceCursor + 1 + (int) Math.floorMod(next(st), Math.max(1, faceCount - 1))) % faceCount;
            float u = 0.24f + unit(st) * 0.52f;
            float v = 0.24f + unit(st) * 0.52f;
            float size = 0.022f + unit(st) * 0.024f;
            float height = 0.008f + unit(st) * 0.010f;
            float length = 0.09f + unit(st) * 0.08f;
            int kind = Blemishes.DECK[(deckOffset + i) % Blemishes.DECK.length];
            int sides = 4 + (int) (unit(st) * 2.999f);
            float twist = unit(st) * 6.2831853f;
            int shade = 150 + (int) (unit(st) * 65f);
            out.add(new Blemishes.Spot(faceCursor, u, v, size, height, kind, sides, twist, length, shade));
        }
        return out;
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
}
