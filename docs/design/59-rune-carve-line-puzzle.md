# 59. 铭文试炼改版：灵纹迷宫（v2，墙线迷宫）

> 2026-12-31 v1「一笔刻符」上线；2027-01-01 v2 改为真正的墙线迷宫（docs/59 v2）；同日 v3 加入成对传送阵（普通可选捷径 / 困难必经 / 极限两对+锁定+单向诱饵），规则与生成见 **docs/design/67-rune-maze-portals.md**。
> 规则仍保留“按顺序过符眼 + 不可重描 + 可回刀撤销”，但盘面从「实心障格 + 蛇形路径」换成「随机回溯完美迷宫 + 编织回路 + 墙线渲染」，界面改为 460×306 宽面板，不再空一大截。

## 0. 取经（参考）

- Jamis Buck《Mazes with Blockwise Geometry》：迷宫有三种画法——线式（线是路）、线式墙（线是墙、空白是路）、块式（2n+1 网格的厚墙）。本版采用**线式墙**：走廊格是地板，格与格之间按位掩码画墙线。
- 递归回溯（recursive backtracker）生成完美迷宫：长而曲折的走廊、深死胡同，最像“正常迷宫”；相比 Prim/Kruskal 的碎死胡同更耐走。
- **Braiding（编织）**：扫描度为 1 的死胡同，按比例打通一堵内墙制造回路；braid 0=又难又绕、braid 1=开放多环。本版按难度取 0.45/0.35/0.25，错误回退更宽容。
- 迷宫设计节奏：入口/出口放在边界并留缺口、地标（符眼）放在需要判断的位置、回路提供路线比较、死路控制回退成本。
- 视觉可读性：地板暗、墙线亮且粗细一致（2px）、外墙完整只留进出口、已刻路径高亮连线、当前格白框。

## 1. 规则（墙位掩码）

- 棋盘 n×n 格：`n = runeMazeBase + 难度 × runeMazeStep`（默认 9/11/13）；符眼数 `rows = runeEyesBase + 难度 × runeEyesStep`（默认 3/4/5）；两者均可在 `glory_craft.json` / `Rules` 调整（范围 5~19 与 1~9，见 docs/69）。
- `walls[cell]` 为 4 位掩码：bit0=N、bit1=E、bit2=S、bit3=W，位为 1 表示该方向有墙。`grid[cell]`：`1=走廊，2=起点(入口)，3=终点(出口)，4+k=第 k 个符眼`；所有格都是走廊，通行只看墙。
- 入口在左边界随机行（西侧外墙留缺口）、出口在右边界随机行（东侧外墙留缺口）。
- 方向键 / WASD 四方向：若当前格该方向有墙 → 「刻歪 · 撞墙」原地不动；越界同理。
- **回刀**：踩回上一步所在格 = 撤销最后一步（可连撤到入口）；不计刻歪、计步；撤销后的格可再进。
- **符眼**：必须按 1→2→… 顺序进入；踩到没轮到的符眼算刻歪、不进格；已点亮符眼（编号 < next）回刀后再经过允许通行并保持点亮。
- **出口**：符眼未点全时走出口算刻歪、不进格；点全后走进出口 `done=true`。
- 无硬性倒计时。

## 2. 计分（`Trial.quality`，与 v1 相同）

```
slack = round(par × Rules.runeSlack)          // 默认 0.15
extra = max(0, steps − par − slack)
raw   = 1 − errors × wallPenalty − (extra / par) × slowPenalty
q     = clamp(raw, floor, caps[difficulty])   // .25 / .70/.90/1.00
```

- `par` = 入口→出口最短路步数（符眼都摆在这条最短路上且按顺序经过，所以点全符眼再到出口的最短步数就是它）。
- 一次刻歪 −0.08；步数超出 `par + 15%` 的部分按 `slowPenalty=0.45` 线性扣。

## 3. 生成（`Trial.carve(Rules)`，两端同 seed 同迷宫）

- **完美迷宫**：随机回溯（递归 DFS 的迭代版，栈 + 随机邻居），每格初始四面墙，向未访问邻居凿通。全格连通、任意两格唯一通路。
- **编织回路**：收集恰好 3 面墙的死胡同格，打乱后按 `runeBraid = runeBraidBase + 难度 × runeBraidStep`（默认 0.45 / 0.35 / 0.25）比例打通一堵内墙，制造环、减少回退成本。
- **入口/出口**：左边界随机行入口（清西侧外墙位）、右边界随机行出口（清东侧外墙位），两者不同行。
- **目标长度**：BFS 最短路长度须落在 `[round(runePathMin×n), round(runePathMax×n)]`（默认 2.0n ~ 2.8n：普通 18~25、困难 22~31、极限 26~36 步）；不满足就换种子重试，最多 32 次；仍不满足取首个候选；极端兜底为横穿走廊（清一列东/西墙）。
- **符眼**：沿最短路按 `idx = round((k+1)×steps/(eyes+1))` 等距摆放（严格递增、不重合、不在首尾）。
- 结果写入：`cols=n, rows=eyes, walls, grid, par=最短路径步数, goal, position=入口, trail=[入口], trailLen=1, solution=最短路`（`solution` transient，仅供测试/检查，不下发）。
- 确定性：全程单条 `java.util.Random(seed ^ 0x9E3779B97F4A7C15L)`，服务端与客户端同 seed 同结果。

