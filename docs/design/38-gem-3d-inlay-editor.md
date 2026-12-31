# 38 宝石镶嵌：类型配置 3D 宝石模型 + 表面自由放置（与铭文同流程）


> **修订（docs/40）**：宝石模型库扩展为 12 种常见切工（低面数）+自定义形状选择；紫水晶=oval、石英=cushion、回响碎片=round 并改用自制切面贴图；玩家可在编辑页切换形状并保存。

> **修订（docs/39）**：模型改为平底封口贴合表面并加入平滑法线与安全 UV 窗口修缝隙；宝石/铭文新增大小倍率；精修页宝石入口移到「切换宝石光效」上方，宝石区只显示已镶嵌信息。
日期：2026-12-28

## 背景

旧版宝石是「5×5 贴纸格 + 单面贴图」（`CraftScreen.gemSticker`、`PartMeshRenderer.stickers` 的 `decal`），
与 docs/34~37 的铭文编辑体验不一致，且只能平面贴图。本次在铭文功能基础上重做宝石镶嵌：
**保留铭文编辑页的整体流程、界面交互与校验逻辑，去掉 16×16 纹样绘制步骤**，改为选择宝石类型后在目标表面
自定义放置 3D 宝石模型，并可调整位置贴合镶嵌区域；宝石的模型、纹理与放置位置全部持久化。

## 1. 宝石 3D 模型与外观配置

- 新增 `geometry/GemModels`（纯几何，可单测）：内置 5 种低面数 3D 模型，本地坐标底面 z=0（贴合表面），+z 沿面法线朝外，底面半径 1：
  - `hemisphere12`：十二边半球体（4 层环带 + 顶点，48 个四边形/三角形），**钻石默认**；
  - `prism6`：六边棱柱（直腰 + 收顶 + 平顶），绿宝石默认；
  - `octahedron`：上下双锥八面体，紫水晶/石英默认；
  - `sphere12`：十二边球冠，青金石默认；
  - `shard`：细长双锥棱晶碎片，回响碎片默认。
- UV 采用俯视平面投影并收在 `[0.15, 0.85]`，保证采样到物品贴图中央的不透明宝石区域；顶点色 = 类型配置的染色（`tint`）。
- 新增 `part/GemStyle` + `part/GemStyleCatalog`：按宝石类型配置 `model / tint / scale / texture`，TOML `[refine] gemStyles`：
  `minecraft:diamond=model:hemisphere12,tint:0xFF64B5F6,scale:0.20,texture:minecraft:textures/item/diamond.png`
  （6 种默认宝石均有默认配置；未写 texture 回落 `同命名空间:textures/item/<path>.png`；未知宝石回落半球体 + 白色染色。）
- `scale` = 宝石底面半径占目标面短边的比例，并限制在 0.03~0.80。

## 2. 表面放置与贴合（`geometry/GemPlacement` + `FaceBasis`）

- 按目标面构建右手正交基 `(ex, ey=n×ex, n)`（`FaceBasis`，与 `RuneWrap` 同一套面参数化）。
- 底面中心由面内归一化 `(u,v)` 经面顶点双线性插值得到，并在面内包围盒中**钳制**到 `[min+R, max-R]`，
  保证整颗宝石（半径 R）落在选中面内；拖到边缘也不会越出或绕到相邻面。
- 每个模型顶点从宝石本地 `(gx,gy,gz)` 映射为 `origin + ex*(ax+gx·R) + ey*(ay+gy·R) + n*(gz·R+0.0008)`，
  法线随面基变换；底面微微抬离表面 0.0008 防 z-fighting，宝石实体向外凸起。
- 渲染在 `PartMeshRenderer.gemLayer`：纹理 `entityCutoutNoCull(texture)`，顶点色取类型染色，`Finish.sparkle` 开启时
  走 `ItemRenderer.getFoilBufferDirect` + 满亮（与原宝石微光一致）。旧版 `face<0` 的存档宝石仍按原 5×5 贴纸 `decal` 渲染兼容。
  `PartSceneObject`（工作台预览）、`WeaponBlueprintRenderer`（成品武器/物品渲染）和 `CraftScreen` 预览统一调用。

## 3. 持久化（`part/GemInlay`）

`GemInlay` 扩展为：

