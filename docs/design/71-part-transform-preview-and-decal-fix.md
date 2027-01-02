# 部件变换烘焙与工艺预览一致性修复（docs/71）

日期：2027-01-02

## 1. 问题现象

- 铭文 / 宝石 / 打磨（修瑕疵）/ 改形 的 3D 预览里的部件，和成品武器里的实际部件形状不一致；
- 铭文纹饰在成品部件上被拉扁/拉长（变形），宝石也会被拉成椭圆；
- 以上在所有带 3D 预览的编辑页都存在。

## 2. 根因

蓝图里每个部件都带 `TransformData`（位置、旋转四元数、三轴缩放 `sx/sy/sz`），编辑器变换面板和形态关键帧都允许非均匀缩放（例如只拉长握柄、压扁刀身）。

- **成品实际渲染**（`WeaponBlueprintRenderer.drawParts`）用 `toMatrix(tf) = T·R·S` 绘制网格，网格被缩放拉伸；而铭文 `RuneWrap`、宝石 `GemPlacement`、瑕疵 `blemishSpotsLayer` 都是按**网格局部面基**（`FaceBasis`）构建贴花/模型的。贴花在局部空间是正方形/正圆，却被父级位姿矩阵的 `S` 再次拉伸 → **铭文/宝石变形**。
- **工艺界面 3D 预览**（`CraftScreen.renderPreview`）直接绘制 `PartSceneObject` 的原始网格 `meshData`，只按网格包围盒居中，**完全没有应用部件的变换（尤其是缩放）** → 预览看到的是「未缩放的裸网格」，与实际部件不是同一个形状；拾取、瑕疵定位、图层也全在未缩放空间里，进一步放大偏差。
- **编辑器场景**（`PartSceneObject.drawInternal`）同样把部件 `localScale` 挂在场景位姿上，铭文/宝石在其中也会变形。

## 3. 修复

新增 `geometry/PartRenderSpace`（纯几何工具，无渲染依赖）：

- `scaleMesh(raw, sx, sy, sz)`：把三轴缩放烘焙进顶点（绕原点），拓扑 / 面索引 / UV / 内嵌贴图原样保留；
- `bakeDisplay(raw, tf)`：把完整线性变换（先四元数旋转、再三轴缩放；平移忽略）烘焙进顶点；
- `scaleRenderMesh` / `displayMesh`：返回 `RenderMesh(data, baked)`（含按新顶点重烘焙的法线）；单位变换直接返回原网格。

三处统一接入：

1. **实际渲染 `WeaponBlueprintRenderer.drawParts`**：位姿只用 `rigidMatrix(tf)`（平移 + 旋转），部件缩放不为 1 时从 `CachedMesh.scaledMesh(sx,sy,sz)` 取烘焙网格（LRU 8 组按缩放缓存，重烘焙法线），基础网格与 sticker/gem/rune/gloss 图层全部使用同一份已缩放网格。基础网格的最终世界形状与旧 `T·R·S` 完全一致，但贴花不再被非均匀缩放拉伸。手持、GUI 图标、入鞘挂腰、双持左手、形态切换插值全部走 `drawParts`，一处修复全局生效。
2. **工艺界面 3D 预览 `CraftScreen` / `CraftPartPreview`**：
   - `CraftPartPreview` 新增 `displayMesh/displayBaked`（原始 `mesh/baked` 保留给改形、体积、攻击距离估算）；
   - `ClientWorkbenchUI.craftPartPreview` 调 `craftPartRenderTransform(partId)` 求部件在成品里的**有效显示变换**（与 `WeaponBlueprintRenderer.targetTransforms` 同口径：位置/旋转取当前形态目标，非魔法部件缩放锁定形态 0 基础缩放、魔法部件取当前形态目标缩放），再用 `PartRenderSpace.displayMesh` 烘焙旋转+缩放；
   - `renderPreview`、`pickOnPreview`、`alignPreviewToFace`、`cycleFace/setFace`、瑕疵投影 `spotScreenPos/worldToScreen/ensureFoam`、面数统计全部改用显示网格；改形页 `reshapedPreview` 的显示网格同样按部件变换烘焙（原始改形网格仍用于服务端请求与体积/攻击距离估算）。
3. **编辑器场景 `PartSceneObject.drawInternal`**：当场景对象带非均匀 `localScale` 时，按 `(sx,sy,sz)` 烘焙临时缩放网格（`ensureScaledMesh` 按网格引用+缩放缓存），绘制前 `poseStack.scale(1/sx,1/sy,1/sz)` 抵消位姿里的局部缩放，再画缩放网格与图层；线框 / 顶点手柄 / 面高亮仍用原始网格与原始位姿。由此编辑器场景里的铭文/宝石也不再变形，且与成品实际渲染一致。

