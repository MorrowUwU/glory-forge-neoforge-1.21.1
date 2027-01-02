# EntityStudio 编辑器与 IK 动画入门（docs/72）

> 面向本整合包：ES 21.0.0.6.beta（1.21.1 NeoForge）+ 本模组 `glory_forge`。
> 目标：会在 `/es editor` 里复制玩家预制体/蓝图、用 IK 节点摆出“右手够向左腰刀鞘”的动作、保存成可随模组发布的资产，并知道怎么接到打刀拔刀流程里。
> 依据：官方中文文档 `low-drag-mc.github.io/LowDragMC-Doc/zh/entitystudio/...`（动画片段、片段编辑器、骨骼控制、IK、蒙太奇、动画蓝图、内置玩家、仿真页）。

---

## 1. 打开编辑器与资产保存位置

1. 开发客户端里进一个世界（建议超平坦测试世界），输入 `/es editor` 打开编辑器。
2. 编辑器布局：
   - 左：**Hierarchy（层级）**、**Resources（资源面板，按类型分页）**
   - 中：**Scene / Game** 视口；场景里拖动旋转、滚轮缩放、右键 + WASD 飞行
   - 右：**Inspector（检视面板）**
   - 顶：**File**（New / Save / 退出）、**View**
3. **保存位置**：`build.gradle` 已配置 `ldlib2.assets.glory_forge = src/main/resources/assets/glory_forge`，所以你在编辑器里新建的蓝图、片段、蒙太奇、预制体都会写进模组源码资源目录，直接 `git` 提交即可随 jar 发布。
4. 新建资源：在对应 Resources 页的某个文件夹上**右键 → Add a New Resource**，命名后双击打开。
5. 常用撤销 `Ctrl+Z`，保存 `File → Save`（片段/蒙太奇编辑器里 `Ctrl+S`）。

---

## 2. 先做一个可预览的“玩家 + 动画蓝图”

1. `File → New → Prefab → Player (Built-in Template)`：复制内置 `es:player` 作为你自己的预制体，命名保存（例如 `glory_forge:player_katana`）。
   - 这份预制体里的骨骼名：`root / hips / spine / chest / neck / head / shoulder_l|r / upper_arm_l|r / lower_arm_l|r / hand_l|r / grip_l|r / upper_leg_l|r / lower_leg_l|r / foot_l|r / cape ...`
   - 骨骼长度单位是**格**；绑定姿态下手臂垂放（`upper_arm_r` 约 `(0.35, 1.29, 0)`，`hand_r` 约 `(0.35, 0.76, 0)`）。
2. 资源面板 → **Animation → Animation Blueprint**：右键文件夹 → Add a New Resource，起名（如 `katana_anim`），双击。
   - **Basic Settings** 里把 **Preview Subject** 设成 **Prefab** → 选你的玩家预制体（或 Source Model `es_player`）。
3. 打开 **Main Anim Graph**，右侧 **Inspector** 调选中节点的设置，底部是报错/警告栏（没有编译按钮，改动即时检查）。
4. 预览：在 **Preview Values** 里改蓝图变量，预览模型立刻更新。

> 只想先试动作：直接 `File → New → Prefab → Player (Built-in Template)` 保存后，在 **Game** 标签把方式设为 **Play as Player**、**Worn As = Skin**，按绿色 **Play**（`Alt+P`）就可以在自己身上试；改动预制体并保存会立刻重建沙盒里的角色。

---

## 3. 在动画图表里用 IK（核心）

IK 是**骨骼控制节点**：它不生成新片段，而是在已有姿势（片段/混合空间/蒙太奇）之上，把骨骼链弯到目标点。添加方式：在 **Main Anim Graph** 空白处右键 → **Add Node → Pose → Skeletal Controls**，或直接输入 `IK`。

### 3.1 Two Bone IK（最适合手臂/腿，两骨 + 末端）

1. 在图表里把 `Slot`（若有蒙太奇）之后的姿势连线拆开，插入 **Two Bone IK**：
   `… → Slot → Two Bone IK → Output Pose`
   - 放在 **Slot 之后**：蒙太奇播放时 IK 仍生效；放在 Slot 之前会被蒙太奇覆盖。
