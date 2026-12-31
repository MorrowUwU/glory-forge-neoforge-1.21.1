# M8 落地记录（蓝图编辑器 + Blockbench 式多面体建模与 UV 编辑器）

> 版本基线：Minecraft 1.21.1 / NeoForge 21.1.268 / LDLib2 2.2.52 / GeckoLib 4.9.6。
> 前置文档：`01-data-and-schema.md`（mesh/materials/uv 三段分离与材质绑定规则）、`06-roadmap-m6-m8.md` §3。

## 1. 数据与纯逻辑核心（M8.1，Task #1/#2）

- **`geometry` 包**（纯数据，无客户端类依赖，服务端/单测均可直接运行）：
  - `PartMeshData`（`vertices` / `faces`（含 `group` 与 `uvFace`）/ `groups`（tint + renderLayer）/ `binding` / `uvSets` / `activeUvSet`）；
    `size()`、`bounds()`、`activeUv()`、`uvOf(face)`。
  - `MeshJson`：`cubeJson` / `cubeData` / `fromJson` / `toJson` / `ensureMeshJson`（兼容 `kind: standard_cube` 简写）/ `isValid` / `normalizeActiveUv`。
  - `MeshOps`：`resetCube`、`scaleMesh`、`moveVertex`、`extrudeFace`（保留原顶盖 UV、新增 4 侧面并自动补齐 UV 集槽位）、
    `removeFace`（压缩未用顶点、至少保留 1 面）、`addFace`（3..8 顶点）、`setFaceGroup`、`setUvFace`、`setUvAtlas`、`faceNormal`。
    所有几何操作返回 `Optional<PartMeshData>` 并拒绝 NaN / 越界尺寸 / 非法顶点下标；**`setUvFace` / `setUvAtlas` 绝不修改 `vertices` 与 `faces`（mesh 块 JSON 完全相等）**。
  - `UvOps`：`rect`（min/max 归一化 + clamp01 + rot 归一到 0/90/180/270）、`normalizeRot`、`cycleRot`、`move`（保持宽高、自动夹在 [0,1]）、
    `resizeCorner`（corner 0..3 允许拖过对角线翻转）、`hitCorner`（最近手柄容差检测）。
  - `BakedPartMesh`：将 `PartMeshData` 烘焙为可直接绘制的 quad 列表（xs/ys/zs、法线、已展开 rot 的 UV、`group`、来自 `groups[group].tint` 的 tint）。
  - `MeshRaycast`：`intersectAabb`、`intersectBounds`、`pickFace`（局部射线与多边形面精确求交，返回最近面下标）。
- **蓝图模型与部件树（`blueprint` 包）**：
  - `BlueprintPart` 支持 `parent`（层级/子部件，父部件缺失时以根节点显示并做防环/深度保护）；`BlueprintPart.parent` 序列化往返。
  - `BlueprintEdits` 纯函数编辑：`createStarter`、`addPart`（`size` 指定方块尺寸、支持 `parent` 指定父部件并在父下方自动排布、`connectTo` 连接参考）、
    `removePart`、`setParent`、`renamePart`（同步更新 mesh 路径映射、链接与其他 part 引用、session `handAnchorPartId`）、`withPartBudget`、
    `withPartAllowFloating`、`withPartSlot`、`withRequiredSlot`、`linkParts` / `clearLinks`、`setPrimaryWeaponType`、`addForm` / `removeForm`、
    `withPartMesh`、`partMesh`、`toPartStates`（按 partId 保留旧 `fills` 与 `polish`）、`syncBlueprintFromParts`、`freshPartStatesForImport`。
  - `BlueprintIO`：`toJsonString`（快照序列化）/ `write`（ZIP 打包）/ `read`（严格 ZIP 解压 + 三块对象检查 + `BlueprintValidator` 权威校验，
    有 `ERROR` 即抛 `BlueprintException`）。`BlueprintValidator.validate(bp)` 纯 JVM 可调用（不依赖 `GloryConfig` 实例值）。

## 2. 会话持久化、服务端权威与网络（Task #3）

- `WorkbenchSession` 新增 `blueprint`（内嵌完整 `Blueprint`，CODEC 序列化 `blueprint` 字段）与 `handAnchorPartId`（默认选 `grip`/`handle` 槽位或首个部件）；
  `withBlueprint` / `withHandAnchor` / `setPart...` 均递增 `revision`（客户端据此触发 `refreshAll`）；`blueprintId` 与 `bp.manifest().id()` 保持一致。
- `BlueprintService.applyOp(ServerPlayer, WeaponWorkbenchBlockEntity, String op, String json)` 白名单操作（全部经 `NetGuards` 令牌桶限速 + `canEdit` 阶段检查）：
  - 入口类：`create`、`import_zip_bytes`（base64 文本兜底）、`restore_snapshot`（恢复快照 JSON 但**保留当前 fills/polish**，防撤销刷材料复制）、`set_hand_anchor`；
  - 部件树/属性类：`rename_part`（同步 session partId/mesh 引用/handAnchor）、`add_part`、`remove_part`、`set_parent`、`set_budget`、`set_allow_floating`、
    `set_slot`、`set_required_slot`、`set_transform`、`link_parts`、`clear_links`；
  - 形态/主类型类：`add_form`、`remove_form`、`set_primary_weapon`、`rename_blueprint`；
  - 网格/UV 类（统一参数 `partId`）：`mesh_cube`、`mesh_scale`、`mesh_move_vertex`、`mesh_extrude`、`mesh_remove_face`、`mesh_add_face`、`mesh_face_group`、
    `uv_set`、`uv_atlas`。非法参数或校验失败统一回 `bp_edit_failed` notice 而不破坏会话。
- C2S 包：
  - `C2SBlueprintOpPayload(op ≤32, json ≤600_000)`；
  - `C2SImportBlueprintPayload`（原始 ZIP 字节导入，服务端 `BlueprintIO.read` 严格校验后 `importZip`）；
  - `C2SRequestExportBlueprintPayload`（服务端校验并导出 ZIP，S2C 回传字节）；
  - `C2SFillPartPayload`（见下节按组填充）；
  - 原有 `C2SUpdatePartTransformPayload`（Gizmo 拖拽路径，100ms 节流 + 拖拽结束补发终值）继续沿用。

## 3. 按材质组填充（`fills[].group`）与防吃光预算修复

- 需求与渲染规则：材质组 `group` → 优先取 `fill.group == group` 中体积最大的填充 → 否则回落到体积最大的填充 → 再回落网格 `uv.atlas` → 默认铁块贴图；
  `tint` 按文档约定为 ARGB（0..1），绘制时与 `groups[group].tint` 逐通道相乘。
- 网络与服务端链路：`C2SFillPartPayload(partId, materialId, form, group, units)` → `AssemblyService.fillPart(player, be, partId, materialId, form, group, maxUnits)`：
  - `group` 服务端校验：trim 后为空视为未指定（null）；非空必须匹配 `[A-Za-z0-9_.-]+` 且长度 ≤ 48；
  - 模板白名单校验：`PartTemplateDef.allowsMaterial(materialId, def)`（支持 `allowedMaterials` 与 `allowedMaterialTags`，空表放行）；
  - `WorkbenchSession.withPartFill(partId, materialId, volumeMb, group, form)` 只在 `materialId`、`group`、`form` **三者都相等**时才合并体积，
    因此同一部件可以拥有 `body: iron` 与 `edge: gold` 两条独立 `MaterialFill`。
- **冒烟发现并修复的玩法缺陷**：原 `MaterialForms.fillQuote` 每次取 `floor(remainingMb/unitMb)` 尽量填满，第一组材料会把预算吃到只剩 `<144mb` 零头，
  导致同部件永远无法给第二组填锭。M8 为此在 `MaterialForms` 增加 `fillQuote(def, form, remainingMb, maxUnits)`（`maxUnits <= 0` 保持旧“尽量填满”行为），
  `C2SFillPartPayload` 与 `AssemblyService.fillPart` 对应增加 `units` / `maxUnits`（合法范围 0..64）：
  - 旧 3 参 `C2SFillPartPayload` / 旧 `fillPart` 调用保持 `units = 0`（一键填满，兼容旧行为）；
  - UI 材料行提供 `Blk` / `Ing`（向 `fillGroupField` 指定组填 **1 个单位**）与 `Blk*` / `Ing*`（向该组**尽量填满**）四个按钮。

## 4. 客户端场景渲染、面拾取与手持手臂（Task #4）

- `PartMaterialResolver`：编辑器（`forEditor`，读 `GloryData`）与成品（`forItem`，优先读物品内嵌 `WeaponMeshes.materialLooks` 并用 `GloryData` 补缺，
  无数据包表也能正确显示材料贴图与颜色）共用同一套 group → fill → atlas → `iron_block.png` 解析规则；贴图存在性经 `ResourceManager` 检查后回退。
