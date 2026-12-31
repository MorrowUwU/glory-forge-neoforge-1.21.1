# 59. 铭文试炼改版：一笔刻符（替代蛇形迷宫）

> 2026-12-31 实现。`Trial` 的 `rune` 分支从「13 列蛇形走廊 + 每段窄门」改为 The Witness 式网格刻盘；`CraftTrialTest` 与 `TrialChecks` 同步改测新规则。

## 1. 规则

刻盘为 n×n 网格：`0=障格，1=走道，2=起点，3=终点，4+k=第 k 个符眼（0 起）`。

- 从起点起笔，方向键 / WASD 四方向移动（沿用 0=N,1=E,2=S,3=W 的按键映射与 `CraftPacket.Request.key`）。
- 只能走未刻过的走道；撞边界、障格、已刻过的格都算「刻歪」（`errors+1`，原地不动）。
- **回刀**：踩回「上一步所在的格」= 撤销最后一步（可连续撤销到起点）；不计错、**计步**；撤销后的格可重新进入。
- **符眼**：必须按 0→1→… 顺序进入；踩到还没轮到的符眼算刻歪、不进格；**已点亮（编号小于 next）的符眼在回刀后被再次踩到允许通行并保持点亮**（早期实现误判为“应先刻符眼 N+1”，会卡死）。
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

- 尺寸：`n = 7+clamp(difficulty,0,2)`（7/8/9）；符眼数 `rows = 3+difficulty`（3/4/5）；障格数 `round(n² × (0.30+0.06×难度))`（15 / 23 / 34，约占 31%/36%/42%）。
- 起点/终点取两条相对边界上的格，曼哈顿距离 ≥ n。
- **见证路径（定长）**：简单路径 DFS，目标步数 `round(2.6×n)`（并按终点曼哈顿距离对齐奇偶，7×7 约 17~19 步、9×9 约 22~23 步）；剪枝条件 `已走 + 曼哈顿(当前,终点) > 目标步数`，邻居随机顺序，单次预算 20000 次扩展，最多 8 次重选起终点。**先定路径长度，再把符眼摆在路径上**——这样 par 可控、路径只占约 1/3 格子，障格才有地方可摆。
- **符眼**：沿见证路径按 `idx = round((k+1)×步数/(符眼数+1))` 均匀取点（保证递增且不重合）。
- **障格**只在见证路径之外的格子随机摆放 → 见证路径始终可走，**一定有解**；定长搜索全部失败则回退 BFS 最短路（同样在路径外摆障格）。
- 结果写入：`cols`、`rows`、`par`、`goal`、`position=起点`、`trail=[起点]`、`trailLen=1`；`solution` 保存见证路径（transient，仅测试/检查用，不随网络下发）。

## 4. 界面（`CraftScreen` 的 rune 试炼）

- 棋盘最大 126px：`cs = min(15, 126/n)`，带铜色外框；走道 `CELL`，已刻路径 `CELL_HOVER`；**障格画成深色实心块**（`INPUT` + 暗红上/左边），棋盘是完整 n×n 而不是缺格；起点金色实心点、终点金色双圈；当前格白框。
- **符眼按顺序编号**：格面填色 + 3×5 像素数字 1..N；`OK` 绿=已点亮，`GOLD` 金=下一个（外加白框强调），`BTN_LINE` 铜=未轮到。
- 顶部：`方向键/WASD · 按 1→N 顺序过符眼再收笔 · 刻歪 X`；底部：`符眼 k/E · 步数 s / 标准 par · feedback`。
- 按住方向键/WASD 每 70ms 自动走一格（`tick()` + `InputConstants.isKeyDown`）；单击仍由 `keyPressed` 立即响应；连走撞到障格/未轮到符眼/旧痕记为刻歪后停止连发（须松手或换方向），避免顶墙时每 70ms 刷一次刻歪。

## 5. 涉及文件

- `craft/Trial.java`：新增 `cols/par/goal/trail/trailLen/solution`；`maze()` → `carve(Rules)` + `pickEnds/findPath/dfsPath/shortestPath/buildBoard`；重写 `accept` 的 `rune` 分支与 `quality` 的 `rune` 分支。
- `craft/Rules.java`：新增 `runeSlack=.15f`、`runeObstacleBase=.15f`、`runeObstacleStep=.065f`，校验条件同步。
- `client/ui/CraftScreen.java`：rune 试炼绘制（含障格实心块、符眼编号/下一个高亮、`runeDigit` 像素数字）、`tick()` 按住连走、`heldDir()`。
- `craft/TrialChecks.java`：改为沿 `solution` 步行验证三档各 256 个种子。
- `CraftTrialTest`：见证路径全解与难度上限、par 上界与障格数量、撞墙、回刀、旧痕不可再入、符眼顺序与终点守卫、步数容差与刻歪扣分。

## 6. 验证

`gradlew test`：59 个测试类、348 项全部通过（2026-12-31，合并团队 `442df17` 后）。
