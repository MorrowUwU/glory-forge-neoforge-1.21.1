# 74. 灵纹迷宫 v4 实现记录：可擦改的一笔刻符

> 把 docs/73 的 v4 提案落地：删掉「刻歪扣分 + 限次回刀」，改成「退一步 / 重刻都免费不限次」的一笔刻符；难度由「找最短合法铭纹」（决策段筛选 + 自由顺序最优标准）承担。
> 本文记录实际实现、与提案的差异、实测分布与测试。
> 后续调整见 **docs/design/75-rune-maze-single-mode-fog.md**：去掉普通/困难两档，只保留单一 11×11「永久迷雾 + 逐个显现符眼」模式，随机词缀整套取消（含步数零容忍）。

## 1. 规则与判定（`Trial.accept` 的 rune 分支）

| 情况 | v3（旧） | v4（现在） |
|---|---|---|
| 撞墙 / 边界 | `errors++`，原地 | 原地不动，提示「此路不通 · 前方是墙/边界」，**不扣分** |
| 踩没轮到的符眼（顺序模式） | `errors++`，原地 | 原地，提示「应先刻符眼 N+1」，**不扣分** |
| 踩未解封的封印 | `errors++`，原地 | 原地，提示「封印未解 · 需点亮 N 个符眼」 |
| 符眼未点全进出口 | `errors++`，原地 | 原地，提示「符眼未点全 k/N」 |
| 踩非上一格的旧痕 | `errors++`，原地 | 原地，提示「灵纹不能碰到自己」，**不扣分** |
| 踩回上一格 | 回刀 1 次（计入限次，超次记刻歪） | **退一步**：擦掉最后一格，免费不限次 |
| `Z` / `Backspace`（`KEY_UNDO=4`） | 回刀 1 次（限次） | **退一步**，免费不限次；最后一步是传送则连 A、B 两端一起擦 |
| `R`（新增 `KEY_RESTART=5`） | — | **重刻**：整条清空、回到入口、符眼全灭，免费不限次 |
| 结算 | `1 − errors×0.12 − extra/par×0.60` | 只看最终铭纹长度：`1 − extra/par×0.60` |

- **擦掉经过符眼的格子，符眼随之熄灭**（新增 `recomputeEyes()`）：每次退一步/重刻后按当前 trail 重算 `next` / `eyeMask`。这是提案没写、实现时必须补的一条——否则玩家可以「逐个摸符眼再擦回去」，最后只刻一条入口→出口的直线就拿满分。现在**最终留下的那条线本身必须经过所有符眼**。
- 顺序模式（普通/困难）仍要求 1→N；自由顺序（极限）任意顺序，点全才放进出口。
- `errors` / `undosUsed` / `runeUndos` 字段保留以兼容旧存档与旧配置，但不再参与结算；`undoLimit()/undosLeft()` 保留并恒返回 -1。
- 传送阵判定不变（踩上即传、落点已刻过则失效、`portalLock` 时符眼全亮前按普通地板）；冰面滑行、封印判定不变。
- 新增 `carvedLength()` = `min(trailLen, trail.length) - 1`，界面与结算共用。

## 2. 结算（`Trial.quality`）

```
len   = carvedLength()                       // 最终铭纹长度（含传送落点、滑过的冰面格；退一步/重刻不留痕迹）
slack = round(par * (tight_steps ? 0 : runeSlack))   // 默认 5%
extra = max(0, len - par - slack)
raw   = 1 - extra / par * slowPenalty         // slowPenalty = 0.60
q     = clamp(raw, floor=0.25, caps[difficulty])     // 0.70 / 0.90 / 1.00
```

- 例：par=20 时铭纹 ≤21 格满额；22 格 → `1 − 0.6/20 = 0.97`；`tight_steps` 下 21 格就是 0.97。
- 要拿满额（普通 0.70 / 困难 0.90 / 极限 1.00）= 要找到长度 ≤ par+slack 的那条路线；试错多少次、画错多少笔都不影响成绩，只影响你自己的时间。
- 品质上限不变，铭文等级/成功率计算链路不变（`CraftServer.apply` 未改）。

## 3. 生成算法 v3（`Trial.carve`）

1. **编织调回中高**：`runeBraidBase=0.35, runeBraidStep=0.10` → 普通/困难/极限 = 35%/45%/55%，让图上有环、路线有得选（实测环数均值 3.3 / 6.3 / 10.3）。
2. **决策段筛选（nearTie）**：
   - 把见证路线按必过节点（入口、各符眼、出口）切段；对每段用「格子 × 是否已偏离本段见证边」的状态 BFS 求**备选路线**长度 d2（偏离 = 至少走过一条不属于本段见证路径的边；**备选不许经过见证路线其他段的格子**，因为一笔刻符不能踩旧痕；传送跳跃按同一对传送阵的边处理）。
   - `d2 − d1 ≤ NEAR_TIE_GAP(3)` 记一段「近备选决策段」。普通要求 ≥1 段、困难/极限 ≥2 段，不满足就换候选（沿用 `MAZE_ATTEMPTS×START_PAIRS` 预算，全不满足时取第一个可用候选，仍保证可解）。
   - 指标由包内可见的 `Trial.nearTieSegments(...)` 提供，测试与生成器共用同一口径。
