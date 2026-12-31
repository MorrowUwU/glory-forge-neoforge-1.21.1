# 12. 体积自动预算、手部姿势调整、过滤预览独立页与 3D 顶点拖动

本文记录本轮编辑器增强（在 `docs/design/11` 三工作台架构之上）：

## 1. 体积预算由几何直接计算（不再手动设定）

- `MeshOps.volume(PartMeshData)`：按面扇形三角化 + 散度定理求封闭网格体积（m³），退化时回退包围盒体积。
- `BlueprintEdits.MB_PER_M3 = 10_000f`：`computeBudgetMb(mesh, sx, sy, sz) = clamp(round(meshVolume * |sx*sy*sz| * MB_PER_M3), 1, MAX_BUDGET_MB)`。0.306m 立方体约 288mb。
- 新建部件 `BlueprintEdits.addPart`：仍校验初始体积为 1000 或 144 整数倍，但按请求的 `budgetMb` 和给定长宽比**反推初始方块尺寸**（`scaleToBudget = cbrt(targetVol / aspectVol)`），保证初始 `budgetMb` 与初始几何体积一致。
- 更新时机：
  - **仅缩放系数变化时**重算预算：纯位移/旋转 `withPartTransform` 不动预算（避免旧 starter 蓝图平移后预算突变成网格折算值）。
  - `BlueprintEdits.withPartMesh`（网格整体缩放、重置方块、3D/数值移动顶点等）总是按新网格体积 × transform 缩放更新 `budgetMb`。
  - `WorkbenchSession.withPartTransform` 在有蓝图时直接经 `BlueprintEdits.toPartStates` 同步 `PartState.budgetMb` 与蓝图 `budgetMb`（保留 fills/polish/gems）。
- 属性页删除原 `budgetField` + `set_budget` 输入行，改为只读 `budgetInfoLabel`（`体积预算：xxx mb（由尺寸自动计算）`）。缩放 Gizmo 拖动中节流（100ms）经 `sendTransform` 同步服务端，预算与属性区间预览随之更新。

## 2. 手部模型不受缩放影响 & 手持姿势调整

- `HandAnchorSceneObject` 不再直接乘 `target.transform().localToWorldMatrix()`（含缩放），改用 `stripScaleMatrix`（Gram-Schmidt 正交化列向量 + `m.getTranslation` 平移，构成 `T(t)*R` 无缩放刚体矩阵），手部大小永不随部件缩放改变。
- **JOML 下标陷阱**：JOML `Matrix4f` 字段是 `m<列><行>`，平移在 `m30/m31/m32`（不是 `m03/m13/m23`）；构造矩阵推荐 `translation(t).mul(rot)` + `Vector4f` 列向量 `set`，不要手填下标。
- 新增 `WorkbenchSession.handPoseOffset`（第 9 字段，`TransformData`，强制缩放=1，默认 `IDENTITY`，保留 8/6 参数兼容构造器）与 `WeaponMeshes.handPoseOffset`（第 4 字段，Codec `optionalFieldOf`）。服务端 op `set_hand_pose` 更新会话；组装 `AssemblyService` → `WeaponFactory.create(..., handPoseOffset)` 写入 `WEAPON_MESHES`；`WeaponBlueprintRenderer` 以 `H^-1 * anchorInv` 对齐，使编辑器手部偏移同步到成品握持。
- 形态页新增：
  - `调整手持姿势（Gizmo 移动/旋转手部）` 开关：开启后 Gizmo 目标指向 `handGizmoTransform`（手部握点世界刚体变换），拖动时反解相对锚点的局部偏移实时预览并每 150ms 节流写服务端，松手提交最终值；模式下强制禁用 SCALE 并隐藏左侧缩放按钮。
  - 手部局部偏移 XYZ（米）与角度 XYZ（度）输入 + `应用手部姿态` / `重置手部姿态`。
- 开启手部 Gizmo 时切离形态标签页会自动退出该模式（用 `handPoseTabWasDisplayed` 边沿检测，避开切页当帧 `isDisplayed()` 未刷新误判）。

## 3. 过滤预览独立页与非魔法部件开关

