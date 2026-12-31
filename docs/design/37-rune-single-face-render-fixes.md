# 37 铭文单面显示与渲染乱码修复、右键旋转键位修正、蓝图检查红框误报修正

日期：2026-12-28

## 背景（实机反馈）

docs/36 之后仍有三个问题：

1. 铭文显示依旧碎裂成不规则多边形，且跨面展开本身并不直观——决定**改为只在选中的单个面上显示**；
2. 铭文编辑页「右键拖动旋转预览」没有反应；
3. 蓝图绘制台（图谱机巧）里「蓝图校验 通过 / 错 0 · 警 0」，但诊断行显示「红 2」且 3D 预览部件带红框。

## 1. 铭文单面显示（取代 docs/35 的等距展开环绕）

`geometry/RuneWrap.java` 重写为单面投影：

- 只使用根面（玩家选中面，经「切换面」或左键点选）；不再 BFS 展开相邻面。
- 纹饰正方形边长 = `min(SPAN × 根面长边, FIT × 根面短边)`（`SPAN=0.55f`、`FIT=0.90f`），保证完整图案落在该面内、不越界也不被截断。
- 中心锚点 `(u,v)` 双线性定位后，在根面包围盒内钳制到 `[min+half, max-half]`（拖到面边也不会溢出面外）。
- 贴片按根面扇形三角化逐个裁剪；裁剪后清理重复顶点、丢弃零面积退化多边形，并把数值误差导致的顺时针绕向翻回 CCW（保证正面朝外、法线一致）。

## 2. 铭文碎裂的根因：QUAD 缓冲里按 3 顶点写三角形

`client/render/PartMeshRenderer.runeLayer` 原先每个三角形只写 3 个顶点，但 `RenderType.entityTranslucent(...)` 的顶点格式按 **QUAD（每 4 顶点一组）** 组装。3 顶点一组会错位拼成乱序四边形，表现为铭文碎片、缺块、随机三角形空洞（单面后依然存在）。修复为每个三角形补写一个重复的尾顶点（共 4 顶点），与 `drawFaceHighlight` 的退化四边形写法一致。

仍然保留 docs/36 的 `DEPTH=0.0045f` 外偏与 `defaultPulse()`（0.70~0.94）半透明脉动；预览中先冲刷部件原层，再画铭文层。

## 3. 右键拖动旋转无反应

`CraftScreen.mouseClicked` 原来以 `button == 2` 判定右键旋转预览部件，但 GLFW/原版鼠标键位是 **0=左键、1=右键、2=中键**（同一方法里绘制画布右键擦除用的正是 `button == 1`）。改为 `button == 1` 后右键按住拖动即可旋转预览；画布右键擦除、左键定位不变。

冒烟验证：中键（button=2）拖动不改变 `previewRot`，右键（button=1）拖动会旋转且不改变铭文所在面。

## 4. 蓝图绘制台「检查通过却有红框」

`PartProblemAnalyzer` 的 `NO_MATERIAL`（未填充材料）在设计页也会标红；而「蓝图检查」弹窗在设计页（`stationMode == 0`）会过滤 `NO_MATERIAL`，导致校验通过但诊断行 `红 2`、3D 预览仍画红框。

- 新增 `PartProblemAnalyzer.forPage(codes, designPage)`：设计页剔除 `NO_MATERIAL`，其他页面原样返回。
- `ClientWorkbenchUI.Session.displayProblemCodes` 统一调用它，覆盖三处：3D 部件红/黄框（`refreshAll`）、诊断汇总行（`updateDiagnosticsSummary`）、检查弹窗的红框列表与行数计算（`openDiagnosticsDialog`）。
- 真实问题（重叠 `OVERLAP`、蓝图结构错误 `BLUEPRINT`、断连/浮空黄框等）仍然照常显示。

## 测试与验证

- `RuneWrapTest` 5 项：单面正方形比例、窄面短边封顶不绕面、锚点钳制、满绘无缝隙/无重叠、无零面积贴片且全部 CCW。
- 新增 `PartProblemAnalyzerTest.unfilledMaterialIgnoredOnBlueprintDesignPageOnly`。
- 实机冒烟（「新的世界」副本）：正面预览实心 16×16 为完整正方形、实际纹饰完整清晰；右键 `button=1` 拖动旋转生效、中键无效；蓝图绘制台设计页 `displayProblemCodes` 过滤 `NO_MATERIAL` 且保留真实错误。
- 全量单元测试通过；`glory_forge-0.2.0-1.21.1.jar` 已重建。
