# 57 编辑器剩余项实现：E 材料品级门槛、F 图纸署名与自动名、G 装配流程（2026-12-31）

> 对应 `docs/54-editor-improvement-backlog.md` 的 E、F、G；B（基础载体）按玩家要求暂缓，H（重铸升阶）与 I（形态专属铭文）仍保留为远期。全量单测 **345 / 345 通过**，jar 重建。

## E. 复杂度 → 材料品级门槛

**材料品级表（数据包 `data/glory_forge/glory/materials/*.json` 的 `grade` 字段，1~5；缺省 0 按 1 处理）**

| 材料 | 品级 |
|---|---|
| 橡木原木 | 1 |
| 铜、铁 | 2 |
| 金、末地石 | 3 |
| 沉重核心、钻石 | 4 |
| 下界合金 | 5 |

- `MaterialDef` 新增 `grade` 组件与 `withGrade`；`MaterialDef.CODEC` 保持 16 字段不变（RecordCodecBuilder 上限），`grade` 由 `GloryDataReloadListener.Materials` 单独从 JSON 读取，旧数据包/测试构造默认 0 → 按 1 品。
- 规则 `material/MaterialGradeRules`（纯函数）：
  - 单件复杂度 `c = Complexity.itemComplexity(顶点, 面)`（1~8）→ 所需品级：`c=1~2 → 1`、`c=3~4 → 2`、`c=5~6 → 3`、`c=7~8 → 4`（最高 4，5 品材料始终满足）；
  - 部件实际品级 = 各填充材料品级按体积占比加权平均四舍五入；未填材料记 0；
  - 每缺 1 品：锻造品质上限与各部件完整度上限乘以 `0.85`（−15%），最低 `0.50`（缺 4 品以上封底）。
- 锻造结算（`AssemblyService.forge`）：取所有部件中最低倍率 `gradeFactor`，`quality = min(quality, gradeFactor)`，并把每个部件 `Finish.integrity` 下调为 `min(原值, factor)`；其余部件状态/材料不变。锻造完成的 `assembled` 通知 detail 附带「品级不足：部件 需 N 品 / 当前 M 品（品质与完整度上限 −x%）」。
- 锻造页提前提示：`CraftServer.show("forge")` 的详情行追加「品级不足 · …」；`CraftScreen` 锻造页在追加锤按钮下方显示第一条警示（红色），按住 Shift 可看全部详情。
- 未做：诊断面板（检查蓝图）不新增品级警告——材料在组装台才设定，绘制阶段无材料可判定。

## F. 图纸署名、展示与银武自动名

- **作者自动写入**：`BlueprintEdits.withAuthor(bp, author)`（去控制字符、限 32 字符）。新建蓝图（`BlueprintService` 的 `create` 操作）与纸本打印时新建入门图纸（`PaperPlans.print`）写入玩家名；导入/旧蓝图保留原 `author`（旧默认 `"player"` 或空在各处显示为「佚名 / 未署名」）。
- **纸本图纸 tooltip**（`client/BlueprintTooltipEvents`，客户端 `ItemTooltipEvent`）：解析 `weapon_blueprint` 物品 `CUSTOM_DATA` 内的 `GloryPlan` 蓝图 JSON（最近一次解析结果缓存），追加：
  - 作者、`形态 X · 部件 Y · 武器类型`、校验摘要（通过 / N 错误 / N 警告，带颜色）。
- **蓝图库条目摘要**（`ClientWorkbenchUI.openBlueprintLibraryDialog`，弹窗宽度 340→420）：
  按钮文字追加 `作者 · X形/Y件 · 校验`（`通过` / `警N` / `错N·警M` / `无法读取`）；原有名称、武器类型、删除、文件夹按钮不变。
- **成品银武自动名**（`WeaponNaming` + `WeaponFactory.create`）：
  - 组成：`品质词·主材类型`，多形态再追加 `·N形`（translate key `weapon_name.grade.<perfect|fine|good|normal>`、`weapon_name.form_suffix`，中英双语；主材/类型用 `material.*`/`weapon_type.*` 语言键并保留数据包 displayName 作 fallback）。
  - 品质词：`≥1.00 天工`、`≥0.90 良工`、`≥0.80 精锻`、其余 `凡铸`。
  - 主材：所有部件材料填充中体积累计最大者；无论文铭文的自动命名（锻造完成时无铭文）。
  - 同时写入新组件 `WEAPON_BLUEPRINT_NAME`（String，持久化+同步）保存蓝图名；`ModularWeaponItem` 的「来源蓝图」行优先显示蓝图名，缺省回退蓝图 id。
  - 自动名只在锻造生成成品时写入（`CUSTOM_NAME`），后续精修/换材不改名。

## G. 装配流程（纯展示）

- `SlotRoles.assemblyOrder(parts, coreSlots)`：主核心槽部件（`roleFor(slot,true)` 为 `MAIN_CORE`/`MACE_CORE`）→ 握柄 `grip` 为根，按 `PartLink` 无向连接 BFS 展开，未连入的孤立部件按原顺序追加。
- 组装页（`stationMode == 1`，武器锻造台）左栏部件树下方新增折行标签：
  `装配顺序  1 剑刃 → 2 握柄 → 3 护手 → …`；随 `refreshAll` 刷新。仅展示，不影响复杂度、锤数或结算。
- 精修页与绘制台不显示。

## 测试

- 新增 `MaterialGradeRulesTest`（3 项：需求品级映射与材料品级；体积加权实际品级；折扣/完整度上限/明细文本）。
- 新增 `WeaponNamingTest`（3 项：品质词阈值；主导材料累计；自动名随品质与额外形态变化）。
- `SlotRolesTest` 新增 `assemblyOrderStartsFromCoreThenGripAndFollowsLinks`。
- 全量 **345 / 345** 通过；jar 14:17 重建。本轮 UI（库条目摘要、纸本 tooltip、装配顺序标签）与数值变化未做实机冒烟。