3. **自由顺序最优标准**（极限默认，或 `free_order` 词缀）：
   - 对 `(格子 × 已点亮符眼位 × 已用传送位)` 状态图做 BFS，求「从入口点亮全部符眼再到出口」的最短路线；`portalLock` 时传送边只在符眼全亮后可用、每对传送阵只能用一次；符眼未点全不可进出口。
   - 只有重建出的路线是**不重复格子的简单路线**且通过合法性校验（相邻/传送跳、锁定约束、经过全部符眼）时才采用；若其长度 ≥ `runePathMin×n` 且比原见证路线更短，就替换 `par` 与见证路线；否则保留原见证路线。
   - 与提案的差异：提案写的是关键点 bitmask DP，实际实现用等价的状态 BFS——DP 只按关键点距离算会允许「同一对传送阵用两次 / 各段路径互相重叠」，得到的下界不一定能落成一条合法的一笔路线；状态 BFS 直接把约束带进来，重建后再验一遍简单性。
4. **机制默认位置**（v4 新默认）：
   - 传送阵：三档 1 对，仍是**最优路线会经过的捷径**（实测 2000×3 全部经过，跳过步数仍在 4~12）；第二对单向诱饵默认关（`runePortalDecoy={false,false,false}`、`runePortalPairs={1,1,1}`），旧默认 `{1,1,2}` 会被迁移升级。
   - 封印：`runeGateCount={0,0,2}`——普通/困难不摆（顺序模式下沿路自动解封只是装饰），极限 2 个（需求 1 与 3），在自由顺序下挡住「先绕去后区」的路线；实测 4000/4000 个封印都在见证路线上。
   - 冰面：`runeIceCount={0,1,2}` 不变；困难 96.1% 的局冰面全在主路线（1921/2000），极限 95.0% 的冰格在主路线（4455/4690），其余贴近主路线。
   - 词缀：`no_undo` 退役（池里残留也跳过）；默认池 `mist,free_order,ice,portal_lock,tight_steps`，极限实际抽到 mist / ice / tight_steps 三条（同难度已成规则的 free_order、portal_lock 自动跳过）。
5. **配置迁移 `configVersion=3`**：v0→v1→v2→v3 链式；v2→v3 只升级仍等于 v2 默认值的字段：`runeBraidBase .15→.35`、`runeBraidStep -.05→.10`、`runeGateCount {1,2,3}→{0,0,2}`、`runePortalDecoy {F,F,T}→{F,F,F}`、`runePortalPairs {1,1,2}→{1,1,1}`、旧词缀池→新词缀池；玩家改过的值不动。

### 3.1 默认难度阶梯

| | 普通 | 困难 | 极限 |
|---|---|---|---|
| 棋盘 | 9×9 | 11×11 | 13×13 |
| 符眼 | 3（顺序） | 4（顺序） | 5（自由顺序） |
| 编织 | 35% | 45% | 55% |
| 传送阵 | 1 对（最优路线经过） | 1 对 | 1 对（锁定到符眼全亮） |
| 封印 | 0 | 0 | 2 |
| 冰面 | 0 | 1 | 2 |
| 词缀 | 关 | 关 | 开（mist / ice / tight_steps） |
| 品质上限 | 0.70 | 0.90 | 1.00 |
| 主要玩法 | 逐段找最短路 | 环里比长短 | 规划访问次序 + 过封印 + 用传送 |

## 4. 界面与输入（`CraftScreen`）

- **R = 重刻**：`keyPressed(82)` 去抖（`runeRestartDown`，`keyReleased` 复位）→ `play(KEY_RESTART)`；Z / Backspace 维持去抖。
- **撞墙检测**：不再看 `errors`；`runeStep` 记录动作前的 `(position, trailLen)`，两者都没变就认定这步没走成 → 同方向停发直到松手/换向（冰面滑停的停发逻辑保留）。
- **右栏精简**（原 10+ 行 → ≤9 行）：目标两行 / `符眼 k / N` / `铭纹 x / 标准 par`（超标准变金） / 传送阵（+锁定状态） / 词缀 / 机制行（冰面·封印·迷雾） / `Z 退一步 · R 重刻 · 不限次` / `亮线是已刻灵纹，不能碰线` / 反馈行（y=240）。
- 去掉所有「刻歪」「回刀次数」字样；符眼、封印、传送阵、冰面渲染与迷雾逻辑不变。

## 5. 测试与实测