- 绘制台右栏变为 4 个标签页：`属性 / 网格 / 形态 / 过滤预览`（`buildFilterPreviewTab()`）。
  - 属性页保留：模板/只读体积预算、非魔法开关、槽位/父级/必需槽位、纯色与快速槽位。
  - `过滤预览` 页包含：模板材料白名单 `whitelistLabel`、部件过滤模式 `filterModeButton`、名单 `filterSummaryLabel`、材料按钮网格 `filterButtonsContainer`、锻造属性最差/完美区间预览（参考材料循环切换）。
- 非魔法部件：
  - 属性页开关文字 `非魔法部件（取消勾选 = 魔法部件豁免浮空）`（勾选 = `allowFloating=false`）。
  - 新建部件弹窗增加 `非魔法部件` Toggle（默认勾选），`add_part` 携带 `allowFloating` 参数，服务端 `addPart` 后按参数覆盖 `allowFloating`。

## 4. 变形动画不允许缩放操作

- 动画编辑面板移除缩放数值行（`asxField/asyField/aszField` 保留实例但不再挂到面板），提示改为“仅支持位移与旋转”。
- `animEditFormIndex >= 0` 时强制 Gizmo 模式离开 `SCALE` 并隐藏缩放按钮；`onAnimGizmoPose` / `writeAnimKeyFromFields` 强制使用部件基础缩放并复位对象 `localScale`；本地预览 `transformForCurrentMode`/`applyAnimDraftTransforms` 与进入编辑旧草稿净化均锁基础缩放。
- 服务端 `FormAnimSupport.sanitize` 把每个关键帧 scale 强制写成基础 `fallback.sx/sy/sz`；成品渲染 `WeaponBlueprintRenderer.targetTransforms` 强制目标缩放 = `baseMap` 缩放（`FormAnimSupport.sample/target` 纯函数本身语义保持不变，兼容既有单测）。

## 5. 3D 直接选择/拖动顶点与悬浮编号

- `PartSceneObject`（仅网格页且手柄显示时）：
  - `pickVertexWorld(Ray)` 在世界空间按垂直距离选最近顶点（避免非均匀缩放造成本地射线椭球畸变），容差与手柄世界尺寸匹配。
  - 点击顶点：记录固定世界拖动平面（法线 = `-rayDir`，穿过初始顶点世界点）与抓取偏移 `grabOffsetWorld`，进入 `draggingVertexIndex`；同时回调 `onVertexPicked`（填字段/开网格页）与 `onVertexDragStart`（UI 只推一次撤销快照）。
  - `onMouseDrag(Ray)`：射线与平面求交 + `grabOffsetWorld` 经 `worldToLocalMatrix` 变回本地 → 毫米级取整与 ±`MAX_COORD` 夹紧 → `MeshOps.moveVertex` 立即重烘焙 `bakedMesh` 更新尺寸，实现**零网络延迟的实时变形预览**；拖动期间 `refresh(part, mesh)` 不覆盖本地几何；右侧 XYZ 与实时预算标签同步刷新。
  - `onMouseRelease(Ray)` 或 `onUiTick` 检测左键已松开（防拖出窗口卡死）：幂等 `finishVertexDrag` → 回调 `onVertexDragEnd` 一次性发送 `mesh_move_vertex`（`pushUndo=false`），服务端更新网格与预算并保存蓝图库。
  - 悬浮：网格页开启手柄且鼠标在视口内时高亮最近顶点为翠绿加亮块，并在 `WorkbenchSceneEditor.drawBackgroundOverlay(GUIContext)`（复用 Gizmo 读数的屏幕坐标系与 `Font.DisplayMode.SEE_THROUGH`）于光标旁绘制 `顶点 #N (x, y, z) 按住拖动` 提示。

## 6. 验证记录

