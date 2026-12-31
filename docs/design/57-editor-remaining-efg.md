# 57 编辑器剩余项：E 材料品级门槛、F 图纸署名与自动名、G 装配流程

> 对应 `docs/54` 的 E/F/G；B 暂缓，H/I 仍远期。2026-12-31 实现（本文件曾随新建文件被外部清理，已恢复）。

## E. 复杂度 → 材料品级门槛

- 数据包材料 `grade`（1~5）：橡木原木 1；铜、铁 2；金、末地石 3；沉重核心、钻石 4；下界合金 5。`MaterialDef.grade`（0 按 1 品）；`MaterialDef.CODEC` 保持 16 字段，`GloryDataReloadListener.Materials` 单独读 `grade`（`withGrade`）。
- `material/MaterialGradeRules`：
  - `requiredGrade(v,f)`：单件复杂度 c=1~2→1、3~4→2、5~6→3、7~8→4；
  - `actualGrade(part)`：填充材料品级按体积加权平均四舍五入（无填充 0）；
  - `factor(req,actual)`：每缺 1 品 ×0.85（缺 1/2/3/4 品 = 0.85/0.70/0.55/0.50 封底）。
- `AssemblyService.forge`：取最低倍率 `gradeFactor`，`quality=min(quality,gradeFactor)`，各部件 `Finish.integrity=min(原值,factor)`；`assembled` 通知 detail 带品级不足明细；`CraftServer.show("forge")` 追加警示行，`CraftScreen` 锻造页红字显示第一条。诊断面板不新增品级警告。

## F. 图纸署名、展示与银武自动名

- `BlueprintEdits.withAuthor`；`create` 操作与 `PaperPlans.print` 新建入门图纸写玩家名；旧 `"player"`/空在展示时显示「佚名」。
- `client/BlueprintTooltipEvents`（客户端 `ItemTooltipEvent`）：解析纸本 `GloryPlan` 蓝图 JSON（最近一次缓存），加作者、形态/部件/类型、校验摘要。
- `openBlueprintLibraryDialog`（加宽 420）：条目文字追加 `作者 · X形/Y件 · 通过/警N/错N`。
- `weapon/WeaponNaming`：自动名 `品质词·主材类型`（+ `·N形`）；品质词 天工(≥1.00)/良工(≥0.90)/精锻(≥0.80)/凡铸；主材为体积累计最大材料。`WeaponFactory.create` 写 `CUSTOM_NAME` 与 `WEAPON_BLUEPRINT_NAME`；`ModularWeaponItem` 来源行优先蓝图名。生成后精修/换材不改名。

## G. 装配流程

- `SlotRoles.assemblyOrder(parts, coreSlots)`：主核心（`roleFor(slot,true)` 为 `MAIN_CORE`/`MACE_CORE`）→ `grip` 为根，按 links 无向 BFS，孤立件最后按原顺序。
- `ClientWorkbenchUI` stationMode==1（锻造台）左栏树下 `assemblyFlowLabel` 显示「装配顺序 1 剑刃 → 2 握柄 …」，`refreshAll` 刷新；纯展示。

## 测试

新增/恢复 `MaterialGradeRulesTest`(3)、`WeaponNamingTest`(3)、`SlotRolesTest.assemblyOrder*`。全量 345/345。
