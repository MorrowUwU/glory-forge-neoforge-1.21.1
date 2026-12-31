# UI 主题补全、魔法部件勾选按钮、蓝图删除与魔法动画缩放/最大体积损耗

## 1. 剩余 UI 主题补全
- **SceneEditor 顶栏**：`themeEditorChrome()` 清空默认 LDLib2 `Selector` 投影下拉（透视/正交），换成统一深色按钮「透视 / 正交」，点击切换 `editor.scene.useOrtho(...)`。
- **Gizmo 工具栏**：`editor.gizmoBar` 改深色面板 + 边框；三个 `Toggle`（移动/旋转/缩放）用 `Icons.TRANSFORM_*` 重新套 `toggleStyle`（透明底 + 深蓝 hover + 选中蓝底高亮图标）与 `markIcon` 背景，保留原 ToggleGroup 行为与 `stripGizmoSpaceButton` 的子项顺序。
- **滚动条**：所有 `ScrollerView`（部件树、右栏页面、FittedDialog 主体、InlineDropdown、TypeBarDropdown、openModal 主体、精修列表）统一 `themeScroller()`：轨道 `#0E1520` + 边框 `#26374B`，滑块 `#3F678A` / hover `#58A9D8` / pressed `#7BC9F0`。

## 2. 魔法部件改为勾选按钮
- 属性页与新建部件弹窗不再用 LDLib2 `Toggle`，改为 `Button` 勾选样式：未勾选只显示「魔法部件」；点击后文字变为「✓ 魔法部件」且按钮底色加深（`#1F4E78` 系 + 青色边框）。
- 属性页 `allowFloatingCheck` 点击后发送 `set_allow_floating`，服务端回同步刷新勾选态；新建弹窗勾选态随 `add_part` 的 `allowFloating` 创建。

## 3. 蓝图文件删除与 workbench_draft 幽灵项
- 「选择蓝图」弹窗每行改为「蓝图名按钮（加载）+ 删（危险按钮）」，删除弹确认窗后 `Files.deleteIfExists`，成功后关闭并重开列表。
- `workbench_draft` 来源：`BlueprintService.ensureDraft` 为旧格式工作台会话自动升级的隐式草稿，原先任意编辑都会经 `applyBlueprintUpdate` 写入本地蓝图库；现跳过 `glory_forge:workbench_draft` 的自动保存，并清理了历史遗留的 `run/blueprints/workbench_draft.json`、`smoke_starter.*` 等测试文件。

## 4. 魔法部件变形动画允许缩放 + 材料损耗按最大体积
- `FormAnimSupport.sanitize` 新增带 `Set<String> magicPartIds` 重载（旧签名委托空集）：魔法部件保留关键帧 `scale`，非魔法部件仍强制锁定基础姿态缩放。
- UI 动画编辑：
  - 选中魔法部件时显示缩放数值行 `animScaleRow`（`asx/asy/asz`）与 Gizmo 缩放按钮；非魔法部件仍隐藏并强制回基础缩放。
  - `constrainAnimScale` 替代原无差别 `withoutAnimScale`：魔法部件保留采样/预览/目标缩放，非魔法部件锁基础缩放。
  - `onAnimGizmoPose` / `writeAnimKeyFromFields` 对魔法部件读取实际缩放，非魔法部件仍复位 `localScale`。
- 渲染：`WeaponBlueprintRenderer.targetTransforms` 对魔法部件保留形态目标缩放，非魔法部件仍锁基础缩放；`WeaponFactory.buildBlueprintForms` 直接采信净化后的动画目标。
- 最大体积预算/损耗：
  - `FormAnimSupport.maxScaleVolumeFactor(anim, partId, baseSx, baseSy, baseSz)` 取关键帧（含基础兜底）最大 `|sx*sy*sz|`。
  - `BlueprintEdits.computeMaxBudgetMb(bp, partId, mesh, sx, sy, sz)` 对魔法部件在 `forms[].switchAnimation` 所有动画中取最大体积；`syncMagicBudgets(bp)` 把所有魔法部件 `budgetMb` 同步为该值（保底不低于已填体积），`withPartTransform` / `withPartMesh` / `withPartAllowFloating` 与 `BlueprintService.applyBlueprintUpdate/import/load/restore` 均会调用/应用，使 `LossModel`、`PartProblemAnalyzer`、`AssemblyRules`、`AttributeResolver` 自动按最大体积计算损耗/预算。
  - 动画保存 `set_form_animation` 服务端按蓝图部件 `allowFloating` 构造 `magicPartIds` 交给 `sanitize`。

## 5. 验证
- 全量 `test`：208/208 全绿（新增 `FormAnimSupportTest.sanitizeAllowsScaleOnlyForMagicPartsAndComputesMaxVolumeFactor`、`MagicAnimationBudgetTest` 2 项）。
- 临时真机冒烟 21/21 PASS：截图确认顶栏「透视」按钮、Gizmo 图标主题、主题滚动条、魔法部件勾选前后状态与点击发送、魔法部件动画编辑缩放行/Gizmo 缩放按钮/写入 tick14 关键帧放大模型并保存后预算 288→2304（8 倍最大体积）、取消魔法后预算回 288 且缩放行与缩放 Gizmo 隐藏、选择蓝图弹窗删除按钮与确认弹窗、文件实际删除并刷新列表；测后已删除脚手架/测试世界/测试蓝图并 sha256 还原受保护文件。
