# 70. 灵纹迷宫加难小巧思（第一轮实现）

> 对应 docs/69 的盘点，本轮把「调参 + 信息遮挡 + 新机制」里改动可控、能立刻提升决策密度的几项落地；动态门、墨灵/步数预算、每局随机词缀仍留在 69 号文档作为后续备选。
> 默认数值来自 docs/69 的建议，均按难度 `[普通, 困难, 极限]` 放在 `Rules`（`glory_craft.json`）里，旧配置会自动迁移/回填。

## 1. 调参（新默认）

| 字段 | 旧默认 | 新默认 | 作用 |
|---|---|---|---|
| `runeBraidBase` / `runeBraidStep` | 0.45 / -0.10 → 45%/35%/25% | **0.15 / -0.05 → 15%/10%/5%** | 大幅减少回路，死胡同变多，走错要回刀而不是绕一圈回来 |
| `runeSlack` | 0.15 | **0.05** | 超过标准步数 5% 就开始按 `slowPenalty` 扣品质 |
| `wallPenalty` | 0.08 | **0.12** | 一次刻歪扣得更多（撞 6 次掉 0.72） |
| `slowPenalty` | 0.45 | **0.60** | 多绕路 / 超次回刀的步数代价更重 |

迷宫仍能稳定生成：三档各 2000 个种子全部沿见证路径走通（`steps == par`、零刻歪、品质=难度上限），`par` 仍落在 `[runePathMin, runePathMax] × n`（实测普通 18~25、困难 22~31、极限 26~36）。

## 2. 只标下一个符眼（`runeNumberNextOnly`，默认 `[true,true,true]`）

- 顺序模式（普通/困难）：已点亮符眼显示绿色+编号；**下一个**符眼显示金色+白框+编号；其余未点亮符眼只画暗色小菱形，**不显示编号/高亮**。
- 玩家仍看得到所有符眼的位置（暗点），但必须自己对着「下一个金色符眼」规划路线，不能照着 1→2→3 连走。
- 自由顺序模式（极限）下所有符眼保留编号（编号只是名字，顺序不限）。
- 纯客户端表现（`CraftScreen.rune` 绘制分支），不改判定。

## 3. 回刀限次（`runeUndos`，默认 `[3,2,1]`，-1=不限）

- `Trial.undosUsed` 记录已用次数（旧存档缺省 0=未用，仍给满额）。
- 「踩回上一步」与 Z / Backspace（`Trial.KEY_UNDO=4`）共用次数；回刀传送时整次传送（A、B 两端）算 1 次。
- **超出免费次数后仍可回刀**，但每次记一次刻歪（`errors+1`，提示「回刀（超次）· 刻歪」），这样玩家不会被困在死胡同里，试错也有真实成本。
- 客户端右栏显示「回刀 剩 N 次 / 0（再回记歪）/ 不限」。
- `Trial.undosLeft(Rules)`、`Trial.undoLimit(Rules)` 为两端共用查询。

## 4. 冰面滑行格（`runeIceCount`，默认 `[0,1,2]`）

- `Trial.ICE = 13` 是新的 `grid` 编码，DATA 层仍是可走格；`placeIce` 只在**见证路径之外、非传送阵**的普通走道上随机摆放（同一 `seed` 结果确定）。
- 进入冰面后自动沿当前方向继续滑：
  - 下一格是普通走道 → 滑进去并停下；
  - 下一格还是冰面 → 继续滑；
  - 下一格是墙/边界/符眼/出口/传送阵/旧痕 → 停在当前冰面格。
- 滑过的每一格都写进 `trail`、计入 `steps`，滑行不额外算刻歪；停在冰上时下一回合可换方向。
- 画面：冰面格蓝底 + 上下冰沿高光，滑过后颜色加深。
- 不放在见证路径上，因此不影响生成解与 `par`；只在探索岔路时制造「从哪个方向踩进去」的判断。

## 5. 符眼自由顺序（`runeFreeEyeOrder`，默认 `[false,false,true]`）

- 开启后任意符眼可随时点亮：`Trial.eyeMask` 记录已点亮位图，`next = bitCount(eyeMask)`（UI 的 `x / N` 仍可沿用）；出口在所有符眼点亮后才放行。
- 极限难度默认开启；生成器仍按顺序摆符眼并产出保证可用的见证路径，`par` 即该路径步数（自由顺序只会让玩家有更多路线选择，不会更难走）。
- 已点亮的符眼回刀后再进入仍允许并保持点亮（`eyeLit/eyeNext/eyesDone` 统一封装）。
- 顺序模式（普通/困难）保持原有「必须先点编号小的、乱序=刻歪」规则。
- 旧存档没有 `eyeMask/freeEyeOrder` 字段时按 0/false 处理，仍是顺序模式。

## 6. 迷雾视野（`runeFogRadius`，默认 `[0,0,0]`，可选）

- 客户端按 `trail` 计算可见格：已刻路径任意格曼哈顿距离 ≤ 半径的格子可见；未探索的格不画地板/墙/符眼/传送阵（暗底）。
- **默认关闭**：迷雾探索会让步数远超 `par`，而品质公式按超出步数扣分，容易把极限难度压到保底；因此作为自选硬核项（配置里改成 `[0,1,1]` 等即可打开），实现与测试保留。
- 当半径 > 0 时右栏会多一行「迷雾 r 格」。

## 7. 旧配置迁移

`Rules.configVersion` 新增（新生成配置为 1）。读取没有该字段的旧 `glory_craft.json` 时：

- `wallPenalty/slowPenalty/runeSlack/runeBraidBase/runeBraidStep` 若**字段缺失或仍等于旧默认值**，自动换成新默认；玩家手动改过的值保持不动；
- 新增数组字段（`runeNumberNextOnly/runeUndos/runeFogRadius/runeIceCount/runeFreeEyeOrder`）缺失时回填默认；
- 迁移完成后写回 `configVersion=1`（下次不再迁移）。

## 8. 涉及文件与测试

- `craft/Rules.java`：新默认值、5 个新配置数组、配置校验、旧配置迁移。
- `craft/Trial.java`：`ICE` 编码与 `placeIce`；`undosUsed/freeEyeOrder/eyeMask`；`accept` 的 rune 分支（回刀超次记歪、自由顺序符眼、冰面滑行、出口/传送阵锁定统一用 `eyesDone()`）；`undoLimit/undosLeft/eyeLit/eyeNext/eyesDone/trailCount`。
- `client/ui/CraftScreen.java`：rune 渲染重写（冰面、只标下一个符眼、自由顺序、迷雾可选、右栏信息动态排布）。
- `CraftTrialTest`：新增 `runeUndoIsLimitedPerDifficulty`、`runeFreeEyeOrderAllowsAnyOrder`、`runeIceSlidesUntilBlockedAndCountsEveryCell`，并扩展盘面不变量（冰面数量/不占见证路径、自由顺序开关、符眼计数排除冰面）。全量 67 个测试类、399 项通过（2027-01-01）。
- 压力验证：三档各 2000 个种子走完见证路径全部通过（par 18~25 / 22~31 / 26~36，零失败）；`TrialChecks` 三档各 256 种子通过。

## 9. 后续仍可做（留待 69 号文档）

- 动态门 / 封印：**已在 docs/71 实现**（封印格，点亮符眼后解封）。
- 墨灵追赶 / 步数硬预算：与现有的步数—品质公式重叠，等确定是否要「直接判负」再做。
- 每局随机词缀：**已在 docs/71 实现**（极限默认开启，六条词缀，同一 seed 固定）。
