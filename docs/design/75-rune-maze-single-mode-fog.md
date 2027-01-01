# 75. 灵纹迷宫单档 11×11：永久迷雾 + 逐个显现符眼（v4.1）

> 接 docs/74 之后的试玩方向调整：普通/困难两档太简单，去掉；随机词缀整套取消，只要迷雾；步数零容忍退役；迷雾改成「走过之后永久显示，撤回/重刻都不消失」；符眼按 1→2→3→4→5 逐个显现（下一个透雾显示，其余完全不画）。

## 1. 规则变化

- **单一模式**：铭文编辑页不再循环「普通/困难/极限」，固定 **11×11、5 个符眼**，挑战统一按最高档读规则与品质上限（1.00）。编辑页原来的难度按钮换成静态标签「灵纹迷宫 11×11 · 迷雾」；锻造等其它试炼的难度按钮不受影响。
- **符眼逐个显现（顺序 1→2→3→4→5）**：
  - 顺序模式（自由顺序关闭）；开局只显示 1 号符眼；点亮 1 号才显示 2 号，依次到 5 号；已点亮的保持显示。
  - 未轮到的符眼**完全不画**（不再是暗色小点）；把 `runeNumberNextOnly` 设为 false 才回到旧暗点表现。
  - **下一个符眼即使在迷雾里也透雾显示**（金色方块 + 白框 + 编号）；已点亮的必然踩过、已在已探明区。
- **永久迷雾（常驻，半径 1 格）**：
  - 以「走到过的每一格」为中心的十字 5 格逐步照亮，记录在 `Trial.explored` 位图里；**只增不减**——退一步、重刻、撤回传送都不会清除；断线重进/存档读回后仍在。
  - 开局自动照亮入口及上下左右；普通走、踩符眼、传送两端、冰面滑行的每一格都会照亮各自周围。
  - 旧存档没有 `explored` 字段时按当前已刻路径与半径重建（只补当前路径周围，不会凭空点亮）。
- **随机词缀整套取消**：`runeAffixEnabled` 默认三档全关；默认词缀池只留 `free_order, ice, portal_lock` 供手动开启；`mist` 在迷雾半径 >0 时跳过（迷雾已是固定规则），`no_undo`、`tight_steps` 退役（旧配置里残留也跳过）。
- **步数容差**：`tight_steps` 退役后统一 5% 容差，与 v4 结算一致（`1 − max(0, 铭纹 − par − 5%) / par × 0.60`，夹到难度上限）。
- **保留**：1 对传送阵（符眼全亮才激活）、2 个封印（需 1 与 3 枚符眼）、2 格冰面、编织 55%、决策段 nearTie 筛选、退一步 / 重刻免费不限次、撞墙/碰线/未轮到/封印未解只提示不扣分。

## 2. 实现要点

- `craft/Trial.java`
  - 新增字段 `public long[] explored`（每格 1 bit 的位图，Gson 随 View/Save 往返）。
  - 新增 `fogRadius(Rules)`、`exploredBits(int)`（长度不符/旧存档时按当前 trail 重建）、`revealAt()`、`reveal()`、`isExplored()`。
  - `buildBoard()` 清空 `explored`；`carve()`/`carveFallback()` 开局照亮入口周围。
  - `accept()` 的 rune 分支：入口处先把旧存档的已探明区补齐；每次落点（普通走 / 符眼 / 传送两端 / 冰面每格）调用 `reveal(fr, …)`；退一步/重刻只改路径，不清除位图。
  - `rollAffix()`：跳过 `tight_steps`（退役）；`mist` 在 `runeFogRadius > 0` 时跳过。
- `craft/Rules.java`
  - 默认值单档化（三个难度槽位同值）：`runeMazeBase=11, runeMazeStep=0`、`runeEyesBase=5, runeEyesStep=0`、`runeBraidBase=.55f, runeBraidStep=0f`、`runeFogRadius={1,1,1}`、`runeIceCount={2,2,2}`、`runeGateCount={2,2,2}`、`runePortalLock={true,true,true}`、`runeFreeEyeOrder={false,false,false}`、`runeAffixEnabled={false,false,false}`、`runeAffixPool="free_order,ice,portal_lock"`；`runePortalPairs` 仍 `{1,1,1}`、`runePortalDecoy` 全关。
  - `configVersion=4`：v3→v4 迁移——`runeMazeBase/Step` 仍是 9/2 时改 11/0、`runeEyesBase/Step` 仍是 3/1 时改 5/0、braid 默认 .35/.10→.55/0、`freeEyeOrder`/`fogRadius`/`iceCount`/`gateCount`/`portalLock`/`affixEnabled`/词缀池仍等于 v3 默认值时升级；改过的不动。链式兼容 v0/v1/v2 旧配置。
