# 56 部件模板复制（C）与形态声明计成本（D）

> 对应 `docs/54-editor-improvement-backlog.md` 的 C、D 两条（B 基础载体暂缓）。2026-12-31 实现。

## C. 部件模板与模板复制

### 数据

- 新增 `blueprint/PartTemplateRef`：玩家自定义部件模板快照，字段：
  `templateId / name / slot / template / meshJson / budgetMb / allowFloating / fills / transform / ports / config / parent`。
  几何直接以 `meshJson` 字符串快照保存在模板内，**不依赖源部件继续存在**。
- `BlueprintManifest` 新增可选字段 `partTemplates`（Codec 字段名 `partTemplates`，缺省空列表，旧 JSON/ZIP 兼容）。
  随蓝图保存、会话 JSON、`.gfblueprint` 导出/导入与蓝图库自动同步；现有所有 manifest 重建路径（改名、改槽位、形态编辑、图标、导入等）均保留该列表。
- 模板键：`pt_<部件id>`（`BlueprintEdits.templateIdFor`）；同键重复保存更新快照。

### 槽位操作（`BlueprintEdits`）

- `savePartTemplate(bp, partId[, runtimeFills])`：抓取几何（mesh JSON）、槽位、模板、变换、端口、颜色、父级与填充材料。
  服务端优先使用当前 `PartState.fills`（锻造台当前材料设定），否则用蓝图声明 fills。
- `copyPartTemplate(bp, templateId, count)`：
  - 每次生成 `count` 个新部件（上限 `MAX_TEMPLATE_COPIES=16`，且不超过 `MAX_PARTS=100` 剩余容量）；
  - 新部件 id 依次为 `<base>_copy`、`<base>_copy2`…；**各自拥有独立 mesh 文件** `meshes/<newId>.json`（可单独再编辑）；
  - 槽位/模板/变换/端口/材料 fills/颜色配置同模板；`parent` 在模板父级仍存在时沿用；`links` 清空（不自动连线）；
  - 核心槽位（当前武器类型 `effectiveCoreSlots()`，如剑刃、握柄、重锤核心）已有占用时拒绝；未占用时最多复制 1 个；
  - 模板快照不可编辑，需重新保存覆盖。
- `removePartTemplate(bp, templateId)`：删除模板。
- 复制品进入运行时 `PartState`（`toPartStates`）时：材料继承模板 fills；`polish=null`、铭文 `Finish.NEW`、`gems` 为空，即**精修槽为空、需单独处理**；同时作为普通部件计入复杂度与锻造锤数。

### 服务端操作与界面

- `BlueprintService.applyOp` 新增操作：`save_part_template`、`copy_part_template`、`remove_part_template`。
  不属于 `isShapeEditOp`，因此蓝图绘制台与武器锻造台（非精修状态）均可用；失败走现有 `bp_edit_failed` 提示。
- `ClientWorkbenchUI` 左栏部件树新增一行按钮（`stationMode==2` 精修隐藏，绘制台/锻造台显示）：
  - **存为模板**：把当前选中部件存为模板（锻造台会带上当前材料）；
  - **模板复制**：弹窗列出当前蓝图的模板，每行提供 `×1 / ×2 / ×3 / ×5` 复制与「删」按钮；核心槽位模板在前端拦截并提示，不会发包。
- 材料消耗沿用现有锻造结算：副本带模板材料 fills，锻造台组装时按「整把武器同材料合计」统一校验与扣料（缺料仍走缺口弹窗）；复制本身不额外扣料。

### 限制与后续

- 模板目前随蓝图保存（蓝图级模板库）；跨蓝图的独立部件库（共享/导入模板）未做，可后续加。
- 复制品按位保留模板槽位，暂不支持在复制时指定其他槽位或父级；如需不同槽位可在复制后改槽位/改父级。

## D. 形态声明计入成本

### 复杂度与基础锤数（`craft/Complexity`）

- 每个**额外形态**（`forms.size() - 1`，不含主形态）折算为一个虚拟「变形机构」：
  `FORM_MECHANISM_COMPLEXITY = 2.0`；
  `C_eff = Σc + 2.0 × extraForms + 0.5 × (P_real + extraForms − 1) + 0.25 × G`；
  基础锤数 `H0 = clamp(baseHits + ceil(C_eff / complexityPerHit) + ceil((P_real + extraForms + G) / partsPerHit), 2, maxBaseHits)`。
- `Complexity.Info` 新增 `extraForms` 字段（保留旧 4 参构造）；旧 `info(parts, ...)` 等价于 `extraForms=0`。
- 效果示例：两件标准方块武器（C_eff=2.5，4 锤）声明 1/2 个额外形态后 C_eff=5.0/7.5、基础锤 5/6 锤；复杂武器形态越多，摆锤更快、判定窗口更窄、锤数更高。
- 非主形态仍受既有 `FormRules.NON_PRIMARY_TYPE_BONUS_SCALE=0.75` 与专精 90% 上限约束，没有新增数值表。

### 调用点与显示

- `CraftServer.weaponComplexity(parts, forge)`：锻造时读取蓝图 `manifest.forms().size() - 1` 传入复杂度；`CraftServer.show` 的锻造信息行在有额外形态时显示 `形态 +N`。
- `WeaponFactory.buildForms(stats, parts, blueprint)`：**有蓝图即只按蓝图声明的形态生成**；`manifest.forms` 为空时只返回主形态（不再回退到「数据包全部其他武器类型」的演示多形态）。无蓝图上下文（`Optional.empty()`）保留原 `buildForms(stats, parts)` 行为。
- 旧蓝图未声明 forms 时过去会自动获得全部武器类型形态；现在仅主形态，需在蓝图里显式添加形态。

## 测试

- 新增 `PartTemplateCopyTest`（3 项）：模板保存与 JSON/ZIP 往返；批量复制 2 件的几何/材料/独立 mesh/空 links/空精修槽；核心槽（grip）复制拒绝与删除模板；同名模板覆盖保存、改名/删除源部件后模板仍保留。
- `ComplexityAndOverchargeTest#extraFormsCostVirtualFormMechanisms`：额外形态对复杂度与基础锤数的增量。
- `WorkbenchBlueprintTest#emptyBlueprintFormsOnlyYieldsPrimaryForm`：空 forms 蓝图只生成主形态。
- `WeaponIconDataTest` 的旧 JSON 兼容用例改为不依赖字段顺序地移除 `iconPng`（记录字段顺序由 Codec 决定，新字段加入后 `iconPng` 可能位于首位）。
- 全量单测 **338 / 338 通过**；jar 重建。本轮 UI 新弹窗/按钮未做实机冒烟。
