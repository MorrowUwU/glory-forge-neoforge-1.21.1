# LDLib2 SceneEditor 接入原型方案（M2）

> 所有类名/方法名已对照 `ldlib2-neoforge-1.21.1-2.2.52-all.jar` 用 `javap` 核对（见文末“已核对 API 清单”）。带 ⚠ 的为待验证点，不写死结论。

## 1. 已验证的事实

- `SceneEditor extends UIElement implements IScene`（`com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.SceneEditor`）
  - 公开字段：`topBar`、`scene`（`com.lowdragmc.lowdraglib2.gui.ui.elements.Scene`）、`gizmoBar`、`screenTips`
  - `addSceneObject(ISceneObject)` / `removeSceneObject(...)` 来自 `IScene` 默认方法；`getSceneObject(UUID)`、`getRootSceneObjects()`
  - `setTransformGizmoTarget(ITransform)`、`setTransformGizmoTarget(ITransform, Runnable)`（2.2.38 起 `TransformGizmo#getTargetTransform()` 返回 `ITransform`）
  - `Optional<Ray> getMouseRay()`、`Optional<Vector2f> project(Vector3f)`、`Optional<Ray> unProject(int,int)`
  - `getTransformGizmo()`、`getTransformGizmoMode()` / `setTransformGizmoMode(TransformGizmo.Mode)`
- `Scene`：`createScene(Level)`、`setTickWorld(boolean)`、`useCacheBuffer(boolean)`、`syncCompile(boolean)`、`setRenderSelect(boolean)`、`setCameraYawAndPitch`、`needCompileCache()`
- 场景对象三协议：
  - `ISceneObject`：`Transform transform()`、`IScene getScene()`、`setSceneInternal(IScene)`、`updateTick()`、`updateFrame(float)`、`onTransformChanged()`、生命周期 `awake()/onDestroy()`
  - `ISceneRendering extends ISceneObject`：`draw(PoseStack, MultiBufferSource, float)`（默认 final 风格：先应用对象 transform 再调 `drawInternal`） + 抽象 `drawInternal(PoseStack, MultiBufferSource, float)`；另有 `preDraw(float)/postDraw(float)` 钩子
  - `ISceneInteractable`：`Ray` + `VoxelShape` 命中检测，click/release/drag 回调
  - `SceneObject`：`ISceneObject` 默认实现（自带 `Transform`），`BlockModelObject extends SceneObject implements ISceneRendering` 仅作参考，**我们不继承它**
- UI 宿主：`IContainerUIHolder#createUI(Player)` 返回 `ModularUI`；`ModularUI.of(UI, Player)`；`LDMenuTypes.BLOCK_UI` 的客户端 screen 由 LDLib2 `ClientProxy#onRegisterMenuScreensEvent` 注册为 `ModularUIContainerScreen`
- 控件（`gui/ui/elements`）：`Scene`、`TreeList`、`TextField`、`Slider`、`Toggle`、`Selector`、`TabView`、`ScrollerView`、`SplitView`、`ItemSlot`、`Label`、`Button`、`Dialog`...

## 2. 编辑器 UI 树（M2）

```
ModularUI(UI root, player)                              // BE.createUI(player) 中构建
└─ BorderPane / 竖直 SplitView
   ├─ topBar:  [蓝图名] [导入] [保存] [重置视角]
   ├─ 横向 SplitView
   │  ├─ 左栏: TreeList（部件树 partId <- part state；显示 缺失/未连通/超损耗 徽标）
   │  ├─ 中栏: SceneEditor（flex 1, width/height 100%）
   │  └─ 右栏: TabView
   │        ├─ 属性页: 标准方块尺寸(size W/H/D)、位置/旋转/缩放(只读跟随 gizmo)
   │        ├─ 材料页: fills 列表(材料下拉 + mb 输入 + 预算条 budgetMb)
   │        └─ UV 页: atlas 选择 + face 列表 + rect(u0,v0,u1,v1)/rot
   └─ 底部: 材料库存 MaterialStock（ItemSlot 列表 + 已换算 mb 汇总）
```

布局用 LDLib2 的 `layout(l -> {...})` 链式写法；`SceneEditor` 直接 `addChild` 到中栏容器并设 `layout(l -> { l.widthPercent(100); l.heightPercent(100); l.flex(1); })`。

## 3. SceneEditor 初始化