2. 选中节点，在 **Inspector** 填：
   - **IK Bone**：`hand_r`（右手末端；弯曲的是 `lower_arm_r`、`upper_arm_r` 两根父骨骼）。手肘方向由 **Joint Target Location** 决定。
   - **Lower Bone**：留空（除非 IK Bone 是标记点而非关节）。
   - **Effector Location Space**：
     - 想“够到一个固定点”：选 **Component Space**（骨架空间：原点在两脚间地面，+Y 上，−Z 前，+X 玩家右），在 **Effector Location** 填坐标；
     - 想“够到某个骨骼/握把”：选 **Bone Space**，**Effector Target** 填 `grip_r` 或你加的辅助骨骼名，**Effector Location** 填相对偏移（(0,0,0) 即正好到该骨骼）。
   - **Joint Target Location Space**：**Component Space**；**Joint Target Location** 填手肘要朝的点。例如右手够左腰时，肘部朝右后方外展，填 `(0.5, 0.9, 0.3)` 左右，再在预览里微调。
   - **Alpha Input Type**：先用 **Number** 手动调 0~1；要做开关就选 **Bool Value** 并把 Bool 变量连到 **Enabled**，再设 **Blend In Time / Blend Out Time**（如 0.15）。
   - 其他有用的：**Allow Stretching**（默认关，够不到时伸直手臂）、**Maintain Effector Rel Rot**、**Allow Twist**。
3. **⚠️ 新建节点两个引脚默认都是 (0,0,0)**：手会被拉到脚底地面。先把 Effector 和 Joint Target 都设好再看效果。

**例：右手够左腰刀鞘握点（es_player，Component Space，近似值）**

- IK Bone：`hand_r`
- Effector Location Space：`Component Space`；Effector Location：约 `(-0.30, 0.78, 0.04)`（左腰略后；由我们 `SheathSocket` 换算的左手侧位置）
- Joint Target Location Space：`Component Space`；Joint Target Location：约 `(0.5, 0.95, 0.25)`（右后外侧，肘部外展）
- Alpha：先用 Number = 1 看姿势，再改成 Bool/曲线。
- 预览里：**Gizmos** 菜单打开 Two Bone IK 后，能看到肢体的琥珀色三角形和连到关节目标的红线；**控制柄不能拖**，要移动目标就改引脚值或 **Preview Values** 里的变量。

### 3.2 其他 IK 节点（按需要选）

| 节点 | 用途 | Inspector 要点 |
|---|---|---|
| **FABRIK** | 任意长度骨骼链拉向一个点（多骨手臂、尾巴、触手） | Tip Bone = 末端、Root Bone = 链根（不动的锚点）；Effector Location (Space/Target)；Precision、Max Iterations |
| **CCDIK** | 逐关节转向目标（脊柱前倾、尾巴卷曲） | Tip/Root Bone；Effector Location；Rotation Limits（从根到末端每骨每步最大转角，逗号分隔）；Start from Tail |
| **Leg IK** | 让每条腿的脚够到 IK 脚骨（配合 Foot Placement） | 列表每行填 IK Foot Bone / FK Foot Bone / Lower Bone / Num Bones in Limb；`es_player` 没有独立 IK 脚骨，`foot_l/r` 同时填 FK/IK，Lower Bone 填 `lower_leg_l/r`；可加 Enable Knee Twist Correction |
| **Spline IK** | 脊柱/脖子沿曲线弯曲 | Start/End Bone、Bone Axis（脊柱是 Y）、控制点 Translation/Rotation |
| **Look At** | 头/眼睛看向目标 | Bone to Modify、Look At Target（或世界点）、Axis（头用脸朝向）、Look At Clamp |
| **Modify Bone** | 按变量直接旋转/平移骨骼（点头、扳机手等） | 每个通道先选 **Add to Existing**（保留动画）或 Replace；Rotation 为局部欧拉角（度） |

规则：一个节点只改连进它的姿势；多个节点按顺序串联；一根骨骼只交给一个节点；Look At 等放在转动脊柱的节点之后。

