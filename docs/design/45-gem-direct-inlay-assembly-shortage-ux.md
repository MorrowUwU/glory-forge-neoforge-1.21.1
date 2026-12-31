# docs/45：宝石直镶（删除迷宫小游戏）+ 石英贴图重绘 + 底部编号移除 + 组装缺料弹窗

## 1. 宝石镶嵌删除迷宫小游戏
- `craft/Trial`：仅 `rune` 仍调用 `maze()` 生成灵纹路线；`accept()` / `quality()` 的 `gem` 分支全部移除（`gem` 不再有 `grid` 与迷宫输入）。
- `craft/CraftServer`：
  - `show()` 不再恢复旧的 `gem` 试炼进度（旧存档中的 gem 试炼被忽略）；
  - `start()` 对 `kind == "gem"` 单独处理：仍校验面/`u,v`/宝石定义/槽位/是否可替换，构建无迷宫的 `Trial` 后直接 `gem(t)` + `enough()` + `apply(t, 1f)`，不经过 `Save`/`key`/试炼状态机；
  - `apply()` 宝石完成提示改为「镶嵌完成」。
- `client/ui/CraftScreen`：
  - 宝石编辑页（`gemEditor`）底部移除「难度 · 开始挑战 / 保底跳过 / 专家 / 大师」整排按钮，改为单个通栏主按钮「镶嵌宝石 · 消耗 ×1」+ 提示「放置满意后点击 · 确认即镶嵌并扣除宝石 ×1」；
  - `keyPressed` 的 WASD 迷宫控制只对 `rune` 生效；`game()` 仅保留 `rune` 迷宫渲染。铭文（`rune`）的迷宫/挑战与保底/专家/大师不变。

## 2. 石英宝石贴图（gem_quartz.png）
- 重绘为 16×16 全不透明像素画，仍使用原版石英调色体系，但大幅提高浅色占比：
  - 背景由旧 `#b3a091` 提亮为 `#e4ddd2`（周围深色区域显著减少）；
  - 12×12 八边形轮廓仅保留 1px 细描边 `#bdac94`，仅右下少量 `#a3917b` 暗边（旧版大面积 `#6f5d5a` 暗块移除）；
  - 内部以 `#ffffff` / `#f8f6f3` 白色高光为主，辅以 `#efeae3` / `#e4ded5` 浅切面，右下角少量 `#d6ccbd` / `#cbbfad` 柔和阴影；
  - 中央台面与顶部/左上高光白、切面分界细线，缩小到 16×16 物品栏尺寸仍可读出白水晶宝石。

## 3. 底部 `#xxxxxxxx` 编号
- 该编号原为 `PartTreeHash`：对部件树规范化串（partId/槽位/模板/网格/预算/fills/links/量化变换）做 FNV-1a 64 位哈希后取前 8 位十六进制，仅用于内部标识/调试与武器 tooltip 的蓝图来源，对玩家无实际意义。
- `ClientWorkbenchUI.buildBottomBar()` 移除 `hashLabel`（`#xxxxxxxx`），状态栏占满整行；`refresh()` 不再向该标签写入哈希。精修页底部栏的「品质 1.00」标签仍复用 `hashLabel` 字段，保持不变。

## 4. 组装材料不足的醒目提示
- 客户端 `ClientWorkbenchUI.Session`：
  - `missingMaterials(ws)`：按 `MaterialCostCalculator.compute` 对比背包 `clientCountItem`，返回逐项 `MissingMaterial(icon, name, need, have)`；
  - `onAssembleClick()`：点击底部「组装成武器」时先核对缺料；有缺料立即 `openShortageDialog(missing)`，不打开锤击试炼；
  - `openShortageDialog()`：`FittedDialog` 标题「材料不足 · 无法组装」，红字「背包材料不足，无法组装成武器」+「共缺 N 件材料…」，逐项显示物品图标（`ItemStackTexture`）、名称、需要/持有/还缺数量 + 「知道了」按钮；
  - `computeCostSummary()` 新增 `shortageText`：底部摘要明确显示「· 缺 铁锭×2」并红字（取代旧 `（缺料）`）。
- 服务端：
  - `AssemblyService.forge` 将 `bill + supplement` 合并后一次性汇总所有缺料，以 `missing=命名空间:物品,需要,持有;...` 作为 `not_enough_items` 的 `detail`；
  - `CraftServer.enough()` 同样汇总所有缺料并输出中文物品名、需要/持有/缺；
  - `ClientWorkbenchUI.localizeNoticeDetail()` 解析 `missing=` 为本地语言物品名明细；
  - `Session.showNotice()` 收到 `not_enough_items`（非精修模式）时关闭 `CraftScreen` 叠层并以当前背包重算弹出缺料弹窗，避免只听到提示音却看不到原因。

## 5. 验证
- 单测 298/298（`CraftTrialTest.gemHasNoMazeTrialButRuneKeepsIt` 新增：gem 无 `grid` 且拒绝方向输入，rune 仍有迷宫）。
- 实机冒烟 14/14：缺料摘要红字与「缺 铁锭×2」、点击组装弹缺料窗且不进试炼、补齐后进锤击试炼、底部无 hash、精修页打开、宝石页无迷宫/无挑战按钮（`trial == null`）、点击「镶嵌宝石」直接写入 `GemInlay`（`minecraft:quartz`，消耗 1，状态栏「镶嵌完成」）；冒烟脚手架与截图已清理。
- 全量 `build` 通过并重建 `build/libs/glory_forge-0.2.0-1.21.1.jar`；`prepareClientRun` 无 quickPlay/glory.smoke 残留。

## 6. 改动文件
- `craft/Trial.java`、`craft/CraftServer.java`
- `client/ui/CraftScreen.java`
- `client/ui/ClientWorkbenchUI.java`
- `assembly/AssemblyService.java`
- `resources/assets/glory_forge/textures/item/gem_quartz.png`
- `src/test/java/com/morrow/glorymod/craft/CraftTrialTest.java`
