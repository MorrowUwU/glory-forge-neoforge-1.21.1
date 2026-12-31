# UI 精简换肤 与 蓝图绘制台移除材料损耗验证（2026-12-26）

## 1. 主题与通用控件（`WorkbenchUI` / `ClientWorkbenchUI`）

- 新增统一深色主题色板（`Session.COL_*`）：背景 `#10141D`、面板 `#151B28`、卡片 `#1B2436`、输入框 `#0C111B`、描边 `#2C3A54`、正文 `#EAF0FA`、次要 `#93A5C1`、强调青 `#62C6F5`、标题金 `#FFD166`、成功 `#6FE3A1`、警告 `#FFC857`、危险 `#FF7B7B`、主按钮/次按钮/危险按钮色。
- 根窗口 `WorkbenchUI.create/createAnvilRefine` 改为深色纯底 + 1px 描边（仅在客户端分支应用 `ColorRectTexture`/`ColorBorderTexture`，服务端不受影响），root `paddingAll(6)`、`gapRow(5)`。
- 通用样式：
  - `stylePanel(el, bg, border)`：纯色底 + 1px 边框；用于左右面板、信息卡、动画编辑面板、精修面板/信息卡。
  - `applyButtonTheme`：用 `Sprites.RECT_RD / RECT_RD_LIGHT / RECT_RD_DARK` 的 `copy().setColor()` 着色保留圆角造型；`styleContainedButton`（次按钮）、`stylePrimaryButton`（主操作，新建/组装/确认/插入顶点/添加面等）、`styleDangerButton`（删除/关闭类危险色）。
  - `field(...)`：深色输入底 + 描边，`focusOverlay` 为青色 1px 描边；新增带 `placeholder` 重载，端口/UV 路径/网格组等改用占位符替代说明文字。
  - `tab(...)`：`TabStyle` 三段着色（底/悬停/选中）。
  - `FittedDialog`：overlay 不透明深色底 + 描边，标题栏 `#1C2638`、内容透明、按钮栏面板色（解决半透明透字与灰底问题）。
  - `InlineDropdown` / `TypeBarDropdown`：弹层使用 `stylePanel`、选中项用主按钮色；`inlineOptionsHeight` 同步为 `rows*24+10`。
- **LDLib2 默认灰框底板**：`ScrollerView.viewPort` 默认 `Sprites.BORDER`、`TabView.tabContentContainer` 默认 `Sprites.BORDER_THICK_RT1`（整块灰底）。统一改为透明：
  - `pageScroller` / `treeScroller` / `materialScroller` / 精修部件 scroller 的 `viewPort` 设透明并把 padding 收到 1~2；
  - `tabs.tabContentContainer` 设透明 + padding 4。
- 布局：
  - 顶栏精简按钮与宽度（蓝图绘制台：标题 40 + 类型条 78 + 新建 44 + 导入/导出/撤销/重做/检查 34 + 重命名 44；锻造台：标题 96 + 选择蓝图 56 + 导入 34 + 检查 34 + 组装成武器 64）。
  - `applyResponsiveLayout` 内宽按 `w-12` 计算；顶栏固定宽预留绘制台 368 / 锻造台 204，自动单行/两行/三行。
  - 右栏新增信息卡（选中标题/副标题/检查摘要）放在面板顶部；精修右栏同理。
  - 左栏部件树：按钮 `+ 部件/+ 子件/删除（危险色）`、`重命名/移到根级`；树行改为 `partId  [slot]`（仅按层级缩进，移除 `H/F/P` 等批注字母）；选中行蓝底 + 亮青 2px 框；高度 20。

## 2. 删除的批注/说明文案（不改变功能）

