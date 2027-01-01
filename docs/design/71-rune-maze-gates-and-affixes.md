# 71. 灵纹迷宫加难小巧思（第二轮）：封印格与每局随机词缀

> 生成算法后续升级见 docs/72：封印格优先放在见证路径上（区域封印）、冰面优先放在见证路径直线段上、默认词缀池已去掉 mist。

> 接 docs/70。本轮把 docs/69 里剩下的「动态门/封印」与「每局随机词缀」落地；墨灵追赶 / 步数硬预算仍未实现（见第 6 节）。
> 两个机制都只在 `Rules` 增加配置、在 `Trial` 增加字段，旧存档缺字段按「无封印 / 无词缀」兼容。

## 1. 封印格（`runeGateCount`，默认 `[1,2,3]`）

- **生成**：`placeGates` 只在「见证路径之外、非传送阵、普通走道」里随机挑格（同一 seed 结果固定），写入 `Trial.gateNeed[cell] = need`。
  优先选可走邻格 ≥ 2 的走廊/岔路格（避免把封印浪费在死胡同尽头，那里封住也没人需要走），非尽头格不够时才用死胡同补；2000 种子实测三档 0 个封印落在死胡同。
  - 需要点亮的符眼数按封印序号均匀铺开：`need = 1 + i × eyes / count`（例：极限 5 符眼 3 封印 → 1、2、4）。
  - `gateNeed` 长度恒为 `cols²`（0=非封印），旧存档缺失/长度 0 视为无封印。
- **判定**：`gateClosed(cell)` = `need > 0 && next < need`（`next` 在自由顺序模式下是已点亮个数）。
  - 踩进未解封的封印格：算一次刻歪（提示 `刻歪 · 封印未解（需点亮 N 个符眼）`），原地不动、`steps++`。
  - 已解封后就是普通走道，可正常进入/刻入路径。
  - 冰面滑行遇到封印格（无论是否解封）都在前一格停住，不滑进封印。
  - 封印不在见证路径上，所以不会卡死解法，只会逐步打开支路/捷径、改变岔路取舍。
- **画面**：未解封格是暗红底 + 四道栅栏 + 需求数字（需几只符眼）；解封后变暗铜底（走过时提亮）；右栏显示 `封印 N`。
- **配置**：`runeGateCount` 默认 `[1,2,3]`，可设 0 关闭。

## 2. 每局随机词缀（`runeAffixEnabled` / `runeAffixPool`）

- **开关**：`runeAffixEnabled` 默认 `[false,false,true]`（仅极限默认开启）；`runeAffixPool` 默认
  `"no_undo,free_order,ice,portal_lock,tight_steps"`。
  `mist` 仍支持但**默认不在池中**：迷雾探索会多走几十步，而品质按超出 `par` 的步数扣分，叠在极限难度上容易把品质压到保底；想玩硬核可以自己把 `mist` 加回池里。
- **抽取**：`Trial.rollAffix` 用独立种子（不影响迷宫生成用的 `rnd`）抽取 1 条；使用 splitmix64 混合种子后取模
  （`java.util.Random` 在相邻小种子下前几次抽取高度相关，会把极限难度恒定抽成 ice，已避开）。
  与当前难度已有规则重复的词缀自动跳过：已经自由顺序→跳过 `free_order`、已经锁传送/可选传送/无传送→跳过 `portal_lock`、回刀已为 0→跳过 `no_undo`、迷雾已开→跳过 `mist`。
- **六条词缀**（`Trial.affix` 存英文 id，界面显示中文名）：

| id | 名称 | 效果 |
|---|---|---|
| `mist` | 迷雾 | 本局迷雾视野半径至少 1 格（客户端按已刻路径渲染） |
| `no_undo` | 无回刀 | `undoLimit` 归零：任何回刀（踩回上一步 / Z）都记一次刻歪 |
| `free_order` | 符眼乱序 | 本局 `freeEyeOrder=true`，符眼顺序不限 |
| `ice` | 冰面+1 | 冰面滑行格数量 +1（仍只摆在见证路径之外） |
| `portal_lock` | 传送阵锁定 | 本局 `portalLock=true`：必须点齐全部符眼才激活传送阵（生成器相应把符眼排在传送阵之前） |
| `tight_steps` | 步数零容差 | 品质结算时 `runeSlack` 视为 0，超过 `par` 的每一步都按 `slowPenalty/par` 扣 |

