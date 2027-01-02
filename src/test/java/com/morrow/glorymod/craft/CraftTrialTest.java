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
        t.explored = new long[0];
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
                assertEquals(11, a.cols, "docs/75: single mode is 11x11 for every difficulty slot");
                assertEquals(5, a.rows, "docs/75: single mode has 5 eyes (revealed one by one)");
                check(!a.freeEyeOrder, "docs/75: eyes are sequential by default");
                assertTrue(a.par >= Math.round(r.runePathMin * a.cols) && a.par <= Math.round(r.runePathMax * a.cols),
                        "par within target range: " + a.par);
                int eyes = 0;
                for (int cell : a.grid) {
                    check(cell != 0, "maze cells are corridors, not holes");
                    if (cell >= 4 && cell < Trial.ICE) eyes++;
                }
                assertEquals(5, eyes, "every eye is placed once");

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
        check(wrong.errors == 0 && wrong.position == before && wrong.feedback.contains("此路不通"),
                "v4: wall bump only gives feedback, no penalty: " + wrong.feedback);
    }

    @Test
    void runeUndoPopsBackAndSelfTouchIsBlockedWithoutPenalty() {
        Rules r = new Rules();
        // 3×3 全通：0=起点，8=终点
        Trial t = board(2, r, 3, 0, new int[]{2, 1, 1, 1, 1, 1, 1, 1, 3});
        move(t, 1, r); // 0 -> 1
        move(t, 1, r); // 1 -> 2
        move(t, 2, r); // 2 -> 5
        move(t, 3, r); // 5 -> 4
        assertEquals(4, t.position, "walked around the loop");
        move(t, 0, r); // 4 -> 1：旧痕且不是上一步（上一步是 5）→ 灵纹不能碰到自己，原地不动、不记刻歪
        check(t.errors == 0 && t.position == 4 && t.trailLen == 5 && t.feedback.contains("碰到自己"),
                "v4: touching old trail (not the previous cell) is blocked with no penalty: " + t.feedback);
        move(t, 1, r); // 4 -> 5：上一步 → 退一步（擦掉最后一格）
        check(t.errors == 0 && t.position == 5 && t.trailLen == 4, "stepping back to the previous cell erases one cell");
        move(t, 3, r); // 5 -> 4：刚被擦掉的格子可以重新刻入
        check(t.errors == 0 && t.position == 4 && t.trailLen == 5, "erased cell can be carved again");
    }

    @Test
    void runeEyesMustBeLitInOrderAndBeforeGoal() {
        Rules r = new Rules();
        // 3×3：0=起点，1=符眼1，2=符眼2，5=终点，其余走道
        Trial t = board(0, r, 3, 2, new int[]{2, 4, 5, 1, 1, 3, 1, 1, 1});
        move(t, 2, r); // 0 -> 3
        move(t, 1, r); // 3 -> 4
        move(t, 1, r); // 4 -> 5（终点）：符眼未点全 → 原地提示，不扣分、不进格
        check(t.errors == 0 && t.position == 4 && !t.done && t.feedback.contains("符眼未点全"),
                "goal is blocked with feedback until every eye is lit");
        move(t, 0, r); // 4 -> 1：符眼1 按序点亮
        check(t.errors == 0 && t.position == 1 && t.next == 1, "first eye lights in order");
        move(t, 1, r); // 1 -> 2：符眼2 点亮
        check(t.next == 2, "second eye lights in order");
        move(t, 2, r); // 2 -> 5：点全后收笔
        check(t.done && t.errors == 0, "goal completes the carve once all eyes are lit");

        // 3×3：起点(0)、走道(1)、符眼2(2) 相邻；未点符眼1 就踩符眼2 → 原地提示，不扣分
        Trial outOfOrder = board(0, r, 3, 2, new int[]{2, 1, 5, 1, 1, 1, 1, 1, 4});
        move(outOfOrder, 1, r); // 0 -> 1
        move(outOfOrder, 1, r); // 1 -> 2：符眼2 未轮到
        check(outOfOrder.errors == 0 && outOfOrder.position == 1 && outOfOrder.next == 0
                        && outOfOrder.feedback.contains("应先刻符眼 1"),
                "out-of-order eye is blocked with feedback and no penalty: " + outOfOrder.feedback);
    }

    @Test
    void runeUndoUnlightsErasedEye() {
        Rules r = new Rules();
        // 2×2：0=起点，1=符眼1，2=走道，3=终点；rows=1
        Trial t = board(2, r, 2, 1, new int[]{2, 4, 1, 3});
        move(t, 1, r); // 0 -> 1：点亮符眼 1
        check(t.next == 1 && t.errors == 0, "eye 1 lit");
        move(t, 3, r); // 1 -> 0：退一步
        check(t.position == 0 && t.trailLen == 1, "undo erases the eye cell");
        check(t.next == 0 && !t.eyeLit(0), "v4: erasing the eye cell un-lights the eye (no touch-and-bank exploit)");
        check(t.accept(Trial.KEY_RESTART, t.time + 150, r), "restart key accepted");
        move(t, 1, r); // 0 -> 1：再次进入符眼 1 重新点亮
        check(t.errors == 0 && t.position == 1 && t.next == 1,
                "erased eye can be lit again: " + t.feedback);
        move(t, 2, r); // 1 -> 3：收笔
        check(t.done && t.errors == 0, "goal completes after lighting the eye again");
        check(t.carvedLength() == 2 && t.quality(r) == r.caps[2], "final carved length counts only the surviving line");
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
            int n = 11, eyes = 5;
            int minLen = Math.round(r.runePathMin * n), maxLen = Math.round(r.runePathMax * n);
            int seedsWithAllIceOnPath = 0, iceOnPathTotal = 0, iceTotal = 0, seeds = 120;
            int spreadQuad4 = 0, eyeMinSum = 0;
            int[] needHist = new int[eyes + 1];
            double eyePairSum = 0;
            long spreadRevealSum = 0;
            for (int seed = 0; seed < seeds; seed++) {
                Trial t = trial("rune", d, seed, r);
                assertEquals(n, t.cols, "maze size follows difficulty");
                assertEquals(n * n, t.grid.length, "grid is n*n");
                check(t.walls != null && t.walls.length == n * n, "wall masks allocated");
                int start = -1, goal = -1, eyeCells = 0, iceCells = 0;
                int[] eyeAt = new int[eyes];
                for (int i = 0; i < t.grid.length; i++) {
                    int c = t.grid[i];
                    check(c != 0, "maze cells are corridors, not holes");
                    if (c == 2) start = i;
                    else if (c == 3) goal = i;
                    else if (c == Trial.ICE) iceCells++;
                    else if (c >= 4 && c < Trial.ICE) {
                        check(c - 4 < eyes, "eye index in range");
                        eyeAt[c - 4] = i;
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
                check(t.isExplored(1, start), "docs/75: fog reveals the spawn cell's neighbourhood at once");
                check(!t.isExplored(1, goal), "docs/75: the far exit stays hidden under fog until explored");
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
                // docs/78：传送阵解锁门槛每局随机 0~eyes（0=开局可用）；portal_lock 词缀强制全部符眼；旧配置未开锁定时不锁
                int lockNeed = t.portalLock ? t.portalUnlockNeed() : 0;
                needHist[lockNeed]++;
                if ("portal_lock".equals(t.affix)) {
                    check(t.portalLock && t.portalUnlockNeed() == eyes, "portal_lock affix keeps the all-eyes lock");
                } else if (!(r.runePortalLock[d] || "portal_lock".equals(t.affix))) {
                    check(!t.portalLock, "lock disabled by rules when no affix");
                } else {
                    check(lockNeed >= 0 && lockNeed <= eyes, "portal unlock need within eye count: " + lockNeed);
                    if (!t.portalLock) assertEquals(0, t.portalNeed, "unlocked portal records need 0");
                }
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
                boolean[] eyeHit = new boolean[eyes];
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
                        int k = t.grid[cell] - 4;
                        check(!eyeHit[k], "each eye is visited once by the solution");
                        eyeHit[k] = true;
                        // 自由顺序（docs/74 起含状态 BFS 重排）不要求按编号顺序经过；顺序模式仍按 1→N
                        if (!t.freeEyeOrder) assertEquals(4 + seenEyes, t.grid[cell], "eyes appear in numbering order along the solution");
                        seenEyes++;
                    }
                }
                assertEquals(eyes, seenEyes, "solution passes every eye");
                // 生成算法 v3（docs/74）：决策段数量达到门槛；自由顺序下 par 等于状态 BFS 的最优长度（不可能再短）
                int near = Trial.nearTieSegments(n, t.walls, t.solution, eyeAt, t.portals, t.portalOneWay);
                check(near >= (d == 0 ? 1 : 2), "v3: near-tie decision segments reach threshold: " + near);
                if (t.freeEyeOrder) {
                    int[] best = Trial.bestFreeOrderPath(n, t.walls, start, goal, eyeAt, t.portals, t.portalOneWay, t.portalLock);
                    check(best != null && best.length - 1 == t.par,
                            "v3: free-order par is the optimal tour length: " + t.par + " vs " + (best == null ? -1 : best.length - 1));
                }
                // 生成算法 v4（docs/77 铺满棋盘）聚合指标：符眼覆盖四象限、彼此拉开、沿线照亮大半棋盘
                boolean[] qd = new boolean[4];
                for (int e : eyeAt) qd[(e / n >= n / 2 ? 2 : 0) + (e % n >= n / 2 ? 1 : 0)] = true;
                int qc = 0;
                for (boolean b : qd) if (b) qc++;
                if (qc == 4) spreadQuad4++;
                int mn = 99;
                double ps = 0;
                int pc = 0;
                for (int i = 0; i < eyeAt.length; i++)
                    for (int j = i + 1; j < eyeAt.length; j++) {
                        int dd = Math.abs(eyeAt[i] % n - eyeAt[j] % n) + Math.abs(eyeAt[i] / n - eyeAt[j] / n);
                        mn = Math.min(mn, dd);
                        ps += dd;
                        pc++;
                    }
                eyeMinSum += mn;
                eyePairSum += ps / pc;
                spreadRevealSum += Trial.revealCount(n, t.solution);
                assertEquals(gateCells, gatesOnPath, "docs/72: every gate sits on the witness route");
                iceTotal += iceCells;
                iceOnPathTotal += iceOnPath;
                if (iceCells > 0 && iceOnPath == iceCells) seedsWithAllIceOnPath++;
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
                        if (wantPairs == 1) {
                            // 锁定门槛 = 传送阵 A 之前已经点亮的符眼数：走到 A 时刚好解锁（docs/78）
                            // 注意 path[jumpPos] 是 A，path[jumpPos+1] 是落点 B；跳点可能在循环里被后续跳跃覆盖，这里取唯一一次跳
                            int jumpAt = -1;
                            for (int i = 1; i < path.length; i++) {
                                int a = path[i - 1], b = path[i];
                                if (Math.abs(a % n - b % n) + Math.abs(a / n - b / n) > 1) { jumpAt = i - 1; break; }
                            }
                            int before = 0;
                            for (int i = 0; i < jumpAt; i++) {
                                int c = t.grid[path[i]];
                                if (c >= 4 && c < Trial.ICE) before++;
                            }
                            assertEquals(before, t.portalUnlockNeed(), "portal A sits right after its unlock-th eye");
                        } else {
                            for (int i = 0; i < path.length; i++) {
                                if (t.grid[path[i]] >= 4 && t.grid[path[i]] < Trial.ICE) check(i < jumpPos, "decoy-config locked portal still waits for every eye");
                            }
                        }
                    }
                }
                check(t.par >= minLen && t.par <= maxLen, "par in target range [" + minLen + "," + maxLen + "]: " + t.par);
            }
            check(iceTotal > 0 && iceOnPathTotal * 10 >= iceTotal * 7,
                    "docs/72: most ice cells sit on the witness route (" + iceOnPathTotal + "/" + iceTotal + ")");
            check(seedsWithAllIceOnPath * 10 >= seeds * 8,
                    "docs/72: at least 80% of runs have all ice on the witness route (" + seedsWithAllIceOnPath + "/" + seeds + ")");
            check(spreadQuad4 * 100 >= seeds * 85,
                    "docs/77: at least 85% of runs have eyes in all four quadrants (" + spreadQuad4 + "/" + seeds + ")");
            check(spreadRevealSum * 100 >= (long) seeds * n * n * 52,
                    "docs/77: witness route reveals >= 52% of the board on average (" + (spreadRevealSum / (double) seeds) + "/" + (n * n) + ")");
            check(eyeMinSum >= seeds * 3.0, "docs/77: eyes keep their distance (avg min pairwise " + (eyeMinSum / (double) seeds) + ")");
            check(eyePairSum >= seeds * 5.0, "docs/77: eyes spread across the whole board (avg pairwise " + (eyePairSum / seeds) + ")");
            int distinctNeeds = 0;
            for (int v : needHist) if (v > 0) distinctNeeds++;
            check(distinctNeeds >= 4, "docs/78: portal unlock need varies across runs: " + java.util.Arrays.toString(needHist));
            check(needHist[0] > 0, "docs/78: some runs let the portal work from the start");
            check(needHist[eyes] > 0, "docs/78: some runs still lock the portal until the last eye");
            int partial = 0;
            for (int k = 1; k < eyes; k++) partial += needHist[k];
            check(partial > seeds / 2, "docs/78: most runs unlock the portal somewhere in the middle");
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
    void runePortalLockHonoursPortalNeedThreshold() {
        Rules r = new Rules();
        int[] g = {2, 1, 1, 1, 4, 1, 1, 1, 3}; // 3×3，A=1，B=7
        Trial t = board(2, r, 3, 1, g);
        t.rows = 2; // 仅验证门槛：2 个符眼，当前已点亮 1 个
        t.portals = new int[]{1, 7};
        t.portalOneWay = new boolean[]{false};
        t.portalLock = true;
        t.portalNeed = 2;
        t.next = 1;
        check(t.portalLockedNow(), "portal stays locked before portalNeed eyes are lit");
        move(t, 1, r); // 0 -> 1（A）：next=1 < 2 → 不传送
        check(t.position == 1 && t.feedback.contains("2") && t.feedback.contains("未激活"),
                "locked portal explains the remaining unlock need: " + t.feedback);
        check(t.accept(Trial.KEY_UNDO, t.time + 150, r), "step back to entrance");
        check(t.position == 0 && t.trailLen == 1, "back at entrance");
        t.next = 2;
        check(!t.portalLockedNow(), "portal unlocks once portalNeed eyes are lit");
        move(t, 1, r); // 0 -> 1（A）→ 7
        check(t.position == 7 && t.trailLen == 3 && t.steps == 4, "unlocked portal teleports to B");

        // 旧存档兼容：portalLock=true 但没有 portalNeed 字段（0）→ 按全部符眼处理
        Trial legacy = board(2, r, 3, 1, g);
        legacy.rows = 2;
        legacy.portals = new int[]{1, 7};
        legacy.portalOneWay = new boolean[]{false};
        legacy.portalLock = true;
        legacy.portalNeed = 0;
        legacy.next = 1;
        check(legacy.portalLockedNow() && legacy.portalUnlockNeed() == 2, "legacy save without portalNeed keeps the all-eyes lock");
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
    void runeInputGuardsAndBlockedActionsAreFree() {
        Rules r = new Rules();
        Trial t = board(2, r, 2, 1, new int[]{2, 4, 1, 3});
        assertFalse(t.accept(-1, 100, r), "negative direction key rejected");
        assertFalse(t.accept(6, 100, r), "out-of-range key rejected");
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

        // v4（docs/74）：撞墙 / 越界只是原地提示，不记刻歪、不降品质
        Trial bump = board(0, r, 2, 0, new int[]{2, 1, 1, 3});
        for (int i = 0; i < 30; i++) {
            check(bump.accept(0, 100 + i * 50, r), "boundary bump accepted");
        }
        check(bump.errors == 0 && bump.position == 0 && bump.trailLen == 1 && bump.feedback.contains("此路不通"),
                "v4: repeated bumps cost nothing and keep position: " + bump.feedback);
        move(bump, 1, r); // 0 -> 1
        move(bump, 2, r); // 1 -> 3
        check(bump.done && bump.errors == 0 && bump.quality(r) == r.caps[0], "bumps never lower quality");

        // 旧版存档残留的试炼没有 cols/trail（或数据不完整）：拒绝输入而不是除零/越界崩溃
        Trial legacy = trial("rune", 0, 1, r);
        legacy.cols = 0;
        legacy.trail = new int[0];
        assertFalse(legacy.accept(0, 100, r), "incomplete legacy rune trial is rejected safely");
    }

    @Test
    void runeQualityUsesCarvedLengthAndSlack() {
        Rules r = new Rules();
        // 2×2 全通：0=起点，1/2=走道，3=终点；par=1 表示标准 1 步，实际刻 2 步 → 超出部分按 slowPenalty 扣
        Trial longer = board(2, r, 2, 0, new int[]{2, 1, 1, 3});
        longer.par = 1;
        move(longer, 1, r); // 0 -> 1
        move(longer, 2, r); // 1 -> 3
        check(longer.done && longer.carvedLength() == 2, "carved length is two steps");
        assertEquals(1f - r.slowPenalty, longer.quality(r), 1e-4, "one extra carved step beyond par costs slowPenalty");

        // 擦掉重画 / 中途撞墙 / 重刻都不影响成绩：只看最终留下的那条线
        Trial tidy = board(2, r, 2, 0, new int[]{2, 1, 1, 3});
        tidy.par = 1;
        for (int i = 0; i < 5; i++) {
            move(tidy, 2, r); // 0 -> 2
            move(tidy, 0, r); // 2 -> 0：退一步擦掉
        }
        move(tidy, 0, r); // 向上越界：只是原地提示
        move(tidy, 1, r); // 0 -> 1
        move(tidy, 2, r); // 1 -> 3
        check(tidy.done && tidy.errors == 0 && tidy.carvedLength() == 2, "tests and erases leave a two-cell line");
        assertEquals(longer.quality(r), tidy.quality(r), 1e-6, "same final line -> same quality, no matter how many attempts");

        // 5% 容差：par=20 → 容差 1 步（铭纹 21 格仍满额）；超 2 格按 slowPenalty/par 扣；tight_steps 词缀把容差清零
        Trial slack = board(2, r, 2, 0, new int[]{2, 1, 1, 3});
        slack.par = 20;
        slack.trail = new int[25];
        slack.trailLen = 22; // 铭纹长度 21 = par + 1
        assertEquals(1f, slack.quality(r), 1e-4, "5% slack absorbs one extra step at par=20");
        slack.trailLen = 23; // 长度 22 = 多 2 格
        assertEquals(1f - r.slowPenalty / 20f, slack.quality(r), 1e-4, "beyond slack costs slowPenalty pro rata");
        slack.affix = "tight_steps";
        slack.trailLen = 22;
        assertEquals(1f - r.slowPenalty / 20f, slack.quality(r), 1e-4, "tight_steps removes the slack");
    }

    @Test
    void gemUsesCipherTrialInsteadOfMaze() {
        Rules r = new Rules();
        Trial gem = new Trial("gem", "blade", "minecraft:quartz", 0, 0, 0, 7L, 1, 1, false, r);
        assertNull(gem.grid, "gem no longer builds a carve board");
        assertEquals(4, gem.gemLen, "cipher length is 4");
        assertEquals(5, gem.gemSymbols, "five rune symbols");
        assertEquals(4, gem.gemCode.length, "secret code generated");
        assertEquals(0, gem.gemRevealMask, "no hint locks at start");
        assertEquals(4, gem.gemGuess.length, "guess row allocated");
        assertFalse(gem.accept(99, 100, r), "unknown cipher key rejected");
        assertTrue(gem.accept(0, 100, r), "symbol key fills the first slot");
        assertEquals(0, gem.gemGuess[0], "first slot holds symbol 0");
        Trial rune = new Trial("rune", "blade", "", 0, 0, 0, 7L, 10, 1, false, r);
        assertTrue(rune.grid != null && rune.grid.length == rune.cols * rune.cols, "rune builds its maze grid");
        assertTrue(rune.walls != null && rune.walls.length == rune.cols * rune.cols, "rune builds wall masks");
    }

    /** 依次输入 syms 并提交一次解纹猜测，返回最后一次 accept 的结果。 */
    private static boolean cipherGuess(Trial t, Rules r, int... syms) {
        int ms = Math.max(100, t.time + 20);
        boolean ok = true;
        for (int sym : syms) {
            ms += 20;
            ok = t.accept(sym, ms, r);
        }
        return ok && t.accept(Trial.CIPHER_SUBMIT, ms + 20, r);
    }

    @Test
    void gemCipherCodeIsDeterministicAndValid() {
        Rules r = new Rules();
        for (int seed = 0; seed < 16; seed++) {
            Trial a = new Trial("gem", "blade", "minecraft:quartz", 0, 0, 0, seed, 1, 1, false, r);
            Trial b = new Trial("gem", "blade", "minecraft:quartz", 0, 0, 0, seed, 1, 1, false, r);
            assertTrue(Arrays.equals(a.gemCode, b.gemCode), "same seed -> same cipher code");
            boolean allSame = true;
            for (int i = 0; i < a.gemCode.length; i++) {
                check(a.gemCode[i] >= 0 && a.gemCode[i] < a.gemSymbols, "symbol in range");
                if (i > 0 && a.gemCode[i] != a.gemCode[0]) allSame = false;
            }
            check(!allSame, "all-same codes are excluded: " + Arrays.toString(a.gemCode));
        }
    }

    @Test
    void gemCipherFeedbackCountsExactAndPartialWithDuplicates() {
        Rules r = new Rules();
        Trial t = new Trial("gem", "blade", "minecraft:quartz", 0, 0, 0, 7L, 1, 1, false, r);
        t.gemCode = new int[]{0, 0, 1, 2};
        // 退格 / 清空
        t.accept(0, 100, r);
        t.accept(1, 120, r);
        check(t.accept(Trial.CIPHER_BACK, 140, r), "backspace accepted");
        assertEquals(0, t.gemGuess[0], "first symbol kept");
        assertEquals(-1, t.gemGuess[1], "second symbol removed");
        check(t.accept(Trial.CIPHER_CLEAR, 160, r), "clear accepted");
        for (int v : t.gemGuess) assertEquals(-1, v, "all slots cleared");
        // 提交不完整猜测不消耗次数
        check(t.accept(Trial.CIPHER_SUBMIT, 180, r), "incomplete submit handled");
        assertEquals(0, t.cipherAttempts(), "incomplete guess is not recorded");
        check(t.feedback.contains("填满"), "feedback asks for a full guess: " + t.feedback);
        // 0,1,0,0 vs 密码 0,0,1,2 → 全对 1、错位 2（重复符号按最小频次计数）
        check(cipherGuess(t, r, 0, 1, 0, 0), "complete guess submitted");
        assertEquals(1, t.cipherAttempts(), "one attempt recorded");
        assertEquals(1, t.gemExact[0], "exact count");
        assertEquals(2, t.gemPartial[0], "partial count with duplicates");
        assertEquals(0, Trial.cipherAt(t.gemTries[0], 0), "history decodes slot 0");
        assertEquals(1, Trial.cipherAt(t.gemTries[0], 1), "history decodes slot 1");
        assertEquals(-1, t.gemGuess[0], "guess row cleared after submit");
        check(!t.done && !t.failed, "not solved yet");
        // 重复猜同一组：不记录、不报错，仅给提示
        int ms = t.time + 50;
        check(cipherGuess(t, r, 0, 1, 0, 0), "duplicate guess accepted as a key");
        assertEquals(1, t.cipherAttempts(), "duplicate guess is not appended to history");
        check(t.feedback.contains("已经猜过"), "duplicate feedback: " + t.feedback);
        // 回填历史第 1 次猜测
        check(t.accept(Trial.CIPHER_CLEAR, t.time + 30, r), "clear before recall");
        check(t.accept(Trial.CIPHER_RECALL_BASE + 0, t.time + 50, r), "recall history row 0");
        assertEquals(0, t.gemGuess[0], "recall restores slot 0");
        assertEquals(1, t.gemGuess[1], "recall restores slot 1");
        // 直接解出：第 2 次有效猜测（不限次数；无提示仍然 100%）
        check(t.accept(Trial.CIPHER_CLEAR, t.time + 30, r), "clear board");
        check(cipherGuess(t, r, 0, 0, 1, 2), "correct guess accepted");
        check(t.done && !t.failed && t.gemSolved == 2, "solved on the second valid attempt");
        assertEquals(2, t.cipherAttempts(), "history has two valid guesses");
        assertEquals(1.0f, t.quality(r), 1e-5, "no hints keeps full 100% quality regardless of attempts");
        assertEquals(1.0f, t.gemScale(), 1e-5f, "gem scale stays 1.0 with no hints");
        assertFalse(t.accept(0, t.time + 100, r), "no input after completion");
    }

    @Test
    void gemCipherUnlimitedAttemptsAndSkipScale() {
        Rules r = new Rules();
        Trial t = new Trial("gem", "blade", "minecraft:quartz", 0, 0, 0, 11L, 1, 1, false, r);
        t.gemCode = new int[]{4, 4, 4, 4};
        // 15 次互不相同的错误猜测：不再有次数上限，也不会失败
        for (int n = 0; n < 15; n++) {
            int v = n;
            int[] g = new int[4];
            for (int i = 3; i >= 0; i--) { g[i] = v % 5; v /= 5; }
            check(cipherGuess(t, r, g), "distinct wrong guess " + (n + 1) + " accepted");
        }
        assertEquals(15, t.cipherAttempts(), "all distinct wrong guesses recorded");
        check(!t.done && !t.failed, "unlimited attempts: never fails");
        assertEquals(1.0f, t.quality(r), 1e-5, "attempt count alone does not lower quality");
        check(cipherGuess(t, r, 4, 4, 4, 4), "eventual correct guess");
        check(t.done && t.gemSolved == 16, "solved on attempt 16");
        assertEquals(1.0f, t.gemScale(), 1e-5f, "solving without hints is still 100%");
        // 契合度表：0/1/2/3/4 次提示 = 100/97/94/91/90%；跳过 90%
        assertEquals(1.00f, Trial.gemScaleForHints(0), 1e-6);
        assertEquals(0.97f, Trial.gemScaleForHints(1), 1e-6);
        assertEquals(0.94f, Trial.gemScaleForHints(2), 1e-6);
        assertEquals(0.91f, Trial.gemScaleForHints(3), 1e-6);
        assertEquals(0.90f, Trial.gemScaleForHints(4), 1e-6);
        assertEquals(0.90f, Trial.gemScaleForHints(9), 1e-6);
        assertEquals(0.90f, Trial.GEM_SKIP_SCALE, 1e-6);
    }

    @Test
    void gemCipherHintsFixLeftmostSlotAndLockIt() {
        Rules r = new Rules();
        Trial t = new Trial("gem", "blade", "minecraft:quartz", 0, 0, 0, 17L, 1, 1, false, r);
        t.gemCode = new int[]{1, 2, 3, 4};
        check(t.accept(Trial.CIPHER_HINT, 100, r), "hint accepted");
        assertEquals(1, t.cipherHints(), "one hint used");
        assertTrue(t.cipherFixed(0), "first slot is fixed");
        assertEquals(1, t.gemGuess[0], "fixed slot shows the correct symbol");
        check(t.feedback.contains("第 1 位") && t.feedback.contains("金"), "hint feedback names position and symbol: " + t.feedback);
        check(t.feedback.contains("97%"), "hint feedback shows current fit 97%: " + t.feedback);
        assertEquals(0.97f, t.quality(r), 1e-5, "one hint = 97% quality");
        // 固定位不可被 符号/退格/清空 改动
        check(t.accept(0, 120, r), "fill second slot");
        assertEquals(1, t.gemGuess[0], "fixed slot stays");
        assertEquals(0, t.gemGuess[1], "second slot filled");
        check(t.accept(Trial.CIPHER_BACK, 140, r), "backspace");
        assertEquals(1, t.gemGuess[0], "backspace never removes a fixed slot");
        assertEquals(-1, t.gemGuess[1], "backspace removes the last unfixed slot");
        check(t.accept(Trial.CIPHER_CLEAR, 160, r), "clear");
        assertEquals(1, t.gemGuess[0], "clear keeps fixed slot");
        assertEquals(-1, t.gemGuess[1], "clear removes unfixed slots");
        // 第二次提示固定第 2 位
        check(t.accept(Trial.CIPHER_HINT, 180, r), "second hint accepted");
        assertTrue(t.cipherFixed(1), "second slot fixed");
        assertEquals(2, t.gemGuess[1], "second fixed slot shows code");
        assertEquals(0.94f, t.quality(r), 1e-5, "two hints = 94% quality");
        // 再提示两次 → 全部固定；直接提交必过，契合 90%
        check(t.accept(Trial.CIPHER_HINT, 200, r), "third hint accepted");
        check(t.accept(Trial.CIPHER_HINT, 220, r), "fourth hint accepted");
        assertEquals(4, t.cipherHints(), "all four hints used");
        check(t.accept(Trial.CIPHER_SUBMIT, 240, r), "submit with all slots fixed");
        check(t.done && !t.failed, "four fixed slots submit solves the cipher");
        assertEquals(0.90f, t.quality(r), 1e-5, "four hints = 90% quality");
        // 提示用尽后再按只提示，不改变状态
        Trial full = new Trial("gem", "blade", "minecraft:quartz", 0, 0, 0, 19L, 1, 1, false, r);
        full.gemCode = new int[]{0, 1, 2, 3};
        for (int i = 0; i < 4; i++) check(full.accept(Trial.CIPHER_HINT, 100 + i * 20, r), "hint " + (i + 1));
        check(full.accept(Trial.CIPHER_HINT, 200, r), "extra hint accepted as no-op");
        assertEquals(4, full.cipherHints(), "hint count capped at four");
        check(full.feedback.contains("已全部固定"), "extra hint explains cap: " + full.feedback);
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
    void runeUndoAndRestartAreFreeAndUnlimited() {
        Rules r = new Rules();
        // 3×3 全通：0=起点，8=终点
        int[] g = {2, 1, 1, 1, 1, 1, 1, 1, 3};
        Trial t = board(2, r, 3, 0, g);
        t.par = 4; // 0→1→2→5→8
        for (int i = 0; i < 6; i++) {
            move(t, 1, r); // 0 -> 1
            move(t, 3, r); // 1 -> 0：退一步
            check(t.position == 0 && t.trailLen == 1 && t.errors == 0, "step-back undo stays free and unlimited: round " + i);
        }
        // 画到一半 → R 重刻：整条清空回入口，符眼熄灭，不计刻歪
        move(t, 1, r); // 0 -> 1
        move(t, 1, r); // 1 -> 2
        move(t, 2, r); // 2 -> 5
        check(t.position == 5 && t.trailLen == 4, "carved partway");
        check(t.accept(Trial.KEY_RESTART, t.time + 150, r), "restart key accepted");
        check(t.position == 0 && t.trailLen == 1 && t.next == 0 && !t.done && t.errors == 0,
                "restart clears the whole line back to the entrance");
        check(t.feedback.contains("重刻"), "restart feedback: " + t.feedback);
        check(t.accept(Trial.KEY_RESTART, t.time + 150, r) && t.trailLen == 1 && t.position == 0,
                "restart at the entrance is a harmless no-op");
        int before = t.steps;
        for (int i = 0; i < 4; i++) check(t.accept(Trial.KEY_UNDO, t.time + 150, r), "undo key accepted at the entrance");
        check(t.trailLen == 1 && t.position == 0 && t.errors == 0 && t.steps == before && t.feedback.contains("没有可撤回"),
                "undo key at the entrance only gives feedback");
        // 重新走完：最终铭纹长度 = 4 = par → 满额
        move(t, 1, r); // 0 -> 1
        move(t, 1, r); // 1 -> 2
        move(t, 2, r); // 2 -> 5
        move(t, 2, r); // 5 -> 8 终点
        check(t.done && t.errors == 0 && t.carvedLength() == 4 && t.quality(r) == r.caps[2],
                "retries/restarts do not change the final score: len=" + t.carvedLength() + " q=" + t.quality(r));
        assertFalse(t.accept(Trial.KEY_RESTART, t.time + 5000, r), "no restart after completion");
    }

    @Test
    void runeFreeEyeOrderAllowsAnyOrder() {
        Rules r = new Rules();
        // 3×3：0=起点，4=符眼 idx1（值 5），7=符眼 idx0（值 4），8=终点；其余走道
        Trial t = board(0, r, 3, 2, new int[]{2, 1, 1,
                1, 5, 1,
                1, 4, 3});
        t.freeEyeOrder = true;
        t.eyeMask = 0;
        t.next = 0;
        move(t, 1, r); // 0 -> 1
        move(t, 2, r); // 1 -> 4：先点亮编号 2 的符眼（idx1）
        check(t.next == 1 && t.eyeMask == 2 && t.eyeLit(1) && !t.eyeLit(0) && t.errors == 0,
                "eye 2 can be lit before eye 1 in free-order mode");
        check(!t.eyeNext(0) && !t.eyeNext(1), "free-order mode has no 'next' eye");
        move(t, 1, r); // 4 -> 5
        move(t, 2, r); // 5 -> 8：只点亮 1 个符眼，出口拒绝（不扣分、不进格）
        check(t.errors == 0 && t.position == 5 && !t.done && t.feedback.contains("符眼未点全"),
                "goal still waits for every eye, without penalty: " + t.feedback);
        move(t, 3, r); // 5 -> 4：退一步（符眼 2 所在格仍在路径上 → 保持点亮）
        check(t.position == 4 && t.eyeMask == 2 && t.eyeLit(1), "undo back to the eye keeps it lit while its cell stays carved");
        move(t, 2, r); // 4 -> 7：再点亮编号 1 的符眼（idx0）
        check(t.next == 2 && t.eyeMask == 3 && t.eyesDone() && t.errors == 0, "both eyes lit out of order");
        move(t, 1, r); // 7 -> 8 终点
        check(t.done && t.errors == 0, "goal completes once all eyes are lit regardless of order");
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
        move(t, 3, r); // 3 -> 2：踩回上一步退一步，只擦掉一格
        check(t.position == 2 && t.trailLen == 3 && t.errors == 0, "step back erases one slid cell at a time");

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
        move(t, 1, r); // 0 -> 1：封印未解 → 原地提示，不扣分、不进格
        check(t.errors == 0 && t.position == 0 && t.trailLen == 1 && t.feedback.contains("封印"),
                "closed gate rejects entry without penalty: " + t.feedback);
        move(t, 2, r); // 0 -> 3：点亮符眼0
        check(t.next == 1 && !t.gateClosed(1), "gate opens after enough eyes are lit");
        move(t, 1, r); // 3 -> 4
        move(t, 0, r); // 4 -> 1：封印已解，可正常进入
        check(t.errors == 0 && t.position == 1 && t.steps == 4, "open gate is walkable like a normal corridor");

        // 需要 2 个符眼才开的封印：点亮 1 个时仍关闭
        Trial two = board(1, r, 3, 2, new int[]{2, 1, 1, 4, 1, 5, 1, 1, 3});
        two.gateNeed = new int[]{0, 0, 2, 0, 0, 0, 0, 0, 0};
        move(two, 1, r); // 0 -> 1
        move(two, 1, r); // 1 -> 2：仅点亮 1 个符眼（实际 0 个），封印未解
        check(two.errors == 0 && two.position == 1 && two.next == 0 && two.feedback.contains("封印"),
                "gate needing 2 eyes stays closed after 1 eye: " + two.feedback);
    }

    @Test
    void runeAffixRollsDeterministicallyAndForcesEffects() {
        Rules r = new Rules();
        // docs/75：随机词缀整套取消——三档默认都不抽词缀；迷雾是固定规则、步数零容忍与无回刀退役
        for (int d = 0; d < 3; d++) {
            for (int seed = 0; seed < 16; seed++) {
                Trial t = trial("rune", d, seed, r);
                assertEquals("", t.affix, "docs/75: no random affix by default");
                check(!t.freeEyeOrder, "docs/75: sequential eyes by default");
                assertEquals(1, t.portalCount(), "one portal pair");
                if (t.portalLock) check(t.portalUnlockNeed() >= 1 && t.portalUnlockNeed() <= t.rows, "docs/78: locked portal threshold in range");
                else assertEquals(0, t.portalNeed, "docs/78: unlocked portal has no threshold");
                assertEquals(2, r.runeIceCount[d], "docs/75: two ice cells");
                assertEquals(2, r.runeGateCount[d], "docs/75: two gates");
                assertEquals(1, r.runeFogRadius[d], "docs/75: permanent fog radius 1");
            }
        }
        // 退役/冗余的词缀即使在旧配置里残留也会跳过：no_undo、tight_steps（已退役）、mist（迷雾已是固定规则）
        for (String skipped : new String[]{"no_undo", "tight_steps", "mist"}) {
            Rules x = new Rules();
            x.runeAffixEnabled = new boolean[]{true, true, true};
            x.runeAffixPool = skipped;
            check(trial("rune", 2, 11, x).affix.isEmpty(), skipped + " is skipped");
        }
        // 可选词缀仍可按配置强制：free_order / ice / portal_lock；mist 仅在迷雾半径 0 时才可能抽到
        Rules fo = new Rules();
        fo.runeAffixEnabled = new boolean[]{true, true, true};
        fo.runeAffixPool = "free_order";
        Trial f = trial("rune", 2, 11, fo);
        assertEquals("free_order", f.affix, "forced pool yields the affix");
        check(f.freeEyeOrder, "free_order enables free eye order");
        solve(f, fo);

        Rules ic = new Rules();
        ic.runeAffixEnabled = new boolean[]{true, true, true};
        ic.runeAffixPool = "ice";
        Trial i = trial("rune", 2, 11, ic);
        assertEquals("ice", i.affix);
        int iceCount = 0;
        for (int cell : i.grid) if (cell == Trial.ICE) iceCount++;
        assertEquals(ic.runeIceCount[2] + 1, iceCount, "ice affix adds one ice cell");

        Rules pl = new Rules();
        pl.runeAffixEnabled = new boolean[]{true, true, true};
        pl.runeAffixPool = "portal_lock";
        pl.runePortalLock = new boolean[]{false, false, false};
        Trial p = trial("rune", 2, 11, pl);
        assertEquals("portal_lock", p.affix);
        check(p.portalLock, "portal_lock locks the portal until all eyes are lit");
        assertEquals(p.rows, p.portalUnlockNeed(), "portal_lock affix unlocks only after the last eye");

        Rules mi = new Rules();
        mi.runeAffixEnabled = new boolean[]{true, true, true};
        mi.runeAffixPool = "mist";
        mi.runeFogRadius = new int[]{0, 0, 0};
        assertEquals("mist", trial("rune", 2, 11, mi).affix, "mist only rolls when fog is not already a rule");

        for (String a : new String[]{"free_order", "ice", "portal_lock", "mist", "no_undo", "tight_steps"}) {
            check(!Trial.affixName(a).isEmpty(), "legacy affix still has a display name: " + a);
        }
    }

    @Test
    void runeFogRevealsPermanentlyAndSurvivesUndoRestart() {
        Rules r = new Rules();
        // 3×3 全通：0=起点，8=终点
        Trial t = board(2, r, 3, 0, new int[]{2, 1, 1, 1, 1, 1, 1, 1, 3});
        check(t.isExplored(1, 0) && t.isExplored(1, 1) && t.isExplored(1, 3), "spawn reveals itself and its 4-neighbours");
        check(!t.isExplored(1, 2) && !t.isExplored(1, 4) && !t.isExplored(1, 8), "cells outside radius 1 start hidden");
        move(t, 1, r); // 0 -> 1：照亮 1 周围（0,1,2,4）
        check(t.isExplored(1, 2) && t.isExplored(1, 4), "moving reveals new cells around the head");
        check(!t.isExplored(1, 5) && !t.isExplored(1, 8), "cells outside radius stay hidden");
        move(t, 3, r); // 1 -> 0：退一步
        check(t.position == 0 && t.isExplored(1, 2) && t.isExplored(1, 4),
                "v4.1: undo never re-hides explored cells");
        move(t, 1, r); // 0 -> 1
        move(t, 2, r); // 1 -> 4：照亮 4 周围（1,3,4,5,7）
        check(t.position == 4 && t.isExplored(1, 5) && t.isExplored(1, 7), "walking reveals more of the fog");
        check(t.accept(Trial.KEY_RESTART, t.time + 150, r), "restart accepted");
        check(t.position == 0 && t.isExplored(1, 5) && t.isExplored(1, 7) && !t.isExplored(1, 8),
                "v4.1: restart keeps the whole explored map, unexplored cells stay hidden");
        // 存档/网络里只带位图：Gson 往返后探索记录仍在
        Trial rt = Rules.Format.JSON.fromJson(Rules.Format.JSON.toJson(t), Trial.class);
        check(rt != null && rt.isExplored(1, 5) && rt.isExplored(1, 7) && !rt.isExplored(1, 8),
                "explored bitmap survives JSON save/restore");
        // 旧存档（没有 explored 字段）按当前已刻路径重建：只补当前路径周围，不凭空点亮
        t.explored = null;
        check(t.isExplored(1, 1) && t.isExplored(1, 3) && !t.isExplored(1, 4),
                "legacy save without explored rebuilds from the current trail only");
    }
}
