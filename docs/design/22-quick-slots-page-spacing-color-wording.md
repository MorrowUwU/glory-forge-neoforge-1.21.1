# 快捷槽位子页面、新建部件自动槽位、统一间距与“颜色”文案

## 1. 切换武器类型时快捷槽位立即重置
- 属性页「快捷槽位」由行内 4 个按钮改为可点击入口 `quickSlotsEntryButton`（「快捷槽位 · <当前武器类型> ›」），点击打开独立的「快捷槽位」子弹窗 `openQuickSlotsDialog()`（与“新建部件”同为 `FittedDialog` 弹窗形式，右栏不再挂载“快捷槽位”标签页）。
- `refreshQuickSlotsPage(ws)`：槽位列表每次完全由 `ws.weaponType()` 的 `WeaponTypeDef.effectiveSlots()` 推导并重建（key 含武器类型 + 槽位 + 核心 + 选中件），切到斧模板只显示「斧刃/斧柄/握柄」，切回剑只显示「剑刃/护手/握柄/剑首」，不沿用旧类型。
- 核心槽位沿用既有标红规则（`coreSlotListForCurrent()` 含武器类型 `effectiveCoreSlots` 与必需槽位 → `COL_DANGER`），选中件当前槽位高亮（深铜金底 + 亮金双边框，核心浅红字）；点击槽位按钮对选中部件发送 `set_slot`。

## 2. 新建部件/新建子部件移除「设定槽位」（后续变更见 docs/29：已恢复槽位选择）
- `openAddPartDialog` 不再包含「槽位」下拉，字段为：部件 ID、初始体积、尺寸 XYZ、魔法部件、父级。
- 新建时服务端前由 `pickDefaultNewPartSlot` 自动分配：优先当前武器类型中首个未被占用的核心槽位，其次其它合法槽位（找不到模板时兜底 blade），之后再在「快捷槽位」页调整。

## 3. 统一美术/间距与重叠修复
- 属性/形态/动画编辑面板/新建部件弹窗容器间距统一 4~5px，行高统一 22px；弹窗按钮容器 `gapColumn(6)+paddingAll(2)`。
- `styleContainedButton` 增加 `marginVertical(1)`，`compactButton` 增加 `marginVertical(1)+marginHorizontal(1)`，`animNumField` / 时长/提交/帧字段增加内外边距并调整行高（22~23px），避免相邻按钮/输入框边框相接或被裁剪。
- 形态列表行 24px 高、间距 5px，「预览/动画/删」按钮宽 36/34/26（原行高 18px 时按钮 21px 溢出导致相邻行边框重叠，已修复）；左栏两行操作按钮、网格/UV/精修/迷宫弹窗等含按钮的短行同样统一提升到 22px 行高、4px 间距。
- 材料选择窗图标格 38×32，图标 22×20、名称 10px，行 32px + 上下 1px 间距，弹窗总高按新行高计算。
- 页签滚动容器 `pageScroller` 的 viewContainer 增加 `gapRow(2)`，各分区不再贴边。

## 4. “纯色” → “颜色”
- 属性页分区「外观纯色」→「外观颜色」，状态「纯色 自动 / 纯色 #RRGGBB」→「颜色 自动 / 颜色 #RRGGBB」，默认标签「颜色：自动」。界面内不再出现「纯色」字样。

## 5. 「新增形态」输入框说明
- 「新增形态」下方输入框是**形态 ID**（`命名空间:路径`，如 `glory_forge:form_2`），唯一标识新形态，添加形态时作为 `formId` 发给服务端；现在上方加了说明标签「形态 ID（命名空间:路径，新形态的唯一标识）」。其下是武器类型下拉与「添加形态」按钮。

## 6. 验证
- 全量单测 218/218 通过。
- 实机临时冒烟 18/18 PASS（页面版）+ 11/11 PASS（快捷槽位改弹窗）+ 10/10 PASS（全局控件矩形无相交检查：形态页/网格页/属性页/左栏，截图确认形态行边框不再重叠）；全量单测 218/218。
- 清理脚手架/测试世界/测试蓝图，按 sha256 还原 `build.gradle`/`GloryForgeClient.java`/`run/options.txt`，`prepareClientRun` 确认无 quickPlay。