- `PartMeshRenderer`：
  - `drawMesh`（普通/带 overlay 重载）按 `renderLayer == "translucent"` 选 `RenderType.entityTranslucent` 或 `entityCutoutNoCull`，
    foil 用 `ItemRenderer.getFoilBufferDirect`（注意类在 `net.minecraft.client.renderer.entity.ItemRenderer`）；颜色 = `material ARGB × group tint ARGB`；
  - `drawFaceHighlight`（沿 `MeshOps.faceNormal` 微偏移画三角形扇退化 quad `(v0, v1, v2, v2)`，亮黄半透明）、`drawBoundsFrame`（选中部件 12 根细方条金色线框）、
    `drawTexturedCube`（无 mesh 兜底；`drawColorBox` 仅保留为渲染工具方法，手臂预览已不再使用纯色盒子）。
- `PartSceneObject`（`SceneObject implements ISceneRendering, ISceneInteractable`）：
  - `refresh(part, mesh)` 重新烘焙 `BakedPartMesh` 与外观/尺寸；`getCollisionShape()` 用本地 bounds 微扩构造 `Shapes.create(AABB)`；
  - `onMouseClick(ray)` 将世界射线 `ray.worldToLocal(transform())` 转局部后调 `MeshRaycast.pickFace`：有 mesh 但面未命中返回 `false` 让射线穿透给后方部件，
    命中则记录 `selectedFace`、回调 `pickListener` 并返回 `true` 消费（LDLib2 `ScenePicking` 按最近距离优先派发，首个消费即停止）；
  - `drawInternal` 画多面体 mesh（满亮 `0xF000F0`）+ 选中面高亮 + 选中金色包围框。
- `HandAnchorSceneObject`（`ISceneRendering`）：实时渲染打开工作台玩家本人的原版手臂（详见 §9.1）。
  每帧从 `AbstractClientPlayer.getSkin()` 读取 `PlayerSkin`（贴图 `skin.texture()` 与臂宽模型 `skin.model()`），用自烘焙的 `PlayerModel` 仅渲染
  `rightArm`（`entityCutoutNoCull`）与 `rightSleeve`（`entityTranslucent`），覆写 `draw` 通过 `mulPose(target.transform().localToWorldMatrix())`
  将握点精确对齐锚点部件原点；早期的多方块拼手掌/手指/金边袖口/十字标记已全部移除。

## 5. 成品武器多面体渲染（`WeaponBlueprintRenderer`）

- `ModularWeaponItem.getGeoItemRenderer()` 返回 `WeaponBlueprintRenderer`（继承 `GeoItemRenderer<ModularWeaponItem>`）：
  - 物品无 `WEAPON_MESHES` 或无 `ASSEMBLY_PROGRESS` 部件时回退父类 GeckoLib `blade` 渲染（兼容 M6/M7 旧式非蓝图武器）；
  - 有蓝图网格时按每部件 `mesh` 绘制 `BakedPartMesh`（网格 JSON → `PartMeshData` → `BakedPartMesh` 以字符串为 key 做 LRU 缓存，上限 128）；
  - 外观按 `fills[].group` 从内嵌 `WeaponMeshes.materialLooks` 解析；`WeaponFactory.create` 在成型时写入 `WEAPON_MESHES`（内嵌本武器实际用到的 mesh JSON 与材料外观表，
    超过 256KB 粗估上限则不挂载）与 `handAnchorPartId`。
- 手持锚点对齐：解析 `anchorId`（`wm.handAnchorPartId()` 有效优先 → `grip`/`handle` 槽 → 首部件），`anchorInv = toMatrix(anchorTf).invert()`；
  计算所有部件在 anchor 局部空间的 AABB：
  - 非 GUI（第一/第三人称手持、掉落物等）：`root = S(uniformScale) × anchorInv`，使握持部件原点对齐物品原点（即手部握点），按整体跨度自适应缩放 `targetSize = 1.05`；
  - GUI：`root = T(-AABB中心) × S(uniformScale) × anchorInv`，并开启 `Lighting.setupFor3DItems()`、渲染后 `bs.endBatch()` 恢复光照与深度状态；`targetSize = 0.92` 保证图标居中完整。
- 形态变换插值：目标变换取 `forms.currentForm().partTransforms()`（缺失回落 `part.transform()`）；检测到 `currentIndex` 变化时记录旧快照与开始时间，
  450ms smoothstep 插值（位置/缩放逐分量 lerp、四元数 slerp），按 `GeoItem.getId(stack)` 每物品实例独立存状态；非蓝图路径 GeckoLib `triggerAnim` 仍照常工作。

## 6. 蓝图 ↔ 会话 ↔ 成品关联

- `AssemblyProgress` 增加第 5 字段 `long partTreeHash`（CODEC `partTreeHash` optional 默认 `0L`）：
  - 4 参旧构造器自动计算 `PartTreeHash.of(parts)`；紧凑构造器对非空 parts 且哈希为 0 的情况自动补算（旧存档反序列化兼容）；
  - 形态切换 `FormService.apply` 显式保留原 `partTreeHash`（作为“蓝图来源标识”，不因形态切换变换部件而丢失来源关联）；
  - `PartTreeHash`：对 partId 排序后的规范化结构串（partId/slot/template/mesh/budget/allowFloating/fills(material+volume+group)/links/量化到 0.001 的 transform）做 FNV-1a 64 位哈希，
    与列表顺序无关、对小数抖动稳健；编辑器底栏显示 `blueprintId #hash8`，成品 tooltip 显示来源蓝图 ID 与哈希前 8 位（`tooltip.glory_forge.blueprint_origin`）。

## 7. 蓝图与 UV 编辑器完整 UI（Task #5）

- 入口：`WorkbenchUI.create` 保留服务端最小标题分支（服务端不加载客户端类），客户端委托 `ClientWorkbenchUI.attach`；
  `UI.DynamicSizeProvider` 经 `WorkbenchUI.fitSize` 计算主窗口尺寸：大屏封顶 `880×560`，小屏收缩至逻辑屏幕内（每侧留 3px 边距，`screenPx - 6`），根布局 `minWidth(0)/minHeight(0)`；
  运行中切换 GUI 缩放或改变窗口大小时由 `onUiTick` 检测逻辑屏幕宽高变化并重调 `ModularUI.init` 后重新执行 `applyResponsiveLayout`（详见 §9.2）。
- 顶栏：蓝图标题、`weaponTypeSelector`（`set_primary_weapon`）、`New`（弹窗输入名称与主武器类型，发 `create` 并清空撤销/重做栈）、
  `Import`（本地文件选择器选 `.gfblueprint` → 客户端先 `BlueprintIO.read` 预校验并弹诊断 → 发 `C2SImportBlueprintPayload`）、
  `Export`（`syncBlueprintFromParts` + `BlueprintValidator` 拦截 `ERROR`；否则本地写文件对话框保存到 `<gameDir>/blueprints`）、
  `Undo` / `Redo`（各 50 步快照栈，互压栈后发 `restore_snapshot`）、`Rename`、`Check`（实时诊断弹窗）、`Assemble`（进入原有迷宫组装流程）。
- 左栏部件树：DFS 按 `parent` 层级缩进渲染（防环、`indentDepth` ≤ 12），徽标 `H`（手持锚点）/`F`（有填充）/`P`（已打磨），选中金色文字；
  `+Part` / `+Child`（弹窗内 partId/slot/模板 Selector 联动默认 slot/预算/尺寸/budgetMb/w/h/d/parent，组装 `add_part` 含 `size`/`parent`/`connectTo`）、`Del`、`Rename`、`To root`（清父级）。