- 词缀只影响本局 `Trial` / 客户端显示，不改写 `Rules`；同一 seed 两端一致、断线恢复后仍在（随 `Trial` 序列化）。
- **画面**：右栏多一行 `词缀 · 名称`，机制行显示 `冰面 N / 封印 N / 迷雾 N`（只显示本局存在的）。
- **配置**：想关掉把 `runeAffixEnabled` 改为 `[false,false,false]`；想只留某几条改 `runeAffixPool`，例如 `"no_undo,ice"`。

## 3. 涉及文件

- `craft/Rules.java`：`runeGateCount`、`runeAffixEnabled`、`runeAffixPool`（含旧配置回填与校验）。
- `craft/Trial.java`：`affix`、`gateNeed`、`placeGates`、`rollAffix`、`affixName`、`gateNeedAt`、`gateClosed`；`placeIce(extra)` 跳过封印格；`buildBoard` 初始化 `gateNeed`；`accept` 加入封印拦截、冰面不滑进封印；`undoLimit` 处理 `no_undo`；`quality` 处理 `tight_steps`。
- `client/ui/CraftScreen.java`：封印格绘制（暗红栅栏+数字 / 解封暗铜）、词缀与机制提示行、`mist` 词缀把迷雾半径提到至少 1。
- `CraftTrialTest`：新增 `runeGateBlocksUntilEnoughEyesLit`、`runeAffixRollsDeterministicallyAndForcesEffects`，盘面不变量扩展（封印数量/需求范围/不在见证路径、冰面与自由顺序的期望值含词缀）。全量 67 个测试类、401 项通过。

## 4. 验证

- 三档各 2000 个种子实际沿见证路径走完：0 失败（`steps == par`、零刻歪、品质=难度上限，par 18~25 / 22~31 / 26~36）。
- 困难难度下逐个强制六条词缀各 400 个种子：0 失败（含 `portal_lock` 下把符眼全部排到传送阵之前的生成路径）。
- 1000 个种子分布：极限默认词缀 `ice 260 / mist 252 / no_undo 261 / tight_steps 227`，不再恒定；困难开启后六条词缀均出现。
- `TrialChecks` 三档各 256 个种子通过。

## 5. 本轮交互补丁（完善现有功能）

- **起点按 Z 不再被踢出试炼**：原来 `Trial.accept(KEY_UNDO)` 在还没走过一步时返回 `false`，`CraftServer.key` 会把它当成非法输入回错误并关闭试炼页；现在返回 `true` 并提示「没有可撤回的步骤」，不改状态/不计步（`runePortalUndoWithKeyRetractsTeleport` 已同步断言）。
- **按住方向键滑停不再白吃刻歪**：`CraftScreen.runeStep` 在冰面滑行后停在冰面上（或刚发生失误）时，会停止同方向自动连发直到松手/换方向，避免按住右键滑停后下一拍自动再走一步撞墙或撞封印。
- **封印格选址**：先洗牌非死胡同格、不足才用死胡同补（原实现把两类混在一起洗牌，约 14% 的封印仍落在死胡同；修正后 2000 种子 × 3 档为 0）。
- **右栏提示**：刻歪规则一行补上「封印」（`撞墙 / 乱序 / 封印 / 提前出口=刻歪`，自由顺序模式下换成 `撞墙 / 封印 / 提前出口 / 旧痕=刻歪`）。
- 全量测试 67 个测试类、401 项通过。

## 6. 仍未实现

- **墨灵追赶 / 步数硬预算**：需要「试炼失败」通道（不写铭文、不耗墨/笔，但 `done=true` 会让现有提交路径落铭文，必须新增 `failed` 状态并改 `CraftServer.key/apply` 与客户端等待/返回界面）。目前步数压力由 `runeSlack` + `tight_steps` 的品质扣分承担。
- 后续若做：建议新增 `Trial.failed`，`accept` 超限时置 `failed=true, done=true`，`CraftServer.key` 在 `done` 后先判 `failed` → 清理存档并提示「灵纹溃散」，不进入 `apply`。
