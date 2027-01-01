package com.morrow.glorymod.craft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.part.Finish;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.polish.PolishState;
import java.util.Arrays;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 工艺小游戏确定性规则与部件能力倍率（完整度 / 打磨加成 / 减重）回归。 */
class CraftTrialTest {

    private static void check(boolean ok, String message) {
        assertTrue(ok, message);
    }

    private static void move(Trial t, int dir, Rules r) {
        check(t.accept(dir, t.time + 150, r), "rune step should be accepted: " + t.feedback);
    }

    /**
     * 沿生成器给出的见证路线（solution）走完刻盘：必须零错误、步数等于标准步数并收笔。
     * 传送跳跃与冰面滑行都会「一次输入前进多格」：走到目标格时若已因传送/滑行到达就跳过，
     * 否则从当前位置朝目标格走一步，并检查落点仍在见证路线的后续位置上。
     */
    private static void solve(Trial t, Rules r) {
        int[] path = t.solution;
        check(path != null && path.length >= 2, "board has a witness path");
        assertEquals(t.par, path.length - 1, "par equals witness path steps");
        if (t.position == path[0]) {
            // 正常情况：起点没有立刻被传送/滑动
        }
        int i = 1;
        while (i < path.length) {
            int b = path[i];
            if (t.position == b) { i++; continue; } // 已由传送或冰面滑行到达
            int a = path[i - 1];
            check(t.position == a, "walker stands on the previous witness cell before moving (i=" + i + ")");
            int dc = b % t.cols - a % t.cols, dr = b / t.cols - a / t.cols;
            check(Math.abs(dc) + Math.abs(dr) == 1, "adjacent witness step unless already landed (i=" + i + ")");
            int dir = dr < 0 ? 0 : dc > 0 ? 1 : dr > 0 ? 2 : 3;
            move(t, dir, r);
            int landed = -1;
            for (int j = i; j < path.length; j++) if (path[j] == t.position) { landed = j; break; }
            check(landed >= 0, "after a move (ice slide / teleport) the walker stays on the witness path (i=" + i + ", pos=" + t.position + ")");
            i = landed + 1; // 滑行/传送可能一次前进了多格，直接跳到落点的下一格继续
        }
        check(t.done, "witness path reaches goal with all eyes lit");
        check(t.errors == 0, "witness path takes no error");
        assertEquals(t.par, t.steps, "witness path needs exactly par steps");
        assertEquals(t.rows, t.next, "witness path lights every eye");
    }

    private static Trial trial(String game, int d, long seed, Rules r) {
        return new Trial(game, "blade", "", d, 12, 0, seed, 10, (int) (seed % 17), false, r);
    }

    /** 白盒刻盘：直接摆一张小盘验证规则（起点固定在 0 号格）。 */
    private static Trial board(int d, Rules r, int cols, int rows, int[] grid) {
        Trial t = trial("rune", d, 1, r);
        t.cols = cols;
        t.rows = rows;
        t.goal = 0;
        for (int i = 0; i < grid.length; i++) if (grid[i] == 3) t.goal = i;
        t.grid = grid;
        t.walls = new int[cols * cols];
        t.portals = new int[0];
        t.portalOneWay = new boolean[0];
        t.portalLock = false;
        t.position = 0;
        t.next = 0;
        t.errors = 0;
        t.steps = 0;
        t.time = 0;
        t.done = false;
        t.par = 3;
        t.trail = new int[cols * cols];
        t.trail[0] = 0;
        t.trailLen = 1;
        t.undosUsed = 0;
        t.freeEyeOrder = false;
        t.eyeMask = 0;
        t.affix = "";
        t.gateNeed = new int[0];
        return t;
    }