- `clean test --no-build-cache`：**203 项全绿**（新增 `AutoBudgetAndPoseTest` 5 项；`FormAnimSupportTest`/`WorkbenchBlueprintTest` 旧测试零修改通过）。
- 干净世界副本真机冒烟 **26/26 PASS**（截图核对：过滤预览独立页排版干净、缩放后预算变 576 且手部大小不变、手部 Gizmo 与抬高 0.9m 手部跟随、3D 顶点变形与编号提示、动画编辑器无缩放行且隐藏缩放 Gizmo、锻造台组装成品携带 `handPoseOffset`）。
- 冒烟脚手架 `SmokeRunner.java` 已删除，`run/options.txt`、`build.gradle`、`GloryForgeClient.java` 均 sha256 逐字节还原，`run/saves/新的世界` 未改动。

## 7. 追加修订（组装/打磨禁改形状、隐藏 Gizmo 按钮、删坐标系按钮、解析射线拾取、参考材料即时切换）

- **组装（武器锻造台）禁改形状**：`stationMode == 1` 不挂 Gizmo（`disableTransformGizmo()`，`gizmoBar` 隐藏，`updateGizmoTarget` 恒 null）；服务端 `C2SUpdatePartTransformPayload` 在非 `BlueprintTableBlock` 上直接拒绝；`BlueprintService.isShapeEditOp` 拦截锻造台的部件增删/槽位/父级/变换/预算/几何网格修改（UV 与 `mesh_face_group` 材质组、材料设定仍允许）。
- **打磨页隐藏 Gizmo 按钮**：`buildRefineLayout` 调 `editor.disableTransformGizmo()`。
- **删除坐标系（local/global）按钮**：`stripGizmoSpaceButton()` 从 `gizmoBar` 移除第 4 个子元素并固定 `Space.GLOBAL`（栏内剩移动/旋转/缩放 3 个，绘制台在普通模式下保留这 3 个）。缓存 `scaleGizmoToggleEl` 在移除前完成。
- **3D 拾取射线改为解析计算（顶点拖动/悬浮修复的关键）**：LDLib2 默认 `SceneEditor.getMouseRay()` 依赖深度缓冲读回 `lastHit`，在 GUI 缩放/透明手柄或光标移动帧上射线会偏。新增 `WorkbenchSceneEditor` 重写 `getMouseRay()`，直接由相机 `eyePos/lookAt/worldUp/fov` 与 `ModularUI.getLastMouseX/Y()`（相对 `scene.getContentX/Y` 视口矩形）做纯数学射线（支持透视与正交）。Gizmo、面、顶点拾取与拖动统一走该射线。
- **顶点拾取容差放大**：`pickVertexWorld` 容差取 `clamp(localHalf[3]*6*avgW, 0.014, 0.035)`，选垂直距离最近者；悬浮门控用光标是否在场景视口矩形内替代 `isHover()`；拖动兜底检查 LDLib2 `dragHandler.isDragging()` 且对象为本场景标记（不再依赖物理 GLFW 左键，兼容触控板/手写笔）。网格页附清晰步骤说明与多行提示预留高度。
- **损耗超限说明与绘制台免误标**：`PartProblemAnalyzer` 在绘制台传 `lossParams=null`（绘制台本就不填材料，避免每个空白件红框）；锻造台仍提示损耗。检查弹窗对 `LOSS` 输出具体数值（已填/预算 mb、未填百分比与默认 35% 上限，附“材料名 设满”补满提示）。损耗规则：`未填损耗% = (1 - filledMb/budgetMb)*100`，默认超过 `maxLossPercent=35`（`glory_forge-server.toml` 可配）不可组装；放大部件后预算变大、已设材料体积不变也会触发。
- **参考材料切换即时刷新**：`cyclePreviewRefMaterial` 直接调用 `syncRefMatButtonLabel()` 同步按钮文字并刷新区间预览，去掉清空 `filterMemberKey` 导致的材料按钮重建与滚动丢失。

### 本轮验证
- 全量 `clean test --no-build-cache`：203/203 全绿。
- 真机脚本以逻辑光标 + 真实 `Screen.mouseClicked/mouseDragged/mouseReleased` 跨 8 帧驱动验证：23/23 PASS，截图确认悬浮编号、拖动实时网格变形与预算重算、组装/打磨无 Gizmo 按钮、锻造台服务端拒改形状提示。
