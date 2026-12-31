# 36 武器组装台：铭文显示抬升、预览缩放/旋转、自动取景与界面内提示


> **修订（docs/43）**：精修页重构——右栏改为「成品预览（分组属性+最近变化）+ 加工入口」，3D 预览下增加槽位直达条，底部新增结算条（属性摘要/品质/完成并取走从顶栏移入），顶栏加「说明」「记录」；换材确认窗与宝石编辑页增加效果变化预览。

> **修订（docs/40）**：`RuneWrap.DEPTH` 4.5mm→2.0mm 减小悬浮间隙，`defaultPulse` 0.86~1.00，铭文新增柔光光晕与加色自发光核心（发光贴图观感）。

> **修订（docs/37）**：右键拖动旋转此前因键位误判（button=2 实为中键）从未触发，已改为 button=1；另修复铭文 QUAD 顶点错位导致的渲染碎裂。
日期：2026-12-28

## 背景

docs/30/34/35 之后，实机反馈四类问题：

1. 铭文贴花与原材质/旧贴纸同层叠加，看起来与原有图层「重叠」发虚；
2. 铭文编辑页三维预览只能左键拖动定位，无法放大看细节、也不能转动部件；
3. 每次打开武器组装台（精修/组装），模型经常整把落在摄像机视野外（成品部件摆在锚点上方 1~1.5 格，而默认相机只看锚点附近）；
4. 缺模板、材料不足、加工完成、锻造成型等提示刷在聊天栏/动作栏（界面外），不在已打开的工作台界面里。

## 1. 铭文图层小幅抬升（`geometry/RuneWrap.java`、`client/render/PartMeshRenderer.java`）

- `RuneWrap.DEPTH`：`0.0015f → 0.0045f`。贴花沿面法线外偏距离增大，仍为毫米级（部件 1 格内 0.0045 格），整体布局不变，但稳定浮在原材质表面与旧贴纸之上，消除深度冲突和被原层吞色。
- `PartMeshRenderer.defaultPulse(long millis)` 抽为公共方法：透明度区间由 `0.55~0.82` 提高到 `0.70~0.94`（周期仍约 3.9 秒，`0.70 + 0.24·(0.5+0.5·sin(t/620))`）。`runeLayer` 未显式给 alpha 时使用它。
- `CraftScreen.renderPreview`：先 `drawMesh` 并 `buffers.endBatch()` 冲刷部件原层，再单独画 `runeLayer`，保证铭文在材质之后绘制。
- `PartSceneObject`、`WeaponBlueprintRenderer`、`CraftScreen` 共用同一常量与函数，自动生效。

## 2. 铭文编辑页预览：滚轮缩放 + 右键拖动旋转（`CraftScreen.java`）

- 新增 `previewZoom`（1 = 适配 150×150 预览框，范围 `0.6~4.0`）与 `inPreview(x,y)` 判定。
- `mouseScrolled`：光标在预览框内时，`previewZoom *= 1.15^clamp(dy,-3,3)`，夹在 `0.6~4.0`；否则仍滚动整页。
- `mouseClicked`（右键在预览内，非 Shift）→ `rotatingPreview=true` 记录起点；`mouseDragged` 每像素 0.9°，`previewRot.premul(rotationY(dx) / rotationX(dy))`（先右乘 Y 再 X，保持本地轴手感）；`mouseReleased` 结束；旋转不改铭文所在面。
- 左键拖动定位（`pickOnPreview`）与 `renderPreview` 共用同一缩放：`s = pvSize*0.68f/span*previewZoom`，缩放后拾取位置仍准确；预览框外由 `enableScissor` 裁剪，放大不溢出面板。
- 提示文字更新：第一行 `面 n / N · 缩放百分比`；第二行 `左键拖动定位 · 滚轮缩放 · 右键旋转`。

## 3. 组装台默认自动取景（`ClientWorkbenchUI.Session`）

- 新增 `framePreviewIfNeeded()`，由 `onUiTick` 在布局出尺寸后调用，每个会话只执行一次（保留玩家之后的旋转/缩放）：
  1. 遍历当前 `objects`（精修/组装页面的部件），取 `obj.localBounds()` 8 个角点经 `obj.transform().localToWorldMatrix()` 变换到世界坐标，求总 AABB；
  2. 取 AABB 中心为 `scene.setCenter(center)`，半径 `radius = |halfExtents|`；
  3. 相机为透视投影（竖直 FOV 60°、相机距中心 `zoom`），`need = max(radius/tan30°, radius/(tan30°·aspect))`，`zoom = clamp(need·1.16, 0.6, 64)`；
  4. 相机俯仰 `setCameraYawAndPitch(-135°, 32°)`（默认 25° → 32°，略微上调），yaw 保持 −135°。
