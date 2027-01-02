# 刀鞘 Socket 与手持/入鞘统一归一化（docs/69）

日期：2027-01-02

对应 `docs/67` 拔刀动画方案的第 1、2 步：把入鞘渲染、编辑器预览与后续 ES 动画 IK 共用的几何计算抽成 `SheathSocket`，统一手持/入鞘缩放基准，并在编辑器入鞘预览显示握点与拔出方向；再用脚本验证不同 `stowed` 下 Socket 与实际渲染一致。

## 1. 新增 `weapon/SheathSocket`

一个纯几何计算类（JOML，无渲染依赖），把原来分散在 `StowedWeaponRenderer`、`WeaponBlueprintRenderer.renderStowed`、`ClientWorkbenchUI.updateStowedPreviewMatrix` 三处的手写变换链统一：

| API | 说明 |
|---|---|
| `anchorOffset(anchor)` | 腰左 `(0.30, 0.62, 0.04)` / 腰右 `(-0.30, 0.62, 0.04)` / 背后 `(0, 0.42, 0.22)`，身体局部空间（+Y 向下、-Z 向前、+X 玩家左侧） |
| `resolveAnchorId(parts, declared)` | 声明锚点存在则用；否则 grip → handle → 第一个部件 |
| `normalizationSpan(parts, transforms, anchorId, bounds)` | 统一归一化基准跨度（锚点刚体对齐后的包围盒最大边） |
| `compute(parts, transforms, anchorId, stowed, sheathIds, bounds)` | 返回 `Placement`：`pose`（入鞘渲染矩阵，相对挂点偏移之后）、`uniformScale`、`span`、`anchorId`、`gripPos`（身体局部，含挂点偏移）、`gripRot`、`bladeAxis`（握点→刀尖单位向量）、`drawDirection`（=-bladeAxis，拔刀时手/握点移动方向）、`pullDistance`（非鞘部件沿刀轴的长度，身体空间、已归一化） |
| `of(ItemStack)` | 从成品 `WEAPON_MESHES/ASSEMBLY_PROGRESS/WEAPON_FORMS + stowedOrDefault` 计算，网格包围盒按 JSON 字符串缓存（上限 128） |

`Placement.pose` 的公式与旧 `renderStowed` 一致：
`pose = T(stowed) · Rz(180°) · S(1.05/span) · T(-bboxCenter) · A0⁻¹`，其中 `A0 = rigid(anchorTf)`（仅平移+旋转、忽略锚点缩放），`span` 取**全部部件（含刀鞘）**的包围盒最大边。

- `renderStowed`（含 `sheathOnly`）改用 `SheathSocket.compute`，不再自己算一遍。
- `StowedWeaponRenderer` 与编辑器面板的挂点偏移改为调用 `SheathSocket.anchorOffset`。
- 编辑器 `updateStowedPreviewMatrix` 同样用 `SheathSocket.compute` 生成预览矩阵；预览、游戏内挂腰、Socket 导出三处从结构上保证同构。

### 成功标准语义（给动画用）

- `gripPos / gripRot`：入鞘时刀柄握点的位置与朝向；ES TwoBoneIK 的手部目标。
- `bladeAxis`：握点→刀尖；`drawDirection = -bladeAxis`：把手向外拔的方向。
- `pullDistance`：握点沿 `drawDirection` 移动该距离后，非鞘部分（刀身+柄）完全离开鞘口；由网格实时算，改形/换武器自动变化。
- 验证实例（脚本测试打刀）：`span=1.7480`、`uniformScale=0.6007`、`pullDistance=0.7196`；左腰握点 `(0.300, 0.725, 0.040)`、右腰 `(-0.300, 0.725, 0.040)`、背后 `(0.000, 0.525, 0.220)`；刀轴 `(0, -1, 0)`（武器 +Y 在身体空间朝上）。

## 2. 统一手持 / 入鞘归一化缩放

此前 `renderByItem`（手持）按**实际绘制的非鞘部件**算 `1.05 / baseMaxSpan`，`renderStowed` 按**全部部件（含鞘）**算 `1.05 / span`。带鞘武器在手持与入鞘两种渲染下大小不同，拔刀交接（腰间刀身 → 手持刀身）会跳变。