```java
// BlueprintEditorUI#build(Player player)
SceneEditor editor = new SceneEditor();
editor.layout(l -> { l.widthPercent(100); l.heightPercent(100); l.flex(1); });
editor.scene
      .createScene(player.level())
      .setTickWorld(true)
      .useCacheBuffer(true);          // 静态部件用批缓存；拖拽中的部件不依赖它

// 从当前会话蓝图构建场景对象（只在“打开/加载蓝图”时调用一次）
for (PartState part : session.parts()) {
    PartSceneObject obj = new PartSceneObject(part.partId(), bake(part, blueprint));
    obj.transform().position(new Vector3f(part.transform().px(), part.transform().py(), part.transform().pz()));
    // rot/scale 同理写入 obj.transform()（LDLib2 Transform）
    editor.addSceneObject(obj);
    objectByPartId.put(part.partId(), obj);
}
```

> 注意：`SceneObject.transform()` 的类型是 LDLib2 的 `com.lowdragmc.lowdraglib2.math.Transform`（实现 `ITransform`），坐标/旋转用 JOML `Vector3f` / `Quaternionf`。`TransformData`（我们自己的 Codec 模型）只是网络/存档用的纯数据，双向转换放 `SceneModel`。

## 4. 自定义多面体部件渲染：`PartSceneObject`

```java
public final class PartSceneObject extends SceneObject implements ISceneRendering {
    private final String partId;
    private BakedPartMesh mesh;            // 来自 geometry.PartMeshBaker（与游戏内 GeckoLib 共用模型数据）
    private boolean dirty = true;

    @Override public void drawInternal(PoseStack poseStack, MultiBufferSource buffer, float partialTick) {
        if (mesh == null) return;
        // 对象 transform 已由 ISceneRendering.draw(...) 在调用本方法前应用
        PartMeshRenderer.render(poseStack, buffer, mesh, /* packedLight 由场景统一提供 ⚠ */ 0xF000F0);
    }

    public void setMesh(BakedPartMesh mesh) { this.mesh = mesh; this.dirty = true; }
}
```

- **不依赖 `BlockModelObject`**：`PartMeshRenderer` 直接用 `MultiBufferSource#getBuffer(RenderType)` + `VertexConsumer#addVertex/...` 逐面写三角形/四边形（`mesh` 里顶点、法线、UV、group tint 分开存）。
- **网格/材质/UV 分离，材质贴图来自所用材料**：`BakedPartMesh` 持有三份数据（`MeshData` 顶点面、`UvSet` 每面 UV 矩形、`MaterialGroup` renderLayer/网格乘色）；材质实际外观由 `PartMaterialResolver.resolve(part, group)` 从 `PartState.fills` 对应的 `MaterialDef.texture + tint` 得出（见 `01-data-and-schema.md` §1.3）。UV 编辑只重建 `BakedPartMesh.uv` 映射，不重新计算顶点位置；换材料只改绑定的贴图/tint，不碰 mesh/uv。
- **共享与隔离**：`geometry.BakedPartMesh` 同时被 `client.scene.PartMeshRenderer`（编辑器，直连 `MultiBufferSource`）与 `client.render.WeaponGeoRenderer`（游戏内 GeckoLib 渲染管线）消费；**两条渲染管线互不调用**。
- 多面体命中检测（M2 可选）：实现 `ISceneInteractable` 或直接用 `editor.getMouseRay()` + `AABB` 相交挑最近部件（后者更简单，M2 采用）。

## 5. Gizmo 与增量更新策略（性能需求 17）

```java
// 选中部件时（左栏点击 或 点击场景命中）
PartSceneObject obj = objectByPartId.get(partId);
editor.setTransformGizmoTarget(obj.transform(), () -> {
    // 只会由 gizmo 拖拽/数值输入触发
    onPartTransformEdited(partId, obj.transform());   // ① 写回 PartState.transform ② 标脏 UI ③ 节流发 C2S
});
```

- **不重建场景树**：gizmo 直接写入该对象自己的 `Transform`（`ITransform`），其余对象不受影响；`onPartTransformEdited` 只更新 1 个 `PartState` + 右侧属性页字段。
- **拖拽中零重烘**：`drawInternal` 每帧读对象当前 transform；网格顶点/UV 不变就不重建 `BakedPartMesh`。
- **几何/UV 变化**：只重建该部件的 `BakedPartMesh`；调用 `scene.needCompileCache()`（仅当 `useCacheBuffer=true` 且确实需要重编译批缓存时）。拖拽期间不调用 `needCompileCache()`。
- **新增/删除部件**：仅 `addSceneObject` / `removeSceneObject` 单个对象。
- **C2S 节流**：拖拽回调只在本 VIP 修改后置 `pendingTransform`，每 50ms（或 dragEnd 事件）发一次 `UpdatePartTransformPayload`；`TransformGizmo#setOnDragEnd(...)` 可挂收尾提交（`TransformGizmo` 有 `setOnDragEnd(Consumer<Boolean>)`、`setOnTransformChanged(Runnable)` 公开方法）。