- 属性页：删除材料填充提示、操作流程长说明；`fillHintLabel`、`footHint`、`linksHintLabel` 移除；字段标签改为「槽位/父级/材质组」；槽位/纯色分区改为简洁「快捷槽位」「外观纯色」；纯色提示简化为 `纯色 自动 / 纯色 #RRGGBB`。
- 过滤预览页：删除模板白名单/区间预览说明段落；按钮文案改为「过滤 不限/白名单/黑名单」「参考材料 铁」「名单 铁、铜」「最差 攻… · 耐… · 速…」「完美 …」；过滤名单材料 ID 支持无命名空间回落 `glory_forge:`，显示中文名；已选材料按钮改为蓝底青框高亮（无 `√`/`·` 符号）。
- 网格页：删除操作步骤长说明与 `t` 解释；分区改「方块/缩放网格/顶点/细分边/面/用顶点建面」；手柄按钮「手柄 · 开/关」；边输入用 `v0/v1` 占位符；状态卡显示「顶点 · 面 · 分组 / 未选中面」。
- UV 页：删除路径与画布说明；贴图路径使用占位符；文案改「应用 UV / 撤销 / 重做 / 铺满 0-1 / 旋转 +90」；UV 状态改为 `面 #n · UV [...] → [...] · 旋转 n°`。
- 形态页：删除手持姿态说明；分区改「手持/形态/新增形态」；开关文案「皮肤手臂预览」「调整手持姿势」；位置/旋转行标签；动画编辑面板删除“变形动画仅支持位移与旋转”等说明，控件标签精简，脏状态显示 `* 未保存`。
- 弹窗：新建蓝图仅「名称」字段；新建部件删除说明与槽位注释（显示中文槽位名），基础高度 204；选择蓝图删除引导说明、条目 `名称 · 类型`；检查弹窗去掉长解释并按内容自适应高度；导入/导出弹窗标题精简为「导入蓝图/导出蓝图」。
- 精修页：删除「外形与蓝图已锁定…」「点击下方镶嵌…」等说明；分区改「打磨/宝石/铭文」；选中部件信息卡；按钮改「打磨/刻写/清除」；部件列表只显示 `id [slot]` 并保留选中蓝底青框。
- 各页 `setStatus` 精简为短反馈（如 `已选中顶点 #n`、`顶点 #n → (x, y, z)`、`已选中边 a→b`、`手持姿态已重置` 等）。

## 3. 材料损耗验证从蓝图绘制台移除

- `refreshAll`：`lossParamsForMarks = stationMode == 1 ? safeLossParams() : null`（绘制台不计算 `LOSS`，红框只保留重叠/蓝图错误；锻造台仍校验）。
- `openDiagnosticsDialog`：
  - 绘制台（`stationMode == 0`）：标题「蓝图检查」，不执行 `AssemblyRules.validate`（不做任何材料/损耗组装前置检查），红/黄框列表防御性过滤 `LOSS`，检查弹窗内不再出现“损耗/组装规则”。
  - 锻造台（`stationMode == 1`）：保留「组装检查」、`AssemblyRules.validate` 与损耗数值说明（`problemReasonTextWithLoss` 去掉多余提示，仅保留 `已填 x/y mb，未填 z% > 上限 w%`）。
- `AttributeResolver.previewRange`（绘制台属性区间预览）：
  - `compute` 增加 `ignoreLossOnly` 重载；最差情况 `compute(..., false, true)` 不计损耗系数且不因未填满报错；完美保持原逻辑；`previewRange` 注释同步说明“绘制台不校验/不计材料损耗”。
  - 锻造台组装、`AssemblyRules`、`PartProblemAnalyzer` 的损耗校验逻辑保持原样。

## 4. 验证

- 临时客户端 UI 验收（`guiScale=3`、干净世界副本、`--no-configuration-cache`）：**17/17 PASS**，覆盖属性/网格/过滤/形态页、新建蓝图/新建部件/检查弹窗、锻造台加载蓝图+材料+UV、精修页；检查弹窗标签中确认不含“损耗/组装规则”；截图逐张检查配色、边框、布局与文字截断。
- 全量 `clean test --no-build-cache --no-configuration-cache`：**203/203 PASS**。
- 验收脚手架 `SmokeRunner` 删除，测试世界 `smoke_world_r8` 与测试蓝图 `uishowcase_*.json` 清理；`run/options.txt`、`build.gradle`、`GloryForgeClient.java` sha256 校验逐字节还原；`gradle-wrapper.properties` 保持腾讯云正确镜像地址。
