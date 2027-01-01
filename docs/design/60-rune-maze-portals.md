# 60. 灵纹迷宫：传送阵（v3）

> 2027-01-01 在 docs/59 v2 墙线迷宫之上加入「传送阵」。目标：让迷宫多一点路线判断和记忆点，同时不破坏“按序过符眼、旧痕不可再入、可回刀”的底层规则。

## 1. 规则

### 1.1 基础传送

- 传送阵**成对**出现：第 p 对为 A 端 / B 端（格下标存在 `Trial.portals[2p]` / `portals[2p+1]`），在界面上显示为 **A、B**（第二对为 **C、D**）的方块，不会与起点、出口、符眼重合。
- **踩上即传**：走进 A 端（或双向时的 B 端）的那一步，会立刻**跨墙**落到另一端，不经过中间格。
- **步数**：走进传送阵记 1 步，传送本身再记 1 步（`steps += 2`；普通走一步只 +1）。传送后的 `trail` 同时刻入 A、B 两格。
- **旧痕**：因为两端都进入 `trail`，按“旧痕不可再入”的既有规则，每对传送阵一局中天然只能使用一次；“双向”指**先踩哪端就跳向另一端**（从 B 端进也会回到 A 端），不是可以反复来回。
- **单向**：`portalOneWay[p] = true` 时只有 A 端触发 A→B；B 端是普通地板（踩上去不传送）。
- **落点保护**：如果落点已经是旧痕（例如单向 B 端被提前走过），传送**不发动**，按普通地板刻下（计 1 步，不扣刻歪），并提示“传送失效 · 落点已被刻过”。落点若与符眼/出口重合同理（生成器保证不会发生）。
- **符眼联动（锁定）**：`portalLock = true` 时，符眼全部点亮前传送阵是**未激活**的（暗色细框）；此时踩上去按普通地板处理并提示“传送阵未激活 · 先点齐符眼”，且照常计入旧痕（这对传送阵就废了）。点齐全部符眼后传送阵才亮起可用。
- **回刀与撤销**：
  - 原规则不变：踩回上一步所在格 = 回刀，撤销最后一步（计 1 步、不计刻歪）。
  - 新增回刀键 **Z / Backspace**（`Trial.KEY_UNDO = 4`）：撤销最后一步。如果最后一步是传送，则**连 A、B 两端一起撤回**（回到 A 端，传送阵恢复未使用状态，可以再次触发）。按一次撤一步，按住不会连发（`keyReleased` 复位）。
  - 走上传送落点后若想反悔：按 Z 即可撤回整次传送，不必绕路。
- **刻歪**：撞墙、边界、旧痕（非上一步）、乱序符眼、提前进出口，仍按原规则 `errors + 1`。传送本身不产生刻歪；被锁/失效/落点已刻时都只是“不发动”，不算错。

### 1.2 难度表（默认，`Rules` 可改）

| 难度 | 棋盘 / 符眼 | 传送对数 | 配置 | par / 标准步数 |
|---|---|---|---|---|
| 普通 0 | 9×9 / 3 | 1（A↔B，双向） | **可选捷径**：两格放在见证路径外的支路口，路径本身不经过它们；踩上 A（或 B）也会跳到另一端，节省约 3~8 步，但不走也不影响通关 | 不传送的最短路长度（`L0`），传送后步数可以小于 par |
| 困难 1 | 11×11 / 4 | 1（A↔B，双向） | **必经**：主传送在见证路径上、被 BFS 最短路实际使用；跳过 `4~12` 步（`runePortalMinSkip ~ runePortalMaxSkip`） | 含传送的最短路步数（`L0 - skip`） |
| 极限 2 | 13×13 / 5 | 2（A↔B 双向 + C→D 单向） | 主对同困难（必经）；**C→D 为单向诱饵**：两格都不在见证路径上，踩 C 会跳到远离主路线的 D（吃亏）；**符眼全亮后传送阵才激活**（主对与诱饵对统一锁定） | 含主传送的最短路步数 |