现规则：
- `renderByItem` 中 `spanParts = sheathWeapon ? parts : drawParts`（带鞘武器用全部部件，普通武器/双持保持原行为）；包围盒与缩放都用这套 `spanParts`。
- `renderStowed` 与 `SheathSocket.compute` 同样用全部部件，两处 `uniformScale` 完全一致。
- 附带修正：**入鞘渲染不再叠加 `handPoseOffset`**（以前 `renderStowed` 把 `handOffsetInv` 乘进 `anchorInv`，导致“调整手持姿势”会连带旋转/移动刀在鞘里的位置，而编辑器预览本来就不含它）。现在手持姿势只影响手里，入鞘位置只由 `stowed` 决定；预览与游戏内完全一致。若旧蓝图调过手持姿势且 `stowed` 为空，入鞘/挂腰外观会回到「预览所示」的位置。
- 带鞘武器的**手持显示大小**会随统一后的 `span` 变化（例如测试打刀手持缩放从按刀身 1.05/刀身跨度变为 1.05/含鞘跨度，约小 30%）——这是为了与入鞘渲染一致、避免交接跳变，属预期变化。

## 3. 编辑器入鞘预览：握点 / 拔出方向标记

开启「预览入鞘状态（可拖动调整）」后，人形参考旁新增两个仅预览可见的参考物体（`isStowedGuide` 统一排除，不参与武器变换/操纵器/取景计算）：

- **青色小方块**（`__socket_grip`，0xE800E5FF）：握点（`gripPos`，按 `gripRot` 定向）。
- **橙色细长条**（`__socket_axis`，0xE8FF9F1C）：沿 `drawDirection`（拔刀方向）从握点延伸，长度 = `pullDistance`（钳制 0.2~2.5 便于观察）。

状态栏提示同步为「…；青块=握点，橙条=拔出方向(行程≈x.xx)」。拖动操纵器时标记实时跟随；退出预览随人形参考一并移除。预览坐标换算：身体局部 `(x,y,z)` → 预览世界 `(x, 1.55 - y, -z)` 再加场景 anchor（与旧预览一致）。

## 4. 验证（第 2 步）

### 4.1 运行时探针（`tools/es_verify.py` 第 6 组）

`WeaponRenderProbe` 增写入鞘捕获：`renderStowed` 每次实际应用 pose 时记录 `capturedStowedPose`、`capturedStowedGripPoseSpace`（pose × 锚点原点）、`capturedStowedAxis`。`EsVerifyRunner` 新增第 6 组 5 个细项：

| 细项 | 做的操作 | 判定 |
|---|---|---|
| `6a_socket_left` | 主手测试打刀写入 `WAIST_LEFT + identity` | `SheathSocket.of(客户端主手栈)` 与捕获 pose 逐元素差 < 2e-3、握点差 < 2e-3、刀轴点积 > 0.999、行程 > 0.05 |
| `6b_socket_right` | `WAIST_RIGHT + identity` | 同上，并校验客户端已同步为该配置 |
| `6c_socket_back` | `BACK + identity` | 同上 |
| `6d_socket_custom` | `WAIST_LEFT + 平移 (0.25,-0.15,-0.30) + 绕 Z 35°` | 同上 |
| `6e_socket_geometry` | 汇总 4 组样本 | 左右握点差 = (-0.60,0,0)；背后相对左腰 = (-0.30,-0.20,+0.18)；大偏移握点满足 `左腰偏移 + (dx,dy,dz) + Rz35°·(原相对向量)`；刀轴 = `Rz35°·原刀轴`；4 组 `scale/span` 完全相同 |

实机结果（2027-01-02 16:32，`python tools/es_verify.py`）：**15 PASS / 0 FAIL / 0 SKIP**（原 5 步 10 项 + 第 6 组 5 项）。4 组配置 `poseDiff=0.00000`、`gripDiff=0.00000`、`axisDot=1.00000`；`dLR=(-0.6000,0,0)`、`dLB=(-0.3000,-0.2000,0.1800)`、`scaleDiff=0`、`spanDiff=0`；大偏移结果为握点 `(0.490, 0.556, -0.260)`、刀轴 `(0.574, -0.819, 0)`（与手算旋转一致）。

### 4.2 单测

新增 `SheathSocketTest`（9 项）：挂点偏移/回退、锚点解析回退、统一跨度含鞘且与 `normalizationSpan` 一致、三挂点握点差值、拔刀行程按非鞘部件计算、stowed 纯平移精确平移握点、stowed 绕 Z 90° 旋转握点/刀轴/握点四元数、`pose × 锚点原点 = gripPos - 挂点偏移`、`SheathRules.sheathPartIds` 联动。全量单测 **394/394 通过**。

## 5. 注意与未覆盖

- 编辑器预览的青色/橙色标记未纳入自动脚本截图（脚本不打开绘制台 UI），逻辑复用同一个人形参考场景对象路径；如需目检可启动 `runClient` 进入绘制台→形态→预览入鞘状态。
- 未改变 `TransformData` 里 `stowed` 的存档格式；`SheathSocket` 只做读取计算。
- 后续拔刀动画可直接在 ES 侧读取 `SheathSocket.of(stack)` 的 `gripPos/gripRot/bladeAxis/drawDirection/pullDistance`（客户端由同步的物品组件本地算，无需额外网络同步）。
