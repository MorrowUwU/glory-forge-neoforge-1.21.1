# 打刀（刃鞘武器）与 DBE 动作软兼容（docs/67，2027-01-01）

> 用户拍板：**主动收刀（默认 R 键切换）、攻击自动拔刀**；其他按建议定：槽位 `blade/guard/grip/pommel/sheath`，核心槽 `blade + sheath`（`grip` 自动核心）；打刀不允许双持；第一版第三人称有 DBE 拔/收/攻击动作，第一人称只处理隐藏/显示手部武器。  
> 状态：已实现；385 项单测通过；本次未做实机冒烟（DBE 动作需在 DBE 编辑器内制作并安装 DBE 后实机验证）。

## 1. 新武器类型「打刀」与刀鞘收紧

- 新增 `data/glory_forge/glory/weapon_types/uchigatana.json`：`displayName=Uchigatana`，`slots=[blade,guard,grip,pommel,sheath]`，`coreSlots=[blade,sheath]`（`effectiveCoreSlots()` 再自动加 `grip`），行为沿用 `sword` / `sword_dig,sword_sweep`，基础加成 `attack 3.0 / attackSpeed -1.0`。
- `WeaponTypeDef.requiresSheath()`：`effectiveCoreSlots().contains("sheath")`。只有这类武器类型（目前仅打刀）允许刀鞘。
- 刀鞘对打刀是**必需且唯一的核心槽**：
  - `BlueprintEdits.createEmpty/createStarter`：必需槽位取 `effectiveCoreSlots()`，因此打刀要求 `blade/sheath/grip`；`slots` 含 `sheath` 时自动写入槽位模板表。
  - `isCoreSlotConflict` 已有逻辑自动保证 `sheath` 只能有一个部件。
- 收紧旧 M4 的“所有武器自动加 sheath 槽”：
  - `BlueprintEdits.createEmpty`、`setPrimaryWeaponType`（非刃鞘类型不再补 sheath）、`ClientWorkbenchUI` 的快捷槽位/槽位条/新建部件默认槽/可选槽列表均不再强制追加 `sheath`。
  - `addPart`、`copyPartTemplate` 对非刃鞘类型的 `sheath` 槽/模板直接拒绝（返回 `Optional.empty()`）。
  - 旧的普通剑蓝图若历史上带 sheath 部件仍可加载，但新建/新增不再开放。
- 语言键新增 `weapon_type.glory_forge.uchigatana`（打刀 / Uchigatana）。

## 2. 拔刀 / 收刀状态机

- 组件 `ModDataComponents.WEAPON_DRAWN`（`Boolean`，持久化+同步）：`true` 出鞘、`false` 入鞘；缺省视为出鞘。
- `weapon/SheathState`（纯规则 + 栈读取）：
  - `requiresSheath(ItemStack)`：含 `sheath` 部件且主类型 `requiresSheath()`；旧式「可选刀鞘」普通剑不走此状态。
  - `hideInHand(sheathWeapon, drawn)`：入鞘时手持上下文不绘制武器。
  - `stowedMode(sheathWeapon, drawn, mainHand)`：`FULL`（整把带鞘）/`SHEATH_ONLY`（仅空鞘）/`NONE`。
  - `stowedOrDefault(stack)`：打刀无 `WEAPON_STOWED` 时默认挂左腰（`SheathState.DEFAULT_STOWED`，即 `waist_left + IDENTITY`）。
- `weapon/SheathService`（服务端权威）：
  - `requestDrawn(player, drawn)` 校验主手刃鞘武器、切换状态并 `inventoryMenu.broadcastChanges()`。
  - **攻击自动拔刀**：`SheathEvents.onAttackEntity`（`AttackEntityEvent`）→ `ensureDrawnForAttack`；客户端 `ClientInputHandler.onInteractionKey` 在左键攻击（含挥空）时也立即发 C2S 请求；`ModularWeaponItem.postHurtEnemy` 命中兜底。
  - **主动收刀**：新按键 `ModKeyMappings.SHEATH_TOGGLE`（默认 `R`，可在控制设置改键）；`ClientInputHandler` 检测主手打刀后发送切换请求；`SheathService.requestDrawn` 执行。
  - 自动收刀：`ModularWeaponItem.inventoryTick` 中打刀离开主手（切快捷栏/放入背包）自动置为入鞘，避免背包/腰间出现“出鞘”状态。
  - 攻击动作：已出鞘命中时 `onWeaponHit` 触发动作为 `attack`；刚拔刀 8 tick 内不叠加 attack，避免同一击把拔刀动作顶掉。