## 4. 验证

- 新增 `PartRenderSpaceTest` 5 项：缩放烘焙保持拓扑/UV/贴图、旋转后缩放顺序、非法变换回退、**非均匀缩放部件上铭文保持正方形**（旧位姿缩放会把 0.22×0.22 拉成 0.44×0.22，烘焙后 0.36×0.36 正方形）、预览显示网格尺寸与忽略平移。
- 全量单测 **399/399 通过**。
- `python tools/es_verify.py`：**15/15 PASS**（ES 5 步 + 刀鞘 Socket 一致性 6 项；已删除拔刀动作示范后的回归）。

## 5. 同时移除

- 删除 `client/es/EsKatanaAnim`、`client/es/SheathDrawAnimEvents`、`EsKatanaAnimTest`、`docs/design/70-katana-draw-animation-demo.md`；
- `EsVerifyRunner` 移除第 7 组（拔刀动作示范），`tools/es_verify.py` 说明同步更新；ES 验证恢复为 5 步 + Socket 一致性组。

## 6. 追加（2027-01-02 17:40）：EntityStudio 玩家模型下挂载点跟随骨架（侧移偏移修复）

**现象**：启用 EntityStudio（`es:player` 等 body 挂载）后侧着走，腰间刀鞘挂载点偏移。

**根因**：ES 的 body 挂载会取消原版玩家模型并用自己的骨架渲染；`es:player` 的待机/行走/侧移（`walk_left`/`walk_right` 等）会动画驱动 `hips`/`spine`/`chest` 骨骼（侧移时骨盆平移约 4cm、偏航约 16°，胸椎反向补偿），而 `StowedWeaponRenderer` 仍在 `RenderPlayerEvent.Post` 里用原版 `PlayerModel.body` 的姿态计算挂点——原版模型已不被 ES 驱动，刀鞘便停留在原地，看起来从角色腰部偏移出去。

**修复**：新增 `client/render/EsStowedAttachment`（只在 `ModList.isLoaded("es")` 时加载，无 ES 不触碰 ES 类）：
- 在 `StowedWeaponRenderer.onRenderPlayerPost` 中，若玩家实现了 `IESEntity` 且存在 `body` 挂载实例（`studio.esInstance(ESMount.BODY)`），把 poseStack 按 ES 挂载同样的前缀进入 ES 骨架树空间：`esLocalOrientation(partial)`（身体朝向）→ `MODEL_HALF_TURN`（模型半转）→ `instance.hostScale()`；
- 取骨骼对象（腰挂 `waist_left/waist_right` 用 `hips`；背挂 `back` 用 `chest`；缺骨骼时按 `hips→spine→chest` 回退），计算「绑定到该骨骼的原版身体局部空间」：`bodyFrame = boneNow · bindWorld⁻¹ · B`，其中 `boneNow = bone.transform().localToWorld()`（含 ES 动画姿态，树空间），`bindWorld` 为沿 `ESObject.parent()` 父链累乘的参考局部 TRS，`B = T(0, 1.501×0.9375, 0) · S(-1,-1,1)` 为原版身体局部空间（+X 玩家左、+Y 下、-Z 前、原点在颈/肩枢轴）到 ES 树空间（+Y 上、面向 -Z）的基准映射，与原版 `scale(0.9375)·translate(0,-1.501,0)·scale(-1,-1,1)` 严格对应；
- 之后继续沿用原版锚点平移与 `renderStowed`，因此挂点偏移/编辑器预览无需区分模型；ES 动画驱动骨盆/胸椎运动时刀鞘随角色腰部/背部一起动。
- 未装 ES、未挂载 body、找不到骨骼或出现任何异常时自动回退原版 `PlayerModel.body` 路径，并只记录一次 warn 日志。

**验证**：
- `tools/es_verify.py` 新增第 4c3 步：ES 模型下入鞘并按住侧移键（`keyLeft`）抓取侧移帧 `04c_sheathed_strafe_left.png`，断言腰间整把带鞘渲染且 `StowedWeaponRenderer` 走的是 ES 骨骼绑定路径（`WeaponRenderProbe.esStowedAttached > 0`）；`WeaponRenderProbe` 快照新增 `esStowed=` 计数。全量自动步骤 **16/16 PASS**（5 步 + Socket 5 项 + 侧移 1 项）。
- 现有 `es:player` 待机/入鞘/出鞘正面截图可见刀鞘在 ES 角色左髋，不再漂移。