---

## 4. 用 IK 做一段真正的“动画片段”（两种做法）

ES 的 **Animation Clip 只存 FK 关键帧**，IK 是运行时节点；如果想做“拔刀 0.8 秒”这种有起止的片段：

### 做法 A：身体用 FK 片段 + 手部 IK 留给 Anim Graph（推荐，最稳）

1. 新建或复制一个片段：Resources → **Animation Clip** 页右键 `Add a New Resource`（空片段）或对现有片段（如 `hold_right`）**Create Editable Copy**。
2. 双击打开片段编辑器：
   - **Preview Subject** 选你的玩家预制体；时间轴 `Space` 播放/暂停、`Home/End` 首尾帧、`←/→` 逐帧、`[` `]` 速度、`Ctrl+滚轮` 缩放；`Snap to Frames` 吸附帧（拖动时按 `Ctrl` 忽略吸附）。
   - 在 **Skeleton Tree** 或预览里点骨骼 → 预览里 `W/E/R` 移动/旋转/缩放、`Q` 隐藏控制柄、`X` 切换世界/自身轴；或在 **Inspector** 直接输入 Position / Rotation / Scale。
   - 移动骨骼后预览会实时叠加显示（工具栏显示 **N moved**）；点 **Key** 才把它写成播放头处的**修正关键帧**（保存后并入片段），点 **Reset** 放弃未打帧的移动。建议在起止帧先各按一次 `Key` 钉住“无修正”，中间再摆姿势并 `Key`。
   - 片段原生关键帧是导入的只读数据；要逐骨改原生关键帧，用 `Edit in Sequence → Edit Bone by Bone (FK)`；要加通知/曲线/标记用时间轴上方 **+**。
3. 手够刀鞘的目标驱动放在 **Anim Graph** 的 Two Bone IK：手部位置/开合用 Bool/Number/Vector 变量或片段曲线（`Curves` 页加曲线，如 `DrawIK`，在节点 **Alpha Input Type = Curve** 里填曲线名）控制；这样换挂点/改刀鞘长度不需要重做片段。

### 做法 B：用 Control Rig 的 IK 控制“摆姿势”，再烘焙成片段（进阶）

1. Resources → Animation → **Control Rig**：新建控制绑定资产，在它的编辑器里用 IK 类单元搭控制器（手/脚控制器），提供 **Forwards Solve / Backwards Solve**。
2. 在片段编辑器 `Edit in Sequence → Edit With a Rig Asset`（需要绑定有 Backwards Solve 且骨骼匹配片段骨架）会生成关联序列与替身身体；在 Sequencer 里拖控制器打关键帧，保存时写回片段。
3. 也可以在序列编辑器里对一段由控制绑定驱动的动作执行 **Bake to a New Clip…**，得到新的普通 FK 片段。
4. 这条路线更适合复杂手足 IK 编排；简单拔刀建议先用做法 A。

---

## 5. 让动作在游戏里播：Montage 与槽位

拔刀/收刀/攻击属于“在移动/待机上叠加的一次性动作”，用 **Montage（蒙太奇）**：

1. Resources → **Animation → Montage** → 右键 `Add a New Resource`（`katana_draw`），双击。
2. 默认有一条槽位轨道 **DefaultSlot** 和 0 秒的分段 **Default**。
3. 从 **Animation Clip** 页把片段拖到 **DefaultSlot** 行（例如你的拔刀片段；或 `hold_right` 改出来的片段），按 `Space` 预览；**Basic Settings** 设 **Blend In / Blend Out**（短动作 0.3 秒不要用默认 0.25s 混合，缩到 0.06~0.12s）、**Group**、**Auto Blend Out** 等，`Ctrl+S` 保存。
4. 在动画蓝图的 **Main Anim Graph** 里必须有一个名字逐字相同的 **Slot** 节点（默认 `DefaultSlot`）并且位于通往 **Output Pose** 的路径上，否则蒙太奇能播但看不见。推荐结构：
   `locomotion 混合空间 → DefaultSlot → Two Bone IK（及 Look At 等控制）→ Output Pose`
