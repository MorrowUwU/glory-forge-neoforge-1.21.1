# 父级内联下拉与手持预览/姿势勾选按钮

## 1. 父级下拉不再使用默认 Selector
- 属性页「父级」由 LDLib2 默认 `Selector` 浮层改为与全 UI 一致的自绘 `InlineDropdown`（深色按钮条 + 展开在自身布局流中的双列按钮网格，带滚动条），不再出现未换肤浅灰弹出层/遮挡下方「快捷槽位」的问题。
- `InlineDropdown` 新增实例方法 `setCandidates(List<T>)` 与 `rebuildOptions()`（`optionsScroll` 变为字段），支持父级候选随选中部件动态变化；选项排除当前部件自身并含 `(根级)`。
- 父级控件改为独立 `parentBlock`（标签「父级」+ 下拉条），展开时自动撑开页面滚动内容，锻造台仍按原逻辑隐藏。

## 2. 皮肤手臂预览 / 调整手持姿势 / 必需槽位改为勾选按钮
- 不再使用默认灰框 `Toggle`，统一改成与「魔法部件」一致的勾选按钮（`updateCheckButton`）：未选显示文字；点击后文字前出现 `✓`，按钮变为深蓝底 + 青色边框。
- `armPreviewCheck`（默认勾选）、`handPoseGizmoCheck`（默认未选）替代原 `armPreviewToggle`/`handPoseGizmoToggle`；开启手持姿势会同步勾选皮肤手臂预览；离开形态页调用 `exitHandPoseMode` 时同步复位勾选态。
- `requiredSlotCheck` 同步替换 `requiredSlotToggle`，行为不变（同步 `set_required_slot`）。
- 移除不再使用的 `styleToggle` 及 `Selector`/`UIElementProvider` import。

## 3. 验证
- 实机临时冒烟 9/9 PASS：父级内联下拉展开显示 `(根级)`/`blade_a`、点击 `(根级)` 服务端 parent 清空；形态页手臂预览默认带 ✓、点击「调整手持姿势」后出现 ✓ 且进入姿势调整模式；截图目检深色主题与无遮挡。
- 全量单测 209/209 通过；测后清理脚手架/测试世界/新蓝图并 sha256 还原三受保护文件，`prepareClientRun` 确认无 quickPlay 残留。