- 修复：成品部件 `transform.py≈1.14~1.49` 时（用户存档实测），原先 `setCenter(anchor)+zoom=1.6` 可见半高仅约 0.92 格，整把武器完全出画；现模型居中且完整落在视口内（实测 NDC 最大 0.88/0.86）。
- `CraftScreen` 铭文预览与组装/精修、蓝图绘制页面共用该场景相机设置逻辑（绘制台无部件时不触发）。

## 4. 操作/结果提示移入已打开的工作台界面

- `CraftScreen.receive(View)`：`View.message` 非空时不再 `displayClientMessage(..., false)` 刷聊天栏；先调 `ClientWorkbenchUI.showCraftMessage(text)`。
  - `showCraftMessage`：仅当当前 `active` 工作台会话存活、界面是 `ModularUIContainerScreen` 且 MUI 未移除时，调用 `hintStatus(text, error)` 写入界面底部状态栏（单行 `TextWrap.NONE`、反射 `calculateStyleAndLayout` 立即重排）；失败时退化为动作栏提示（`displayClientMessage(..., true)`），仍不刷聊天栏。
  - `craftMessageIsError`：以「!」开头、「材料不足」「缺少」开头，或含 不足/缺少/无效/失败/请先/已变/最多/已耗尽/不合法/不完整/没有可用 等词判定红字。
- `CraftServer.take()`：取走台面成品后**不再关闭界面**，武器与当前选中快捷栏格交换（原格物品放回背包），逐格同步玩家背包槽位，界面留在精修页且因台面已空而解锁「题字」；提示「组装完成 · 武器已放入背包」写入界面状态栏。
- `CraftServer.apply`（锻造结算）：成功后不立即重开，而是 `scheduleReopen` 登记到 `CraftServer.onServerTick(ServerTickEvent.Post)`，下一服务端 tick 先 `prepareForOpen` 再 `BlockUIMenuType.openUI` —— 保证台面成品已随方块实体数据同步到客户端，重开的界面直接落在精修页（`refineMode=true`、`station=2`、`staged=true`）；随后发送「锻造成型 · 品质 X，可继续加工或取走武器」到界面状态栏。`AssemblyService` 的通用「组装成功」通知在叠层仍打开时到达，不会覆盖结果提示。
- 精修页控件随 `staged()` 动态显隐：`refineTakeButton`（完成并取走）仅台面有成品时显示；题字输入行同上；`refineInsLabel` 在台面有成品时显示「取走武器后可题字」。`refineStackSignature` 加入 `staged` 标志，取走/放置后立即触发 `refreshRefineAll`。

## 验证

- 单元测试 **274/274** 通过（`./gradlew build --no-build-cache --no-configuration-cache`）。
- 实机冒烟 **12/12 PASS**（基于用户存档副本 `新的世界` 复制的测试世界）：
  1. `00_seed` / `01_refine_framed`：精修页打开后自动取景 `center=(189.1, 91.32, 184.5)`、`zoom=1.216`、`pitch=32°`，视口 NDC maxX=0.88 / maxY=0.86（完整可见）；
  2. `02_result_message_in_ui`：服务端 `View("缺少裂缝模板（只需持有）")` 进入界面状态栏红字，聊天栏无此文字；
  3. `03_rune_editor_open` / `04_wheel_zoom` / `05_zoom_clamp_and_set`：初始缩放 1.0，滚轮 3 格到 1.52，下限 0.6，放大档 1.84；
  4. `06_right_drag_rotate`：右键拖动改变 `previewRot` 且不改铭文所在面；`07_left_drag_pick_after_zoom`：缩放后左键拖动仍可定位面与 `(u,v)`；
  5. `08_close_editor` / `09_take_stays_in_ui`：取走后界面保持打开、台面清空、武器进入主手、状态栏显示「组装完成 · 武器已放入背包」；
  6. `10_forge_open` / `11_auto_hammer`：锻造台装入 4 部件铁剑蓝图并开始锻造试炼，自动锤击 6 次结算后界面自动重开为精修页（`refineMode=true`、`staged=true`），状态栏显示「锻造成型 · 品质 0.25，可继续加工或取走武器」，模型仍居中完整可见。
- 截图目检：`v1_refine_framed`、`v3_rune_editor`、`v4_zoom_in`（152%）、`v6_rotated`、`v8_after_take`（界面保留、状态栏提示）、`v9_after_forge`（锻造后精修页与状态栏）。
- 冒烟临时文件（`SmokeRunner`、`build.gradle` quickPlay/systemProperty、`GloryForgeClient` 钩子、`smoke_world`、`smoke-*` 输出、`glory_craft.json`、`run/blueprints/smoke_starter.json`）已清理还原；`prepareClientRun` 通过；构建产物 `build/libs/glory_forge-0.2.0-1.21.1.jar`。