- `WeaponFactory.create`：打刀成品写入 `WEAPON_DRAWN=true`；若蓝图无 `stowed` 则写入默认左腰入鞘姿态，保证入鞘/空鞘可见。
- tooltip：打刀显示「状态：出鞘/入鞘」与按键提示（左键攻击自动拔刀、R 收刀/拔刀）。

## 3. 三层视觉

| 状态 | 主手（第一/第三人称） | 腰间 `StowedWeaponRenderer` |
| --- | --- | --- |
| 打刀·出鞘 `drawn=true` | 只画刀身，排除鞘部件（含鞘子部件，按 `SheathRules.sheathPartIds`） | 只画空鞘（`renderStowed(..., sheathOnly=true)`，位置/缩放仍按整把武器包围盒计算） |
| 打刀·入鞘 `drawn=false` | **不绘制**（`WeaponBlueprintRenderer.renderByItem` 手持上下文直接 return） | 整把带鞘武器（`FULL`） |
| 打刀·背包/非主手 | — | 整把带鞘武器（`FULL`） |
| 旧式可选刀鞘武器（普通剑） | 沿用 M4：手持画刀身不含鞘 | 沿用 M4：主手有该武器时不挂腰；背包中若配置了 `stowed` 则挂腰 |
| GUI/物品栏 | 含鞘全貌（不变） | — |

- `StowedWeaponRenderer` 改为返回 `StowedView(stack, sheathOnly)`：主手打刀按 `SheathState.stowedMode` 决定 `FULL` / `SHEATH_ONLY`；副手/快捷栏/背包按 `FULL`。
- `WeaponBlueprintRenderer.renderStowed` 增加 `sheathOnly` 重载（旧签名保留，默认 `false`）。
- 第一版不单独绘制第一人称的“腰间刀鞘”；第一人称入鞘时就是空手隐藏，出鞘时手部正常显示刀身。

## 4. DBE（星火引擎）动作软兼容

- 不产生编译期依赖：`client/render/DbeAnimClient` 仅在 `ModList.isLoaded("dbe")` 为 true 时通过反射调用：
  - `cn.dbe.action.runtime.playback.NativeSkillPlayback.INSTANCE.ensure(entity)` 取 `GraphAnimationController`；
  - `cn.dbe.action.runtime.playback.ActionSlotPlaybackRequests.submit(controller, actionId, packId, slotId)` 提交动作；`getAccepted()/getFailureReason()` 仅用于首条失败日志。
- 服务端 `SheathService.playAction`：根据配置动作 id 发送 `S2CPlayDbeAnimPayload(entityId, actionId, packId, slotId)` 给追踪该玩家的所有客户端（含自己）；客户端 `DbeAnimClient.play` 为对应实体提交动作。未安装 DBE / 动作未制作 / 未接受时静默跳过（首次失败 info/warn 日志），不影响拔刀状态与渲染。
- 服务端配置 `config/glory_forge-server.toml` 新增 `[dbe]`：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `enabled` | `true` | 是否启用 DBE 动作软兼容 |
| `packId` | `default` | DBE 动作包 id |
| `slotId` | `__dbe_native_skill` | DBE 动作槽位 id（`NativeSkillPlayback.SLOT`） |
| `drawAction` | `katana_draw` | 拔刀动作 id |
| `sheatheAction` | `katana_sheathe` | 收刀动作 id |
| `attackAction` | `katana_attack` | 攻击动作 id |

- 使用方式：在 DBE 编辑器制作拔刀/收刀/攻击三个动作（默认建议同名 `katana_draw`/`katana_sheathe`/`katana_attack`，放在 `default` 包），把 DBE jar 与 KotlinForForge 放入 `mods/`；如动作 id 不同，修改上述配置即可。伤害/属性/攻击距离仍由本模组 `ModularWeaponItem` 结算，DBE 只驱动身体/手臂动画。

## 5. 单测与已知边界

- `SheathTest` 更新：普通剑不再自动获得 sheath 槽模板；新增 `uchigatanaSheathIsCoreUniqueAndRestrictedToKatana`（打刀必需槽含 blade/sheath/grip、普通剑拒绝添加鞘、打刀鞘唯一核心槽、拔出状态纯规则）。
- `MaterialMiningAndAreaTest`：随包武器类型数量 10→11，校验 `uchigatana` 声明 sheath 核心槽、普通剑不要求。
- 已知边界：
  - DBE 动作资源（动画/骨骼/状态图）需由玩家在 DBE 编辑器内制作，本模组不内置；未制作/未安装 DBE 时只有本模组的隐藏/显示与腰间鞘表现。
  - 第一人称未绘制腰间鞘/完整拔刀手部动画（按拍板为隐藏/显示手部武器）。
  - 打刀双持未单独禁止，但按建议第一版未针对双持做鞘/动作适配（双持生效时左手组渲染与 DBE 动作可能冲突）。
  - 旧式普通剑蓝图历史上残留的 sheath 部件不会自动移除；新建/加部件已拒绝。

