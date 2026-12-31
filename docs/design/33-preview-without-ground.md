# 33. 组装 / 精修页面三维预览不渲染地面

## 改动
- 根因：LDLib2 `Scene` 需要非空 `renderedCore` 才会调用世界渲染回调（`PartSceneObject` 挂在该回调上），原 `ensurePreview` 登记锚点周围 3×3×3 方块，把玩家脚下的平台/地面一并渲染进预览。
- `ClientWorkbenchUI.ensurePreview`：按页面区分渲染核心：
  - 蓝图绘制台（`stationMode == 0`）：仍用 `previewCore(anchor)` 3×3×3，保留摆放参考地面；
  - 锻造台组装（`stationMode == 1`）与精修页（`stationMode == 2`）：改用 `previewAirCore(anchor)` —— 从锚点向上找第一个空气方块（通常就是玩家脚下方块），只登记这一个空气方块作为渲染核心；渲染器无实体方块可画，仅保留部件/贴图/场景对象，背景为场景暖米灰底色。
- 仍保留 `setTickWorld(false)` 与 `useCacheBuffer()`、`setCenter/setZoom(1.6)`、`setActive(true)`，与上次预览修复一致。

## 验证
- 全量单测 266/266 通过。
- 实机冒烟 6/6 PASS：锻造台 UI（`stationMode=1`）预览只显示武器部件与贴图、无地面/平台 → 请求组装进入工艺面板 → 自动 4 锤完成锻造、成品置台 → 重开进入精修模式（`stationMode=2`），预览同样只显示武器、无地面；截图确认两页背景均为纯暖米灰。
- 冒烟后已还原 `build.gradle`、`GloryForgeClient.java`，删除 `SmokeRunner.java`、测试世界、`build/smoke-*` 等产物，`prepareClientRun` 无 quickPlay。