- 传送的“省步”定义：在直路路径下标 `i`（A）、`j`（B）之间使用传送，等价于把 `j-i` 步的走法换成“进 A 1 步 + 传送 1 步”，共省 `j-i-1` 步。困难/极限至少 `runePortalMinSkip`（默认 4），至多 `runePortalMaxSkip`（默认 12）。
- 极限主对放在所有符眼**之后**（`pickIndices(1, posA-1, eyes)`）：保证玩家点齐符眼时刚好可以踩上传送阵。
- 见证路径（`solution`）允许出现一次“相邻两项不相邻”的传送跳跃；其余相邻两项都正交且不穿墙。`par = solution.length - 1` 对含传送的路径仍然成立（一次跳跃就是 1 步）。

## 2. 生成（`Trial.carve(Rules)`）

- 基础迷宫与 v2 相同：随机回溯完美迷宫（`perfectMaze`）→ 编织死胡同（`braidMaze`，0.45/0.35/0.25）→ 左边界入口、右边界出口留缺口。
- **每个迷宫最多尝试 10 组随机起终点行**（`START_PAIRS`，增加最短路长度的命中率），外层最多 48 个迷宫（`MAZE_ATTEMPTS`）；每个难度实测 3000 个种子 0 失败、无兜底。
- 带传送的最短路：`bfsPathWithPortals(walls, n, start, goal, portals, oneWay)`。墙边、传送边都记 1 步；单向对只加 `A→B` 有向边；双向对加 `A→B` 与 `B→A`。返回的格序列里传送跳跃表现为相邻两项不相邻。
- **普通（`tryOptional`）**：
  1. 先按 v2 得到 `L0∈[2.0n,2.8n]` 的普通最短路 `path`；
  2. 枚举 `2 ≤ t`、`u ≥ t + minSkip + 2`、`u ≤ L0-1`，要求 `[t,u]` 的两侧容量够放 `eyes` 个符眼；
  3. 在 `path[t]` 与 `path[u]` 的**路外相邻格**各取一端（要求曼哈顿距离 ≥3）；
  4. 符眼只放在 `[1,t-1]` 与 `[u+1,L0-1]`（按两侧长度比例分配数量，`splitEyes`）——这样传送捷径不会跳过任何符眼；
  5. `par = L0`，`solution = path`（不经过传送阵）。
- **困难/极限（`tryRequired`）**：
  1. 要求 `L0 ∈ [minLen + minSkip, maxLen + maxSkip]`，选 `par ∈ [max(minLen, L0-maxSkip), min(maxLen, L0-minSkip)]`，`skip = L0 - par`；
  2. 在普通路径上挑主对 `A=plain[i]`、`B=plain[i+skip+1]`（曼哈顿距离 ≥3）：普通随机在 `[1, par-1]` 取 `i`，锁定模式要求 `i ≥ eyes+2` 且 `i ≤ par-2`；
  3. 用 `bfsPathWithPortals` 复算含传送最短路：必须恰好长度 `par`、恰好一次跳跃且为 `A→B`；否则换点；
  4. 极限再选一对**路外**单向诱饵 `da→db`（曼哈顿距离 ≥4），要求加入后最短路**逐格不变**（说明诱饵不抢主路线）；
  5. 符眼：不锁定时沿见证路径（`par`）按下标等距摆放、避开传送两端；锁定时全部放在 `[1, i-1]`（即主传送 A 之前）。
- 兜底 `carveFallback` 仅作最后保险（横向走廊、无传送阵）；实测未触发。
- 确定性：整条流程只用 `new Random(seed ^ 0x9E3779B97F4A7C15L)`，服务端和客户端同 seed 同结果。

## 3. 配置（`Rules` / `glory_craft.json`）

```json
"runePortalPairs":    [1, 1, 2],
"runePortalOptional": [true, false, false],
"runePortalLock":     [false, false, true],
"runePortalDecoy":    [false, false, true],
"runePortalMinSkip":  4,
"runePortalMaxSkip":  12
```