- 中栏 `SceneEditor`：按 mesh 渲染 `PartSceneObject` + 手持手臂预览 + Gizmo（拖拽开始时压撤销快照，拖拽中 100ms 节流发变换、结束补发终值）。
- 右栏 Inspector 四个 Tab：
  - **Props**：模板与已填/预算、slot 修改（`set_slot`）、预算（`set_budget`）、`allowFloating` 与必需槽位 Toggle、`parentSelector`（切父级）、
    模板材料白名单说明、目标材质组 `fillGroupField`（`FaceGrp` 同步选中面 group）、按白名单过滤的材料按钮（`Blk`/`Ing`/`Blk*`/`Ing*`）、端口链接（`link_parts` / `clear_links` 及链接列表）、
    保留的 `Replace material` 与 `Polish selected` 按钮。
  - **Mesh**：mesh 顶点/面信息、选中面提示；`mesh_cube` 重置尺寸、`mesh_scale` 缩放、顶点下标加载与循环切换（`-1`/`+1`）+ `xyz` 移动（`mesh_move_vertex`）、
    选中面拉伸距离与 `Extrude`（`mesh_extrude`）与 `DelFace`（`mesh_remove_face`）、面 group 修改（`mesh_face_group`）与 `UseUVgrp`（同步到填充组输入框）、
    按逗号分隔索引添加面（`mesh_add_face`）。
  - **UV**：`UvCanvasWidget`（236×236 atlas 画布，显示 atlas 贴图、8×8 网格、所有面 UV 细框、选中面黄框半透明底与四角青色手柄）：
    - 左键角手柄缩放（`UvOps.resizeCorner`）、左键面内整体拖动（`UvOps.move`）、左键点其他 UV 框选中该面、右键选中或点中的面旋转 90°（`UvOps.cycleRot`）；
    - 拖拽过程本地 `onUvPreview` 立即用 `MeshOps.setUvFace` 刷新场景对象预览（不碰几何），`previewHoldUntilMs`（1.5s）防止服务端回包延迟导致闪烁回跳；
      `onBeforeUvEdit` 在拖拽起点压一次撤销快照，`onUvCommit` 发送 `uv_set`（90ms 节流，拖拽结束必发终值）；数值输入 `u0/v0/u1/v1/rot`（含 `+90` 旋转按钮）点 Apply 发 `uv_set`、
      `Full 0-1` 重置、独立 `Undo UV` / `Redo UV`；`uv_atlas` 修改贴图路径；所有操作只改 `mesh.uv` 集。
  - **Forms**：手持锚点显示与“设选中部件为锚点”（`set_hand_anchor`）、“手臂预览”开关（`showArmPreview`，控制 `HandAnchorSceneObject` 挂载）、
    形态列表（预览某形态在场景内用 `WeaponFactory.targetTransformsFromAnimation` 计算目标变换做纯客户端动画端点预览、`X` 删除非首形态）、返回实时编辑变换、`add_form` 新建形态。
- 同步机制：`root` 监听 `UIEvents.TICK` 检查 `workbench.session().revision()` 变化 → `refreshAll`（增删 `PartSceneObject`、非 Gizmo 拖拽且非形态预览时应用 transform、
  外观刷新、Gizmo 目标绑定、字段回写均尊重 `!field.isFocused()`，Selector/Toggle 用 `syncing...` 标志防回调回环）；表单局部列表用 key 比对避免每帧重建子控件。
- M4–M7 的迷宫组装、打磨九宫格与材料替换弹窗全部保留（S2C 回调入口与内部状态机兼容），组装验证通过后正常清空会话填充防重复成型。

## 8. 测试与验证（已实测完成）

### 8.1 JUnit 单测（`clean test --no-build-cache`）
- 最终全量结果：**25 个测试类、155 个测试，0 failures / 0 errors / 0 skipped**（`BUILD SUCCESSFUL`）。
- 新增 `src/test/java/com/morrow/glorymod/m8/M8IntegrationTest.java`（6 个测试方法）：
  - `AssemblyProgress` `partTreeHash` 自动计算与 CODEC 往返、旧 JSON 缺字段自动补算、空 parts 为 0；
  - `PartTreeHash` 顺序无关、0.0002 级抖动吸收、transform / `fills.group` 变化敏感；
  - `WorkbenchSession.withPartFill` 不同 `group` 独立成条、同组同材料同形态合并；
  - `PartMaterialResolver` 优先匹配 `fill.group`（优于最大体积填充）并按 ARGB × group tint 逐通道相乘输出 `[r,g,b,a]`；
  - `C2SFillPartPayload`（含 `units` 默认 1/0 与 clamp 到 0..64）与 `C2SBlueprintOpPayload` `STREAM_CODEC` 往返；
  - UV 与面 group 编辑后 ZIP 导出/导入往返保持网格与 UV 数据一致。
- `MaterialFormsTest` 新增 `fillQuoteWithMaxUnitsSupportsPerGroupSplit`：`maxUnits=0` 一键填满、`maxUnits=1` 只填 1 锭（144mb，剩余预算可继续填第二组）、`maxUnits=99` 按剩余截断、预算不足 1 锭返回 empty。

### 8.2 真实客户端 `runClient` 冒烟（1600×1000 物理窗口、guiScale=2 → 800×500 逻辑像素）
使用临时冒烟驱动在真实单人世界中放置并右键打开工作台（验证结束后已删除驱动并还原主类钩子），逐项断言并截图目检（`run/screenshots/m8_smoke_*.png`）：
- **UI 打开与自适应布局**：真实 `ModularUIContainerScreen`（非 `160×60` fallback），root `792×492` 居中于 `800×500` 逻辑屏幕；`BlueprintValidator` `ok=true, issues=0`。
- **服务端蓝图/Mesh/UV/部件树操作全链路**：`create`、`set_hand_anchor`、`add_part`（父子）、`mesh_extrude`（6→10 面）、`mesh_move_vertex`、`mesh_face_group`、`uv_set`（断言 `mesh` 几何 JSON 块完全不变、`uv.rot` 变为 90）、`set_budget`、`set_allow_floating`、`set_parent` 解除与恢复、`link_parts`/`clear_links`、`rename_part`（同步 session 与蓝图映射）、`add_form` / `restore_snapshot`（恢复快照保留 fills 且不丢形态增删回滚）、`BlueprintValidator` 通过。
- **按组填充**：`body` 组 iron 576mb 与 `edge` 组 gold 288mb 在同一部件 `blade` 上形成两条独立 `MaterialFill`。
- **LDLib2 官方 `InputDriver`（`SYNTHETIC`）真实鼠标事件路径**（`moveTo` → `syncHover` → `mouseDown` → `mouseUp` 走 `Screen.mouseClicked/mouseReleased`）：
  - 点击缩进子部件树按钮 `|-edge_guard[guard]` → 右栏显示 `Selected: edge_guard`、树文字变金色、Props 面板正确加载 `standard_grip` 模板与 `600mb` 预算、材料按钮按预算过滤（600mb 预算只显示 `Ing`/`Ing*`）；Props 材料白名单、父级 `Parent: blade`、`allowFloating` 状态均正确显示。
  - 点击 Props 材料列表 Iron 行的 `Ing` 按钮 → 真实触发 `setOnClick` 发送 `C2SFillPartPayload(units=1)` → 服务端 `edge_guard` `filledMb` 从 `0` 变为 `144`（`iron, ingot, 144mb`），并同步回客户端会话（`serverAfter=144, clientAfter=144`），底部状态栏提示“已填充材料（1x iron_ingot +144mb）”。
  - 点击主部件树按钮 `blade` → 右栏 `Selected: blade`，Mesh 页显示多面体统计 `verts: 12 faces: 10 groups: 2`（不再是 `cube fallback`）并展示完整拉伸/移顶点/删面/加面/改 group 控件。
  - UV 画布左键点击面 UV 中心 → `selectedFace` 变为目标面（`face #9 grp=body`），UV 画布绘制 atlas 贴图（`gold_block` 等实际贴图）、黄色选中框与 4 个青色角手柄，数值框同步填入该面 `u0/v0/u1/v1/rot`。
  - UV 画布右键同一面 → 真实发送 `uv_set` 到服务端，断言服务端 UV `rot: 0 -> 90` 且 `mesh` 几何 JSON 块完全相等。
  - 场景 3D 视图渲染出铁/金分材质多面体与手持锚点处的 3D 手臂模型（现已升级为玩家实时皮肤手臂，见 §9.1）；`Forms` 页渲染锚点设置、手臂预览开关与形态列表。
- **成品与形态切换**：`AssemblyStage` 组装生成带 `WeaponMeshes`（`meshes=3, looks=2, forms=2`）的银武并装备到主手，第一人称手持由 `WeaponBlueprintRenderer` 渲染多面体（锚点对齐）；`FormService.requestSwitch` 切换形态期间播放过渡，`currentIndex` 切到 `1`，切换完成后手持多面体形态外观随之改变。
- 客户端全程干净退出（`EXIT_CODE=0`），`latest.log` 无 ERROR/FATAL。

