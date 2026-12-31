# 29. 新建部件弹窗槽位选择

## 改动
- `ClientWorkbenchUI.openAddPartDialog` 在「部件 ID」下方新增「槽位」内联下拉（`InlineDropdown<String>`），列出当前武器类型可用槽位：
  - 顺序：核心槽位（主核心槽位 + `grip`）→ 其余 `effectiveSlots()`；仅保留 `BlueprintEdits.isValidSlot` 且有可用模板（`findTemplateForSlot`）的槽位。
  - 已被占用的核心槽位不显示（核心槽位只允许一个部件）；非核心槽位可重复创建多个子部件，始终可选。
  - 默认值仍由 `pickDefaultNewPartSlot` 自动选择首个空闲合法槽位；选项为空时兜底默认槽位。
  - 选项显示中文槽位名 + 槽位 id（如 `剑刃  blade`、`握柄  grip`、`护手  guard`、`剑首  pommel`）；展开列表计入弹窗高度并可滚动。
- 创建部件时使用所选的槽位，并按槽位匹配模板（`BlueprintEdits.findTemplateForSlot(slot)`，如 guard → `standard_guard`、grip → `standard_grip`）；服务端原有白名单/核心槽位唯一校验保持不变，客户端在提交前也会拦截核心槽位重复占用。
- 新增 `slotsForNewPart(ws)` 辅助方法供弹窗生成候选，旧「快捷槽位」弹窗仍用于之后修改既有部件槽位。

## 验证
- 实机冒烟 12/12 PASS：
  - 新建部件弹窗显示「槽位」且默认「剑刃 blade」；展开后显示剑刃/握柄/护手/剑首；
  - 选择「护手 guard」创建，部件槽位 `guard`、模板 `glory_forge:standard_guard`；
  - 再次打开默认仍为剑刃；选择「握柄 grip」创建，槽位 `grip`、模板 `glory_forge:standard_grip`；
  - 握柄（核心槽位）已占用后，下拉中不再出现握柄，护手仍可选（非核心可重复）；
  - 截图确认弹窗及展开列表无截断/重叠。
- 全量单测 267/267 通过；冒烟产物已清理、受保护文件已按 sha256 还原、`prepareClientRun` 无 quickPlay。
