# 44 手持银武右键提示修正 + 蓝图绘制 / 武器组装页信息架构优化

日期：2026-12-29

延续 docs/43（精修页参考「天工院」重做）的思路，把蓝图绘制台与武器组装台也统一为
「中间 3D + 槽位直达条、右侧结果/检查、底部固定结算条、右上说明/记录」的结构，并修正手持银武右键武器台误弹提示的问题。

## 1. 手持银武右键：提示只在铁砧出现

- **`WeaponWorkbenchBlock.useItemOn`**：手持 `ModularWeaponItem` 右键武器工作台不再弹动作栏消息
  「手持银武潜行（Shift）右键可打开精修界面」，而是直接调用 `openEditor` 打开工作台；
  是否进入精修页由客户端 `Session.build()` 结合潜行状态判断。
- **`ClientWorkbenchUI.Session.build()`**：`refineMode` 判定改为
  `forceRefine`（铁砧入口）∨ 台面已放成品银武（`workpiece` 为 `ModularWeaponItem`，且不是蓝图桌）
  ∨ 潜行右键（`player.isShiftKeyDown()` 且主手为银武，且不是蓝图桌）。
  因此：
  - 手持银武**非潜行**右键武器台 → 正常进入武器组装页（stationMode 1），不再进精修页、不再有提示；
  - 手持银武**潜行**右键武器台 → 精修页（保留原快捷入口）；
  - 手持银武右键蓝图桌 → 蓝图绘制页；
  - 台面已有成品 → 仍进入精修页（与 docs/36 一致）。
- **`BenchHints`**：手持银武时不再绘制准星下的工作台提示（原 `hint.refine`）；武器台不再提示潜行精修。
- **`AnvilRefineEvents`** 保持不变：手持银武右键铁砧（非潜行）仍提示「手持银武潜行（Shift）右键可打开精修界面」，
  潜行右键打开精修界面。即该提示只在铁砧出现。

## 2. 蓝图绘制台（stationMode 0）与武器组装台（stationMode 1）优化

### 2.1 顶栏与底部固定结算条

- 顶栏不再放主操作按钮，改为「文件/全局操作 + 右侧 说明 / 记录」：
  - 蓝图绘制：类型下拉、新建、导入、导出、重命名、蓝图文件夹 + `说明` `记录`；
  - 武器组装：选择蓝图、导入、蓝图文件夹、检查 + `说明` `记录`。
- `buildBottomBar()` 重做为 **40px 两行结算条**（两种模式共用）：
  - 第一行：`statusLabel`（结果/失败提示）+ 右侧 `hashLabel`（蓝图内容哈希 `#xxxxxxxx`，不再拼接蓝图 id，蓝色可用宽度更充足）；
  - 第二行：`stageSummaryLabel`（摘要，flex 1）+ 主操作按钮：
    - 蓝图绘制：`检查蓝图`（打开 `openDiagnosticsDialog`）；
    - 武器组装：`组装成武器`（发送 `C2SRequestAssemblyPayload`）。
  - 摘要内容（`updateBottomSummary`，随 `refreshInspector` 每次刷新）：
    - 蓝图绘制：`部件 N · 必需槽位 x/y · 材料计划 filled/N · 消耗 <物品×n…>[ · 预览 攻击 a~b]`
    - 武器组装：`部件 N · 材料 filled/N 已填 · 消耗 <物品×n…>[（缺料）][ · 预估 攻击 a~b]`，
      缺料或未填满时整行红字。消耗列表最多显示 3 种，其余显示「等 N 种」，缺料项标 `(缺X)`。
  - `applyResponsiveLayout` 的顶栏换行阈值同步为 `stationMode==0 ? 390 : 290`。

### 2.2 中间 3D 预览下方：槽位直达条（`stageSlotBar`）