### 8.3 冒烟中发现并修复的真实运行缺陷（单测无法覆盖）
1. **LDLib2 `Selector` 空值初始化崩溃**：`setCandidateUIProvider(...)` 内部会立即 `setupDialog() → setValue(null)`，以 `null` 调用候选文本 lambda，导致打开编辑器客户端 NPE、被服务端断开（`Failed to handle advanced open screen`）。已为 `parentSelector` / 弹窗 `parentSel` / `tplSel` 回调加空安全处理。
2. **多材质组填充被首组吃光预算**：见 §3 `maxUnits` / `units` 修复与 `Blk`/`Ing`（1 单位）+ `Blk*`/`Ing*`（尽量填满）按钮分离。
3. **打开初期长时间 `Selected: none` 的 UX 问题**：`build()` 早于首次部件同步执行，原只在 `build()` 里自动选中首部件；现 `onUiTick` 在 `selectedId` 为空或对应部件已被删除（如 `remove_part` 后）时自动回退选中首个部件。
4. **`clearChildren` API 不存在**：LDLib2 `UIElement` 无 `clearChildren()`，改为遍历 `List.copyOf(getChildren())` 调 `removeChild`；补齐 `Session.lastSentNanos` 字段。
5. **UI 模拟点击坐标与 hover 同步要点**：LDLib2 `ModularUIWidget.mouseClicked` 的目标取 `getLastHoveredElement()`（由渲染帧 `refreshHoveredElement` 刷新），`Button` 的 `setOnClick` 依赖 `mouseDown`/`mouseUp` 状态机；直接调 `screen.mouseClicked` 而不先 `moveTo`/`syncHover` 会用旧 hover 目标。因此真实点击测试应使用 `ElementBounds`/`getWorldMouse(getPositionX()+lx, getPositionY()+ly)` 计算屏幕坐标并配合 `InputDriver`（或先 `moveTo`）。

## 9. 后续优化：玩家实时皮肤手臂与高 GUI 缩放自适应（2026-12-25）

### 9.1 玩家实时皮肤手臂（替换多方块拼手）
- 需求：工作台 3D 预览里的手直接显示“打开工作台玩家本人的皮肤手”（正常方块人的手），不要之前用多个小方块拼出的手掌/手指/袖口。
- 实现（`HandAnchorSceneObject`）：
  - 每帧 `skinOwner.getSkin()` 获取实时 `PlayerSkin`，`skin.texture()` 作为贴图，`skin.model() == PlayerSkin.Model.SLIM` 决定使用 `ModelLayers.PLAYER_SLIM`（`new PlayerModel<>(..., true)`）还是 `ModelLayers.PLAYER`（`false`）；
    模型用 `Minecraft.getInstance().getEntityModels().bakeLayer(...)` 自烘焙并懒加载缓存（不改动玩家实体自身渲染器的姿态），皮肤下载完成或换肤后下一帧自动生效。
  - 每次绘制先 `resetArmPart` 重置 `rightArm` 与 `rightSleeve` 的位置/旋转/缩放/`visible`/`skipDraw`（`rightSleeve` 是 root 的直接子节点而非 `rightArm` 子节点，分别渲染不会重复绘制）。
  - 坐标对齐：原版右手臂局部 `y` 从 `-2px`（肩）到 `10px`（指尖），宽臂 `x∈[-3,1]`、细臂 `x∈[-2,1]`，`+x` 为内侧（拇指侧）。
    局部握点 `gLocal = ((slim?-0.5:-1)/16, 8.5/16, 0)`；目标局部基矩阵列向量 `c1=(0.06,0.12,1).normalize()`（肩→腕方向，前臂朝 `-Z` 伸出）、`c0` 为 `(0,1,0)` 对 `c1` 正交化（拇指朝 `+Y` 沿柄向上）、`c2=c0×c1`（右手系 `det=+1` 不反绕序）。
    变换顺序 `mulPose(anchorL2W) → translate(-B*g) → mulPose(basis)`，保证 `B*(v-g)` 将局部握点精确映射到锚点部件原点。
  - 渲染类型：手臂 `RenderType.entityCutoutNoCull(texture)`、袖子 `RenderType.entityTranslucent(texture)`，满亮度 `0xF000F0`、无 Overlay 受击红闪。

### 9.2 主界面、弹窗与文字的自适应（解决 GUI Scale ≥ 3 显示不全）
- 逻辑屏幕尺寸：MC 逻辑 GUI 宽高 = 物理像素 ÷ GUI 缩放向上取整。例如 1600×1000 下 `guiScale=3` 为 `534×334`、`guiScale=4` 为 `400×250`；原固定尺寸窗口在这类分辨率下会超出屏幕。
- 主窗口与运行中热切换：
  - `WorkbenchUI.fitSize` 封顶 `880×560`、小屏每侧留 3px；`onUiTick` 每帧比较逻辑屏幕宽高，变化时调用 `ModularUI.init`（字节码确认仅更新 `screenWidth/Height` 与根 layout 并重算位置，不重建控件树）并重算自适应布局。
  - `applyResponsiveLayout`：左栏 `clamp(w*0.20, 92, 170)`、右栏 `clamp(w*0.34, 148, 272)`，极窄时进一步压缩左右栏保住中间 3D 视口 ≥ 56px；右栏四个 Tab 宽度按 `(rightW-18)/4` 伸缩；窄屏顶栏切 `FlexWrap.WRAP`（高度放宽容纳两行按钮）与 `NO_WRAP` 间切换。
  - 中栏 `SceneEditor` **必须显式 `flexDirection(COLUMN)`**：LDLib2 `SceneEditor` 默认方向是 `ROW`，而内部 `topBar` 宽 100%，不设 COLUMN 会把 `scene` 横向挤到 `editor` 右边界外（正好被 `rightPanel` 盖住，表现为 3D 区域空白）；同时固定 `editor.topBar` 高 16、`editor.scene` `flex(1)` + `minWidth(0)/minHeight(0)`。
- 弹窗与弹层：
  - 原生 `Dialog`：新增 `FittedDialog`（内部 `bodyScroller` 承载内容、标题栏/按钮栏 `flexShrink(0)`）与 `fitDialogToScreen`（`overlay` `maxWidth/maxHeight = 逻辑屏幕-16`，内容区可收缩），保证标题与 `Create/Cancel/OK` 按钮始终可见可点。
  - 自定义小游戏/替换材料弹窗 `openModal`：宽高按根容器收缩（`winW/H = min(期望, root-12)`），主体放入有界 `ScrollerView`（返回其内容容器供调用方 `addChild`），超高内容纵向滚动而不撑出窗口；打磨盘格宽与迷宫格尺寸随窗口宽自适应缩小。
- 文字防外溢（LDLib2 + Taffy 关键坑）：
  - **坑 1 `min-width:auto`**：`widthPercent(100)` 的 `Label`/`Toggle`/`Button` 若不显式 `minWidth(0)`，Taffy 会按文本 min-content 宽度撑大元素自身盒子；而 `setOverflowVisible(false)` 的裁剪框是元素**自身** `contentWidth`，盒子被撑宽后文字照样画出面板外。修复：所有行/列容器、Label、Toggle、TextField、Button 工厂统一加 `minWidth(0)` 与 `flexShrink(1)`。
  - **坑 2 `Button.text` 默认 `adaptiveWidth(true)`**：按钮文字盒被强制设为文本宽度，窄按钮下居中文字两端溢出边框。修复：`styleContainedButton` 设 `adaptiveWidth(false)` + `textWrap(TextWrap.HIDE)`（按内容宽折行后只取首行，行宽恒 ≤ 内容宽）+ `marginHorizontal(0)`/`flexGrow(1)`，并给按钮自身 `setOverflowVisible(false)`；同时精简过长按钮文案。
  - `fixedLabel` 采用 `adaptiveWidth(false)` + `textWrap(HIDE)` 单行不越界；弹窗长说明用 `wrapLabel`（`TextWrap.WRAP` + `adaptiveHeight(true)`）自动折行并撑开高度；`Toggle` 的 `toggleLabel` 同步约束。

### 9.3 多缩放真实客户端验证（已实测通过）
- 临时驱动 `UiScaleSmokeRunner`（通过环境变量 `GLORY_UI_SMOKE=1` 挂载，验证后已删除源码与 class、移除 `GloryForge` 钩子、还原 `run/options.txt` 并清理截图/结果临时文件）：
  - 真实单人世界放置工作台并 `BlockUIMenuType.openUI`，确认完整 UI（非 fallback）后使用 `InputDriver`（`SYNTHETIC`）执行真实点击与截图。
  - **场景 A（1600×1000，`guiScale=3` → 逻辑 `534×334`）**：`root=3,3..531,331`，Props/Forms/Mesh/UV 四页依次切换并断言布局与选中 Tab；真实点击树中 `guard` 验证 `selectedId` 切换；打开 `New` 弹窗并真实点击 `Cancel` 关闭；手臂换角度截图确认相机旋转与皮肤手臂贴图正常。
  - **场景 B（运行中热切换 `guiScale=4` → 逻辑 `400×250`）**：不重开 UI 自动完成 `ModularUI.init` 与重排，`root=3,3..397,247`（左 92 / 右 148 / 中 140）；四页 Props/Forms/Mesh/UV 布局全部通过；`New` 弹窗打开与 `Cancel` 点击关闭通过；`Polish Grid`（`260×200` 窗口内 9 格按钮可见、说明文字两行折行完整显示）与 `Replace material`（窗口及全部候选按钮在窗口/屏幕内）弹窗断言通过。
  - **场景 C（窗口动态改为 1280×720 且 `guiScale=2` → 逻辑 `640×360`）**：`root=3,3..637,357`（左 127 / 右 216 / 中 277），布局断言通过。
  - 每处断言均包含：`mui` 尺寸与 `mc.screen` 一致、根与四栏在屏幕/根内、`sceneRect` 在 `centerPanel` 内且 ≥30×40、底栏与 `hashLabel` 不越界、顶栏按钮在顶栏内、Tab 在右栏内、右栏所有 Button/TextField/Selector 及 Label/Toggle 盒子横向在右栏内、非滚动区按钮在根与屏幕内、所有关闭 `adaptiveWidth` 的按钮其内部 `text` 盒在按钮框内、弹窗 Label 盒在窗口内。
  - 截图经逐张人工目检确认：3D 视口中为测试皮肤 Efe（SLIM）的原版方块手臂与袖子（无多方块拼手残留），各缩放与窗口下界面完整、无文字横向溢出。