5. 蒙太奇里的 Notify（音效、命中窗口）在时间轴通知轨道上用右键 `Add Notify…` 添加；多段连招用 **Sections（分段）** + `Next Section` 链接，示例 `swing_right` 是 0.3s 的挥砍。

**游戏里触发方式**（需要 Java 侧）：找到玩家身上的 `AnimationBlueprintComponent`（比如 `ESEntityRuntime.instance(player, ESMount.BODY)` 的根对象上的组件）→ 用 `montages().play(montageRef, ...)` 播放（带服务端复制才能在别的玩家客户端看到）。本模组目前只做了“腰间刀鞘绑定到 ES 骨架（hips/chest）”，**没有**自动触发任何 ES 蒙太奇（之前的拔刀示范已删除）；做完资产后把资源 id 给开发侧，在 `SheathService` 拔刀/收刀处接入即可，或者用控制绑定节点/Java Update 读取状态驱动 IK。

---

## 6. 在游戏里验证

1. 保存所有资产（片段/蓝图/蒙太奇/预制体）。
2. 启动游戏进世界：
   - `/es mount @s body es:player`（内置玩家）或 `/es mount @s body glory_forge:player_katana`（你自己的预制体；本模组 `EsStowedAttachment` 会在 ES 模型下把腰间刀鞘绑到 `hips`/`chest` 骨骼）。
   - 编辑器内也可直接在 **Game** 标签用 `Play as Player` 运行沙盒测试。
3. 注意：新建类资源（动画蓝图、蒙太奇）默认在 `src/main/resources/assets/glory_forge/` 下，打包时会进 jar；如果资产引用了内置 `es:player` 的模型/片段，请用 `es:` 命名空间引用（内置资源随 ES 模组提供）。

---

## 7. 针对本模组打刀的推荐配置

- **不替换玩家模型**：继续用 `/es mount @s body es:player` 或复制模板后让根节点 `Worn As = Skin`，这样原版移动、Minecraft 准星/交互都不变，只是外观换成 ES 骨骼。
- **刀鞘位置**：本模组自己的渲染器在 `RenderPlayerEvent.Post` 里把腰间/背后刀鞘绑定到了 ES 的 `hips`/`chest` 骨骼（见 `docs/71 §6`），侧移不再漂移；你做的动画不需要再考虑刀鞘挂点跟随，只需要让右手通过 IK 够到该位置。
- **动画拆分建议**：
  - `katana_idle / walk / strafe`：用 ES 现成的 `hold_right` + `walk_*` 混合空间即可（ES 蓝图已带原版玩家变量）；
  - `katana_draw`（Montage，约 0.6~0.9s）：右手 IK 够向左腰握点 → 身体微侧 → 抬手过渡到持刀；
  - `katana_sheathe`（Montage）：反向；
  - `katana_attack`：`swing_right` 或其变体 + 脚步/躯干修正。
- 拔刀动作里手够刀鞘的 IK 目标坐标（Component Space）近似在左腰外侧：`(-0.30, 0.78, 0.04)` 附近，具体以你的角色皮肤/体型在预览里目测微调；若刀鞘姿态在蓝图里微调得很大，需要把偏移换算进目标点（或后续由本模组提供一个变量/骨骼对象给 ES 读取）。

---

## 8. 常见坑

- 新建 Two Bone IK 不填 Effector/Joint Target → 手臂被拉到地面 `(0,0,0)`。
- 控制节点放在 **Slot 之前** → 蒙太奇一播就被盖掉；应放在 Slot 之后。
- 动画蓝图里没有同名 **Slot** 节点，或蒙太奇槽位名拼写不一致（大小写、空格）→ 蒙太奇无声无息不显示。
- 片段只读（`Read-only (imported)`）不能改；先 **Create Editable Copy**。
- 预览里 IK 控制柄拖不动是设计如此：改引脚输入值或 **Preview Values** 里的变量。
- 片段编辑器里摆完骨骼不按 **Key** 不会保存；`Save` 不写未打帧的移动。
- 动画蓝图引用了不存在的骨骼名会在底部报错/警告；从 Skeleton 标签拖骨骼名最稳。