- `client/ui/CraftScreen.java`
  - `runeVisible()` 改为读取 `Trial.exploredBits(radius)`（永久）；
  - 符眼渲染：顺序模式下未轮到的不画、下一个透雾画金色白框、已点亮画绿色；`runeNumberNextOnly=false` 保留旧暗点表现；
  - 铭文编辑页：难度循环按钮换成静态标签 `labelBox(…, "灵纹迷宫 11×11 · 迷雾")`，预览等级按 `caps[2]`；`begin()` 对 rune 固定发送 `RUNE_TIER=2`（上限 1.00）；
  - 右栏机制行显示「迷雾 1（永久）」。
- `craft/TrialChecks.java`、`test/.../CraftTrialTest.java`：默认尺寸/符眼/词缀断言更新，新增迷雾永久性测试。

## 3. 测试与实测

- **全量测试：67 个测试类、402 项全部通过**；`TrialChecks` 三档各 256 种子沿见证路线全解通过。
- 新增 `runeFogRevealsPermanentlyAndSurvivesUndoRestart`：
  - 开局照亮入口及其 4 邻格，远处隐藏；
  - 前进照亮新区域，退一步不重新遮住；重刻保留整片已探明地图；
  - Gson 序列化往返后 `explored` 仍在；`explored=null` 的旧存档按当前 trail 重建。
- 改写 `runeAffixRollsDeterministicallyAndForcesEffects`：默认三档无词缀、无自由顺序、1 对锁定传送、2 冰面、2 封印、迷雾半径 1；`no_undo/tight_steps/mist` 在池中也被跳过；`free_order/ice/portal_lock` 及迷雾关闭时的 `mist` 仍可按配置强制生效。
- 2000 种子统计（三档同值，单档 11×11 / 5 眼 / 编织 55% / 锁定传送 / 2 封印 / 2 冰面）：

| 指标 | 实测 |
|---|---|
| par 范围 / 均值 | 22~31 / 24.47 |
| 环数均值 | 7.58 |
| 决策段 nearTie 达标（≥2） | 2000/2000（均值 4.34 / 6 段） |
| 冰格在主路线 | 3340/4000 = 83.5%（83% 的局 2 格全在） |
| 封印在见证路线 | 4000/4000 |
| 生成耗时 | 约 70~90 ms / 2000 局 |

## 4. 已知限制 / 可调项

- 迷雾半径默认 1 格（`runeFogRadius`），想更狠可把三档都改成 2；想关迷雾改回 `{0,0,0}`。
- 视野永久保留意味着「刻进去探路 → 退回来」是零成本探图；这是设计意图（最终只按留下的线计长度），但会让 11×11 的探索压力取决于玩家自觉，不追求速度。
- 恢复多难度：改 `runeMazeBase/Step`、`runeEyesBase/Step` 及各分档数组即可（代码里三档索引仍保留）；客户端 `RUNE_TIER` 固定用最高档。
- 存档兼容：旧存档的试炼若缺 `explored`，会在第一次输入/渲染时按当前路径补算；旧配置按 `configVersion` 链式迁移。

## 5. 涉及文件

- `craft/Trial.java`：`explored` 位图与相关方法、`accept` 落点照亮、`rollAffix` 退役 `tight_steps`。
- `craft/Rules.java`：单档默认值、`configVersion=4` 迁移、注释。
- `client/ui/CraftScreen.java`：永久迷雾渲染、逐个显现符眼、编辑页固定档位标签、`RUNE_TIER`。
- `craft/TrialChecks.java`、`test/.../CraftTrialTest.java`。
- 文档：本文件；docs/73、docs/74 顶部加交叉引用。