- 清理完成后复跑 `clean test --no-build-cache`：**25 个测试类、155 个测试，0 failures / 0 errors / 0 skipped（BUILD SUCCESSFUL）**。

## 10. 组装迷宫卡死修复、工作台界面汉化与浮空检测核查（2026-12-25）

### 10.1 迷宫卡死根因链（用户反馈：点组装未完成迷宫后既进不了迷宫页也点不了任何按钮）
1. 服务端 `AssemblyService.requestAssembly` 开始时写入 `pendingMaze`（60 秒有效期）并把 `session.phase()` 切为 `MAZE`。
2. 旧 `openModal` 迷宫/打磨弹窗没有关闭/取消按钮；全屏 `modalOverlay`（`zIndex(100)`）拦截底层所有点击；玩家只能按 ESC。
3. LDLib2 `ModularUIContainerScreen` 未覆写 `keyPressed`/`shouldCloseOnEsc`，而原版 `Screen.keyPressed` 先判 `shouldCloseOnEsc` 调 `onClose()`（早于转发给 LDLib2 `ModularUIWidget.keyPressed` 和 `Dialog` 的内部 ESC 监听），因此按 ESC 直接关闭整个工作台容器界面。
4. 服务端此前没有监听容器关闭事件；旧 `prepareForOpen()` 只在 `pendingReplace != null` 或 `pending == null || pending.expired` 时清理迷宫——普通组装迷宫**未过期时重开界面**，`phase` 停在 `MAZE`、`pendingMaze` 保留、又不重发 `S2CMazeStartPayload`：客户端无迷宫弹窗，而编辑操作（`canEdit`/`updatePartTransform`）与再次组装（回 `busy`）均被服务端拒绝。
5. 其他放大因素：静态 `ClientWorkbenchUI.active` 在界面关闭后可能残留并接收 S2C 包（投递给已脱离屏幕的旧 `Session.root`）；迷宫失败/过期服务端发的是 `S2CNoticePayload` 而非 `S2CMazeResultPayload`，旧本地迷宫弹窗不会自动关闭。

### 10.2 修复方案（服务端兜底清理 + 客户端可关闭弹窗与自愈，双层防护）
- **服务端**：
  - `WeaponWorkbenchBlockEntity.cancelPendingChallenges(int attemptId, boolean clearPolish)`：按 `attemptId`（`<=0` 匹配全部）作废 `pendingMaze`/`pendingReplace`（及可选 `pendingPolish`）；若 `phase == MAZE` 且迷宫/替换均已清空则切回 `EDITING`。
  - `prepareForOpen()`：每次打开工作台都无条件清空三类 pending 挑战并把非 `EDITING` 的 `phase` 复位为 `EDITING`；空部件仍补演示部件。
  - `clearExpiredPending(nowTick)`：除过期外，若 `phase == MAZE` 但 `pendingMaze/pendingReplace` 均为空也立即切回 `EDITING`。
  - 新增 `WorkbenchContainerEvents`（`@EventBusSubscriber` 监听 NeoForge `PlayerContainerEvent.Close`）：只要是工作台 `ModularUIContainerMenu` 且 holder 属于该玩家，立即 `cancelPendingChallenges(0, true)`。无论玩家按 ESC/E、右键其他方块、还是断线关菜单，服务端立刻释放挑战状态。
  - 新增 C2S 包 `C2SCancelChallengePayload(int attemptId)`（`glory_forge:cancel_challenge`，`StreamCodec.composite(ByteBufCodecs.VAR_INT, ...)`，已在 `GloryNetwork` 注册）：经 `NetGuards.workbench` 守卫后调用 `cancelPendingChallenges(attemptId, true)`。
  - `AssemblyService.requestAssembly`：当 `phase == MAZE` 且存在未过期且匹配的 `pendingMaze` 时，调用抽出的 `sendMazeStart(player, existingMaze)` 用**同一 attemptId 与 seed** 重发迷宫包直接恢复迷宫界面，不再只回 `busy`。
- **客户端（`ClientWorkbenchUI` + 新增 `client/input/WorkbenchScreenKeyEvents`）**：
  - `WorkbenchScreenKeyEvents` 监听 `ScreenEvent.KeyPressed.Pre`（早于 `Screen.keyPressed` 的 ESC 关屏逻辑，不受 LDLib2 焦点元素是否为空影响）调用 `ClientWorkbenchUI.handleModalKeyPre`：ESC 优先关闭根上最上层 `Dialog`（项目弹窗 `autoClose=false`），其次关闭迷宫/打磨等弹窗并发送取消包，返回 `true` 时 `event.setCanceled(true)` 保持工作台界面不关闭；迷宫打开且焦点非 `TextField` 时同时接管方向键/WASD 移动（未拦截时才会回落到 `Screen.keyPressed`）。
  - `openModal` 顶部改为固定 `header` 行（标题 + 右上角 `×` 按钮），位于 `ScrollerView` 外永不滚出视野；点击半透明遮罩外区域（`e.target == modalOverlay`）调用 `dismissModal(true)`。
  - 迷宫弹窗新增 `重走迷宫`（本地重置位置/步数/碰撞，不改 attemptId）与 `取消挑战` 按钮；打磨弹窗新增 `取消挑战` 与右上角 `×`。`dismissModal` 发送 `C2SCancelChallengePayload` 并记录冷却时间戳，防止客户端 `ws.phase()` 同步滞后时自愈分支误触发。
  - 迷宫提交防重复 `mazeSubmitted`；收到 `maze_failed`/`maze_expired`（及打磨的 `polish_expired`）通知立即撤对应本地弹窗；`onUiTick` 检测服务端已回 `EDITING` 时自动关本地迷宫弹窗，检测 `MAZE` 但本地无迷宫弹窗时（1500ms 冷却）自动发 `C2SRequestAssemblyPayload` 请求服务端重发恢复。
  - 静态 S2C 入口全部经 `isLiveSession` 校验（`mc.screen` 为当前工作台的 `ModularUIContainerScreen` 且 `getMenu().getModularUI()` 与 `Session.root` 所属 UI 一致）；`UIEvents.REMOVED` 或 `onUiTick` 发现屏幕不匹配时清空 `active`。

### 10.3 工作台界面中文汉化（客户端界面语言 `zh_cn` 下完整中文体验）
- **汉化范围**：顶栏按钮（`新建/导入/导出/撤销/重做/重命名/检查/组装`）与武器类型下拉（`weapon_type.glory_forge.sword/axe` 映射 `剑/斧`，无翻译时 `translatableWithFallback` 回落原名）、左栏（`部件树 / 层级/+部件/+子件/删除/移到根级` 等）、右栏标签页（`属性/网格/UV/形态`）、四页全部标签/按钮/输入提示（含材料按钮 `Blk/Ing/Blk*/Ing*` 改为 `块/锭/块*/锭*`、开关 `允许浮空（魔法豁免）`/`必需槽位（使用上方槽位名）`/`显示 3D 皮肤手臂预览` 等）、状态栏与操作提示、全部 `Dialog` 标题/说明/按钮（`新建蓝图` 的 `创建/取消` 等）、迷宫/打磨/替换/检查结果弹窗标题与按钮、组装规则错误枚举中文映射（`translateAssemblyErrors`）、属性 diff 名称映射（`attack→攻击力` 等）。
- **语言文件**：`zh_cn.json` / `en_us.json` 补 `material.glory_forge.iron`（`铁`/`Iron`）、`material.glory_forge.gold`（`金`/`Gold`）；工作台简化 UI 标题与 fallback 文本同步改为中文。
- **保留技术值与协议键**：部件 ID（如 `blade`）、槽位英文标识、模板短 ID、参数键名（`budgetMb`、`manifest.forms`）、`.gfblueprint` 文件名等技术值保留可读英文；发送给服务端的 JSON 协议键（`allowFloating`、`rot` 等）与操作名（`set_allow_floating`、`uv_set` 等）保持英文不变（真机冒烟专门点击了 `允许浮空` 开关验证服务端 `allowFloating` 正常翻转，防止批量替换字符串时误伤协议键）。

