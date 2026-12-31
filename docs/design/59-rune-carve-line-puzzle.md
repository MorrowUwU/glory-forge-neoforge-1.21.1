# 59. 铭文试炼改版：一笔刻符（替代蛇形迷宫）

> 2026-12-31 实现。`Trial` 的 `rune` 分支从「13 列蛇形走廊 + 每段窄门」改为 The Witness 式网格刻盘；`CraftTrialTest` 与 `TrialChecks` 同步改测新规则。

## 1. 规则

刻盘为 n×n 网格：`0=障格，1=走道，2=起点，3=终点，4+k=第 k 个符眼（0 起）`。

- 从起点起笔，方向键 / WASD 四方向移动（沿用 0=N,1=E,2=S,3=W 的按键映射与 `CraftPacket.Request.key`）。
- 只能走未刻过的走道；撞边界、障格、已刻过的格都算「刻歪」（`errors+1`，原地不动）。
- **回刀**：踩回「上一步所在的格」= 撤销最后一步（可连续撤销到起点）；不计错、**计步**；撤销后的格可重新进入。
- **符眼**：必须按 0→1→… 顺序进入；踩到还没轮到的符眼算刻歪、不进格；点亮的符眼回刀后保持点亮。
- **收笔**：符眼没点全时踩终点算刻歪、不进格；点全后踩终点 `done=true`。
- 无硬性倒计时，品质只看刻歪次数与步数。

## 2. 计分（`Trial.quality`）

```
slack = round(par × Rules.runeSlack)          // 默认 0.15
extra = max(0, steps − par − slack)
raw   = 1 − errors × wallPenalty − (extra / par) × slowPenalty
q     = clamp(raw, floor, caps[difficulty])   // 现有 .25 / .70/.90/1.00
```

- 一次刻歪 = −0.08，极限难度下直接掉出 5 级（需 1.0）；步数在 par+15% 内不扣，超出的部分按 `slowPenalty=0.45` 线性扣。
- `Trial.target()` 不再用于 rune；`Rules.mazeRows/mazeMs/mazeMinMs/narrowMs/mazeFacesStep` 保留但 rune 不再读取。

## 3. 生成（`Trial.carve(Rules)`，两端同 seed 同盘）

- 尺寸：`n = 7+clamp(difficulty,0,2)`（7/8/9）；符眼数 `rows = 3+difficulty`（3/4/5）；障格数 `round(n² × (0.15+0.065×难度))`（约 7/14/23）。
- 起点/终点取两条相对边界上的格，曼哈顿距离 ≥ n。
- 符眼用**最远点采样**：依次选取离起点、终点、已有符眼最近距离最大的空格（同距随机打破），使符眼分散。
- **见证路径**：带 visited 的随机 DFS，约束为只能按顺序进入符眼、点全后才能进终点；邻居乱序后按 Warnsdorff 未访问度升序，预算 60000 次扩展。路径长度−1 即 `par`（标准步数）。
- **障格**只在见证路径之外的格子随机摆放 → 见证路径始终可走，**一定有解**；8 次尝试失败则用蛇形路线兜底（不摆障格）。
- 结果写入：`cols`、`rows`、`par`、`goal`、`position=起点`、`trail=[起点]`、`trailLen=1`；`solution` 保存见证路径（transient，仅测试/检查用，不随网络下发）。

## 4. 界面（`CraftScreen` 的 rune 试炼）

- 棋盘最大 126px：`cs = min(15, 126/n)`，居中显示；走道 `CELL`，已刻路径 `CELL_HOVER`；起点金色实心点、终点金色双圈；符眼菱形（金色待刻 / 绿色已点亮）；当前格白框。
- 顶部：`方向键/WASD · 按序过符眼再收笔 · 刻歪 X`；底部：`符眼 k/E · 步数 s / 标准 par · feedback`。
- 按住方向键/WASD 每 70ms 自动走一格（`tick()` + `InputConstants.isKeyDown`）；单击仍由 `keyPressed` 立即响应。

## 5. 涉及文件

- `craft/Trial.java`：新增 `cols/par/goal/trail/trailLen/solution`；`maze()` → `carve(Rules)` + `pickEnds/pickEyes/witness/dfs/buildBoard/carveFallback`；重写 `accept` 的 `rune` 分支与 `quality` 的 `rune` 分支。
- `craft/Rules.java`：新增 `runeSlack=.15f`、`runeObstacleBase=.15f`、`runeObstacleStep=.065f`，校验条件同步。
- `client/ui/CraftScreen.java`：rune 试炼绘制重写、`tick()` 按住连走、`heldDir()`。
- `craft/TrialChecks.java`：改为沿 `solution` 步行验证三档各 256 个种子。
- `CraftTrialTest`：见证路径全解与难度上限、撞墙、回刀、旧痕不可再入、符眼顺序与终点守卫、步数容差与刻歪扣分。

## 6. 验证

`gradlew test`：56 个测试类、336 项全部通过（2026-12-31）。
