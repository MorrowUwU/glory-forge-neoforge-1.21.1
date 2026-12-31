package com.morrow.glorymod.polish;

/**
 * 打磨九宫格的纯函数逻辑（服务端与客户端共用，保证两端由同一个 seed 得到同一排列）。
 *
 * <p>排列规则：{@link #arrangement(long)} 返回 9 个格子里显示的数字（1..9 的一个随机排列）。
 * 玩家需按 1→2→…→9 的顺序点击，提交的是“格子下标”序列；服务端用 {@link #isValidOrder(long, byte[])}
 * 比对该序列是否严格等于该排列对应的顺序（缺次/重复/伪造均拒绝）。</p>
 */
public final class PolishGrid {

    public static final int CELLS = 9;

    private PolishGrid() {
    }

    /** SplitMix64 一步：自实现确定性 RNG，避免依赖 JDK 随机数实现差异。 */
    private static long nextLong(long[] state) {
        state[0] += 0x9E3779B97F4A7C15L;
        long z = state[0];
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** 由 seed 生成九宫格排列：cells[i] 为第 i 个格子显示的数字（1..9，无重复）。 */
    public static int[] arrangement(long seed) {
        int[] cells = new int[CELLS];
        for (int i = 0; i < CELLS; i++) {
            cells[i] = i + 1;
        }
        long[] state = {seed};
        // Fisher–Yates：从后往前交换，结果只取决于 seed
        for (int i = CELLS - 1; i > 0; i--) {
            int j = (int) Math.floorMod(nextLong(state), i + 1L);
            int tmp = cells[i];
            cells[i] = cells[j];
            cells[j] = tmp;
        }
        return cells;
    }

    /** 正确点击顺序（格子下标序列）：第 k 项是数字 (k+1) 所在的格子。 */
    public static int[] expectedOrder(long seed) {
        int[] cells = arrangement(seed);
        int[] order = new int[CELLS];
        for (int cell = 0; cell < CELLS; cell++) {
            order[cells[cell] - 1] = cell;
        }
        return order;
    }

    /** 校验客户端提交的格子下标序列：必须恰好 9 项、无重复、且严格等于该 seed 的正确顺序。 */
    public static boolean isValidOrder(long seed, byte[] order) {
        if (order == null || order.length != CELLS) {
            return false;
        }
        int[] expected = expectedOrder(seed);
        for (int i = 0; i < CELLS; i++) {
            if (order[i] != expected[i]) {
                return false;
            }
        }
        return true;
    }
}