### 10.4 浮空检测现状核查（如实结论：变形端点已做物理浮空检测；组装阶段做的是 `links` 连接图连通校验）
- **变形（手持银武按 V 切形态）物理浮空检测：已做且在服务端强制拦截**。`FormService` 在变形前用 `FloatingCheck.isEndpointValid` 同时检查当前形态与目标形态**两个静态端点**（动画过程不判）：非 `allowFloating` 部件必须与至少一个其他部件接触（忽略旋转的 AABB 近似距离 ≤ `GloryConfig.FORM_FLOATING_TOLERANCE`，配置键 `floatingTolerance` 默认 `0.05`）；单部件武器视为整体直接通过；失败播放动作栏提示 `glory_forge.msg.form_floating`（`变形端点存在浮空部件，无法切换`）并拒绝切换。单测 `FloatingCheckTest` 4 例覆盖。
- **工作台组装阶段：做的是连接图连通校验，不是物理接触浮空检测**。`AssemblyRules.validate` 调用 `ConnectivityValidator.isConnected(parts)`，检查非 `allowFloating` 部件是否经 `links`（`PartLink`）构成无向连通图（魔法部件豁免）。因此**若两个部件在空间中拉得很远但手动添加了 `links` 连线，组装仍会通过连通校验**（`AssemblyRulesTest.disconnectedNonMagicalPartsRejected` 明确断言相距 2 格的部件加 link 后 `ok()=true`），只有后续按 V 变形时才会被 `FloatingCheck` 的物理接触检查拦下。本轮未改动该组装规则语义，以免破坏既有设计与测试。
- **豁免开关**：`allowFloating` 魔法部件豁免连通与变形端点接触检查；材料/模板可默认设定，工作台属性页的 `允许浮空（魔法豁免）` 开关也可对当前选中部件切换（组装时若非魔法部件不足连通要求仍会提示未连通）。

### 10.5 验证与收尾（2026-12-25）
- **单元测试**：`clean test --no-build-cache` 通过——**25 个测试类、156 个测试，0 failures / 0 errors / 0 skipped**（`PayloadCodecTest` 新增 `C2SCancelChallengePayload` 含 `0/1/42/-1/Integer.MAX_VALUE/Integer.MIN_VALUE` 往返测试）。
- **真实 `runClient` 冒烟（1600×1000 窗口、`lang=zh_cn`）**：临时驱动 `UiMazeSmokeRunner`（完成验证后已删除源码与 class、删除 `run/ui_smoke`、逐字节还原 `run/options.txt`，`latest.log` 0 ERROR，`EXIT_CODE=0`）共 **148 项断言 ALL PASSED**：
  - 中文 UI 四标签页（`属性/网格/UV/形态`）、`新建蓝图` 弹窗（含 `创建`/`取消`、ESC 只关弹窗不关工作台、点 `取消` 按钮）、`组装迷宫` 弹窗（方向按钮/WASD 移动、`重走迷宫` 归零步数）、`打磨九宫格` 弹窗均验证中文字段与按钮存在且点击有效；材料按钮均为 `块/锭` 系列、无残留 `Blk/Ing`；真实点击 `允许浮空` 开关服务端值同步翻转。
  - 未完成迷宫的恢复路径全通过：① 迷宫内按 ESC 只关迷宫弹窗且服务端回 `EDITING`；② 点 `×` 关闭；③ 点 `取消挑战`；④ 点遮罩外关闭；⑤ 迷宫未完成直接关闭整个工作台界面 → 服务端 `PlayerContainerEvent.Close` 清理 → 重开工作台为 `EDITING` 且按钮/弹窗正常；⑥ 本地仅丢失弹窗（不通知服务端）→ `onUiTick` 自愈请求重发，迷宫弹窗以**同一 attemptId** 自动恢复；在 `MAZE` 中重发 `C2SRequestAssembly` 也恢复迷宫而非报 `busy`。
  - 缩放验证：1600×1000 下 GUI 缩放 3（逻辑 `534×334`）、热切换缩放 2（`800×500`）、热切换缩放 4（`400×250`）四栏/顶栏/标签页/按钮包含断言全部通过，`新建蓝图` 在缩放 4 下完整位于屏幕内，截图逐张目检确认中文无横向溢出。属性页长开关文案精简为 `允许浮空（魔法豁免）`，网格提示与材质组提示精简避免截断。
- **LDLib2 自动化测试新经验**：LDLib2 `KeyboardHandlerMixin` 会在 `RawInputGate.isBlocked()`（如 `InputDriver.install()` 期间）直接取消 `KeyboardHandler.keyPress`；因此冒烟中模拟按键应直接投递 `NeoForge.EVENT_BUS` 的 `ScreenEvent.KeyPressed.Pre` 并在未取消时回落 `screen.keyPressed`（既绕过测试输入门，又完整走生产拦截链）。

### 10.6 迷宫半透明地面与 WASD/方向键强化（2026-12-25 追加）
- **半透明地面与底板**：`beginMaze` 调用新增的 `openModal(title, w, h, overlayColor, windowBackground)` 重载，外层遮罩 `0x40000000`（alpha 25%）、窗口底板 `Sprites.BORDER.copy().setColor(0x8CFFFFFF)`（alpha 55%）；**必须把 `ScrollerView.viewPort` 的背景改为透明**（LDLib2 `ScrollerView` 构造器默认给 `viewPort` 设了不透明的 `Sprites.BORDER`，会盖住窗口底板，已在 `openModal` 统一设为 `0x00000000` 全透明）。迷宫可行走地面格颜色 `0x558E9CAA`（alpha ~33%），墙体 `0xD9222830`（alpha ~85%）保持深实色以区分通道，玩家 `0xFF2E8BFF`、终点 `0xFFF2B83C` 高亮不透明。
- **WASD / 方向键强化**：
  - 迷宫打开时仅当上层有 `Dialog` 才放行键盘；去掉了原先 `mui.getFocusedElement() instanceof TextField` 直接跳过移动的逻辑（底层输入框残留焦点曾可能挡住 WASD）。迷宫弹窗内本身没有输入框，因此 WASD 与方向键始终可靠移动。
  - `WorkbenchScreenKeyEvents` 新增 `ScreenEvent.KeyReleased.Pre` 监听调用 `ClientWorkbenchUI.handleModalKeyReleasePre`，从 `mazeHeldDirs` 按住队列移除对应方向并在迷宫打开时吞掉松开事件。
  - 支持按住连续移动：`onUiTick` 调用 `tickMazeHeldMovement()`，按住超过 200ms 后每 100ms 自动走一格（多键同时按住时取最后按下的方向），松开立即停止；单次按下立即走一步，GLFW 重复事件 120ms 内不重复累加。同时兼容 `mc.options.keyUp/Down/Left/Right` 自定义移动键位。ESC 只关弹窗逻辑不变。
- **验证**：真实 `runClient`（1600×1000，GUI 缩放 3 与 2，`lang=zh_cn`）临时冒烟 `MazeGlassSmokeRunner` 共 **231 项断言全部通过**，截图目检确认半透明地面可透出背景工作台与 3D 方块；测后已删除冒烟源码、`run/ui_smoke_glass` 并逐字节还原 `options.txt`。`clean test --no-build-cache` 25 类 **156 测试**全绿。

### 11. 流程重构：计划填充 + 一次性组装扣料、成品精修（打磨/宝石/铭文）、切换动画编辑与问题红描边（2026-12-25）

#### 11.1 小游戏默认关闭（作为后续平衡玩法预留）
- 新增配置 `GloryConfig.MINIGAMES_ENABLED`（TOML `[minigames] enabled`，默认 `false`）。
- 为 `false` 时：
  - 组装不再生成迷宫：服务端 `AssemblyService.requestAssembly` 直接走 `assembleDirectWithoutMinigame`（完整跑 `AssemblyRules` 校验、材料一次性验算与扣料、品质固定 `1.0f` 结算并发成品武器），并强制清理三类 pending 与 `MAZE` 阶段，杜绝卡死。
  - 客户端迷宫/打磨 S2C 弹窗入口 `onMazeStart` / `onPolishStart` 直接忽略，不弹小游戏遮罩。
  - 旧迷宫 `submitMaze`、九宫格 `PolishService.requestStart/submit`、替换迷宫 `ReplaceService.requestStart` 在关闭时拒绝并清理 pending（发 `minigame_disabled` 提示），防止恶意或旧客户端请求把会话卡进小游戏。
  - 旧小游戏代码保留未删，后续开启 `enabled=true` 可继续做平衡玩法完善。

