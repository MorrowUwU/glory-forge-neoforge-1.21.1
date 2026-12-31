# 武器模板切换绑定、全类型 grip 核心与浮空/手持锚点基准

## 1. 模板切换不再残留旧模板必需槽位
- 根因：`set_primary_weapon` 把新类型 `coreSlots` 合并进旧 `requiredSlots`，从斧切到剑后 `axe_head` 仍留在必需槽位；`slotTemplates` 与基础形态也保留旧类型。
- `BlueprintEdits.setPrimaryWeaponType` 现在整体重建清单：
  - `requiredSlots` = 新类型 `effectiveCoreSlots()` 为主，仅额外保留旧必需中属于新类型 `effectiveSlots()` 的合法槽位（`axe_head`、`handle` 等在剑模板下被丢弃）。
  - `slotTemplates` 只保留新类型槽位；缺失的槽位用 `findTemplateForSlot` 补齐。
  - 与旧主类型绑定的默认基础形态（`formId`/`weaponType` 均为旧主类型）同步改为新类型。
- `BlueprintService` 的 `set_primary_weapon` 不再合并旧必需槽位，直接采用上述结果，并在切换后把默认手持锚点重置为新部件中的 grip。

## 2. 所有武器类型将 grip 纳入核心部件
- `weapon_types/*.json`：全部 10 种类型（剑/斧/弓/弩/锄/重锤/镐/剪刀/锹/三叉戟）的 `slots` 与 `coreSlots` 都包含 `grip`；斧新增 `grip` 槽位并保留 `axe_head`/`handle`，核心为 `axe_head`+`grip`。
- 规则层兜底：`WeaponTypeDef.effectiveSlots()` / `effectiveCoreSlots()` 始终包含 `grip`，即使数据包/旧定义漏配也会补上。
- `createEmpty` / `createStarter` 使用 `effectiveCoreSlots/effectiveSlots`；`createStarter` 优先按核心槽位生成部件（剑为 blade+grip）并同步必需槽位。
- UI 新建部件的槽位下拉与“快捷槽位”按钮改用 `effectiveSlots()`，斧等类型也能直接选择握柄。

## 3. grip 作为浮空检测基准与默认手持锚点
- `FloatingCheck.physicalFloatingPartIds` 的物理接触 BFS 主体从“首个非魔法部件”改为 **grip 所在连通分量**（无 grip 回退 handle，再回退首个非魔法部件）；其它分量的非魔法部件判为浮空。`isEndpointValid` 复用该规则。
- `PartProblemAnalyzer` 的 DISCONNECTED 主体分量同样优先取 grip（无 grip 回退最大分量）。
- `WorkbenchSession.defaultHandAnchorId(parts)` 公开统一定义：grip > handle > 首个部件。
- `WorkbenchSession.withBlueprint`：旧锚点为空/失效，或旧锚点本来就在跟随旧默认值（例如之前只有剑刃、之后新增握柄）时，自动跟随新默认值；玩家手动指定为非同默认值的锚点保持不变。
- 导入蓝图、读取本地蓝图、切换模板时都显式设置默认锚点为 grip。

## 4. 验证
- 新增 `TemplateSwitchBindingTest`（斧→剑必需槽位/槽位模板/基础形态、检查不再要求 axe_head；切回斧；默认锚点跟随 grip 且保留手动锚点；grip/handle/首部件回退）、`FloatingGripReferenceTest`（远处更大分量仍以 grip 为基准判浮空）、`DatapackCodecTest` 全量 10 个武器类型 JSON 含 grip 核心；全量单测 **218/218** 通过。
- 实机临时冒烟 **8/8 PASS**：创建斧蓝图→切到剑模板后 required=[blade, grip]、slotTemplates 仅剑槽位、form0=sword；检查弹窗只提示缺 blade/grip（中文），无 axe_head；加剑刃后锚点=blade_a，加握柄后锚点自动变为 grip_a 且蓝图校验通过、无浮空。
- 测后清理脚手架/测试世界/新蓝图并 sha256 还原三保护文件，`prepareClientRun` 确认无 quickPlay。
