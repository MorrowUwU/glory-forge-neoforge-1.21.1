package com.morrow.glorymod.polish;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class PolishGridTest {

    private static final long[] SEEDS = {0L, 1L, 42L, -1L, 123456789L, Long.MIN_VALUE, Long.MAX_VALUE};

    @Test
    void arrangementIsPermutationOfOneToNine() {
        for (long seed : SEEDS) {
            int[] cells = PolishGrid.arrangement(seed);
            assertEquals(9, cells.length, "cells length for seed " + seed);
            int[] sorted = cells.clone();
            Arrays.sort(sorted);
            assertArrayEquals(new int[]{1, 2, 3, 4, 5, 6, 7, 8, 9}, sorted, "permutation for seed " + seed);
        }
    }

    @Test
    void arrangementIsDeterministicForSameSeed() {
        for (long seed : SEEDS) {
            assertArrayEquals(PolishGrid.arrangement(seed), PolishGrid.arrangement(seed), "seed " + seed);
        }
        // 不同种子给出的排列不同（确定性 RNG：这两个种子固定得到不同结果）
        assertFalse(Arrays.equals(PolishGrid.arrangement(42L), PolishGrid.arrangement(43L)));
    }

    @Test
    void expectedOrderPointsAtCellsContainingOneToNine() {
        for (long seed : SEEDS) {
            int[] cells = PolishGrid.arrangement(seed);
            int[] order = PolishGrid.expectedOrder(seed);
            assertEquals(9, order.length);
            for (int digit = 1; digit <= 9; digit++) {
                int cell = order[digit - 1];
                assertTrue(cell >= 0 && cell < 9, "cell index in range");
                assertEquals(digit, cells[cell], "order[" + (digit - 1) + "] must point at cell of digit " + digit);
            }
        }
    }

    @Test
    void expectedOrderIsAcceptedAsValid() {
        long seed = 20261224L;
        int[] order = PolishGrid.expectedOrder(seed);
        byte[] submitted = new byte[9];
        for (int i = 0; i < 9; i++) {
            submitted[i] = (byte) order[i];
        }
        assertTrue(PolishGrid.isValidOrder(seed, submitted));
    }

    @Test
    void wrongLengthIsRejected() {
        long seed = 7L;
        int[] order = PolishGrid.expectedOrder(seed);
        byte[] shortOrder = new byte[8];
        for (int i = 0; i < 8; i++) {
            shortOrder[i] = (byte) order[i];
        }
        assertFalse(PolishGrid.isValidOrder(seed, shortOrder));
        assertFalse(PolishGrid.isValidOrder(seed, new byte[10]));
        assertFalse(PolishGrid.isValidOrder(seed, new byte[0]));
        assertFalse(PolishGrid.isValidOrder(seed, null));
    }

    @Test
    void duplicateOrOutOfRangeIsRejected() {
        long seed = 7L;
        int[] order = PolishGrid.expectedOrder(seed);
        byte[] duplicate = new byte[9];
        for (int i = 0; i < 9; i++) {
            duplicate[i] = (byte) order[i];
        }
        duplicate[8] = duplicate[7];
        assertFalse(PolishGrid.isValidOrder(seed, duplicate));

        byte[] outOfRange = new byte[9];
        for (int i = 0; i < 9; i++) {
            outOfRange[i] = (byte) order[i];
        }
        outOfRange[0] = 9;
        assertFalse(PolishGrid.isValidOrder(seed, outOfRange));
    }

    @Test
    void forgedOrderRejected() {
        long seed = 99L;
        int[] order = PolishGrid.expectedOrder(seed);
        // 交换前两次点击：是 0..8 的合法排列，但不是该 seed 的正确答案
        byte[] swapped = new byte[9];
        for (int i = 0; i < 9; i++) {
            swapped[i] = (byte) order[i];
        }
        byte tmp = swapped[0];
        swapped[0] = swapped[1];
        swapped[1] = tmp;
        assertFalse(PolishGrid.isValidOrder(seed, swapped));
        // 用另一颗种子的正确答案冒充（若两者排列不同）→ 必须拒绝
        byte[] otherSeedOrder = new byte[9];
        int[] other = PolishGrid.expectedOrder(seed + 1);
        for (int i = 0; i < 9; i++) {
            otherSeedOrder[i] = (byte) other[i];
        }
        if (!Arrays.equals(other, order)) {
            assertFalse(PolishGrid.isValidOrder(seed, otherSeedOrder));
        }
    }
}
