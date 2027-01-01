# 77. 生成算法 v4：符眼与机关铺满整张棋盘（不再挤在最短路的某一小段）

> 试玩反馈：符眼、传送阵这些在棋盘上分布太密集，很多棋盘空间完全没用到。本轮只改生成算法（`Trial.carve` 新增铺点管线），规则、结算、界面不变。

## 1. 问题诊断（旧算法实测，11×11 / 5 眼 / 500 种子）

旧算法：入口/出口随机行 → 取入口到出口的**最短路** → 符眼等距摆在这条路上 → 由于传送阵锁定（符眼全亮才激活），`tryRequired` 把全部符眼塞在传送阵 A 之前的**前缀**里 → 符眼全挤在路线前段的一小块区域。

| 指标 | 旧（v4.1） | 含义 |
|---|---|---|
| 符眼覆盖象限 | 4 象限都有：**0.6%**（3/500）；只在 1 个象限：27% | 符眼扎堆 |
| 符眼最小间距（均值） | 1.57 格 | 经常贴脸/相邻 |
| 符眼两两距离（均值） | 3.73 格（11×11 理论上限约 14） | 分布半径很小 |
| 符眼外接框占棋盘 | 17.7% | 只占一小块 |
| 路线照亮格数（迷雾半径 1） | 42.7%（路径 24.4 格） | 沿解走一圈只看到 ~4 成棋盘 |
| 最后一颗符眼之后的路 | 11.9 步（跳过/传送段都在后面，没有符眼） | 后半张棋盘没有目标 |

## 2. 取经（参考见文末）

- **迷宫入口/出口取直径两端**：完美迷宫是树，两次 BFS 取最远点即直径；带环（编织）后不保证严格直径，但「在候选出入口里挑最短路最长的那对」仍能显著拉长解法、强迫玩家穿过更多区域（Stack Overflow / 云厂商文档 / mazegenerator 的 E/R 值）。
- **solution share（解占开放格比例）**：唯一能区分「一条长走廊」和「多分叉」的指标；回溯类高、Prim/Kruskal 低；**braid 会降低 solution share**（同图 braid 0.5 后解 34→22 步、share 48%→31%）。所以要在有环迷宫上提高覆盖，不能靠随机取一对出入口，要**挑长的**并**按覆盖筛选**。
- **均匀铺点**：随机撒点会团簇+空洞；FPS（最远点采样）、Poisson disk、分层/象限采样保证宏观覆盖。对「数量精确 + 要落在一条可走路线上的符眼」，用「挑长路线 → 沿路等距 + 微调 → 用象限覆盖/间距/照亮率打分筛选」最省事。
- **拾取物/目标点布置**：优先放在「最长路径」上并沿路均匀分布（procedural item placement 常见做法：place along longest path），玩家会自然经过。

## 3. 新算法（`Trial.carve` 的 `spread` 分支）

条件：有传送阵且不是可选捷径、不是诱饵（默认配置）；否则仍走旧的 `tryPlain/tryOptional/tryRequired`，不影响自定义配置与旧行为。

每张迷宫（最多 `SPREAD_MAZE_TRIES=24` 张，找到满格候选就停）：

1. **枚举候选出入口**：对左侧每一行入口做一次 `bfsDist`，得到它到右侧每一行出口的最短路长 `L0`；只保留 `L0 ∈ [minLen+minSkip, maxLen+maxSkip]`（默认 26~45）的组合。
2. **按「穿过的象限数、照亮格数、长度」排序**，每张迷宫最多试 `SPREAD_PAIR_TRIES=16` 条路线（直径思路：同样四象限打通的，优先照亮格数多/路线长的）。
3. **沿长路线摆符眼与传送阵**（`placeSpread`）：
   - 传送阵 A→B 放在最后一个符眼之后：`A=路线[i]`、`B=路线[j]`、`j=i+skip+1`、`skip∈[minSkip,maxSkip]`，`par = L0 − skip` 且 `par∈[minLen,maxLen]`；
   - 符眼均匀铺在路线前段 `[1..i−1]`（`pickIndices` 等距），A 尽量靠后 → 符眼区最大；再对下标做 ±1 的 4 组微调取最分散的一组；
   - 锁定传送阵自然满足：所有符眼都在 A 之前。
4. **棋盘利用度评分与筛选**：
   - `spreadScore = 象限覆盖×1000 + 符眼最小间距(≤6)×80 + 照亮比例×12 + 符眼外接框跨度×10`；
   - 候选同时满足「四象限都有符眼 + 任意两符眼曼哈顿距离 ≥3 + 沿线照亮 ≥ `SPREAD_COVER_PCT=58%` + `nearTie≥2`」时立即采用；
   - 都不满足时返回已试候选中评分最高的一张（不会退回扎堆的随机候选）。
5. **路线预算**：`runePathMax` 默认 2.8 → **3.0**（11×11 的 par 上限 31 → 33），给「绕遍棋盘的长路线」留预算；配置迁移 `configVersion=5`（仍等于旧默认 2.8 才升级）。

