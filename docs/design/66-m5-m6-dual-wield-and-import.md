# M5 双持形态 & M6 外部导入（docs/60 路线图）

> 状态：已实现（384 项单测通过）；未做实机冒烟。M5/M6 的后续手感/观感调整项见文末。

## M5 双持形态（主形态拆成右手组 / 左手组，不占副手物品）

### 数据

- 新增 `weapon/DualWield`（`offhandParts`、`offhandAnchorPartId`、`offhandPoseOffset`），随 `BlueprintFormRef.dual`（可选）与 `WeaponForm.dual`（可选）持久化/同步；旧 JSON/旧组件缺省 `Optional.empty()` = 单持。
- 校验：左手组非空、全部部件存在、是真子集（右手组非空）、左手锚点属于左手组；`BlueprintEdits.withFormDual` 与服务端 `set_form_dual` 同样拒绝非法组合；`BlueprintValidator` 新增错误码 `INVALID_DUAL`（中文映射「双持分组无效」）。
- 右手组 = 其余部件；右手锚点/握姿沿用蓝图既有 `handAnchorPartId` + `handPoseOffset`。左手握姿 `offhandPoseOffset` 语义与右手一致。
- 拓本（M1）与形态切换动画保存、主武器类型切换、导入净化等重建路径均保留 `dual`。

### 规则

- 生效条件：主手持有本武器 + 当前形态 `dual != null` + 副手为空（`DualWield.isActive`）。
- **攻击距离**：`WeaponReach` 新增排除集合重载；双持当前形态只按右手组模型长度计算，左手组即使锚点声明/距离更远也不参与；在锻造成型、形态切换、精修提交、编辑器预估同步接入。
- **攻速**：`FormRules.Params` 新增 `dualSpeedBonus`（默认 0.20，夹 `-1..4`）与 `dualSecondStrike`（默认 0.35，夹 `0..2`），TOML `[form] dualSpeedBonus / dualSecondStrike` 可调。生效态由新组件 `WEAPON_DUAL_ACTIVE` 标记；`DualWield.refreshActiveState` 在主手每 tick 刷新，状态变化时重刷 `ATTRIBUTE_MODIFIERS`（`WeaponToolComponents.applyAll` 内部统一按该标记叠加攻速加成；不修改 `WEAPON_STATS` 本体）。
- **副手追击**：主手命中后（`ModularWeaponItem.postHurtEnemy`）若双持生效且目标仍存活，追加一次 `攻击 × dualSecondStrike` 的玩家攻击伤害；同伤害源、不触发击退/横扫、不连锁；内部 4 tick 冷却；额外消耗 1 点耐久（创造模式不扣）。
- 非主形态仍受 90% 专精基准上限；双持可作为主形态或非主形态。tooltip 当前形态行追加「· 双持（副手空时生效）」。

### 渲染

- `WeaponBlueprintRenderer.renderByItem`：第三/第一人称右手上下文且双持生效时只画右手组（按右手锚点/握姿，缩放按右手组自身基础姿态计算）；GUI/展示框/副手等上下文照旧画整把。
- `WeaponBlueprintRenderer.renderDualLeftHand`：只画当前形态左手组，以 `offhandAnchorPartId` + `offhandPoseOffset` 对齐握点，缩放按左手组自身基础姿态；**不做镜像/复制**。
- 新增 `client/render/DualWieldRenderer`（`RenderPlayerEvent.Post`）：主手双持生效时在玩家左臂握持位置（复刻原版 `ItemInHandLayer` 的 `translateToHand(LEFT)` → 绕 X -90° → 绕 Y 180° → 左手偏移）绘制左手组，第三人称对自己与其他玩家生效。
- 刀鞘部件在手持/第一人称继续隐藏（M4 逻辑）；入鞘展示只在未手持时生效，与双持不冲突。

### 编辑器 UI

- 形态页每个形态行新增「双持」按钮（列表标签追加 `· 双持`）。
- 双持弹窗：逐部件「左手 / 右手」切换（保证两侧都非空）、「切换左手锚点」（只在左手组内循环）、左手握姿位置/旋转数值、应用/清除；通过 `set_form_dual` 写回蓝图。
- 预览：`previewForm` 在双持形态下把右手组留在原位、左手组按左手锚点 + 握姿偏移摆到左侧握持点（姿态偏移绕左手握点旋转），方便对照调整。

### 已知边界

- 第一人称左手组暂未绘制（右手组正常）；第三人称完整。按路线图先交付第三人称，第一人称待实机对照原版左手持姿后再调。
- 其他玩家的主手渲染在 `renderByItem` 中无法读取其副手是否为空：本地玩家按真实副手判定；其他玩家默认按双持只画右手组 + 事件补左手组（若其副手拿盾，会出现左手组缺失而非整把回退，待后续用自定义 RenderLayer 精化）。
- 双持数值（攻速 +0.20 / 追击 0.35）是初值，需实机打怪体感后调配置。

## M6 外部导入（OBJ + PNG → 部件网格，内嵌贴图随蓝图/成品同步）