## 4. 界面（`CraftScreen`，460×306 宽面板）

- `runeTrialMode()` 纳入 `wide`（bw=460, bh=306），与打磨试炼同宽。
- 左侧棋盘区 244px：`cs = min(24, 216/n)`（9×9→24px、11×11→19px、13×13→16px），`size = n×cs`，`left = x+16+(244-size)/2`，`top = y+36`。
- 绘制层次：深底框(`#0F0A06`) → 铜框(`FRAME`) → 地板(`#2C2117`) → 已走格提亮(`CELL`) → 已刻路径中心连线(`#E7C07A`，粗 `max(3,cs/5)`) → **墙线**(`#B0803C`，2px，按 `walls` 每位画在格边，外墙自带、进出口留缺口) → 起点金点 / 出口金双圈 / 符眼方块（绿=已点亮、金+白框=下一个、铜=未轮到；格内用 `runeDigit` 画 1..N 数字） → 当前格白框。
- 右侧信息栏 `x+262`：标题「灵纹迷宫」、操作说明（方向键/WASD、按 1→N 顺序过符眼再走出口）、状态（`符眼 k/N`、`步数 s / 标准 par`、`刻歪 e`）、三条规则提示（回刀、亮线为已刻路径、撞墙/乱序/提前出口=刻歪）、`feedback` 一行。
- 底部按钮：`放弃并重选`(x+16, y+276, 208)、`保存并返回`(x+236, y+276, 208)；rune 分支绘制后直接 `return`，不会叠加旧版 y=194 的按钮。
- 输入（沿用 v1 审计修复）：`keyPressed` 只登记新按下方向（忽略 GLFW 自动重复）；`tick()` 用 `runeMask()` 位图驱动 `runeStep()`，≥70ms 一步、顶墙/非法后停发直到松手或换向，后按方向优先，打开界面时已按住的键不触发首步。

## 5. 涉及文件

- `craft/Trial.java`：新增 `walls` 字段；`carve(Rules)` 重写为 `perfectMaze/braidMaze/bfsPath/buildBoard`；`accept` 的 rune 分支改为墙位判定（撞墙/边界/符眼/出口/回刀/旧痕）；`quality` 不变。
- `craft/Rules.java`：新增 `runeBraidBase=.45f`、`runeBraidStep=-.10f`、`runePathMin=2.0f`、`runePathMax=2.8f`（校验同步）；旧 `runeObstacleBase/Step` 与 `maze*` 字段保留但 rune 不再使用。
- `craft/CraftServer.java`：恢复 rune 试炼时增加 `walls` 完整性校验（旧版存档无 `walls` 不再恢复，避免崩溃）。
- `client/ui/CraftScreen.java`：rune 试炼改为 460×306 宽面板 + 迷宫/路径/符眼渲染 + 右栏信息；`runeTrialMode()` 纳入 wide；done 提示位置下移。
- `craft/TrialChecks.java`：尺寸/par 断言改为新难度（`cols=9+2d`、`par∈[2.0n,2.8n]`、`walls` 同 seed 一致）。
- `CraftTrialTest`：`board()` 白盒盘加 `walls`（全通）；确定性循环改为 9/11/13 与 par 区间；盘面不变量改为墙迷宫（墙对称、边界开口、BFS 全连通、解路径不穿墙且按序过符眼、par 在区间）；其余规则测试不变。

## 6. 验证

- `gradlew test`：59 个测试类、351 项全部通过（2027-01-01）。
- `TrialChecks`：三档各 256 个种子沿 `solution` 全解通过。
- 样本（普通难度 seed=7）：9×9、3 符眼、par=25；迷宫 ASCII 与预览 `GloryForge-灵纹迷宫预览.svg` 可见完整墙线、回路与死胡同。

## 7. 历史（v1 审计修复，2026-12-31）

- v1 刻盘阶段的修复：符眼「应先刻符眼 N+1」误判、障格密度、GLFW 自动重复绕过 70ms 节流、多键优先级摆头、旧存档盘面残缺除零、生成奇偶对齐——这些规则/输入处理都已延续到 v2（墙判定取代障格判定，`walls` 纳入完整性校验）。