#### 11.2 材料计划与“组装成武器时才一次性扣料给成品”
- 蓝图界面不再扣背包物品：`AssemblyService.fillPart` 只做模板/材料白名单、`fillQuote` 预算与组校验，把结果写入 `PartState.fills`，并调 `BlueprintEdits.syncBlueprintFromParts` 同步进内嵌蓝图 `fills`（作为配方声明）。
- 蓝图属性页移除了 `替换材料` 与 `打磨选中部件` 按钮，新增 `清空本件材料` / `清空全部材料`（`clear_fills` op）与 `组装一次性扣料` 预览（显示每种物品需求数与缺口，背包够青色、缺料红色）。
- 组装结算 `assembleDirectWithoutMinigame`：
  1. `MaterialCostCalculator.compute` 按部件 `fills` 汇总物品需求（单位数 `max(1, ceil(volumeMb/unitMb))` 向上取整，绝不少扣；同物品跨部件合并求和）；
  2. 先对全部物品做 `countItem` 整体验算，**任一不足则一件不扣、直接发 `not_enough_items`（带各物品需求/拥有明细）返回**，不产武器、不留 pending；
  3. 全部充足后才一次性 `consumeItem` 扣除、按品质 1.0 结算 `AttributeResolver.resolve`，调 `WeaponFactory.create` 生成 `ModularWeaponItem` 放入背包（满则掉落）。
  4. 组装后**保留会话 fills 作为可重复组装的配方计划**（每次组装都重新从背包扣料，不存在刷物品漏洞），移除原 `withClearedFills` 清料逻辑。

#### 11.3 手持成品武器右键工作台 → 专用精修界面（锁外形）
- 路由：`WeaponWorkbenchBlock.useItemOn` 检测玩家手中物品为 `ModularWeaponItem` 时执行 `workbench.prepareForOpen(serverPlayer)` 并 `BlockUIMenuType.openUI`；空手/其他物品走原 `useWithoutItem` 蓝图编辑。`WeaponRefineService.isHoldingFinishedWeapon` 还要求主手武器带 `ASSEMBLY_PROGRESS` 与 `WEAPON_STATS`。
- 独立 UI（`ClientWorkbenchUI.buildRefineLayout`）：`build()` 按客户端主手是否持 `ModularWeaponItem` 分流。精修界面只有：顶栏标题/武器名/关闭、左栏部件列表（可点选）、中栏只读 3D 预览（无变换 Gizmo 拖拽回调）、右栏部件打磨/镶嵌宝石/刻铭文。没有任何网格/UV/形态/蓝图新建/变换编辑控件。
- 服务端双保险锁外形：主手持 `ModularWeaponItem` 时，`BlueprintService.canEdit`、`AssemblyService.fillPart`、`AssemblyService.requestAssembly`、`PolishService.requestStart` 与 `C2SUpdatePartTransformPayload` 一律拒绝。所有精修请求走专用 `C2SRefineWeaponPayload`（`glory_forge:refine_weapon`，字段 `action, partId, itemId, index, text`），经 `NetGuards.workbench` 后由 `WeaponRefineService` **只改主手武器 `ItemStack` 组件**，不动工作台蓝图会话。`onUiTick` 检测到主手不再是成品武器时自动 `closeContainer()`。

#### 11.4 精修三项能力：直接打磨、镶嵌宝石、刻铭文
- **打磨**：`polish` 动作直接写入 `PolishRecord(TIER_FULL, polish.qualityFull, 0, 0L)`（默认品质 1.0），沿用每部件一次、不可重磨规则（已打磨回 `polish_used`），不弹九宫格。
- **镶嵌宝石（新增数据模型）**：
  - `PartState` 第 12 个字段 `List<GemInlay> gems`（`itemId, label, attributes`，Codec 含 `gems` 可选字段默认 `List.of()`，旧存档/旧蓝图 JSON 完全向后兼容；保留 9/10/11 参数构造器）。
  - 宝石目录 `GemCatalog`：`[refine] gemDefinitions` 可配置（格式 `minecraft:diamond=attack:2.5,durability:30`），内置钻石、绿宝石、紫水晶碎片、石英、青金石、回响碎片 6 种默认映射；属性名与有限数值范围有校验，未注册物品自动过滤。
  - 孔数上限 `[refine] gemMaxPerPart`（默认 2，1..6）。镶嵌先 `commitParts` 成功再扣 1 个宝石物品（避免吞宝石）；卸下返还 1 个对应物品到背包。
- **刻铭文**：武器级组件 `WEAPON_INSCRIPTION`（String）。`cleanInscription` 过滤换行/控制字符与 `§` 及其后一位格式码字母（避免 `§c` 残留 `c`），上限 `[refine] inscriptionMaxLength`（默认 24，4..40）。空串清除铭文，非空覆盖刻写。tooltip 显示金色斜体 `铭文：「…」` 与 Aqua 宝石汇总行。
- **属性结算与形态继承一致**：`AttributeResolver` 已把 `gems` 固定附加值计入 `resolve`（`totals`，不受损耗/打磨系数折扣）与 `resolvePartBase`（部件基础属性贡献，含 `quality` 缩放）。`WeaponRefineService.commitParts` 同时更新 `ASSEMBLY_PROGRESS.parts`、`WEAPON_STATS`、`WEAPON_FORMS`（`withPartBase`）与 `MAX_DAMAGE`；`DAMAGE` 取 `min(oldDamage, maxDamage-1)`，防止加耐久时免费修武器。因此打磨/镶宝石加成在按 V 变形后也不会丢失或重复叠加。

#### 11.5 形态预览去倾斜与关键帧切换动画编辑器
- **预览倾斜根因**：原 `WeaponFactory.targetTransformsFromAnimation` 对动画中**没有轨道关键帧的部件**调用 `alternateTransform`（绕 Z 转 35°、`py+0.08`、缩放 `0.86/1.12/0.86`）做演示兜底；而 `BlueprintEdits.addForm` 新建形态只生成空 `"tracks": []`，点“预览”就会把所有部件歪转拉伸。
- **修复**：
  - `targetTransformsFromAnimation` 未指定轨道部件改为保持基础变换 `e.getValue()`；`FormAnimSupport.sample` / `target` 在无轨道/无帧时一律返回传入的 `fallback` 基础变换，绝不倾斜。
  - `BlueprintEdits.addForm` 改为生成每部件 `tick=0` 与 `tick=durationTicks` 两帧**基础姿态**轨道，不再生成空轨道。客户端 `previewForm` 用 `FormAnimSupport.target` 计算预览目标存 `previewTargetMap`。
- **动画 JSON 与编辑闭环**：
  - 纯函数工具 `FormAnimSupport`：`sample`（四元数最短路径 slerp + pos/scale lerp，支持精确 `part` 轨道与 `"*"` 通配轨道）、`upsertKey`（同 tick 覆盖、按 tick 排序、≤64 帧）、`removeKeyAtTick`、`resetTrackToBase`、`withDurationTicks` / `withCommitTick`、`sanitize`（服务端校验轨道数 ≤40、原始帧数 ≤128、partId 必须在蓝图部件内或为 `"*"`、变换数值 `TransformData.isValid`，并强制写入服务端权威目标 `formId` 的唯一 `commit_form` 标记，防止客户端上传默认占位 formId 导致切形态失败）。
  - 欧拉角与四元数转换统一委托 JOML `Quaternionf.rotationXYZ` 与 `getEulerAnglesXYZ`（二者严格互逆；早期手写公式因旋转顺序不配对被单测抓出并已修正）。
  - 客户端形态页：非基础形态行新增 `动画` 按钮进入 `animEditorPanel`；支持时长（1..200 tick）/ `commit_form` 标记帧设置、播放/暂停与回起点、时间轴 scrub 与 `-`/`+` 步进、选中部件的位移/欧拉角°/缩放数值框写关键帧、在场景中直接用 Gizmo 拖动写入当前帧关键帧、重置当前部件轨道为基础姿态、保存到服务端与放弃修改。`saveAnimDraftToServer` 发 `set_form_animation` op（`sendOp(..., true)` 自动压入撤销快照）。
  - 服务端 `BlueprintService.applyFormAnimation`：`FormAnimSupport.sanitize` 净化后写入 `bp.animations()`，并同步更新该形态的 `BlueprintFormRef.switchAnimation` 指向合法扁平路径 `animations/switch_<safe>[_n].json`（满足 `BlueprintIO` ZIP 只打包 `animations/[^/]+\.json` 且被形态引用动画的规则），因此导出 ZIP 与 `restore_snapshot` 撤销都能完整恢复动画。

