# 56 部件模板复制（C）与形态声明计成本（D）

> 对应 `docs/54-editor-improvement-backlog.md` 的 C、D（B 暂缓）。2026-12-31 实现。注：本文件曾随一批新建文件被外部清理，已按实现恢复。

## C. 部件模板与模板复制

- 新增 `blueprint/PartTemplateRef`：玩家模板快照（templateId/name/slot/template/meshJson/budgetMb/allowFloating/fills/transform/ports/config/parent），几何以 `meshJson` 字符串快照保存，不依赖源部件继续存在。
- `BlueprintManifest` 新增可选 `partTemplates`（缺省空，旧 JSON/ZIP 兼容）；所有重建路径保留该列表。
- `BlueprintEdits`：`templateIdFor("pt_<id>")`、`savePartTemplate(bp, partId[, runtimeFills])`、`removePartTemplate`、`copyPartTemplate(bp, templateId, count)`：
  - 复制 N 件（≤16 且不超过 MAX_PARTS 余量），新 id `<base>_copy`/`_copy2`…，独立 mesh `meshes/<newId>.json`；
  - 继承槽位/模板/变换/端口/材料 fills/颜色/parent（parent 仍存在时）；`links` 清空；
  - 核心槽（`effectiveCoreSlots`）已占用时拒绝，未占用最多 1 件；
  - 副本进入 `PartState` 后 `polish=null`、铭文 `Finish.NEW`、`gems=[]`，精修槽为空。
- 服务端操作 `save_part_template` / `copy_part_template` / `remove_part_template`：绘制台与锻造台均可用；保存时优先取当前 `PartState.fills`（锻造台材料）。复制品材料在锻造结算时按整把武器同材料合计扣料（不额外扣）。
- UI：`ClientWorkbenchUI` 左栏部件树新增「存为模板」「模板复制」按钮行（精修隐藏）；复制弹窗每行模板提供 ×1/×2/×3/×5 与删除，核心槽本地拦截。

## D. 形态声明计入成本

- `Complexity.FORM_MECHANISM_COMPLEXITY = 2.0`；每个额外形态（不含主形态）折算虚拟变形机构：
  `C_eff = Σc + 2.0×extraForms + 0.5×(P_real + extraForms − 1) + 0.25×G`；基础锤部件项用 `P_real + extraForms + G`。
- `Complexity.Info` 增加 `extraForms`（旧 4 参构造保留）；`CraftServer.weaponComplexity` 锻造时读取 `forms.size()-1`，界面信息行显示「形态 +N」。
- `WeaponFactory.buildForms(stats, parts, blueprint)`：有蓝图即只用 `buildBlueprintForms`；`forms` 为空时只返回主形态（不再回退到数据包全部其他武器类型）。无蓝图上下文保留旧 `buildForms(stats, parts)`。

## 测试

`PartTemplateCopyTest`（3 项：保存/往返/批量复制与空精修槽；核心槽拒绝与删除；重存/源部件删除后模板保留）、`ComplexityAndOverchargeTest#extraFormsCostVirtualFormMechanisms`、`WorkbenchBlueprintTest#emptyBlueprintFormsOnlyYieldsPrimaryForm`。全量 345/345（`WeaponIconDataTest` 旧 JSON 兼容改为不依赖 iconPng 字段顺序）。