| 字段 | 说明 |
|---|---|
| `itemId` / `label` / `attributes` | 宝石类型、显示名、属性加成（原有） |
| `point` | 旧版 5×5 贴纸格（兼容保留） |
| `model` | 镶嵌时从该类型外观配置解析并保存的模型名（如 `hemisphere12`） |
| `texture` | 保存的贴图资源路径（如 `minecraft:textures/item/diamond.png`） |
| `face` | 目标面下标（`-1` = 旧版贴纸数据） |
| `u` / `v` | 面内归一化放置位置（0..1） |

Codec 全部为 optional 字段：旧存档缺省 `face=-1, model="", texture="", u=v=0.5`，通过 `legacySticker()/faceIndex()/placeU()/placeV()` 兼容旧贴纸渲染；
新镶嵌写入 `face/u/v` 并通过 `face()` 直接渲染 3D 模型。3 参数构造（直接精修加宝石）默认取类型预设模型/纹理并放在第 1 面中心。

## 4. 流程、界面与校验（与铭文一致）

- **入口不变**：精修页选中部件 → 宝石列表点「镶嵌」→ `CraftScreen.open("gem", part, gemId)`；`CraftScreen` 打开后进入新的 `gemEditor`（460×306 铜金主题，与符文刻印同尺寸）。
- **编辑页**（无绘制步骤）：
  - 左：`选择宝石` 列表（图标 + 中文名 + 持有数量，高亮当前选择，点击切换 `item`）；
  - 中：150×150 三维预览，实时显示候选 3D 宝石（替换/追加当前槽位）+ 原有铭文；**左键拖动放置、滚轮缩放预览、右键拖动旋转**（键位同 docs/37）；
  - 右：选中宝石名、`模型 <中文名>`、`纹理 <文件名>`、属性、持有数/消耗、槽位按钮（`槽 n/N · 新增/替换`）、`切换面 n/N` 按钮；
  - 底：难度、开始挑战、保底跳过、钻石×1·0.85、下界之星×1·1.10（与铭文页完全一致）。
- **校验**：
  - 客户端 `begin`：未选宝石→「请先选择宝石」；持有为 0→「宝石数量不足」；空纹饰的拦截不适用于宝石。
  - 服务端 `CraftServer.start`：目标面与 `u/v` 必须合法（否则「宝石位置无效」，与铭文「纹饰位置无效」对应）；宝石必须在有效目录；
    槽位 `0..gems.size()` 且 `< slots(part)`，替换已有槽需 `R.replaceGem`；`gem(t)` 校验并计入消耗（保证/专家/大师与试炼一致）。
  - 宝石试炼 `Trial` 与铭文共用迷宫规则（`kind="gem"`：`maze()`、方向键/WASD、偏移计数、镶口点亮、`quality` 同公式）；
    `CraftScreen.game` 显示「依次经过金色镶口 · 偏移 n」「n / m 镶口」。
  - `CraftServer.apply`：按 `t.item` 解析 `GemStyleCatalog` 写入 `model/texture`，以 `t.face/t.u/t.v` 生成 `GemInlay`，
    沿用槽位替换/返还（`destroyOld`）与宝石微光默认开关；`Key` 试炼完成时先 `gem(t)` 计入消耗再 `apply`。

## 5. 测试与验证

- 单测新增：`GemModelsTest`（十二边半球体 48 面、12 方位、法线单位、UV 落在贴图内区、全模型有效）、
  `GemPlacementTest`（贴合面外/面内钳制/不同面朝向）、`GemStyleCatalogTest`（钻石默认=蓝色半球体+钻石纹理、配置覆盖、非法回落）、
  `GemInlayTest`（新字段编解码往返、旧 point 存档兼容映射、3 参数默认）。
- 实机冒烟（「新的世界」副本）：打开宝石编辑页→拖动放置（面/位置变化）→滚轮缩放+右键旋转不改放置→切换面→
  开始挑战进入宝石迷宫（0/4 镶口）→重置回编辑页→放置到 -Z 面并保底镶嵌成功，服务端结果与保存的
  `itemId=diamond, model=hemisphere12, texture=minecraft:textures/item/diamond.png, face=1, u=0.58, v=0.66` 一致；
  精修页预览与成品渲染均正确显示蓝色十二边半球体宝石，状态栏显示「加工完成 · 品质 0.20」。