## 6. 点击选择与编辑入口

```
左栏 TreeList 选中 -> selectPart(partId)
场景点击 -> editor.getMouseRay() 射线与各 PartSceneObject 的 AABB（由 mesh 包围盒 + transform 计算）求交 -> selectPart(最近)
selected 改变 -> editor.setTransformGizmoTarget(obj.transform(), cb) + 右侧 Inspector 切到该部件
删除 ->  editor.removeSceneObject(obj) + objectByPartId.remove + C2S(会话状态)
```

## 7. 性能基线与降级（M2 记录，M7 复测）

| 指标 | 采集方式 | 基线目标（M2） |
|---|---|---|
| N 个部件场景静态帧耗时 | N = 10 / 50 / 100，`useCacheBuffer(true/false)` 对比 | 记录实测值，不虚报目标；作为 M7 回归基准 |
| 单部件拖拽更新耗时 | `onPartTransformEdited` 回调耗时（ns 汇总 1000 次） | ≤ 0.1 ms/次（纯状态更新，不含渲染） |
| 拖拽帧渲染耗时 | 与静态场景对比增量 | 记录实测 |
| 网格重烘耗时 | 单部件 `PartMeshBaker.bake`（顶点数 8 / 64 / 256） | 记录 |
| 场景树重建次数 | 计数器（验收要求拖拽期间为 0） | **必须为 0** |

降级机制（`GloryClientConfig`，ModConfig.Type.CLIENT）：
- `previewQuality = HIGH | MEDIUM | LOW`：LOW 时关 `useCacheBuffer` 并跳过 gizmo 的 `syncCompile`/精化；HIGH 全开；
- `maxEditableParts`（超过后编辑器进入“只读+轻量列表”模式 / 虚拟化 `TreeList`）；
- `dragThrottleMs`（C2S 节流，默认 50ms）。
- ⚠ 3D 预览分辨率降级：若 LDLib2 `Scene` 没有暴露 render target 缩放开关，则 M2 先通过 `previewQuality` 实现“缓存/绘制频率”级降级，分辨率缩放列为待验证项（不假设存在 `setRenderScale` 之类方法）。

## 8. 已核对 API 清单（2.2.52）

| 类 | 用到的成员（javap 输出） |
|---|---|
| `...editor.ui.sceneeditor.SceneEditor` | `scene`, `topBar`, `gizmoBar`, `screenTips`, `setTransformGizmoTarget(ITransform[, Runnable])`, `getMouseRay()`, `project(Vector3f)`, `unProject(int,int)`, `getTransformGizmo()`, `setTransformGizmoMode`, `addSceneObjectInternal/removeSceneObjectInternal`（`IScene` 默认方法对外） |
| `...gui.ui.elements.Scene` | `createScene(Level[, boolean, Size])`, `setTickWorld(boolean)`, `useCacheBuffer(boolean)`, `syncCompile(boolean)`, `needCompileCache()`, `setCameraYawAndPitch(float,float)`, `setZoom(float)` |
| `...sceneobject.ISceneRendering` | `preDraw(float)`, `postDraw(float)`, `draw(PoseStack, MultiBufferSource, float)`, `drawInternal(PoseStack, MultiBufferSource, float)` |
| `...sceneobject.ISceneObject` | `transform()`, `setTransform(Transform)`, `getScene()`, `setScene(IScene)`, `setSceneInternal(IScene)`, `onTransformChanged()`, `updateTick()`, `updateFrame(float)`, `awake()`, `destroy()` |
| `...sceneobject.SceneObject` | 构造 `SceneObject()` / `SceneObject(Transform)`；`final setSceneInternal` |
| `...sceneobject.utils.TransformGizmo` | `setTargetTransform(ITransform)`, `getTargetTransform()`, `setMode(Mode)`, `setOnTransformChanged(Runnable)`, `setOnDragStart(Runnable)`, `setOnDragEnd(Consumer<Boolean>)`, `isDragging()` |
| `...math.ITransform` | `localPosition/localRotation/localScale`、`position/rotation` 的 getter+setter（JOML 类型） |
| `...gui.factory.BlockUIMenuType` | `openUI(ServerPlayer, BlockPos)`, 内部 `BlockUI` / `BlockUIHolder` |
| `...gui.factory.IContainerUIHolder` | `createUI(Player)`, `isStillValid(Player)` |
| `...gui.holder.ModularUIContainerMenu/Screen` | 由 LDLib2 `LDMenuTypes.BLOCK_UI` 工厂/客户端注册使用 |
| `...gui.sync.bindings.impl.DataBindingBuilder` | `create(Supplier, Consumer)`, `intVal/bool/floatVal/...`, `itemStack(...)`, `build()` |