### 数据扩展

- `PartMeshData`：
  - 上限：顶点 `512 → 2048`、面 `1024 → 2048`；
  - `MeshFace` 新增 `cornerUvs`（逐角 UV；null = 旧 `uvFace → rect+rot` 材料图集模式），旧 3 参构造兼容；
  - `MeshGroup` 新增 `texture`（内嵌贴图名，空 = 材料染色）与 `tintFromMaterial`（默认 true）；三种外观：材料 / 自带贴图 + 材料色调 / 仅自带贴图；
  - 新增 `textures: Map<String,String>`（名称 → base64 PNG），单张 ≤ 64KB、总量 ≤ 512KB，PNG 魔数校验；
  - 兼容旧 6 参构造。
- `MeshJson` 读写 `face.uv`（逐角 `[u,v]`）、根 `textures`、组 `texture/tintFromMaterial`；`isValid` 校验逐角 UV 与内嵌贴图；`normalizeActiveUv` 保留逐角 UV 与贴图。
- `BakedPartMesh`：有逐角 UV 时按其烘焙（四边形直接取四角；N 边形扇形三角化按对应角取），否则仍走旋转图集矩形。
- `WeaponMeshes.MAX_EMBED_BYTES`：`256KB → 512KB`（内嵌贴图随 mesh JSON 进入 `WEAPON_MESHES` 与蓝图，不需要额外同步通道）。
- 蓝图操作/库/快照 JSON 上限同步放宽到 1,000,000（`C2SBlueprintOpPayload`、`BlueprintService`；`PaperPlans.LIMIT` 900,000）。
- `PartMaterialResolver.resolveGroup`：材质组有内嵌贴图时 `ImportedTextures.resolveBase64` 取动态纹理；`tintFromMaterial=true` 乘材料色调，`false` 用白色；失败回退材料外观。

### 客户端动态纹理

- 新增 `client/render/ImportedTextures`：base64 → 原始 PNG 字节 sha1 → `glory_forge:dynamic/<sha1>`；首次使用时 `NativeImage.read` + `DynamicTexture` 注册进 `TextureManager`，静态缓存；资源重载后若纹理被注销，渲染前检查 `getTexture(loc, null)` 会重新注册。

### OBJ 导入器

- 新增 `geometry/ObjImporter`（纯 Java，客户端预检 + 服务端复跑）：
  - 解析 `v` / `vt` / `f`（`v`、`v/vt`、`v//vn`、`v/vt/vn`，支持负索引；`vt.v` 转为 `1-v`）；`g`/`o` → 材质组（缺省 `body`）；忽略 `vn/mtllib/usemtl` 等；
  - 「位置 + uv」焊接、去连续重复角/闭合重复、零面积面剔除、N 边形扇形三角化；
  - 归一：最长 AABB 边 = 目标长度（默认 0.6m，夹 0.05~2.0），包围盒中心移到原点；
  - 绕序：有向体积判定（近零时按面法线·质心），整体翻转使面朝外；
  - 有 `vt` → 逐角 UV；无 `vt` → 回退材料图集模式；
  - 可选 PNG：校验 PNG 魔数、≤64KB、≤256×256，写入 `textures["base"]`，材质组默认 `texture=base, tintFromMaterial=true`；
  - `fitPng`：超限 PNG 用 `ImageIO` 缩放到 ≤256px 且编码后 ≤64KB；`MAX_OBJ_CHARS=300,000`。

### 编辑入口

- 网格页新增「外部导入」：目标长度输入框（默认 0.6）+「导入模型」按钮。
- 弹窗扫描游戏目录 `glory_import/` 的 `.obj`（自动创建目录；列出前 12 个，同名 `.png` 标记 `[贴图]`），提供「刷新」与外观切换（「贴图+材料色」/「仅贴图」）。
- 客户端读取 OBJ/PNG → `fitPng` → `ObjImporter` 预检 → 发送 `import_mesh`（部件 id、OBJ 原文、PNG base64、目标长度、外观标志）；服务端 `BlueprintService.applyImportMesh` 复跑 `ObjImporter` 校验后 `BlueprintEdits.withPartMesh` 替换网格并按新体积重算预算。`import_mesh` 归入形状编辑，仅蓝图绘制台可用。

### 已知边界

- 仅支持 OBJ（+ 同名 PNG）；glTF/FBX 需自行转 OBJ。
- 导入网格若再使用「拉伸/细分边/用顶点建面」等拓扑编辑，新面不会有逐角 UV（沿用材料图集）；改形（M3 同拓扑）保留逐角 UV。UV 页的手动 `uv_set` 对逐角 UV 面不生效（渲染优先逐角 UV）。
- 内嵌 PNG 已受 64KB/256px 限制，无 mipmap 之外的压缩优化；极大模型接近 512KB 嵌入上限时 `WeaponMeshes.fromBlueprint` 会不挂载网格组件（现有行为）。蓝图为 2048 顶点 + 2048 面 + 贴图时 JSON 可能接近上限。