- `CraftTrialTest`（22 项，改/增）：
  - 新增/改写：`runeUndoPopsBackAndSelfTouchIsBlockedWithoutPenalty`、`runeEyesMustBeLitInOrderAndBeforeGoal`、`runeUndoUnlightsErasedEye`、`runeUndoAndRestartAreFreeAndUnlimited`、`runeQualityUsesCarvedLengthAndSlack`、`runeInputGuardsAndBlockedActionsAreFree`、`runeFreeEyeOrderAllowsAnyOrder`、`runeGateBlocksUntilEnoughEyesLit`、`runeIceSlidesUntilBlockedAndCountsEveryCell`、`runeAffixRollsDeterministicallyAndForcesEffects`。
  - 盘面不变量（3 档 × 120 种子）新增：`nearTie ≥ 1/2`；自由顺序 `par == bestFreeOrderPath` 长度；每个符眼恰好经过一次；自由顺序不要求按编号经过；其余（墙对称/连通/传送/封印/冰面/par 区间）保留。
  - `solve()` 沿见证路线走完：`errors==0`、`steps==par`、`carvedLength==par`、`quality==caps[d]`。
- `TrialChecks`：撞墙改为「不扣分 + 反馈」、R 重刻检查；三档各 256 种子全解通过。
- **全量：67 个测试类、401 项全部通过**。
- 生成分布（2000 种子/档）：

| | 普通 | 困难 | 极限 |
|---|---|---|---|
| par 范围 / 均值 | 18~25 / 20.08 | 22~31 / 24.72 | 26~36 / 29.19 |
| 决策段 nearTie 达标 | 2000/2000（均值 3.47/4 段） | 2000/2000（4.32/5） | 2000/2000（4.51/6） |
| 环数均值 | 3.30 | 6.25 | 10.32 |
| 冰格在主路线 | — | 1921/2000 局全中 | 4455/4690 格 |
| 封印在见证路线 | — | — | 4000/4000 |
| 见证路线经过传送阵 | 2000/2000 | 2000/2000 | 2000/2000 |
| 生成耗时（2000 局） | 0.14 s | 0.16 s | 0.24 s |

## 6. 与 docs/73 的差异 / 已知限制

- **自由顺序标准**：用状态 BFS 取代关键点 DP（理由见 3.3）；测试用「再跑一遍 `bestFreeOrderPath` 长度必须等于 par」做不变量。
- **nearTie 筛选几乎不触发重试**：braid 提到 35~55% 后，gap=3 下 100% 的种子一次就达标；实测 gap≤1 时只有约 1% 种子达标、gap=2 时仍 100%——也就是说真正提供「有得选」的是编织比例，nearTie 目前是兜底不变量。若想让筛选真正发力，可把 `Trial.NEAR_TIE_GAP` 调到 1 并同步下调门槛（会显著增加生成耗时并可能落到 fallback）。
- **迷雾词缀**在免费擦改下按「当前 trail 的邻域」显示，擦掉会重新遮住；极限有 1/3 概率抽到 mist，不喜欢的配置里从 `runeAffixPool` 去掉即可。
- 仍未做：墨灵追赶 / 步数硬上限（需新增失败通道，见 docs/71 §6）。

## 7. 涉及文件

- `craft/Trial.java`：`KEY_RESTART`、无惩罚判定、`recomputeEyes()`、`carvedLength()`、`quality` 改按铭纹长度、`rollAffix` 跳过 `no_undo`、`bestFreeOrderPath` / `nearTieSegments`、`Carved` 改存 `eyeCells`、`carve` 接决策段筛选与自由顺序重排、`tryPlain/tryOptional/tryRequired` 适配。
- `craft/Rules.java`：v4 默认值（braid 0.35/0.10、gate {0,0,2}、pairs {1,1,1}、decoy 全关、词缀池、configVersion=3）与 v2→v3 迁移。
- `client/ui/CraftScreen.java`：R 键、撞墙检测改状态比较、右栏精简。
- `craft/TrialChecks.java`、`test/.../CraftTrialTest.java`：断言与模拟器更新。
- 文档：本文件；docs/72、docs/73 顶部加交叉引用。

## 8. 试玩提示

- 操作：方向键 / WASD 落笔（按住可连走）；`Z` / `Backspace` 退一步；`R` 重刻；撞墙、碰线、封印没解、符眼没轮到都只是原地提示，不掉分。
- 目标：用**最短的那条线**点亮所有符眼再进出口。普通 9×9 / 3 眼顺序；困难 11×11 / 4 眼顺序 + 1 冰面；极限 13×13 / 5 眼自由顺序 + 2 封印 + 2 冰面 + 锁定传送 + 随机词缀。
- 玩法心法：先看金色符眼（顺序模式只亮下一个），比较两条环路哪条更短；贴着旧线走不过去（灵纹不能碰到自己），按 Z 擦掉重来不要钱。