> ⚠ 待 M2 实测确认的 2 个细节（不影响设计）：`drawInternal` 中 `packedLight` 的取法（用场景全亮常量 vs `RenderSystem` 状态）；`Scene` 是否存在 render target 缩放以做分辨率降级。

---

## 9. M2 落地记录（实现时确认的事实与临时取舍）

1. **createUI 在两端各调一次**（不是服务端构建后整体序列化下发）：`ModularUIContainerMenu` 构造器调用 `IContainerUIHolder#createUI(player)`；客户端由 `BlockUIMenuType.create(...)`（MenuType 工厂）构造菜单时再次调用。因此：`WorkbenchUI.create` 公共骨架在两端都跑；客户端分支委托 `ClientWorkbenchUI`（独立类，仅 `level.isClientSide()` 时加载，服务端不会碰 SceneEditor 相关类）。
2. **客户端数据来源**：`WeaponWorkbenchBlockEntity` 重写 `getUpdateTag/getUpdatePacket`（`ClientboundBlockEntityDataPacket.create(this)`），`setSession` 里 `level.sendBlockUpdated(..., Block.UPDATE_ALL)`；客户端 BE 因此持有同一份 `WorkbenchSession`，UI 构建时直接读取。
3. **写操作走 C2S**：`C2SUpdatePartTransformPayload(partId, TransformData)`，服务端校验链：`ModularUIContainerMenu` → `uiHolder instanceof BlockUIMenuType.BlockUIHolder` → `holder.pos` 处 BE → `isStillValid` → 令牌桶限速（`RateLimiter`，`network.maxRequestsPerSecond`）→ `TransformData.isValid` → 更新会话并回同步。
4. **Gizmo 拖拽**：`editor.setTransformGizmoTarget(obj.transform(), cb)`；回调只改 Inspector 文本 + 节流 100ms 发 C2S；`editor.getTransformGizmo().setOnDragEnd(...)` 补发最终值。场景树不重建，`PartSceneObject` 仅创建一次。
5. **M2 临时简化（M3 替换）**：
   - 部件树用 `Button` 列表替代 `TreeList`；
   - 标准方块部件用模板 `defaultCubeSize` 画立方体（`PartSceneObject` 直接 6 面 quad，`RenderType.entityCutoutNoCull` + 材质贴图/原版铁块兜底）；尚未接 `BakedPartMesh`（网格/材质/UV 分离）与 blueprint mesh；
   - 打开空工作台时服务端放一个演示部件 `blade`（`WorkbenchSession.withDemoPart()`），M3 由蓝图导入/新建部件替代。
6. **Anchor**：场景对象位置 = 玩家位置 + 部件 transform 偏移（与 LDLib2 `TestSceneEditor` 示例一致），`editor.scene.setCenter(anchor)`；`TransformData` 存的是相对 anchor 的偏移。

### 9.1 首次实机反馈修正：视口空白

实机截图显示 UI/部件树/Inspector/Gizmo 工具栏正常，但 3D 视口看不到部件。日志无异常。原因：`Scene.createScene` 的 `center` 默认 `(0,0,0)`、`zoom` 默认 `5.0`（相机距离），而演示刀身 `defaultCubeSize` 仅 0.08×0.9×0.02 格、且未 `setRenderedCore` 时没有世界参照，1 格以内的薄片在灰底上不可见。修正：
- `editor.scene.setZoom(1.6f)`（拉近相机）后再 `setCenter(anchor)`；
- `editor.scene.setRenderedCore(anchor 周围 3x3x3 方块)`（与 `TestSceneEditor` 一致，提供世界参照并确保世界渲染管线工作）；
- 示例模板 `standard_blade.defaultCubeSize` 改为 `[0.16, 0.9, 0.06]`；
- `PartSceneObject.drawInternal` 首次调用打一条 INFO 日志（`PartSceneObject[blade] first draw ...`），用来区分“没进绘制回调”与“画了但看不见”；稳定后可删。