## 4. 效果（11×11 / 5 眼，600 种子实测）

| 指标 | 旧 v4.1 | 新 v4.2 |
|---|---|---|
| 符眼覆盖 4 象限 | 0.6% | **100%**（600/600） |
| 符眼最小间距（均值） | 1.57 | **3.61** |
| 符眼两两距离（均值） | 3.73 | **6.43** |
| 符眼外接框占棋盘 | 17.7% | **~43%** |
| 路线照亮格数（迷雾半径 1） | 42.7% | **58.7%** |
| par 范围 | 22~31（均值 24.5） | 22~33（均值 32.3，优先长路线） |
| 冰面在路线 | 83.5% | 98%（1177/1200） |
| 封印在路线 | 100% | 100%（1200/1200） |
| 决策段 nearTie≥2 | 100% | 100% |
| 单局生成耗时 | <0.2 ms | ≈7 ms（仅在开局构造一次） |

样例（`S` 入口、`E` 出口、`1..5` 符眼、`A/B` 传送阵、`~` 冰面、`G` 封印、`.` 路线）：

```
            ..5
      ..3.G....
      .   .4 .A
      2.       
      ~G    ~  
    ....    B..
    S.1     ..E
```
（5 个符眼分别落在左上/左下/右下/右上四象限，路线从底部绕到右上出口；旧版 5 个符眼几乎全在起点附近一两列。）

## 5. 测试

- `CraftTrialTest.runeBoardInvariantsHoldAcrossSeeds` 新增聚合断言（3 档 × 120 种子）：
  - ≥85% 的局符眼覆盖全部四个象限（实测 100%）；
  - 沿见证路线照亮 ≥52% 棋盘（实测 ~59%）；
  - 符眼最小间距均值 ≥3.0（实测 3.6），两两距离均值 ≥5.0（实测 6.4）;
  - 原有 nearTie、冰面在路线、封印在路线、传送阵跳过步数、锁定约束、自由顺序最优 par 等不变量全部保留并通过。
- `TrialChecks` 三档 × 256 种子全解通过。
- 全量 **67 个测试类、402 项全部通过**。

## 6. 已知限制 / 可调项

- par 现在平均贴着上限（33）：因为优先选最长的出入口最短路；想更短更轻可把 `runePathMax` 调回 2.8/2.9，或把 `SPREAD_PAIR_TRIES` 调小。
- 生成耗时从 <0.2ms 升到 ~7ms（点击「开始挑战」时一次性），可接受；若嫌慢可降 `SPREAD_MAZE_TRIES`。
- 路线是「最短路」（带环迷宫），长路线仍可能不是严格直径；筛选保证的是「四象限符眼 + ≥58% 照亮 + 近备选决策段」。
- 自定义配置若关闭传送阵（`runePortalPairs=0`）或改用可选/诱饵传送阵，会走回旧的 `tryPlain/tryOptional/tryRequired` 管线（不保证铺满）。
- `runePathMax` 2.8→3.0 的升级写进 `configVersion=5` 迁移；改过的配置不动。

## 7. 涉及文件

- `craft/Trial.java`：`carve` 的 `spread` 分支（BFS 枚举出入口、按象限/照亮格数/长度排序）、`placeSpread`、`varyEyeIdx`、`quadMask`、`spreadScore`、`spreadCoverageOK`、`revealCount`、`bfsDist`、`refineFreeOrder`；常量 `SPREAD_COVER_PCT=58`、`SPREAD_PAIR_TRIES=16`、`SPREAD_MAZE_TRIES=24`。
- `craft/Rules.java`：`runePathMax` 默认 3.0；`configVersion=5` 迁移。
- `test/.../CraftTrialTest.java`：铺满棋盘聚合断言。
- 文档：本文件。

## 8. 参考

- 迷宫直径/最远点（两次 BFS；带环时取最长最短路近似）：<https://qastack.cn/gamedev/5204/longest-path-algorithm-for-roguelike-maze-generation>、<https://www.volcengine.com/article/5250597>、<https://cloud.tencent.com/developer/ask/sof/108130418>
- solution share 定义与 braid 对解法长度/占比的影响：<https://github.com/isocialPractice/py_maze/blob/main/docs/analysis.md>
- braid / dead-end culling 与 mazegenerator E/R 值（精英度、河道）：<https://www.oreilly.com/library/view/mazes-for-programmers/9781680501315/f_0066.html>、<https://www.mazegenerator.net/Help.aspx>
- 均匀铺点（Poisson disk / FPS / 分层）：<http://www.redblobgames.com/x/1830-jittered-grid/>、<https://robotics.growbotics.ai/glossary/terms/farthest-point-sampling>、<https://www.cs.ubc.ca/~rbridson/docs/bridson-siggraph07-poissondisk.pdf>
- 沿最长路径布目标物 / 可达性与间距（procedural item placement）：<http://davidslv.uk/ruby/game-development/2025/11/17/procedural-item-placement.html>