- `center` 改为纵向布局：`editor`（flex 1）+ `stageSlotBar`（20px）。
- `refreshSlotBar(ws)` 按当前武器类型的 `effectiveSlots()` 生成均分按钮：
  - 已放置：`剑刃 · ✓`（同槽位多个显示 `✓2`）；空槽位：`剑首 · 空`；
  - 当前选中部件所在槽位高亮（选中配色）；核心槽位文字用金色；
  - 点击：已放置→选中该部件（同槽位多个则循环切换）；空槽位→绘制台直接打开新建部件弹窗并预选该槽位
    （`openAddPartDialog(null, slot)` 新增重载，`openAddPartDialog(String)` 改为委托之）；组装台提示「槽位 X 尚无部件」。
- 使用 `stageSlotBarKey` 缓存签名，避免每次刷新重建。

### 2.3 右侧信息卡 / 成品预估

- 武器组装台信息卡（`infoCard`）新增 `assemblyRangeLabel`（仅 stationMode 1 显示）：
  - 所有部件已填材料时用 `AttributeResolver.previewRange(parts, weaponType, (ResourceLocation) null)` 按实际材料计划
    计算最差/完美属性区间，显示为三行：
    `成品预估` / `最差 攻 a 速 b 耐 c 重 dkg` / `完美 攻 a 速 b 耐 c 重 dkg`（`formatRangeLine`）；
  - 未填满时显示 `成品预估 待填充材料（x/N）`，无部件时显示 `成品预估 尚无部件`；结果同时存入
    `previewWorstStats/previewBestStats` 供底部摘要的「预估 攻击 a~b」使用。
- 蓝图绘制台：`updateAttributeRangePreview` 同样写入 `previewWorstStats/previewBestStats`（继续驱动「属性预览」页的
  最差/完美多行文本与底部摘要「预览 攻击 a~b」）；组装台材料页的模板名在 stationMode 1 下省略重复的「模板」前缀。
- 顶栏「说明」新增 `openWorkbenchHelpDialog()`（按模式显示「蓝图说明」/「组装说明」，各 7/6 条单行要点）；
  「记录」复用 `openCraftLogDialog()`（`CRAFT_LOG` 全局工艺记录）。

## 3. 验证

- 单元测试全量通过（297 项）。
- 实机冒烟 9/9 PASS（「新的世界」副本；用存档银武部件经 `BlueprintEdits.fromPartStates` 构造蓝图会话放到两个台面）：
  - `01`：玩家主手持银武、台面无成品，`BlockUIMenuType.openUI` 打开武器台 → 客户端 `refineMode=false`、`stationMode=1`
    （非潜行不再进入精修页）；
  - `02`：组装页摘要 `部件 4 · 材料 4/4 已填 · 消耗 末地石×1、铁锭×6 · 预估 攻击 7.11~13.80`，信息卡显示
    `成品预估 / 最差 攻 7.11 速 2.12 耐 284 重 6.79kg / 完美 攻 13.80 速 2.12 耐 1224 重 6.79kg`，
    槽位条 4 枚 `剑刃 · ✓ | 护手 · ✓2 | 握柄 · ✓ | 剑首 · 空`；截图 `w1_assembly_optimized`；
  - `03`：组装说明弹窗内容正确；截图 `w2_assembly_help`；
  - `04/05`：打开蓝图桌 → `refineMode=false`、`stationMode=0`，摘要
    `部件 4 · 必需槽位 2/2 · 材料计划 4/4 · 消耗 末地石×1、铁锭×6 · 预览 攻击 7.11~13.80`，槽位条 4 枚；截图 `w3_blueprint_optimized`；
  - `06`：蓝图说明弹窗；截图 `w4_blueprint_help`；
  - `07/08`：给武器台放回成品银武后重新打开 → `refineMode=true`、`stationMode=2`，确认精修页入口未破坏。
- 冒烟脚手架与临时产物已清理还原，`prepareClientRun` 无 quickPlay，jar 重新构建。
