package com.morrow.glorymod.assembly;

/** 迷宫输入重放：服务端不信客户端的 collisionCount，用同一 seed 重建后逐步重算。 */
public final class MazeReplay {

    public record Result(int collisions, boolean reachedGoal, int steps) {
    }

    private MazeReplay() {
    }

    /**
     * @return 重放结果；步数超上限或方向非法返回 null（视为作弊/非法包）
     */
    public static Result replay(MazeGenerator.MazeInstance maze, byte[] moves, int maxSteps) {
        byte[] input = moves == null ? new byte[0] : moves;
        if (input.length > maxSteps) {
            return null;
        }
        int cell = maze.start();
        int collisions = 0;
        for (byte b : input) {
            int dir = b & 0xff;
            if (dir > 3) {
                return null;
            }
            if (maze.canMove(cell, dir)) {
                cell = maze.neighbor(cell, dir);
            } else {
                collisions++;
            }
        }
        return new Result(collisions, cell == maze.goal(), input.length);
    }
}