## 6. 修订（2027-01-01 晚）：实际模型变粗、人形参考不显示、入鞘抬手、品质提示

- **实际武器比蓝图变粗（真实 bug，已修）**：`WeaponBlueprintRenderer` 的锚点对齐逆矩阵原先直接用包含缩放的 `toMatrix(anchorTf).invert()`，并用于 `baseAnchorInv` 与 renderStowed/renderDualLeftHand。握持锚点部件（默认 grip）在蓝图里被非均匀缩放（如只拉长握柄 Y）时，全局逆变换会把整把武器压扁/拉伸，再乘 `uniformScale` 归一后 X/Z 相对变粗。现改为 `rigidMatrix(tf)`（仅平移+旋转、忽略锚点缩放）取逆，各部件仍保留自身 `TransformData` 缩放；手持、腰间、双持左手三者统一修复。
- **入鞘人形参考不显示（已修）**：`createBodyGuide` 构造参考方块时 `PartState.templateId=null`，`PartSceneObject.refresh → resolveCubeSize → GloryData.partTemplate(null)` 在不可变 `Map.of()` 上 `get(null)` 抛 NPE，被 `ensureStowedBodyGuide` 的 `catch (Throwable ignored)` 吞掉导致躯干/腿两方块始终为 null。修复：`GloryData.partTemplate` 对 null id 返回 null；参考方块改用真实模板 `glory_forge:standard_sheath`；异常改为输出 warn 日志；`PartSceneObject` 纯色半透明预览（alpha<255）改用 `translucent` 渲染层。
- **人形参考上微调入鞘姿态（新）**：开启「预览入鞘状态」后，`updateGizmoTarget` 把 3D 操纵器绑到 `stowedGizmoTransform`（挂在人体参考腰/背挂点的刚体，只允许平移/旋转、缩放恒 1）；拖动即实时反解 `stowed.transform`（位置：`px=wx-anchor.x`、`py=1.55-(wy-anchor.y)`、`pz=wz-anchor.z`；旋转 `q=R_x(180°)·qPose·R_z(180°)`），同步刷新预览、上方数值字段并节流 `set_stowed`（120ms），拖动结束补发最终值并提示「入鞘姿态已更新」。未设置 `stowed` 时预览默认左腰，首次拖动即创建挂点。预览开启时退出「调整手持姿势」模式；`形态` 标签页仅蓝图绘制台（stationMode=0）可见。
- **入鞘时手部仍抬起（已修）**：  
  - 第三人称：`WeaponClientExtensions.getArmPose` 对入鞘打刀返回 `HumanoidModel.ArmPose.EMPTY`（不再使用持物抬手姿态），出鞘恢复默认；  
  - 第一人称：新增 `SheathRenderEvents` 监听 `RenderHandEvent`，入鞘主手直接取消（隐藏手持抬手手臂；副手不受影响）。
- **品质 0.7 与「品级不足」提示**：该提示来自 `docs/54-E` 材料品级规则——部件网格复杂度决定所需材料品级（c=1~2→1品，3~4→2品，5~6→3品，7~8→4品），每缺 1 品品质与完整度上限 ×0.85。截图 `part_2` 握柄需 3 品但用 1 品橡木原木 → 缺 2 品上限 ×0.70，`AssemblyService.forge` 把锤击品质（下界之星可达 1.0）压到 0.70 并同步下调该部件完整度上限；提示是**非阻塞警告**，所以仍可正常组装。本次修正显示不一致：  
  - `CraftServer.show` 增发「品级上限：实际最高品质 0.70」并缩短品级不足行；`CraftScreen` 锻造弹窗换行显示两行红字，且「普通/保底/钻石/下界之星」按钮按实际品级上限显示折后品质（例如 `下界之星 ×1 · 0.70`）；  
  - `CraftServer.apply` 重开精修界面的「锻造成型 · 品质 X」改为从台面成品 `WEAPON_STATS` 读取实际品质，不再显示打折前的原始锤击品质。规则本身保留：要拿到 1.0 需将 `part_2` 换成 3 品及以上材料（金/末地石等）或降低其网格复杂度。

## 7. 修订（2027-01-01 23:50）：材料品级不足不再影响全局品质

