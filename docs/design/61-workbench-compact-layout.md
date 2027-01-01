# 61. 工作台右栏紧凑布局（修复材料页内容被挤没）

> 现象：小窗口 / 高 GUI 缩放下（例如 1900×950 窗口、GUI 缩放 4，工作台根高约 230）打开武器锻造台，右栏「当前页面 材料」只剩一条缝，材料页内容、滚动条都挤在几像素里，点不到「选择材料」（截图：右下角区域被压扁，只剩被裁切的一行字）。

## 原因

- 右栏 `right` 是纵向布局：`infoCard`（选中部件 / 槽位面组 / 诊断计数 / **多行成品预估**）→ `pageTitleLabel`（当前页面）→ `Tabs`（`flex(1)`）。
- 根窗口高度由屏幕高度决定（`fitSize(screenH, 560)`），矮窗口时 body 只剩约 110~190 单位；右栏宽约 159 单位时 `assemblyRangeLabel`（成品预估：最差/完美 × 攻/速/耐/重）折成 6~8 行，`infoCard` 高达 ~90 单位，把 `Tabs` 的内容区压到不足 20 单位。
- 同时材料页 `buildPropsTab` 在锻造台模式下把只读模板块排在最前面，「选择材料」主按钮被推到滚动区下方，即使有一点高度也看不见。

## 修复

1. **右栏紧凑模式**（`ClientWorkbenchUI.compactRightPanel`，由 `applyResponsiveLayout` 按根高判定：`h < 380`）：
   - 隐藏 `infoCard` 与重复的 `pageTitleLabel`（标签页按钮本身已标出当前页），把高度让给 `Tabs` 内容区；
   - `assemblyRangeLabel` 在紧凑模式下不显示多行预估（刷新逻辑 `updateAssemblyRangePreview` 同步 `setDisplay`）；
   - 完整成品预估明细改在顶部「检查」弹窗查看（新增「成品预估」区块：最差 / 完美两行）；底部摘要栏保留「预估 攻击 x~y」。
   - 窗口变高（`h ≥ 380`）时自动恢复原布局，信息卡与多行成品预估回归。
2. **材料页操作前置**（`buildPropsTab`，仅 `stationMode == 1`）：把 `选择材料 ▼`、当前材料、`清空本件/清空全部`、所需材料移到滚动内容最上方，只读模板块（模板名/模板数值）排在其后；使用 `UIElement.removeChild` + `addChildAt` 调整节点顺序，不改变蓝图绘制台布局。
3. 说明弹窗文案：成品预估改为「右侧卡片与『检查』弹窗」。

## 结果（按布局尺寸估算）

| 根高 h | body(h−122) | 修复前标签页内容区 | 修复后（紧凑）标签页内容区 |
|---|---|---|---|
| 231（1900×950 / GUI 4） | ~109 | ~0 | ~76（含标签头 19）→ 材料按钮、当前材料、清空按钮可见 |
| 310 | ~188 | ~16 | ~155（含标签头 19） |
| ≥ 380（大窗口） | ≥258 | 充裕 | 非紧凑原布局，信息卡 + 多行预估 + 页面内容均显示 |

## 涉及文件

- `client/ui/ClientWorkbenchUI.java`：新增 `infoCard` 字段 / `compactRightPanel`；`applyResponsiveLayout` 紧凑判定；`updateAssemblyRangePreview` 显示条件；`buildPropsTab` 锻造台操作前置；`openDiagnosticsDialog` 增加成品预估明细；帮助文案一处。
- 无规则/存档/网络改动；全量测试 59 个测试类、356 项通过。
