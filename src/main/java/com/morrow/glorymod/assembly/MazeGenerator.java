package com.morrow.glorymod.assembly;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Random;

/**
 * 迷宫生成（服务端与客户端共用纯函数，同 seed 必得同一迷宫）。
 *
 * <p>复杂度来自“面数”：level = faces / facesPerLevel，每级尺寸 +2（封顶 maxCols/maxRows）。
 * 使用随机深度优先搜索生成完美迷宫（无环，任意两格恰好一条路径）。方向：0=N,1=E,2=S,3=W。</p>
 */
public final class MazeGenerator {

    public record Params(int baseCols, int baseRows, int facesPerLevel, int maxCols, int maxRows, int maxSteps) {
    }

    public static final class MazeInstance {
        private final long seed;
        private final int cols;
        private final int rows;
        private final int[] walls;
        private final int faces;

        MazeInstance(long seed, int cols, int rows, int[] walls, int faces) {
            this.seed = seed;
            this.cols = cols;
            this.rows = rows;
            this.walls = walls;
            this.faces = faces;
        }

        public long seed() {
            return seed;
        }

        public int cols() {
            return cols;
        }

        public int rows() {
            return rows;
        }

        public int faces() {
            return faces;
        }

        public int cellCount() {
            return cols * rows;
        }

        public int start() {
            return 0;
        }

        public int goal() {
            return cols * rows - 1;
        }

        /** 该格 dir 方向是否没有墙。 */
        public boolean canMove(int cell, int dir) {
            return (walls[cell] & (1 << dir)) == 0;
        }

        public int neighbor(int cell, int dir) {
            int cx = cell % cols;
            int cy = cell / cols;
            return switch (dir) {
                case 0 -> (cy - 1) * cols + cx;
                case 1 -> cy * cols + (cx + 1);
                case 2 -> (cy + 1) * cols + cx;
                default -> cy * cols + (cx - 1);
            };
        }

        /** 能走则走，撞墙原地不动。 */
        public int step(int cell, int dir) {
            return canMove(cell, dir) ? neighbor(cell, dir) : cell;
        }

        public int wallsOf(int cell) {
            return walls[cell];
        }
    }

    private MazeGenerator() {
    }

    public static int levelsFor(int faces, Params p) {
        return Math.max(0, faces) / Math.max(1, p.facesPerLevel());
    }

    public static MazeInstance generate(long seed, int faces, Params p) {
        int level = levelsFor(faces, p);
        int cols = Math.min(Math.max(2, p.maxCols()), Math.max(2, p.baseCols()) + level * 2);
        int rows = Math.min(Math.max(2, p.maxRows()), Math.max(2, p.baseRows()) + level * 2);

        int n = cols * rows;
        int[] walls = new int[n];
        Arrays.fill(walls, 0b1111);
        boolean[] visited = new boolean[n];
        Random random = new Random(seed);

        Deque<Integer> stack = new ArrayDeque<>();
        visited[0] = true;
        stack.push(0);
        int[] candidates = new int[4];

        while (!stack.isEmpty()) {
            int cur = stack.peek();
            int cx = cur % cols;
            int cy = cur / cols;
            int count = 0;
            for (int d = 0; d < 4; d++) {
                int nx = cx + dx(d);
                int ny = cy + dy(d);
                if (nx < 0 || ny < 0 || nx >= cols || ny >= rows) {
                    continue;
                }
                int nb = ny * cols + nx;
                if (!visited[nb]) {
                    candidates[count++] = d;
                }
            }
            if (count == 0) {
                stack.pop();
                continue;
            }
            int d = candidates[random.nextInt(count)];
            int nx = cx + dx(d);
            int ny = cy + dy(d);
            int nb = ny * cols + nx;
            walls[cur] &= ~(1 << d);
            walls[nb] &= ~(1 << opposite(d));
            visited[nb] = true;
            stack.push(nb);
        }
        return new MazeInstance(seed, cols, rows, walls, faces);
    }

    public static int dx(int dir) {
        return switch (dir) {
            case 1 -> 1;
            case 3 -> -1;
            default -> 0;
        };
    }

    public static int dy(int dir) {
        return switch (dir) {
            case 0 -> -1;
            case 2 -> 1;
            default -> 0;
        };
    }

    public static int opposite(int dir) {
        return (dir + 2) & 3;
    }
}
