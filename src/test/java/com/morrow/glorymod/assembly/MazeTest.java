package com.morrow.glorymod.assembly;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import org.junit.jupiter.api.Test;

class MazeTest {

    private static final MazeGenerator.Params PARAMS = new MazeGenerator.Params(7, 7, 4, 33, 33, 600);

    @Test
    void sameSeedGivesSameMaze() {
        MazeGenerator.MazeInstance a = MazeGenerator.generate(12345L, 6, PARAMS);
        MazeGenerator.MazeInstance b = MazeGenerator.generate(12345L, 6, PARAMS);
        assertEquals(a.cols(), b.cols());
        assertEquals(a.rows(), b.rows());
        for (int i = 0; i < a.cellCount(); i++) {
            assertEquals(a.wallsOf(i), b.wallsOf(i));
        }
    }

    @Test
    void differentSeedsUsuallyDiffer() {
        MazeGenerator.MazeInstance a = MazeGenerator.generate(1L, 6, PARAMS);
        MazeGenerator.MazeInstance b = MazeGenerator.generate(2L, 6, PARAMS);
        boolean differs = false;
        for (int i = 0; i < a.cellCount(); i++) {
            if (a.wallsOf(i) != b.wallsOf(i)) {
                differs = true;
                break;
            }
        }
        assertTrue(differs);
    }

    @Test
    void facesControlComplexityAndClampToMax() {
        // 7x7 基座；每 4 面升 1 级，每级 +2；封顶 33
        assertEquals(7, MazeGenerator.generate(1L, 0, PARAMS).cols());
        assertEquals(9, MazeGenerator.generate(1L, 4, PARAMS).cols());
        assertEquals(9, MazeGenerator.generate(1L, 6, PARAMS).cols());
        assertEquals(11, MazeGenerator.generate(1L, 8, PARAMS).cols());
        MazeGenerator.MazeInstance big = MazeGenerator.generate(1L, 400, PARAMS);
        assertEquals(33, big.cols());
        assertEquals(33, big.rows());
    }

    @Test
    void zeroCollisionPathIsReachableAndGivesQualityOne() {
        MazeGenerator.MazeInstance maze = MazeGenerator.generate(7L, 6, PARAMS);
        byte[] path = solve(maze);
        assertNotNull(path, "perfect maze must have a path");

        MazeReplay.Result result = MazeReplay.replay(maze, path, PARAMS.maxSteps());
        assertNotNull(result);
        assertTrue(result.reachedGoal());
        assertEquals(0, result.collisions());
        assertEquals(1.0f, QualityMath.quality(result.collisions(), 0.05f, 0.25f), 1e-6);
    }

    @Test
    void collisionsReduceQualityAndClampToFloor() {
        assertEquals(0.5f, QualityMath.quality(10, 0.05f, 0.25f), 1e-6);
        assertEquals(0.25f, QualityMath.quality(100, 0.05f, 0.25f), 1e-6); // 负值被 floor 夹住
        assertEquals(1.0f, QualityMath.quality(-3, 0.05f, 0.25f), 1e-6);  // 负数按 0 碰撞
    }

    @Test
    void collisionCountIsComputedByReplayNotTrusted() {
        MazeGenerator.MazeInstance maze = MazeGenerator.generate(9L, 6, PARAMS);
        byte[] path = solve(maze);
        // 在正确路径前撞一次墙（方向选择：找一个当前格不可走的方向）
        int blockedDir = blockedDirAt(maze, maze.start());
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        baos.write(blockedDir);
        baos.write(path, 0, path.length);
        byte[] withBump = baos.toByteArray();

        MazeReplay.Result result = MazeReplay.replay(maze, withBump, PARAMS.maxSteps());
        assertNotNull(result);
        assertTrue(result.reachedGoal());
        assertEquals(1, result.collisions());
        assertNotEquals(0, result.collisions(), "客户端若上报 0 会与服务端重放结果不一致");
    }

    @Test
    void invalidMovesAndOversizedInputAreRejected() {
        MazeGenerator.MazeInstance maze = MazeGenerator.generate(3L, 6, PARAMS);
        assertNull(MazeReplay.replay(maze, new byte[]{9}, PARAMS.maxSteps()));        // 非法方向
        assertNull(MazeReplay.replay(maze, new byte[PARAMS.maxSteps() + 1], PARAMS.maxSteps())); // 超步数上限

        // 空输入：到达不了终点
        MazeReplay.Result empty = MazeReplay.replay(maze, new byte[0], PARAMS.maxSteps());
        assertNotNull(empty);
        assertFalse(empty.reachedGoal());
        assertEquals(0, empty.collisions());
    }

    // ------------------------------------------------------------------ helpers

    private static int blockedDirAt(MazeGenerator.MazeInstance maze, int cell) {
        for (int d = 0; d < 4; d++) {
            if (!maze.canMove(cell, d)) {
                return d;
            }
        }
        throw new AssertionError("cell has no walls");
    }

    /** BFS 求一条从 start 到 goal 的移动序列（完美迷宫必存在）。 */
    private static byte[] solve(MazeGenerator.MazeInstance maze) {
        int n = maze.cellCount();
        int[] parent = new int[n];
        int[] parentDir = new int[n];
        Arrays.fill(parent, -1);
        Deque<Integer> queue = new ArrayDeque<>();
        parent[maze.start()] = maze.start();
        queue.add(maze.start());
        while (!queue.isEmpty()) {
            int cur = queue.poll();
            for (int d = 0; d < 4; d++) {
                if (!maze.canMove(cur, d)) {
                    continue;
                }
                int next = maze.neighbor(cur, d);
                if (next < 0 || next >= n || parent[next] != -1) {
                    continue;
                }
                parent[next] = cur;
                parentDir[next] = d;
                if (next == maze.goal()) {
                    return backtrack(parent, parentDir, maze.goal(), maze.start());
                }
                queue.add(next);
            }
        }
        return parent[maze.goal()] == -1 ? null : backtrack(parent, parentDir, maze.goal(), maze.start());
    }

    private static byte[] backtrack(int[] parent, int[] parentDir, int goal, int start) {
        ByteArrayOutputStream rev = new ByteArrayOutputStream();
        int cur = goal;
        while (cur != start) {
            rev.write(parentDir[cur]);
            cur = parent[cur];
        }
        byte[] forward = rev.toByteArray();
        for (int i = 0, j = forward.length - 1; i < j; i++, j--) {
            byte tmp = forward[i];
            forward[i] = forward[j];
            forward[j] = tmp;
        }
        return forward;
    }
}