- 数组按 `[普通, 困难, 极限]`。`runePortalPairs[d]=0` 即关闭该难度传送阵（回退为纯 v2 墙线迷宫）；`runePortalDecoy[d]=true` 时第二对为单向诱饵（仅当对数 ≥2）；`runePortalLock[d]=true` 时符眼全亮前传送阵不激活。
- 旧配置文件缺少这些字段时 `Rules.load` 会回填默认值并照常通过校验。
- 存档兼容：`Trial.portals` / `portalOneWay` / `portalLock` 随 `craftSave` 序列化；旧存档没有传送阵字段时按 `portals == null` 处理（0 对，不崩溃）；`CraftServer.show` 恢复时额外校验 `portals` 长度为偶数且 ≤ 8，并补齐数组空值。

## 4. 界面（`CraftScreen`）

- 棋盘上：A/B（或 C/D）画成方块——激活为亮青底 + 深色 3×5 像素字母；已用或单向出口端（C→D 的 D）为**暗灰**；锁定未激活为暗底细框 + 暗字母。传送格不遮挡墙线。
- 传送后 450ms 内：从发出端到落点画一道渐隐光弧（`PORTAL_FX` 青色），并在落点画一圈向外扩散的脉冲方框（`Trial.portalFxFrom/To/At`，transient，仅客户端本地 `accept` 时记录）。
- 右栏：
  - 传送说明：`传送 A↔B · 踩上即传 1 步`；极限追加 `C→D 单向诱饵（只去不回）` 与锁定状态 `符眼已亮 · 传送阵激活` / `符眼全亮后传送阵才激活`；
  - 操作提示：`回刀：踩上一步 / Z 撤回传送`。
- 输入：方向键/WASD 不变；新增 **Z / Backspace** 回刀（走 `play(Trial.KEY_UNDO)`，`keyPressed` 只在首次按下时发一次，`keyReleased` 复位）。

## 5. 涉及文件

- `craft/Trial.java`：新增 `portals / portalOneWay / portalLock` 与 transient 光弧字段；`carve` 拆为 `tryPlain / tryOptional / tryRequired`，新增 `bfsPathWithPortals / pickIndices / splitEyes / offPathNeighbors / jumpIndex` 等；`accept` rune 分支新增 `KEY_UNDO` 回刀与传送分支；`quality` 不变。
- `craft/Rules.java`：新增 4 个按难度数组 + `runePortalMinSkip/MaxSkip`；`load` 回填默认值；校验同步。
- `craft/CraftServer.java`：`show` 恢复旧试炼时的 `portals` 校验与空值补齐。
- `client/ui/CraftScreen.java`：传送阵方块/字母/灰色/锁定/光弧绘制；右栏说明；Z/Backspace 输入与 `keyReleased`。
- `craft/TrialChecks.java`、`CraftTrialTest.java`：`solve` 支持传送跳跃；盘面不变量加入传送校验；新增 5 个传送规则用例。

## 6. 测试与验证

- `CraftTrialTest` 新增：
  - `runePortalTeleportsBothWaysAndCountsTwoSteps`：双向传送、落点刻入、`steps += 2`、trail 长度 = 步数 + 1；
  - `runePortalOneWayOnlyFiresFromA`：单向对 A→B 触发、B 端普通地板；
  - `runePortalLockWaitsForAllEyes`：未点亮符眼时锁定不传送，点亮后激活；
  - `runePortalUndoWithKeyRetractsTeleport`：`KEY_UNDO` 撤回整次传送（回到 A、两端解除旧痕、传送阵可再次使用）；
  - `runePortalDestinationAlreadyCarvedDoesNotFire`：落点已是旧痕时不发动、按普通地板计 1 步；
  - `runeBoardInvariantsHoldAcrossSeeds`：对数/端点/单向/锁定配置、主对在路径上且只跳一次、诱饵在路径外、极限符眼全在跳跃点之前、必需传送跳过 ≥ `minSkip`、普通传送在路径外、par 在目标区间。
- `TrialChecks`：三档各 256 种子沿 `solution`（含传送跳跃）全解，`portalCount` 与配置一致。
- 额外压力脚本（非仓库文件）：三档各 3000 个种子，盘面不变量 0 失败；普通 par 18~25（均值 21.0）、困难 22~31（均值 25.0）、极限 26~36（均值 30.4），跳过步数 4~12。
- 全量 `gradlew test`：59 个测试类、356 项全部通过（2027-01-01）。