#### 11.6 重叠或错误部件红色描边与检查弹窗单按钮
- `PartSceneObject` 新增 `errorHighlight`：在黄色选中框之前绘制外扩一圈的红色外框（`0xFFFF2E2E`，外扩 `pad = max(0.004, span*0.03)`，线宽 `max(0.004, min(0.026, span*0.032))`），与选中黄框互不遮挡。
- `PartProblemAnalyzer.analyze(parts, bp, overlapThreshold, lossParams)` 纯函数输出 `partId → 原因代码列表`：
  - `OVERLAP`：AABB 重叠率 `> overlapThreshold`（双方都标红）；
  - `DISCONNECTED`：非 `allowFloating` 部件无向 `links` 连通分量不属最大连通分量；
  - `BLUEPRINT`：`BlueprintValidator` ERROR 的 `Issue.location` 经 `PartEntry.path() → part().id()` 精确映射到 partId，或 `!TransformData.isValid(transform)`；
  - `LOSS`：`LossModel.evaluate` 不允许（损耗超上限或完全未填充）。
- 联动展示：3D 红框 + 左栏部件树问题部件文字浅红（`0xFFFF8A80`）+ `diagSummaryLabel` 显示 `校验：x错 y警  红框:N`（有红框或错误时红色）+ 检查弹窗列出红框部件及中文原因。
- 检查弹窗原先调用 `addDialogButtons` 把确认文字设为 `"关闭"`，导致底部同时出现 `关闭` 和 `取消` 两个同样执行 `d.close()` 的按钮；已改为 `addSingleCloseButton(d, "关闭")`，只保留 1 个宽 100 的关闭按钮（ESC 也可关）。检查弹窗重叠阈值同时修正为读真实配置 `ASSEMBLY_OVERLAP_THRESHOLD.get()`（原硬编码 `0.6` 与服务端默认 `0.15` 不一致）。另修复一处 UV 提交参数键误写为中文 `"旋转"` 的问题，恢复协议键 `"rot"`。

#### 11.7 验证与收尾（2026-12-25）
- **单元测试**：`./gradlew clean test --no-build-cache` 通过——**29 个测试类、177 个测试，0 failures / 0 errors / 0 skipped**。新增/扩展：
  - `FormAnimSupportTest`：无轨道/只有其它部件轨道时返回基础姿态不倾斜、乱序关键帧排序与同 tick 覆盖、中点 lerp、通配 `"*"` 轨道、删除关键帧深拷贝不改入参、重置基础两帧、欧拉 XYZ 与四元数往返、sanitize 丢未知部件/夹时长并强制权威 `formId` 单 `commit_form` 标记、超轨道数拒绝。
  - `MaterialCostCalculatorTest`：跨部件同物品合并、非整除向上取整、非法体积/未知材料忽略、偏好形态缺失回落 block/ingot、多形态分别对应不同物品。
  - `PartProblemAnalyzerTest`：重叠双方标 `OVERLAP`、孤立非魔法部件标 `DISCONNECTED` 而 `allowFloating` 豁免、`BlueprintValidator` ERROR 经 `path()` 精确映射到 partId 且损耗超标同时标 `LOSS`、非法 transform 标 `BLUEPRINT`。
  - `RefineSupportTest`：`GemCatalog` 配置行解析与畸形过滤、`PartState` 带 `gems` Codec 往返与无 `gems` 旧 JSON 兼容解码、`GemInlay.sumAttributes` 合并、铭文控制符/`§` 颜色码与超长截断。
  - `AttributeResolverTest` 新增宝石固定加成计入总属性与 `partBase` 验证；`PayloadCodecTest` 新增 `C2SRefineWeaponPayload` UTF-8 中文往返与 null/index 越界规整验证。
- **真机冒烟（真实 `runClient` 单人世界，1600×1000 窗口，`lang=zh_cn`）**：临时驱动 `SmokeRunner` 共 **55 个分步断言场景全部通过（55/55，EXIT_CODE=0）**：
  - 蓝图模式无打磨按钮、材料页有清空材料按钮；发填充包写 `fills` 与蓝图声明但背包铁锭 20 个纹丝不动；`clear_fills` 清空再重填不扣物；成本预览显示 `组装一次性扣料`。
  - 背包故意少 1 个锭点组装：0 扣料、0 武器、不进 `MAZE`、无迷宫弹窗，状态栏提示 `背包中的材料不足`；补足精确锭数再点组装：背包铁锭一次性扣到 0、获得 1 把成品 `ModularWeaponItem`、无迷宫、fills 保留。
  - 构造重叠与孤立部件：3 个部件 `errorHighlight` 全为 true 且截图可见明显红色外框，树/汇总红字计数同步；检查弹窗可见按钮与底部按钮栏均恰好 1 个 `关闭`（无 `取消`），点击 `d.close()` 后正确关闭。
  - 新增斧形态自动带非空基础轨道；`预览` 形态 2 后所有部件 px/py/pz/sx/sy/sz 与基础变换误差 <1e-3 且四元数 `|dot|>0.999`（不再倾斜拉伸）；进入动画编辑写入 tick 3 `px=1.25, py=0.5, rx=20°` 关键帧后场景对象位置同步移动；保存后服务端与客户端蓝图 `animations` 均含该轨道且 `BlueprintValidator` 无 `INVALID_ANIMATION_MARKER` 错误；`撤销` 回退了刚保存的动画关键帧。
  - 主手持成品武器右键工作台 `useItemOn`：打开独立精修界面（`refineMode=true`），只有打磨/镶嵌/刻铭文按钮；在精修模式发送 `C2SUpdatePartTransformPayload`、`rename_part`、`C2SFillPartPayload` 均被服务端拒绝，武器部件 transform 与部件 id 及工作台会话完全不变。
  - 镶钻石扣 1 颗钻石、`gems` +1、`attack` +2.5 且 `WEAPON_FORMS.partBaseAttributes` 同步含加成；第 3 颗超孔数上限拒绝且不多扣钻石；全部卸下后钻石全额返还、属性回落原值。直接打磨写入 `polish` 且不弹九宫格、无 `pendingPolish`，重复打磨拒绝且 `revision` 不变。刻中文铭文 `神锋·无悔` 写入组件并同步到输入框与标签；刻 `§c红\n字` 保存为干净的 `红字`；主手移走武器后精修界面自动关闭。GUI 缩放 2 与 3 截图逐张目检通过。
- **测试驱动的额外修复**：① 早期 `AttributeResolver` 漏算 `PartState.gems`，已接入 `resolve` 与 `resolvePartBase`；② `cleanInscription` 原本只删 `§` 导致 `§c` 残留字母 `c`，已改为连格式码字母一起过滤；③ `row` 与 `fixedLabel` 默认 `flexShrink(1)` 导致固定行/标签被压缩重叠，改为 `flexShrink(0)`，`wrapLabel` 设 `heightAuto()` + `minHeight(14)` + `lineSpacing(2.5)`；④ 精修刷新时未聚焦的铭文输入框同步当前铭文，宝石属性显示按固定键序排列。
- **清理确认**：临时 `SmokeRunner.java` 源码及 class、`GloryForgeClient` 中的 `glory.smoke` 钩子、`build.gradle` 中的临时 `quickPlay` `programArgument`、临时截图与报告均已删除还原；`run/options.txt` 用 `cmp` 逐字节比对一致；确认无残留 `javaw.exe` 进程后复跑干净 `clean test` 全绿。
- **LDLib2 / MC 测试新经验（防重犯）**：
  - ModDev `runClient` 主类是 `net.neoforged.devlaunch.Main`（第一个 program 参数才是游戏主类），命令行 `--args="..."` 会把自定义参数插到游戏主类前面导致 `ClassNotFoundException: --quickPlaySingleplayer`；自动进存档应在 `runs.client` 临时写 `programArgument '--quickPlaySingleplayer'`（测后移除），或经客户端 `TitleScreen` 打开世界。
  - 单机冒烟在服务端直接改 `player.getInventory().selected` **不会同步到客户端**热键栏选中索引（原版由客户端主导发送 `ServerboundSetCarriedItemPacket`）；模拟手持武器右键/开界面时必须同时设客户端 `mc.player.getInventory().selected` 并发送 `ServerboundSetCarriedItemPacket`，否则客户端 `createUI` 读到的 `getMainHandItem()` 与服务端不一致。
  - LDLib2 `Dialog` 构造模板内部自带多个不可见默认 `Button` 节点，断言弹窗按钮数必须过滤 `isDisplayed()`（沿父链检查）或直接查 `d.buttonContainer` 子按钮。
  - `TextElement` 的 `lineSpacing` 单位是像素（行步长 `fontSize + lineSpacing`），`adaptiveHeight(true)` 的高度计算依赖 `textWrap(WRAP)` + `adaptiveWidth(false)` 下的 `getContentWidth()`。