- 用户反馈「单部件不应该影响整体品质」：`AssemblyService.forge` 不再执行 `quality = min(quality, gradeFactor)`；锤击/试炼得到的整把武器品质保持原值（包括追加锤超过 1.0）。
- 品级门槛仍保留但只作用于自身部件：`MaterialGradeRules.applyIntegrity` 把品级不足部件的 `Finish.integrity` 上限压到该部件 factor（缺 1/2/3/4 品 ×0.85/0.70/0.55/0.50），只降低该部件自身完整度→其属性贡献（`PartState.power`）与耐久，不牵连其它部件和整体品质。
- 提示同步调整：`CraftServer.show` 品级不足行改为「该部件完整度上限 −X%」，去掉「品级上限：实际最高品质」行；`CraftScreen` 锻造弹窗不再折减按钮上的品质上限（恢复为难度/道具原始品质）；`MaterialGradeRules.penaltyDetail` 文案改为「该部件完整度上限 −」。
- 规则文档 `docs/57` E 项前述「品质上限打折」以本节为准：品质不打折，仅部件完整度上限打折。

## 8. 修订（2027-01-02 00:20）：入鞘显示位置偏移修复

用户反馈编辑器人形参考与游戏内腰间位置都有较大偏移。根因三处：
1. **`renderStowed` / `renderByItem` 缩放与居中顺序错误**：原 `root = T(-C) * S * anchorInv` 实际对包围盒中心产生 `(S-1)·C` 偏移（长武器/非居中锚点尤其明显，武器会沿自身轴线向上/偏移）。改为 `S * T(-C) * anchorInv`，包围盒真正居中于挂点中心。
2. **编辑器预览与游戏内变换不同构**：旧预览直接把蓝图原点放在挂点（未做锚点刚体对齐、包围盒居中、`1.05/跨度` 归一化），且 `stowedPreviewOffset` 未包含腰/背挂点偏移、z 未翻转。新增 `updateStowedPreviewMatrix` 生成与 `renderStowed` 完全同构的整组变换 G（锚点刚体对齐 → 包围盒居中 → 归一 → stowed 姿态 → 翻转 Y + 挂点偏移 + 颈部基准 1.55），再分解为各部件 position/rotation/scale，预览与游戏内一致。
3. **拖拽操纵器反解公式遗漏挂点偏移**：此前 `onStowedGizmoChanged` 直接 `px=wx`、`py=1.55-wy`、`pz=wz`，未扣左/右腰/背偏移，首次拖动就会把挂点偏移写进 `stowed.transform`（导致保存的姿态逐渐飘走）。现按 `px=rx-ax`、`py=1.55-ay-ry`、`pz=-az-rz` 反解，并同步修正 `stowedPreviewOffset` 的 z 翻转与挂点偏移。
4. `StowedWeaponRenderer` 补上 `PlayerRenderer.scale` 的 0.9375 玩家模型缩放，与人体参考比例一致。

已保存坏姿态的旧蓝图：在「入鞘展示」点「清除入鞘」（打刀会回退默认左腰），保存后重新组装/刷新成品即可。

## 9. 修订（2027-01-02 00:33）：入鞘预览旋转导致部件断开

- 根因：预览整组矩阵 G 含均匀缩放（`1.05/跨度`），`applyTransform` 用 `Matrix4f.getNormalizedRotation()` 分解部件旋转；JOML 的 `getNormalizedRotation/setFromNormalized` **不会去除缩放**，带缩放时得到错误四元数。部件位置用完整 G 变换（正确），但网格朝向用错误四元数各自绕自身原点旋转 → 拖动旋转时部件彼此错开/断开。
- 修复：`updateStowedPreviewMatrix` 中先按 3x3 列长求出缩放 `scl`，用 `new Matrix4f(g).scale(1/scl)` 还原纯旋转矩阵，再 `getUnnormalizedRotation().normalize()` 缓存 `stowedPreviewRotationQuat` 与 `stowedPreviewScale`；`applyTransform` 直接使用缓存值。已用 JOML 数值测试验证分解后与 `G * partMatrix` 误差 < 1e-7。

## 10. 修订（2027-01-02 00:40）：入鞘预览隐藏皮肤手臂 + 人形正面标识

- 开启「预览入鞘状态」时自动隐藏编辑器里的皮肤手臂参考（`syncHandArmVisibility` 增加 `!stowedPreviewActive()`），避免持物手臂与挂腰预览重叠；关闭预览后恢复「皮肤手臂预览」开关原状态（toggle 时立即同步显示/隐藏，并刷新 Gizmo 目标）。
- 人形参考改为 5 块：腿、躯干、头 + **正面标识**——头部前侧亮金色面罩条与胸口前侧亮金色胸徽（预览世界 +Z 为正面；身体局部 -Z 向前经翻转 Y 映射到 +Z），半透明蓝灰身体 + 高亮金色正面，一眼可辨玩家朝向；`isStowedGuide` 统一排除参考方块不参与武器入鞘变换与军标/选择，`removeStowedBodyGuide` 统一清理，取景包含全部参考块。