    @Test
    void deterministicAcrossAllDifficultiesAndSeeds() {
        Rules r = new Rules();
        for (int d = 0; d < 3; d++) {
            for (int seed = 0; seed < 256; seed++) {
                Trial a = trial("rune", d, seed, r);
                Trial b = trial("rune", d, seed, r);
                check(Arrays.equals(a.grid, b.grid) && Arrays.equals(a.walls, b.walls), "same seed -> same board");
                check(Arrays.equals(a.portals, b.portals) && Arrays.equals(a.solution, b.solution) && a.par == b.par
                                && Arrays.equals(a.gateNeed, b.gateNeed) && java.util.Objects.equals(a.affix, b.affix),
                        "same seed -> same portals, gates, affix and witness path");
                assertEquals(9 + 2 * d, a.cols, "maze size follows difficulty");
                assertEquals(3 + d, a.rows, "eye count follows difficulty");
                assertTrue(a.par >= Math.round(r.runePathMin * a.cols) && a.par <= Math.round(r.runePathMax * a.cols),
                        "par within target range: " + a.par);
                int eyes = 0;
                for (int cell : a.grid) {
                    check(cell != 0, "maze cells are corridors, not holes");
                    if (cell >= 4 && cell < Trial.ICE) eyes++;
                }
                assertEquals(3 + d, eyes, "every eye is placed once");

                solve(a, r);
                check(a.quality(r) == r.caps[d], "clean carve run reaches difficulty cap");
                solve(b, r);

                Trial hammer = trial("forge", d, seed, r);
                for (int i = 0; i < 10; i++) {
                    int ms = hammer.time + 200;
                    while (Math.abs(hammer.swing(ms, r)) > 0.01) {
                        ms++;
                    }
                    check(hammer.accept(0, ms, r), "hammer strike accepted");
                }
                check(hammer.done && hammer.quality(r) == r.caps[d], "10 clean strikes reach cap");
                assertFalse(hammer.accept(0, hammer.time + 400, r), "done trial rejects extra input");

                Trial polish = trial("polish", d, seed, r);
                int[] kinds = {com.morrow.glorymod.polish.Blemishes.OXIDE, com.morrow.glorymod.polish.Blemishes.DENT,
                        com.morrow.glorymod.polish.Blemishes.SCRATCH};
                polish.initPolish(0, kinds);
                int pms = 200;
                for (int i = 0; i < kinds.length; i++) {
                    for (int tool : com.morrow.glorymod.polish.PolishTools.requiredSteps(kinds[i])) {
                        pms += 120;
                        check(polish.acceptPolish(tool, i, pms, r), "polish tool step accepted");
                    }
                }
                check(polish.polishPhase == 1, "after spots fixed goes to oiling");
                pms += 120;
                check(polish.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL, -1, pms, r), "oil stroke accepted");
                check(polish.polishPhase == 1, "brush stroke alone does not advance oiling");
                pms += 120;
                check(polish.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL, -2, pms, r), "oil completion advances to wiping");
                check(polish.polishPhase == 2, "wiping phase");
                pms += 120;
                check(polish.acceptPolish(com.morrow.glorymod.polish.PolishTools.CLOTH, -1, pms, r), "cloth stroke accepted");
                pms += 120;
                check(polish.acceptPolish(com.morrow.glorymod.polish.PolishTools.CLOTH, -3, pms, r), "cloth completion finishes");
                check(polish.done && polish.quality(r) >= r.polishQualityMin && polish.quality(r) <= 1f,
                        "clean polish completes with seeded random quality in range");
                assertFalse(polish.acceptPolish(com.morrow.glorymod.polish.PolishTools.COARSE, 0, pms + 200, r),
                        "done polish rejects extra input");
            }
        }
    }

    @Test
    void polishMistakesDoNotPenalizeAndQualityIsSeededGaussian() {
        Rules r = new Rules();
        Trial p = trial("polish", 1, 7, r);
        p.initPolish(0, new int[]{com.morrow.glorymod.polish.Blemishes.OXIDE});
        check(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.PLANISH, 0, 200, r), "wrong tool accepted as feedback");
        check(p.errors == 0 && p.pStage[0] == 0, "wrong tool does not progress and is not counted as error");
        check(!p.lastStepValid, "wrong tool is not a valid step (no material consumed)");
        check(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL, -1, 400, r), "oil before clean rejected as feedback");
        check(p.errors == 0 && p.polishPhase == 0, "oil blocked until spots clean");
        check(!p.lastStepValid, "wrong phase is not a valid step");
        int ms = 600;
        for (int tool : com.morrow.glorymod.polish.PolishTools.requiredSteps(com.morrow.glorymod.polish.Blemishes.OXIDE)) {
            check(p.acceptPolish(tool, 0, ms, r), "correct tool accepted");
            check(p.lastStepValid, "correct step is valid");
            ms += 120;
        }
        check(p.polishPhase == 1, "spot cleaned");
        check(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL, -2, ms, r), "oil completion accepted");
        ms += 120;
        check(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.CLOTH, -3, ms, r), "cloth completion accepted");
        check(p.done, "polish finishes");
        float q = p.quality(r);
        check(q >= r.polishQualityMin && q <= 1f, "quality in range: " + q);
        // 同种子确定性：重复生成/查询结果一致
        Trial again = trial("polish", 1, 7, r);
        again.initPolish(0, new int[]{com.morrow.glorymod.polish.Blemishes.OXIDE});
        check(Math.abs(again.polishQuality(r) - q) < 1e-6f, "same seed -> same random quality");
        // 抛光粉（charm=1）抬高分布均值：同种子不降低品质，多次种子平均更高
        Trial plain = trial("polish", 1, 12345, r);
        plain.initPolish(1, new int[0], 0);
        Trial powder = trial("polish", 1, 12345, r);
        powder.initPolish(1, new int[0], 1);
        check(powder.polishQuality(r) >= plain.polishQuality(r), "powder never lowers same-seed quality");
        double sum0 = 0, sum1 = 0;
        int n = 64;
        for (int i = 0; i < n; i++) {
            Trial a = trial("polish", 1, 1000 + i, r);
            a.initPolish(1, new int[0], 0);
            Trial b = trial("polish", 1, 1000 + i, r);
            b.initPolish(1, new int[0], 1);
            sum0 += a.polishQuality(r);
            sum1 += b.polishQuality(r);
        }
        check(sum1 / n > sum0 / n + 0.05, "powder raises average quality: " + (sum0 / n) + " -> " + (sum1 / n));
        // 提升打磨（mode=1）没有修瑕疵步骤，直接从上油开始；品质同样随机（不再固定为 1）
        Trial up = trial("polish", 1, 9, r);
        up.initPolish(1, new int[0]);
        check(up.polishPhase == 1 && up.pKind.length == 0 && up.polishSpotsLeft() == 0, "improve polish starts at oiling");
        float upQ = up.quality(r);
        check(upQ >= r.polishQualityMin && upQ <= 1f, "improve mode uses random quality too: " + upQ);
        check(up.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL, -2, 200, r) && up.polishPhase == 2, "improve oil advance");
        check(up.lastStepValid, "oil completion consumes and advances");
        check(up.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL, -1, 250, r), "wrong tool in improve is ignored without error");
        check(up.errors == 0 && up.polishPhase == 2 && !up.lastStepValid, "improve wrong tool: no error, no consumption");
        check(up.acceptPolish(com.morrow.glorymod.polish.PolishTools.CLOTH, -3, 350, r) && up.done, "improve cloth finishes");

        Trial wrong = trial("rune", 2, 12, r);
        int before = wrong.position;
        int wallDir = -1;
        for (int d = 0; d < 4 && wallDir < 0; d++) {
            int dc = d == 1 ? 1 : d == 3 ? -1 : 0, dr = d == 0 ? -1 : d == 2 ? 1 : 0;
            int c = before % wrong.cols + dc, rw = before / wrong.cols + dr;
            if (c < 0 || rw < 0 || c >= wrong.cols || rw >= wrong.cols || wrong.grid[rw * wrong.cols + c] == 0) wallDir = d;
        }
        check(wallDir >= 0, "start cell has at least one blocked direction");
        move(wrong, wallDir, r);
        check(wrong.errors == 1 && wrong.position == before, "wall bump counts error and keeps position");
    }

    @Test
    void runeUndoPopsBackAndOldTrailCannotBeReentered() {
        Rules r = new Rules();
        // 3×3 全通：0=起点，8=终点
        Trial t = board(2, r, 3, 0, new int[]{2, 1, 1, 1, 1, 1, 1, 1, 3});
        move(t, 1, r); // 0 -> 1
        move(t, 1, r); // 1 -> 2
        move(t, 2, r); // 2 -> 5
        move(t, 3, r); // 5 -> 4
        assertEquals(4, t.position, "walked around the loop");
        check(t.errors == 0, "no error so far");
        move(t, 0, r); // 4 -> 1：旧痕且不是上一步（上一步是 5）→ 刻歪
        check(t.errors == 1 && t.position == 4, "old trail (not the previous step) is rejected with an error");
        move(t, 1, r); // 4 -> 5：上一步 → 回刀撤销
        check(t.errors == 1 && t.position == 5 && t.trailLen == 4, "stepping back to the previous cell pops the last step");
        move(t, 3, r); // 5 -> 4：刚被撤销的格子可以重新进入，不再算旧痕
        check(t.errors == 1 && t.position == 4 && t.trailLen == 5, "undone cell can be entered again without error");
    }

    @Test
    void runeEyesMustBeLitInOrderAndBeforeGoal() {
        Rules r = new Rules();
        // 3×3：0=起点，1=符眼1，2=符眼2，5=终点，其余走道
        Trial t = board(0, r, 3, 2, new int[]{2, 4, 5, 1, 1, 3, 1, 1, 1});
        move(t, 2, r); // 0 -> 3
        move(t, 1, r); // 3 -> 4
        move(t, 1, r); // 4 -> 5（终点）：符眼未点全 → 刻歪、不进格
        check(t.errors == 1 && t.position == 4 && !t.done, "goal is blocked until every eye is lit");
        move(t, 0, r); // 4 -> 1：符眼1 按序点亮
        check(t.errors == 1 && t.position == 1 && t.next == 1, "first eye lights in order");
        move(t, 1, r); // 1 -> 2：符眼2 点亮
        check(t.next == 2, "second eye lights in order");
        move(t, 2, r); // 2 -> 5：点全后收笔
        check(t.done && t.errors == 1, "goal completes the carve once all eyes are lit");

        // 3×3：起点(0)、走道(1)、符眼2(2) 相邻；未点符眼1 就踩符眼2 → 刻歪
        Trial outOfOrder = board(0, r, 3, 2, new int[]{2, 1, 5, 1, 1, 1, 1, 1, 4});
        move(outOfOrder, 1, r); // 0 -> 1
        move(outOfOrder, 1, r); // 1 -> 2：符眼2 未轮到
        check(outOfOrder.errors == 1 && outOfOrder.position == 1 && outOfOrder.next == 0,
                "eye entered out of order is a miss and does not move");
    }

    @Test
    void runeLitEyeStaysPassableAfterUndo() {
        Rules r = new Rules();
        // 2×2：0=起点，1=符眼1，2=走道，3=终点；rows=1
        Trial t = board(2, r, 2, 1, new int[]{2, 4, 1, 3});
        move(t, 1, r); // 0 -> 1：点亮符眼 1
        check(t.next == 1 && t.errors == 0, "eye 1 lit");
        move(t, 3, r); // 1 -> 0：回刀
        check(t.position == 0 && t.trailLen == 1 && t.next == 1, "undo keeps the lit eye");
        move(t, 1, r); // 0 -> 1：再次进入已点亮的符眼应被允许
        check(t.errors == 0 && t.position == 1 && t.next == 1,
                "lit eye can be crossed again without error: " + t.feedback);
        move(t, 2, r); // 1 -> 3：收笔
        check(t.done && t.errors == 0, "goal completes after crossing the lit eye again");
    }

    /** 只按墙通行（忽略传送阵）的入口→出口最短路步数。 */
    private static int plainDistance(int[] walls, int n, int start, int goal) {
        int[] dist = new int[n * n];
        Arrays.fill(dist, -1);
        int[] q = new int[n * n];
        int qh = 0, qt = 0;
        q[qt++] = start;
        dist[start] = 0;
        int[] dx = {0, 1, 0, -1}, dy = {-1, 0, 1, 0};
        while (qh < qt) {
            int cur = q[qh++];
            if (cur == goal) return dist[cur];
            int c = cur % n, rw = cur / n;
            for (int d = 0; d < 4; d++) {
                if ((walls[cur] & (1 << d)) != 0) continue;
                int nc = c + dx[d], nr = rw + dy[d];
                if (nc < 0 || nr < 0 || nc >= n || nr >= n) continue;
                int nb = nr * n + nc;
                if (dist[nb] != -1) continue;
                dist[nb] = dist[cur] + 1;
                q[qt++] = nb;
            }
        }
        return -1;
    }

    @Test
    void runeBoardInvariantsHoldAcrossSeeds() {
        Rules r = new Rules();
        int[] dx = {0, 1, 0, -1}, dy = {-1, 0, 1, 0};
        for (int d = 0; d < 3; d++) {
            int n = 9 + 2 * d, eyes = 3 + d;
            int minLen = Math.round(r.runePathMin * n), maxLen = Math.round(r.runePathMax * n);
            int seedsWithAllIceOnPath = 0, iceOnPathTotal = 0, iceTotal = 0, seeds = 120;
            for (int seed = 0; seed < seeds; seed++) {
                Trial t = trial("rune", d, seed, r);
                assertEquals(n, t.cols, "maze size follows difficulty");
                assertEquals(n * n, t.grid.length, "grid is n*n");
                check(t.walls != null && t.walls.length == n * n, "wall masks allocated");
                int start = -1, goal = -1, eyeCells = 0, iceCells = 0;
                for (int i = 0; i < t.grid.length; i++) {
                    int c = t.grid[i];
                    check(c != 0, "maze cells are corridors, not holes");
                    if (c == 2) start = i;
                    else if (c == 3) goal = i;
                    else if (c == Trial.ICE) iceCells++;
                    else if (c >= 4 && c < Trial.ICE) {
                        check(c - 4 < eyes, "eye index in range");
                        eyeCells++;
                    }
                }
                check(start >= 0 && goal >= 0 && start != goal, "single start and goal");
                assertEquals(eyes, eyeCells, "all eyes present");
                boolean iceAffix = "ice".equals(t.affix);
                assertEquals(r.runeIceCount[d] + (iceAffix ? 1 : 0), iceCells, "ice cells follow difficulty config + affix");
                assertEquals(r.runeFreeEyeOrder[d] || "free_order".equals(t.affix), t.freeEyeOrder,
                        "free eye order follows difficulty config + affix");
                if (r.runeAffixEnabled[d]) {
                    check(t.affix != null && !t.affix.isEmpty(), "enabled affix always rolls one");
                } else {
                    check(t.affix == null || t.affix.isEmpty(), "disabled affix stays empty");
                }
                int gateCells = 0;
                for (int i = 0; i < n * n; i++) {
                    int need = t.gateNeedAt(i);
                    if (need <= 0) continue;
                    gateCells++;
                    check(need >= 1 && need <= eyes, "gate requirement within eye count");
                    assertEquals(1, t.grid[i], "gate cells are ordinary corridor cells");
                }
                assertEquals(r.runeGateCount[d], gateCells, "gate count follows difficulty config");
                check(start % n == 0 && goal % n == n - 1, "entrance on left border and exit on right border");
                check((t.walls[start] & 8) == 0, "outer wall opened at entrance");
                check((t.walls[goal] & 2) == 0, "outer wall opened at exit");
                // 墙对称性 + 边界开口规则：两侧同墙；除入口西、出口东外边界全封死
                for (int c = 0; c < n; c++) {
                    for (int row = 0; row < n; row++) {
                        int cell = row * n + c;
                        int w = t.walls[cell];
                        for (int dir = 0; dir < 4; dir++) {
                            int nc = c + dx[dir], nr = row + dy[dir];
                            boolean has = (w & (1 << dir)) != 0;
                            if (nc < 0 || nr < 0 || nc >= n || nr >= n) {
                                boolean opening = (cell == start && dir == 3) || (cell == goal && dir == 1);
                                assertEquals(!opening, has, "outer wall matches opening rules at cell " + cell);
                            } else {
                                int nb = nr * n + nc;
                                boolean back = (t.walls[nb] & (1 << ((dir + 2) & 3))) != 0;
                                assertEquals(has, back, "wall symmetry between " + cell + " and " + nb);
                            }
                        }
                    }
                }
                // 连通性：按墙通行从入口 BFS 能走到所有格
                boolean[] reach = new boolean[n * n];
                int[] q = new int[n * n];
                int qh = 0, qt = 0;
                q[qt++] = start;
                reach[start] = true;
                while (qh < qt) {
                    int cur = q[qh++];
                    int cx = cur % n, cy = cur / n;
                    for (int dir = 0; dir < 4; dir++) {
                        if ((t.walls[cur] & (1 << dir)) != 0) continue;
                        int nx = cx + dx[dir], ny = cy + dy[dir];
                        if (nx < 0 || ny < 0 || nx >= n || ny >= n) continue;
                        int nb = ny * n + nx;
                        if (!reach[nb]) {
                            reach[nb] = true;
                            q[qt++] = nb;
                        }
                    }
                }
                assertEquals(n * n, qt, "every cell reachable from entrance");

                // 传送阵（docs/67）：对数、端点位置、单向/锁定配置
                int wantPairs = r.runePortalPairs[d];
                assertEquals(wantPairs, t.portalCount(), "portal pair count follows difficulty");
                check(t.portalOneWay != null && t.portalOneWay.length == wantPairs, "one-way flags match pair count");
                assertEquals(r.runePortalLock[d] || "portal_lock".equals(t.affix), t.portalLock, "lock flag follows difficulty + affix");
                for (int p = 0; p < wantPairs; p++) {
                    int pa = t.portals[p * 2], pb = t.portals[p * 2 + 1];
                    check(pa >= 0 && pa < n * n && pb >= 0 && pb < n * n && pa != pb, "portal endpoints in range and distinct");
                    assertEquals(1, t.grid[pa], "portal A sits on an open corridor cell");
                    assertEquals(1, t.grid[pb], "portal B sits on an open corridor cell");
                    for (int q2 = 0; q2 < p; q2++) {
                        check(pa != t.portals[q2 * 2] && pa != t.portals[q2 * 2 + 1]
                                && pb != t.portals[q2 * 2] && pb != t.portals[q2 * 2 + 1], "portal endpoints never overlap");
                    }
                }

                // 解路径：简单、正交（或恰好一次主传送跳跃）、不穿墙、按编号顺序过符眼，par 在目标区间
                int[] path = t.solution;
                check(path != null && path.length == t.par + 1, "solution length matches par");
                check(path[0] == start && path[path.length - 1] == goal, "solution spans start..goal");
                boolean[] used = new boolean[n * n];
                int seenEyes = 0, jumps = 0, jumpPos = -1, gatesOnPath = 0, iceOnPath = 0;
                for (int i = 0; i < path.length; i++) {
                    int cell = path[i];
                    check(cell >= 0 && cell < n * n && !used[cell], "solution is a simple path");
                    used[cell] = true;
                    int gateNeed = t.gateNeedAt(cell);
                    if (gateNeed > 0) {
                        gatesOnPath++;
                        check(seenEyes >= gateNeed, "a gate on the witness path is already unlocked when reached");
                    }
                    if (t.grid[cell] == Trial.ICE) iceOnPath++;
                    if (i > 0) {
                        int a = path[i - 1];
                        int ac = a % n, ar = a / n, cc = cell % n, cr = cell / n;
                        int dist = Math.abs(cc - ac) + Math.abs(cr - ar);
                        if (dist == 1) {
                            int dir = cr < ar ? 0 : cr > ar ? 2 : cc > ac ? 1 : 3;
                            check((t.walls[a] & (1 << dir)) == 0, "solution does not cross walls");
                        } else {
                            jumps++;
                            jumpPos = i - 1;
                            check(wantPairs >= 1 && a == t.portals[0] && cell == t.portals[1],
                                    "only the main portal pair may jump the witness path");
                        }
                    }
                    if (t.grid[cell] >= 4 && t.grid[cell] < Trial.ICE) {
                        assertEquals(4 + seenEyes, t.grid[cell], "eyes appear in numbering order along the solution");
                        seenEyes++;
                    }
                }
                assertEquals(eyes, seenEyes, "solution passes every eye");
                assertEquals(gateCells, gatesOnPath, "docs/72: every gate sits on the witness route");
                iceTotal += iceCells;
                iceOnPathTotal += iceOnPath;
                if (d > 0 && iceCells > 0 && iceOnPath == iceCells) seedsWithAllIceOnPath++;
                if (r.runePortalOptional[d]) {
                    check(jumps == 0, "optional portal stays off the witness path");
                    for (int p = 0; p < wantPairs; p++) {
                        check(!used[t.portals[p * 2]] && !used[t.portals[p * 2 + 1]], "optional portal cells are not carved by the witness path");
                    }
                } else {
                    check(jumps == 1, "required portal is used exactly once by the witness path");
                    int plain = plainDistance(t.walls, n, start, goal);
                    int skip = plain - t.par;
                    check(skip >= r.runePortalMinSkip && skip <= r.runePortalMaxSkip,
                            "required portal skips within [minSkip,maxSkip]: " + plain + " -> " + t.par);
                    for (int e = 0; e < 2; e++) check(used[t.portals[e]], "main portal cells are carved along the solution");
                    if (wantPairs >= 2) {
                        check(!t.portalOneWay[0] && t.portalOneWay[1], "second pair is one-way");
                        check(!used[t.portals[2]] && !used[t.portals[3]], "decoy pair stays off the witness path");
                        int decoyIn = t.portals[2];
                        boolean touches = false;
                        int dxx = decoyIn % n, dyy = decoyIn / n;
                        for (int dir = 0; dir < 4 && !touches; dir++) {
                            if ((t.walls[decoyIn] & (1 << dir)) != 0) continue;
                            int nx = dxx + dx[dir], ny = dyy + dy[dir];
                            if (nx < 0 || ny < 0 || nx >= n || ny >= n) continue;
                            if (used[ny * n + nx]) touches = true;
                        }
                        check(touches, "docs/72: decoy entry C sits right beside the witness path");
                    } else {
                        check(!t.portalOneWay[0], "main portal pair is two-way");
                    }
                    if (t.portalLock) {
                        for (int i = 0; i < path.length; i++) {
                            if (t.grid[path[i]] >= 4 && t.grid[path[i]] < Trial.ICE) check(i < jumpPos, "locked portal is entered only after every eye is lit");
                        }
                    }
                }
                check(t.par >= minLen && t.par <= maxLen, "par in target range [" + minLen + "," + maxLen + "]: " + t.par);
            }
            if (d > 0) {
                check(iceTotal > 0 && iceOnPathTotal * 10 >= iceTotal * 7,
                        "docs/72: most ice cells sit on the witness route (" + iceOnPathTotal + "/" + iceTotal + ")");
                check(seedsWithAllIceOnPath * 10 >= seeds * 8,
                        "docs/72: at least 80% of runs have all ice on the witness route (" + seedsWithAllIceOnPath + "/" + seeds + ")");
            }
        }
    }

    @Test
    void runeMazeSizeAndEyesFollowRulesConfig() {
        Rules r = new Rules();
        r.runeMazeBase = 7; r.runeMazeStep = 1; r.runeEyesBase = 2; r.runeEyesStep = 1;
        for (int d = 0; d < 3; d++) {
            int n = 7 + d, eyes = 2 + d;
            int minLen = Math.round(r.runePathMin * n), maxLen = Math.round(r.runePathMax * n);
            for (int seed = 0; seed < 24; seed++) {
                Trial t = trial("rune", d, seed, r);
                assertEquals(n, t.cols, "configured maze size");
                assertEquals(eyes, t.rows, "configured eye count");
                assertEquals(r.runePortalPairs[d], t.portalCount(), "portal pairs still follow difficulty");
                check(t.par >= minLen && t.par <= maxLen, "par follows configured size: " + t.par);
                solve(t, r);
                check(t.quality(r) == r.caps[d], "clean run reaches difficulty cap");
            }
        }
    }

    @Test
    void runePortalTeleportsBothWaysAndCountsTwoSteps() {
        Rules r = new Rules();
        int[] g = {2, 1, 1, 1, 1, 1, 1, 1, 3}; // 3×3，0=起点，8=终点
        Trial t = board(2, r, 3, 0, g);
        t.portals = new int[]{1, 7};
        t.portalOneWay = new boolean[]{false};
        move(t, 1, r); // 0 -> 1（A）立刻传到 7
        check(t.position == 7 && t.trailLen == 3 && t.steps == 2 && t.errors == 0,
                "stepping on A teleports to B, carves both ends and costs two steps");
        move(t, 1, r); // 7 -> 8 出口
        check(t.done && t.steps == 3 && t.trailLen == 4, "walk from landing cell to goal");

        Trial back = board(2, r, 3, 0, g);
        back.portals = new int[]{1, 7};
        back.portalOneWay = new boolean[]{false};
        move(back, 2, r); // 0 -> 3
        move(back, 1, r); // 3 -> 4
        move(back, 2, r); // 4 -> 7（B）反向传回 1
        check(back.position == 1 && back.steps == 4 && back.trailLen == 5 && back.errors == 0,
                "stepping on B of a two-way pair teleports back to A");
    }

    @Test
    void runePortalOneWayOnlyFiresFromA() {
        Rules r = new Rules();
        int[] g = {2, 1, 1, 1, 1, 1, 1, 1, 3};
        Trial t = board(2, r, 3, 0, g);
        t.portals = new int[]{1, 7};
        t.portalOneWay = new boolean[]{true};
        move(t, 2, r); // 0 -> 3
        move(t, 1, r); // 3 -> 4
        move(t, 2, r); // 4 -> 7（B 端，单向不传）
        check(t.position == 7 && t.steps == 3 && t.trailLen == 4 && t.errors == 0,
                "B end of a one-way portal behaves as plain floor");

        Trial f = board(2, r, 3, 0, g);
        f.portals = new int[]{1, 7};
        f.portalOneWay = new boolean[]{true};
        move(f, 1, r); // 0 -> 1（A 端）→ 7
        check(f.position == 7 && f.steps == 2 && f.trailLen == 3 && !f.done, "A end of a one-way portal teleports to B");
    }

    @Test
    void runePortalLockWaitsForAllEyes() {
        Rules r = new Rules();
        int[] g = {2, 1, 1, 1, 4, 1, 1, 1, 3}; // 3×3：4=符眼1，2/6=传送阵，8=终点
        Trial t = board(2, r, 3, 1, g);
        t.portals = new int[]{2, 6};
        t.portalOneWay = new boolean[]{false};
        t.portalLock = true;
        move(t, 1, r); // 0 -> 1
        move(t, 1, r); // 1 -> 2（A）：符眼未亮 → 不传送
        check(t.position == 2 && t.next == 0 && t.errors == 0 && t.trailLen == 3 && t.steps == 2,
                "locked portal behaves as plain floor");
        check(t.feedback.contains("未激活"), "locked feedback explains the lock: " + t.feedback);

        Trial u = board(2, r, 3, 1, g);
        u.portals = new int[]{2, 6};
        u.portalOneWay = new boolean[]{false};
        u.portalLock = true;
        move(u, 2, r); // 0 -> 3
        move(u, 1, r); // 3 -> 4（符眼1）
        check(u.next == 1 && u.errors == 0, "eye lit");
        move(u, 1, r); // 4 -> 5
        move(u, 0, r); // 5 -> 2（A）：符眼已全亮 → 传送到 6
        check(u.position == 6 && u.errors == 0 && u.steps == 5 && u.trailLen == 6,
                "portal activates once every eye is lit");
    }

    @Test
    void runePortalUndoWithKeyRetractsTeleport() {
        Rules r = new Rules();
        int[] g = {2, 1, 1, 1, 1, 1, 1, 1, 3};
        Trial t = board(2, r, 3, 0, g);
        t.portals = new int[]{1, 7};
        t.portalOneWay = new boolean[]{false};
        move(t, 1, r); // 0 -> 1 → 7
        check(t.position == 7 && t.steps == 2 && t.trailLen == 3, "teleported");
        check(t.accept(Trial.KEY_UNDO, t.time + 150, r), "undo key accepted");
        check(t.position == 0 && t.trailLen == 1 && t.steps == 3 && t.errors == 0,
                "undo retracts both ends of the teleport");
        move(t, 1, r); // 0 -> 1：撤回后传送阵恢复可用 → 再次传到 7
        check(t.position == 7 && t.steps == 5 && t.trailLen == 3 && t.errors == 0,
                "portal is usable again after the teleport is undone");
        Trial fresh = board(2, r, 3, 0, g);
        check(fresh.accept(Trial.KEY_UNDO, 100, r), "undo at the start is accepted as a no-op");
        check(fresh.position == 0 && fresh.trailLen == 1 && fresh.steps == 0 && fresh.errors == 0
                && fresh.feedback.contains("没有可撤回"), "undo at the start only gives feedback and changes nothing");
    }

    @Test
    void runePortalDestinationAlreadyCarvedDoesNotFire() {
        Rules r = new Rules();
        // 4×4：0=起点，15=终点，A=2，B=9（单向 A→B）
        int[] g = new int[16];
        Arrays.fill(g, 1);
        g[0] = 2;
        g[15] = 3;
        Trial t = board(2, r, 4, 0, g);
        t.portals = new int[]{2, 9};
        t.portalOneWay = new boolean[]{true};
        move(t, 2, r); // 0 -> 4
        move(t, 2, r); // 4 -> 8
        move(t, 1, r); // 8 -> 9（B 端不传）
        check(t.position == 9 && t.errors == 0, "walked onto B without teleport");
        move(t, 0, r); // 9 -> 5
        move(t, 1, r); // 5 -> 6
        move(t, 0, r); // 6 -> 2（A 端；落点 9 已是旧痕 → 不发动）
        check(t.position == 2 && t.errors == 0 && t.feedback.contains("失效"),
                "no teleport when the landing cell is already carved: " + t.feedback);
        check(t.steps == 6 && t.trailLen == 7, "inert portal still counts as one normal step");
    }

    @Test
    void runeInputGuardsAndQualityFloor() {
        Rules r = new Rules();
        Trial t = board(2, r, 2, 1, new int[]{2, 4, 1, 3});
        assertFalse(t.accept(-1, 100, r), "negative direction key rejected");
        assertFalse(t.accept(5, 100, r), "out-of-range direction key rejected");
        check(t.accept(Trial.KEY_UNDO, 100, r), "undo key at the start is a harmless no-op");
        assertEquals(0, t.steps, "rejected keys and start undo do not count as steps");
        check(t.accept(1, 100, r), "first step accepted");
        check(t.accept(3, 250, r), "undo accepted at valid time gap");
        int stepsBefore = t.steps, posBefore = t.position;
        assertFalse(t.accept(1, 260, r), "step faster than minStepMs rejected");
        assertEquals(stepsBefore, t.steps, "too-fast step has no effect");
        assertEquals(posBefore, t.position, "too-fast step keeps position");
        assertFalse(t.accept(1, 200, r), "time going backwards rejected");
        check(t.accept(1, 300, r), "normal step after cooldown");
        check(t.accept(2, 450, r) && t.done, "goal finishes");
        assertFalse(t.accept(3, 600, r), "input after completion is rejected");

        Trial bump = board(0, r, 2, 0, new int[]{2, 1, 1, 3});
        for (int i = 0; i < 30; i++) {
            check(bump.accept(0, 100 + i * 50, r), "boundary bump accepted");
        }
        assertEquals(r.floor, bump.quality(r), 1e-6, "excess errors clamp to floor");

        // 旧版存档残留的试炼没有 cols/trail（或数据不完整）：拒绝输入而不是除零/越界崩溃
        Trial legacy = trial("rune", 0, 1, r);
        legacy.cols = 0;
        legacy.trail = new int[0];
        assertFalse(legacy.accept(0, 100, r), "incomplete legacy rune trial is rejected safely");
    }

    @Test
    void runeQualityUsesErrorsAndStepSlack() {
        Rules r = new Rules();
        // 2×2 全通：0=起点，1/2=走道，3=终点；par=3
        int[] g = {2, 1, 1, 3};

        Trial clean = board(2, r, 2, 0, g);
        move(clean, 1, r); // 0 -> 1
        move(clean, 3, r); // 1 -> 0（回刀）
        move(clean, 1, r); // 0 -> 1
        move(clean, 2, r); // 1 -> 3 收笔：steps=4，多一步 → 扣 (1/3)×slowPenalty
        check(clean.done && clean.errors == 0 && clean.steps == 4, "finished with one extra stroke step");
        assertEquals(1f - r.slowPenalty / 3f, clean.quality(r), 1e-4, "extra step beyond slack costs slowPenalty pro rata");

        Trial bump = board(2, r, 2, 0, g);
        move(bump, 0, r); // 出界：刻歪一次（计一步），但随后仍按 par 走完
        check(bump.errors == 1 && bump.position == 0, "boundary bump counts as error");
        move(bump, 1, r); // 0 -> 1
        move(bump, 2, r); // 1 -> 3
        check(bump.done && bump.errors == 1 && bump.steps == 3, "finished at par with one error");
        assertEquals(1f - r.wallPenalty, bump.quality(r), 1e-4, "one error lowers quality by wallPenalty");
    }

    @Test
    void gemHasNoMazeTrialButRuneKeepsIt() {
        Rules r = new Rules();
        Trial gem = new Trial("gem", "blade", "minecraft:quartz", 0, 0, 0, 7L, 1, 1, false, r);
        assertNull(gem.grid, "gem no longer builds a carve board");
        assertFalse(gem.accept(0, 100, r), "gem rejects carve movement input");
        Trial rune = new Trial("rune", "blade", "", 0, 0, 0, 7L, 10, 1, false, r);
        assertTrue(rune.grid != null && rune.grid.length == rune.cols * rune.cols, "rune builds its maze grid");
        assertTrue(rune.walls != null && rune.walls.length == rune.cols * rune.cols, "rune builds wall masks");
    }

    @Test
    void powerCombinesIntegrityAndPolishBonus() {
        Rules rules = Rules.get();
        assertEquals(1.0, PartState.powerOf(Finish.NEW, null), 1e-6);

        Finish worn = Finish.NEW.update(0.5f, 1, true, true);
        assertEquals(Math.pow(0.5, rules.integrityExponent), PartState.powerOf(worn, null), 1e-6);

        // docs/54-A：打磨改为四方向独立加成（锋锐→攻击、致密→耐久、迅捷→攻速、轻化→重量），
        // 能力倍率 = 完整度^exp × (1+对应方向加成)
        PolishState ps = new PolishState(0.12f, 0.06f, 0.03f, 0.05f, 2, 4, 4, true);
        assertEquals(1.0 + 0.12, PartState.powerOf(Finish.NEW, ps), 1e-6);
        assertEquals(Math.pow(0.5, rules.integrityExponent) * 1.12, PartState.powerOf(worn, ps), 1e-6);
        // docs/54：耐久不随完整度下降（修复不再越修越脆），仅受致密方向加成
        assertEquals(1.06, PartState.powerOf(Finish.NEW, ps, "durability"), 1e-6);
        assertEquals(1.06, PartState.powerOf(worn, ps, "durability"), 1e-6);
        assertEquals(1.03, PartState.powerOf(Finish.NEW, ps, "attackSpeed"), 1e-6);
        PartState withPolish = new PartState("blade", "blade",
                ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_blade"), "cube", 1000,
                List.of(), List.of(), TransformData.IDENTITY, false).withPolish(ps);
        assertEquals(0.95, withPolish.weightPolishFactor(), 1e-6);
        assertEquals(1.0, withPolish.integrityPower() * withPolish.polishFactor("attack") - 0.12, 1e-6);

        // 减重属性影响重量：lightness 由 Finish 提供
        Finish light = new Finish(1f, 0, "风羽", "", 2, 0.3f, 0.9f, 22, true, true);
        assertEquals(0.3f, light.lightness(), 1e-6f);
    }

    @Test
    void singleStepScratchSpotCompletesImmediately() {
        Rules r = new Rules();
        Trial p = trial("polish", 0, 3, r);
        p.initPolish(0, new int[]{com.morrow.glorymod.polish.Blemishes.SCRATCH});
        assertEquals(1, p.polishRequiredSteps(0), "scratch needs exactly one fine step");
        assertEquals(1, p.polishSpotsLeft());
        assertTrue(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.FINE, 0, 200, r), "fine tool accepted");
        assertEquals(1, p.pStage[0]);
        assertTrue(p.polishSpotDone(0), "single-step spot is done once its only step is complete");
        assertEquals(0, p.polishSpotsLeft(), "no spot should remain visible/clickable after completion");
        assertEquals(1, p.polishPhase, "cleaning all spots moves straight to oiling");
    }

    @Test
    void runeUndoIsLimitedPerDifficulty() {
        Rules r = new Rules();
        // 3×3 全通：0=起点，8=终点；困难默认回刀 1 次
        int[] g = {2, 1, 1, 1, 1, 1, 1, 1, 3};
        Trial t = board(2, r, 3, 0, g);
        assertEquals(1, t.undosLeft(r), "extreme defaults to a single undo");
        move(t, 1, r); // 0 -> 1
        move(t, 3, r); // 1 -> 0：踩回上一步 = 回刀 #1（免费）
        check(t.position == 0 && t.trailLen == 1 && t.undosUsed == 1 && t.errors == 0, "first undo succeeds for free");
        assertEquals(0, t.undosLeft(r), "quota is used up");
        move(t, 1, r); // 0 -> 1
        move(t, 3, r); // 1 -> 0：超次回刀仍可退出，但记一次刻歪（不会把人困在死路里）
        check(t.position == 0 && t.trailLen == 1 && t.undosUsed == 2 && t.errors == 1 && t.feedback.contains("超次"),
                "step-back undo beyond the quota still works but counts as an error: " + t.feedback);
        move(t, 1, r); // 0 -> 1
        check(t.accept(Trial.KEY_UNDO, t.time + 150, r), "undo key accepted");
        check(t.position == 0 && t.trailLen == 1 && t.undosUsed == 3 && t.errors == 2 && t.feedback.contains("超次"),
                "undo key also works beyond the quota and adds one error");
        move(t, 1, r); // 0 -> 1
        move(t, 1, r); // 1 -> 2
        move(t, 2, r); // 2 -> 5
        move(t, 2, r); // 5 -> 8 终点
        check(t.done && t.errors == 2, "finishes normally after the quota is spent");

        Rules free = new Rules();
        free.runeUndos = new int[]{-1, -1, -1};
        Trial u = board(2, free, 3, 0, g);
        assertEquals(-1, u.undosLeft(free), "-1 means unlimited");
        for (int i = 0; i < 4; i++) {
            move(u, 1, free);
            move(u, 3, free);
        }
        check(u.position == 0 && u.errors == 0 && u.undosUsed == 4, "unlimited undos keep working");
    }

    @Test
    void runeFreeEyeOrderAllowsAnyOrder() {
        Rules r = new Rules();
        // 2×2：0=起点，1=符眼 idx1（值 5），2=符眼 idx0（值 4），3=终点
        Trial t = board(0, r, 2, 2, new int[]{2, 5, 4, 3});
        t.freeEyeOrder = true;
        t.eyeMask = 0;
        t.next = 0;
        move(t, 1, r); // 0 -> 1：先点亮编号 2 的符眼
        check(t.next == 1 && t.eyeMask == 2 && t.eyeLit(1) && !t.eyeLit(0) && t.errors == 0,
                "eye 2 can be lit before eye 1 in free-order mode");
        check(!t.eyeNext(0) && !t.eyeNext(1), "free-order mode has no 'next' eye");
        move(t, 2, r); // 1 -> 3：只点亮 1 个符眼，终点拒绝
        check(t.errors == 1 && t.position == 1 && !t.done, "goal still waits for every eye");
        move(t, 3, r); // 1 -> 0：回刀
        check(t.position == 0 && t.eyeMask == 2, "undo keeps the lit eye");
        move(t, 2, r); // 0 -> 2：再点亮编号 1 的符眼
        check(t.next == 2 && t.eyeMask == 3 && t.eyesDone() && t.errors == 1, "both eyes lit out of order");
        move(t, 1, r); // 2 -> 3 终点
        check(t.done && t.errors == 1, "goal completes once all eyes are lit regardless of order");
    }

    @Test
    void runeIceSlidesUntilBlockedAndCountsEveryCell() {
        Rules r = new Rules();
        // 4×4：row0 = 起点, 冰, 冰, 冰；row1 = 走道, 符眼0, 走道, 终点；其余走道
        int[] g = {2, Trial.ICE, Trial.ICE, Trial.ICE,
                1, 4, 1, 3,
                1, 1, 1, 1,
                1, 1, 1, 1};
        Trial t = board(0, r, 4, 1, g);
        move(t, 1, r); // 0 -> 1(冰) 滑到 2(冰) 滑到 3(冰)，东边出界停住
        check(t.position == 3 && t.steps == 3 && t.trailLen == 4 && t.errors == 0,
                "ice slides until the next cell is blocked: pos=" + t.position + " steps=" + t.steps);
        check(t.feedback.contains("冰面滑行"), "slide feedback: " + t.feedback);
        check(t.trail[0] == 0 && t.trail[1] == 1 && t.trail[2] == 2 && t.trail[3] == 3,
                "every slid cell is carved into the trail");
        move(t, 3, r); // 3 -> 2：踩回上一步回刀，只弹出一格
        check(t.position == 2 && t.trailLen == 3 && t.undosUsed == 1, "undo pops one slid cell at a time");

        // 3×3：row0 = 起点, 冰, 符眼；其余走道，8=终点 —— 冰面在符眼前停住
        int[] h = {2, Trial.ICE, 4,
                1, 1, 1,
                1, 1, 3};
        Trial s = board(0, r, 3, 1, h);
        move(s, 1, r); // 0 -> 1(冰)；下一格 2 是符眼 → 停在冰上，不点亮
        check(s.position == 1 && s.steps == 1 && s.trailLen == 2 && s.next == 0 && s.errors == 0,
                "ice stops on itself before an eye cell");
        check(s.feedback.contains("无法滑动"), "blocked slide feedback: " + s.feedback);
    }

    @Test
    void runeGateBlocksUntilEnoughEyesLit() {
        Rules r = new Rules();
        // 3×3：0=起点，3=符眼0，8=终点；1 号格是需 1 个符眼的封印格
        int[] g = {2, 1, 1, 4, 1, 1, 1, 1, 3};
        Trial t = board(0, r, 3, 1, g);
        t.gateNeed = new int[]{0, 1, 0, 0, 0, 0, 0, 0, 0};
        check(t.gateClosed(1), "gate is closed before any eye is lit");
        move(t, 1, r); // 0 -> 1：封印未解 → 刻歪、原地不动
        check(t.errors == 1 && t.position == 0 && t.feedback.contains("封印"), "closed gate rejects entry: " + t.feedback);
        move(t, 2, r); // 0 -> 3：点亮符眼0
        check(t.next == 1 && !t.gateClosed(1), "gate opens after enough eyes are lit");
        move(t, 1, r); // 3 -> 4
        move(t, 0, r); // 4 -> 1：封印已解，可正常进入
        check(t.errors == 1 && t.position == 1 && t.steps == 4, "open gate is walkable like a normal corridor");

        // 需要 2 个符眼才开的封印：点亮 1 个时仍关闭
        Trial two = board(1, r, 3, 2, new int[]{2, 1, 1, 4, 1, 5, 1, 1, 3});
        two.gateNeed = new int[]{0, 0, 2, 0, 0, 0, 0, 0, 0};
        move(two, 1, r); // 0 -> 1（gate need 2 at cell 2）
        move(two, 1, r); // 1 -> 2：仅点亮 1 个符眼，封印未解
        check(two.errors == 1 && two.position == 1 && two.next == 0, "gate needing 2 eyes stays closed after 1 eye");
    }

    @Test
    void runeAffixRollsDeterministicallyAndForcesEffects() {
        Rules r = new Rules();
        // 默认仅极限开启词缀；同 seed 结果一致且词缀分布在多条上（不是恒定一条）
        java.util.Set<String> seen = new java.util.HashSet<>();
        java.util.Set<String> allowed = java.util.Set.of("no_undo", "ice", "tight_steps");
        for (int seed = 0; seed < 64; seed++) {
            Trial a = trial("rune", 2, seed, r);
            Trial b = trial("rune", 2, seed, r);
            assertEquals(a.affix, b.affix, "same seed -> same affix");
            check(allowed.contains(a.affix), "default extreme pool skips redundant affixes: " + a.affix);
            seen.add(a.affix);
        }
        check(seen.size() >= 2, "affix roll is not stuck on one value: " + seen);
        check(!seen.contains("mist"), "mist stays out of the default pool (fog exploration hurts step score)");
        check(trial("rune", 1, 5, r).affix.isEmpty(), "hard has no affix by default");

        // 用只含一个词缀的池强制验证每条效果（困难：free_order/portal_lock/no_undo 都未启用）
        String[] all = {"mist", "no_undo", "free_order", "ice", "portal_lock", "tight_steps"};
        for (String affix : all) {
            Rules x = new Rules();
            x.runeAffixEnabled = new boolean[]{true, true, true};
            x.runeAffixPool = affix;
            Trial t = trial("rune", 1, 11, x);
            assertEquals(affix, t.affix, "forced pool yields the affix");
            assertEquals(Trial.affixName(affix).isEmpty(), false, "affix has a display name");
            int ice = 0;
            for (int cell : t.grid) if (cell == Trial.ICE) ice++;
            switch (affix) {
                case "no_undo" -> {
                    assertEquals(0, t.undoLimit(x), "no_undo removes free undos");
                    assertEquals(0, t.undosLeft(x), "no_undo leaves zero free undos");
                }
                case "free_order" -> check(t.freeEyeOrder, "free_order enables free eye order");
                case "ice" -> assertEquals(x.runeIceCount[1] + 1, ice, "ice affix adds one ice cell");
                case "portal_lock" -> check(t.portalLock, "portal_lock locks the portal until all eyes are lit");
                case "tight_steps" -> {
                    Rules y = new Rules();
                    y.runeAffixEnabled = new boolean[]{true, true, true};
                    y.runeAffixPool = affix;
                    y.caps = new float[]{1f, 1f, 1f};
                    Trial q = trial("rune", 1, 11, y);
                    q.steps = q.par + 1;
                    q.errors = 0;
                    q.done = true;
                    float tight = q.quality(y);
                    assertEquals(1f - y.slowPenalty / q.par, tight, 1e-4, "tight_steps removes the step slack");
                    Rules z = new Rules();
                    z.caps = new float[]{1f, 1f, 1f};
                    Trial normal = trial("rune", 1, 11, z);
                    normal.steps = normal.par + 1;
                    normal.errors = 0;
                    normal.done = true;
                    assertEquals(1f, normal.quality(z), 1e-4, "without tight_steps the 5% slack still absorbs one step");
                }
                default -> check("mist".equals(affix), "mist is recognized");
            }
        }
    }
}
