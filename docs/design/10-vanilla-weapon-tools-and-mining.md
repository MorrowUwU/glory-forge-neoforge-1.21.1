# 10. 组装物理浮空硬校验、三色细描边、Mesh 边加点与原版武器/工具/材料适配

本文覆盖本轮落地的七项需求，并给出**自定义材料 / 武器类型 / 物品适配指南**。

## 1. 组装强制物理浮空检验

- 核心类：`form/FloatingCheck`（`physicalFloatingPartIds`、`isEndpointValid`、`touches`）。
- 规则：以首个非魔法部件所在 AABB 接触连通分量作为“主体”，不在该连通分量内、且未开启“允许浮空（魔法豁免）”的非魔法部件，判定为**物理浮空**。
- 注意区分两种“断连”：
  - **逻辑连接断连（`DISCONNECTED`）**：部件树 links 图不连通。
  - **物理浮空（`FLOATING`）**：即使 links 图通过线缆/桥接连通，只要物理 AABB 没有贴住主体，仍然算浮空。
- 硬拦截：`AssemblyService` 组装与形态切换校验中，物理浮空写入 `AssemblyRules.Error.FLOATING`；存在 `FLOATING` 时服务端直接拒绝组装，**不扣任何材料、不发武器、不进任何后续流程**（组装小游戏默认已取消，见 M8 收尾）。

## 2. 三色细描边（选中绿 / 未连接黄 / 错误红）

- 类：`part/PartProblemAnalyzer`、`client/scene/PartSceneObject`。
- 颜色常量与分类：
  - **绿色细描边** `SELECTED_FRAME_ARGB = 0xE833F27A`：当前选中部件（原黄色选中框已改为绿色）。
  - **黄色细描边** `WARNING_FRAME_ARGB = 0xFFFFD54F`：未正确连接或物理浮空的部件（`DISCONNECTED`、`FLOATING`）。
  - **红色细描边** `ERROR_FRAME_ARGB = 0xFFFF3B3B`：部件重叠超限、蓝图结构错误、材料损耗超限等问题（`OVERLAP`、`BLUEPRINT`、`LOSS`）。
- 线宽：`max(0.0012, min(0.004, span * 0.0055))`，仅为细轮廓描边，不遮挡模型本体。
- 工作台右上实时显示 `红框:n 黄框:m`，底部红字提示拒组装原因；检查弹窗列出具体部件问题（仅一个关闭按钮）。

## 3. Mesh 边上自由添加顶点

- 纯几何核心：`geometry/MeshOps`
  - `isMeshEdge(mesh, a, b)`：判断 `(a,b)`（或反向 `(b,a)`）是否为当前网格直接边。
  - `insertVertexOnEdge(mesh, v0, v1, t)`：按比例 `t`（限制在 `(0.05, 0.95)` 附近合法区间）插入新顶点。
  - `insertVertexOnEdgeAt(mesh, v0, v1, Vec3 pos)`：按自定义位置插入顶点。
- 拓扑规则：
  - 原边 `(v0,v1)` 拆分为 `(v0,newIdx)` 与 `(newIdx,v1)`；引用该边的所有相邻面同步细分，不破坏共享边流形拓扑，并同步插值 UV 与材质组。
  - 每面顶点数不超过 8、总顶点数不超过 512（超限返回失败，不破坏原网格）。
  - 插入后原 `(v0,v1)` 不再是直接网格边（这是正确的细分拓扑）。
- 服务端 op：`BlueprintService` 的 `mesh_add_edge_vertex`。
- 客户端 UI：选中部件 → “网格”页 → “边上添加顶点（细分边）”面板：
  - 支持“上一条边 / 下一条边 / 取面边”选择边（3D 视图中青色高亮当前边），比例 `t` 输入、“中点”快捷按钮；
  - “在边上插入新顶点”按钮发送网络 op；插入成功后自动选中新顶点，可继续用上方“移动顶点（序号 + xyz）”把它自由移动到任意 XYZ 位置。

## 4. 原版武器类型与原版功能、蓄力动画

数据文件：`src/main/resources/data/glory_forge/glory/weapon_types/*.json`。

`mechanics.behavior` 决定原版行为分派（`weapon/VanillaWeaponBehavior.java`），`ModularWeaponItem` 把 `use`、`releaseUsing`、`getUseAnimation`、`getUseDuration`、`onUseTick`、攻击与工具交互分派给它。

| 类型 ID | `mechanics.behavior` | 原版功能 | 蓄力/持握动画 |
|---|---|---|---|
| `sword` | `sword` | 原版剑攻击、横扫（`sword_sweep`）、剑挖掘规则 | 普通持握 |
| `axe` | `axe` | 原版斧攻击、`axe_strip` 剥树皮、`axe_scrape`/`axe_wax_off` 除锈除蜡；`canFellTree:true` 保留连锁砍树（`TreeFeller`，上限 `fellTreeMaxBlocks` 默认 64） | 普通持握 |
| `bow` | `bow` | 拉弓蓄力射箭，扣 1 箭矢与 1 耐久；伤害基于武器 `attack`（下限原版弓伤害），满蓄精度/伤害按原版 `getPowerForTime` | `UseAnim.BOW`；第三人称 `BOW_AND_ARROW` 双臂拉弓，第一人称弓体前倾并按蓄力后拉 |
| `crossbow` | `crossbow` | 右键开始装填，蓄满自动装填（消耗 1 支箭写入 `CHARGED_PROJECTILES`），再次右键射出弩箭并扣 1 耐久；支持烟花火箭等原版弹药物品规则 | 装填中 `CROSSBOW_CHARGE` 双臂前抬 + 第一人称装填抖动；未装填/已装填持握返回 `CROSSBOW_HOLD` 与第一人称持弩位姿 |
| `trident` | `trident` | 右键蓄力，松开（≥10 tick）投掷出 `ThrownTrident`；投出的副本**保留铭文、精修、打磨、部件材料与剩余耐久**（耐久 -1），可捡回；激流（`riptide`）附魔时按原版在水/雨中突进并造成攻击伤害；`canAttackBlock` 规则同原版 | `UseAnim.SPEAR`；第三人称 `THROW_SPEAR` 举矛蓄力，第一人称矛尖朝前后拉蓄力 |
| `mace` | `mace` | 原版重锤下落冲击增伤与 AoE 击退（`MaceItem` 行为），不当作挖掘工具破坏方块 | 普通持握 |

### 蓄力动画实现位置（重要）

- `client/render/WeaponClientExtensions.java`：通过 `ClientKeyEvents` 监听 `RegisterClientExtensionsEvent` 注册 `IClientItemExtensions`。
  - `getArmPose`：第三人称手臂姿态。
  - `applyForgeHandTransform`：第一人称手部变换（拦截 Forge 钩子 `applyForgeHandTransform` 后需自己提供基础手部平移，因为原版基础位移在该钩子之后）。
  - **注意**：`using` 判断以 `player.isUsingItem()` 与 `usedItemHand` 为准，**不要硬卡 `getUseItemRemainingTicks() > 0`**；三叉戟等长时长物品的 `useItemRemaining` 在客户端递减边界或包顺序差异下可能短暂 `<= 0`，`elapsed` 夹紧到 `[0, duration]` 即可。
- `client/render/WeaponBlueprintRenderer.java`：`applyThirdPersonBehaviorPose` 对 `THIRD_PERSON_*` 非 GUI 渲染追加弓/弩/三叉戟的模型朝向补偿（本模组自定义模型柄在原点、杆身沿局部 `+Y` 延伸）。

### 1.21.1 关键踩坑：注册表冻结后禁止 `new Item(...)`

`VanillaWeaponBehavior` 需要调用剪刀/锄/铲/斧/重锤的实例方法，但 **1.21.1 中 `Item` 构造器会调用 `BuiltInRegistries.ITEM.createIntrusiveHolder(this)`，游戏启动后注册表已冻结，`new ShearsItem(...)` 会抛 `IllegalStateException: Registry is already frozen`**（若在渲染线程触发会直接崩溃游戏）。

**正确做法（已采用）**：强转复用已注册原版单例：
```java
private static final ShearsItem SHEARS = (ShearsItem) Items.SHEARS;
private static final HoeItem HOE = (HoeItem) Items.IRON_HOE;
private static final ShovelItem SHOVEL = (ShovelItem) Items.IRON_SHOVEL;
private static final AxeItem AXE = (AxeItem) Items.IRON_AXE;
private static final MaceItem MACE = (MaceItem) Items.MACE;
```
已核对字节码：这些原版单例的 `useOn`/`interactLivingEntity`/`mineBlock`/`hurtEnemy`/`postHurtEnemy` 只读取传入的 `ItemStack` 组件与 `canPerformAction`/`ItemAbility`，不强转 `stack.getItem()`，因此可以安全驱动本模组自定义 `ModularWeaponItem` 物品栈（工具能力由 `WeaponTypeDef.abilities` 声明的 `ItemAbility` 列表决定）。

## 5. 镐 / 锹 / 锄 / 剪刀原版功能与材质连锁范围

- 类型：`pickaxe`、`shovel`、`hoe`、`shears`。
- 原版功能：
  - `pickaxe`：`abilities = ["pickaxe_dig"]`，`mineTag = minecraft:mineable/pickaxe`。
  - `shovel`：`abilities` 含 `shovel_dig`、`shovel_flatten`（右键草方块→草径 `DIRT_PATH`）、`shovel_douse`（右键营火熄灭）。
  - `hoe`：`abilities` 含 `hoe_dig`、`till`、`hoe_till`（右键泥土/草方块耕地）。
  - `shears`：`abilities` 含 `shears_dig`、`shears_harvest`、`shears_trim`、`shears_carve`（`interactLivingEntity` 委托原版剪刀剪羊毛等；`Tool` 组件直接用 `ShearsItem.createToolProperties()` 保留蜘蛛网/树叶/羊毛挖掘特性）。
- 材质连锁范围挖掘：`tool/AreaMiner`（监听 `BlockEvent.BreakEvent`）：
  - 触发条件：武器类型 `mechanics.chainMine = true`（镐/锹/锄/剪默认 true），`WEAPON_MINING` 的 `range` 规格化后 ≥ 3。
  - 形状：以被挖中心方块为基准，在**垂直于玩家视线主轴**的平面上挖 `range × range` 范围（`range=3` → 3×3，`range=5` → 5×5，`range=1` → 单格不扩展）。
  - 防呆规则：**按住 Shift（潜行）只挖单格**；基岩等硬度 < 0 方块不挖；候选方块必须在 `mineTag` 中且武器 `isCorrectToolForDrops`（挖掘等级足够，木镐不会连锁挖铁矿/钻石矿）；剪刀专属分支只连锁树叶/羊毛/羊毛地毯/蜘蛛网/藤蔓/发光地衣/高草。
  - 耐久与上限：每多连锁破坏 1 格扣 1 点工具耐久；单次最多额外破坏 `areaMineMaxBlocks`（服务端配置 `glory_forge-server.toml` → `[tool] areaMineMaxBlocks`，默认 36）。
  - 注意：`axe` 默认 `chainMine: false` 且 `canFellTree: true`，因此斧头走的是 `TreeFeller` 的连通原木砍树，而不是 `AreaMiner` 平面挖掘。若希望某自定义武器类型也启用平面范围挖掘，把 `mechanics.chainMine` 改为 `true` 并设置 `mechanics.mineTag` 即可。

## 6. 材质挖掘等级、速度与范围（MaterialMining）

- `MiningProfile`（`level`, `speed`, `range`, `mineTag`, `behavior`, `chainMine`）通过 `WeaponToolComponents.applyAll` 写入成品物品的 `TOOL`、`ATTRIBUTE_MODIFIERS` 与自定义数据组件 `WEAPON_MINING`。
- 同步时机：组装、形态切换、精修提交、旧物品持有补齐四路径统一调用 `WeaponToolComponents.applyAll`，保证工具切换形态后挖掘属性随之刷新。
- **主导材料判定**：遍历所有部件的 `MaterialFill`，按累计填充体积 `volumeMb` 求和，体积最大的材料为主导材料（并列取最先出现者）。因此材质挖掘等级/速度/范围由主体用料决定，而不是仅看刃部。
- 挖掘速度：优先取材料 `mining.speed`；未配置或 `<= 0.01` 时回退到对应 `Tiers` 默认速度。成品挖掘速度上限与最小间隔仍由原版 `Player.getDestroySpeed` 与工具冷却逻辑处理。
- 挖掘等级映射（`MaterialMining.normalizeLevel` / `tierByName`）：

| 配置写法（别名 / 数字） | 规范化 level | 原版掉落等级 Tier | 说明 |
|---|---|---|---|
| `wood` / `wooden` / `0` | `wood` | `Tiers.WOOD` | 只能挖石级及以下掉落（如石头、煤矿；不能挖铁矿） |
| `stone` / `1` | `stone` | `Tiers.STONE` | 能挖铁矿、青金石等（`needs_stone_tool`） |
| `copper` | `copper` | `Tiers.STONE`（掉落规则同石级） | 标签显示“铜级（石级挖掘）”，可挖铁矿但不能挖钻石矿 |
| `iron` / `2` | `iron` | `Tiers.IRON` | 能挖钻石矿、绿宝石矿、金矿（属于 `needs_iron_tool`）；不能挖黑曜石/远古残骸 |
| `diamond` / `3` | `diamond` | `Tiers.DIAMOND` | 能挖黑曜石、哭泣黑曜石、下界合金块、重生锚、远古残骸（`needs_diamond_tool`） |
| `netherite` / `4` | `netherite` | `Tiers.NETHERITE` | 原版最高挖掘等级 |
| `gold` / `golden` | `gold` | `Tiers.GOLD` | 原版金级：掉落规则同木级（挖不了铁矿），但挖掘速度很快；适合配合高 `speed` 做“快但低级”的武器 |

> 易错点：原版 `minecraft:needs_diamond_tool` 标签里是黑曜石、远古残骸等；钻石矿、金矿、绿宝石矿在 `minecraft:needs_iron_tool` 中。因此**铁镐本来就能挖钻石矿**。

### 当前内置 6 种材料挖掘参数

| 材料 ID | 中文名 | 代表物品 `items` | `mining.level` | `mining.speed` | `mining.range` | 耐久 / 攻击基准 |
|---|---|---|---|---|---|---|
| `oak_planks` | 橡木木板 | 锭位=`minecraft:oak_planks`，方块位=`minecraft:oak_log` | `wood` | 2.0 | 1 | 60 / 1.0 |
| `copper` | 铜 | `copper_ingot` / `copper_block` | `copper`（石级掉落） | 4.0 | 3（3×3） | 190 / 1.6 |
| `iron` | 铁（补齐 mining） | `iron_ingot` / `iron_block` | `iron` | 6.0 | 3（3×3） | 250 / 2.0 |
| `gold` | 金（补齐 mining） | `gold_ingot` / `gold_block` | `gold` | 12.0 | 3（3×3） | 90 / 1.2 |
| `diamond` | 钻石 | `diamond` / `diamond_block` | `diamond` | 8.0 | 5（5×5） | 780 / 2.8 |
| `netherite` | 下界合金 | `netherite_ingot` / `netherite_block` | `netherite` | 9.0 | 5（5×5） | 1050 / 3.5 |

> `range` 会被 `MaterialMining.normalizeRange` 夹在 `1..5` 并向上取奇数（1→1、2→3、3→3、4→5、5→5、>5→5）。

## 7. 附魔兼容

`src/main/resources/data/minecraft/tags/item/enchantable/` 下补齐了 `bow`、`crossbow`、`trident`、`mace`、`durability`、`fire_aspect`、`mining`、`mining_loot`、`sharp_weapon`、`sword`、`vanishing`、`weapon` 标签，把 `glory_forge:modular_weapon` 纳入对应附魔台/铁砧可附魔物品组。形态切换后 `TOOL` 与 `WEAPON_MINING` 同步重算。

## 8. 如何自行适配物品（自定义材料 / 武器类型 / 配方货币）

本模组的数据文件位于 `src/main/resources/data/glory_forge/glory/` 下（也可通过数据包放在同名路径覆盖或追加）：

```
data/glory_forge/glory/materials/<材料id>.json        材料定义
data/glory_forge/glory/weapon_types/<类型id>.json     武器/工具类型定义
data/glory_forge/glory/part_templates/*.json          默认部件模板（槽位名、体积预算等）
assets/glory_forge/lang/zh_cn.json（与 en_us.json）    界面显示名本地化键
```

### 8.1 添加或修改一种材料（例如“红石合金”）

1. 新建 `data/glory_forge/glory/materials/redstone_alloy.json`（文件名即材料 id，引用时写全 `glory_forge:redstone_alloy`）：
```json
{
  "displayName": "红石合金",
  "volumes": { "ingot": 144, "block": 1000 },
  "items": {
    "ingot": "minecraft:redstone",
    "block": "minecraft:redstone_block"
  },
  "attributes": {
    "attack": 2.2,
    "durability": 320.0,
    "weight": 1.1
  },
  "specialBonuses": [],
  "allowFloating": false,
  "texture": "minecraft:textures/block/redstone_block.png",
  "tint": [1.0, 1.0, 1.0, 1.0],
  "mining": { "level": "iron", "speed": 7.5, "range": 3 }
}
```
字段说明：
- `items`：**适配任意原版/模组物品作为消耗品的关键**。键是“货币形态名”（如 `ingot`、`block`、`gem`、`nugget`，只要和部件界面选择的计费单位一致即可），值是任意物品 `物品命名空间:路径`（例如 `"ingot": "mymod:star_ingot"`）。组装时按部件填充体积折算成这些物品数量一次性扣除。
- `volumes`：每种货币形态对应的体积（mb）。例：`"ingot": 144` 表示 1 个锭货币 = 144mb，部件填了 288mb 就扣 2 个 `items.ingot` 物品。使用 `"items"` 配自定义键后，也可在部件编辑器里直接选对应计费单位。
- `texture`：直接引用原版或模组贴图（必须是 `命名空间:textures/block/xxx.png` 完整路径；方块贴图建议用 `block/xxx.png`）。`tint` 是 RGBA 乘色，可用它把同一张贴图染成其他颜色（如金锭染成特殊合金色），`[1,1,1,1]` 为原色。
- `allowFloating`：`true` 时该材料制成的部件享有“魔法豁免”，不参与物理浮空拦截（默认 `false`，材料默认与部件“允许浮空”开关按规则叠加判定）。
- `attributes`：`attack` 会参与武器攻击属性合成，`durability` 参与耐久计算，`weight` 影响重量/手感属性（按模组现有属性公式）。
- `specialBonuses`：可选词条列表（参考铁 `glory_forge:sturdy`：`id`、`attribute`、`value`、`appliesFrom`）。
- `mining`（可选，不配则回退 `level` 由武器类型兜底、`speed` 用 Tier 默认、`range=1`）：
  - `level`：见上表（`wood`/`stone`/`copper`/`iron`/`diamond`/`netherite`/`gold`，也接受 `"0"`–`"4"` 字符串）。
  - `speed`：基础挖掘速度倍率（原版木镐≈2、石镐≈4、铁镐≈6、钻石镐≈8、下界合金镐≈9、金镐≈12）。
  - `range`：连锁边长 `1`/`3`/`5`（写偶数会自动向上取奇）。
- **中文显示名**：在 `assets/glory_forge/lang/zh_cn.json` 与 `en_us.json` 添加：
  - `"material.glory_forge.redstone_alloy": "红石合金"`（key 为 `material.<材料完整id>`）。

### 8.2 添加或修改一种武器/工具类型

1. 新建 `data/glory_forge/glory/weapon_types/hammer.json`（文件名 `hammer` → 类型 id `glory_forge:hammer`）：
```json
{
  "displayName": "Hammer",
  "slots": ["blade", "guard", "grip", "pommel"],
  "attributeBonuses": { "attack": 2.0, "attackSpeed": -2.8 },
  "abilities": ["pickaxe_dig", "axe_dig"],
  "tool": { "miningSpeed": 5.0, "damagePerBlock": 1, "level": "stone" },
  "canFellTree": false,
  "durabilityMultiplier": 1.2,
  "mechanics": {
    "behavior": "pickaxe",
    "mineTag": "minecraft:mineable/pickaxe",
    "chainMine": true,
    "useAnim": "none"
  }
}
```
关键字段：
- `slots`：允许的槽位名列表。**新武器类型若槽位写的是 `["blade","grip"]`，工作台“剑/斧”默认槽位是 `axe_head`/`handle` 或 `blade`/`guard`/`grip`/`pommel`，界面切到该类型后会按此列表约束槽位**。建议新近战/工具类型直接复用 `"blade"`、`"guard"`、`"grip"`、`"pommel"`（标准部件模板 `standard_blade` 默认槽 `blade`、`standard_grip` 默认槽 `grip`），斧头专用槽为 `axe_head`、`handle`。加 `"guard"` 槽可兼容默认剑胚。
- `mechanics.behavior`：内置行为分派键，只能是已实现的键之一：`sword`、`axe`、`bow`、`crossbow`、`trident`、`mace`、`pickaxe`、`shovel`、`hoe`、`shears`。**填别的字符串不会获得新行为**（`ModularWeaponItem` 会回退普通近战/工具逻辑），因此自定义新武器类型请挑选最接近的原版行为键（如战锤用 `mace`、长矛用 `trident`、手斧用 `axe`、巨剑用 `sword`）。
- `mechanics.mineTag`：可挖方块标签 id（不带 `#`），如 `minecraft:mineable/pickaxe`、`minecraft:mineable/axe`、`minecraft:mineable/shovel`、`minecraft:mineable/hoe`；空字符串则按 `behavior` 取默认（`shears`/`sword`/`mace`/`trident` 用各自原版专用 `Tool` 规则）。
- `mechanics.chainMine`：是否启用按主导材料 `mining.range` 的平面范围连锁挖掘（默认只有镐/锹/锄/剪开）。
- `mechanics.useAnim`：原版使用动作字符串（`"bow"`、`"spear"`、`"crossbow"`、`"none"` 或空字符串）。
- `canFellTree`：`true` 时启用 `TreeFeller` 连通原木砍树（需同时具备 `axe_dig` 能力）。
- `abilities`：物品声明的 NeoForge `ItemAbility` 字符串列表（如 `axe_strip`、`shovel_flatten`、`till` 等原版工具交互权限来源）。已内置武器在 `VanillaWeaponBehavior` 中委托原版单例方法时，原版方法内部会检查 `canPerformAction`，所以**新增工具交互务必在 `abilities` 里加上对应 ability**。
- `tool.damagePerBlock`：挖一个方块扣多少耐久（`1` 即原版镐/铲水平）。
- `tool.level`：当没有任何材料填充或材料未写 `mining.level` 时的兜底挖掘等级。
- `durabilityMultiplier`：成品耐久倍率。
- 中文显示名（必须加 lang，否则工作台/提示显示英文 `displayName`）：
  - `"weapon_type.glory_forge.hammer": "战锤"`（key 为 `weapon_type.<类型完整id>`）。

### 8.3 适配已有外部模组物品作为材料或消耗品

- **只想让某种外部材料能造武器**：按 8.1 写 `materials/<id>.json`，把 `items.ingot` 指到外部模组的锭物品（如 `"minecraft:emerald"`、`"create:zinc_ingot"`），并配上 `"items": { "ingot": ..., "block": ... }` 与 `volumes` 对应比例，工作台材料列表与组装扣料就会自动识别（材料列表在重进存档/数据包重载后刷新）。
- **想换“锭”的扣料数量比例**：调整 `volumes.ingot`（越大表示单位物品对应体积越大，同样部件体积扣的个数越少）。
- **部件级计费单位**：部件材料面板每个材料右侧会列出该材料 `items` 里声明的所有货币形态（如 `锭`、`锭*`、`块` 等按钮，`*` 表示当前选中单位），点击即可指定该部件用哪种物品扣料；也可点“取面组”或“清空本件材料”批量调整。

### 8.4 常见问题排查清单

1. **改了 JSON 没生效**：确认路径是 `data/glory_forge/glory/materials/` 与 `data/glory_forge/glory/weapon_types/`（注意中间还有一层 `glory/`）；在已开世界中使用 `/reload` 重载数据包或重启游戏，并确认 JSON 无尾随逗号、字符串都用双引号。
2. **显示英文名**：补 `weapon_type.glory_forge.<id>` 或 `material.glory_forge.<id>` 到 `zh_cn.json` 和 `en_us.json`。
3. **部件全是红框/黄框无法组装**：红框多为部件重叠超限（在部件变换中微调 XYZ 或尺寸）、损耗超限（降低“预算”到接近实际填充体积，如 144 体积预算写 144）；黄框为未连接或物理浮空——把悬浮部件平移贴近主体部件（AABB 接触），或勾选右侧“允许浮空”（仅限设定为允许浮空的部件/材料）。
4. **剪刀/锄/铲右键没反应**：确认类型 JSON 的 `abilities` 包含 `shovel_flatten`/`till`/`shears_harvest` 等原版 ability（内置 JSON 已配齐），且目标方块正确（如锄地右键草方块/泥土、铲草径右键草方块、剪羊毛右键成年羊）。

## 9. 验证记录

- 单元测试：`./gradlew clean test --no-build-cache` → 189 项全部通过（0 失败、0 错误），含 `MaterialMiningAndAreaTest`（等级映射、范围取奇、平面偏移几何、连锁过滤、主导材料判定）。
- 真机冒烟（ModDevGradle `runClient`，临时脚手架跑完后已全部删除并逐字节还原配置）36/36 步骤通过：
  - 图论连通但物理浮空的部件拒组装且 0 扣料 0 武器；纯浮空单独拒组装、贴回主体后通过。
  - 三色细描边（选中绿 / 浮空黄 / 重叠红）渲染与截图目检。
  - 网格页青色边高亮、UI 插入按钮发送 `mesh_add_edge_vertex`、正反向边插入、自定义 XYZ 插入与自动选中新顶点。
  - 6 材料挖掘等级/速度/范围矩阵；铁镐 3×3 连锁与潜行单格；铲草径、锄地、剪羊毛、斧剥树皮。
  - 弓拉弓射箭（扣箭扣耐久）、弩满蓄装填与再次右键发射扣耐久、三叉戟投掷离手且铭文/精修/耐久保留、重锤下落增伤与 AoE。
  - 弓/弩/三叉戟第一人称与第三人称蓄力姿态截图目检通过；附魔标签与形态切换 `TOOL`/`WEAPON_MINING` 同步通过。

---

## 11. 追加修复（顶点可视化、形态切换不缩放、新建蓝图与类型条显示不全）

### 11.1 3D 顶点手柄、线框、边加点预览与点选

- `MeshOps.uniqueEdges(mesh)`：去重枚举全部无向网格边（`{小序号, 大序号}`，首次出现顺序）。
- `MeshRaycast.pickVertex(...)` / `MeshRaycast.pickEdge(...)`：纯几何射线手柄拾取（顶点按垂直距离阈值、边按射线-线段最近点距离阈值，均要求命中参数 `t > 0`）。
- `PartSceneObject`：
  - 选中部件默认显示**全部网格拓扑线框（亮白细线）** + **全部顶点实心小立方体手柄**（黄=普通顶点、橙=当前选中顶点、青=高亮边端点）。
  - 选中边画**加粗青色高亮线**，并在 `(v0,v1)` 上按 `比例 t` 实时绘制**亮紫红色预览方块**，一眼看到“点下插入后新顶点会落在哪”。
  - 手柄半长与线宽按 `transform().localToWorldMatrix()` 列向量长度换算到**世界尺度**（手柄世界半长 `clamp(部件世界跨度 * 0.055, 0.006, 0.026)`），再按 XYZ 各轴世界缩放反算本地半长，避免部件在场景里被缩小时手柄小到 1 像素看不见。
  - `onMouseClick` 在 `wireframeVisible` 时按“顶点 → 边 → 面”优先级拾取：点中顶点自动把序号和 XYZ 填入右侧并切到“网格”页；点中边自动定位所属面与边游标、填入 `v0/v1`、同步青色高亮并切到“网格”页。
  - 网格页新增“3D 顶点/线框手柄：显示/隐藏”开关与彩色图例说明。

### 11.2 切换形态不再缩放整把武器

- 根因：`WeaponBlueprintRenderer` 原先按**当前形态插值后的部件包围盒跨度 `maxSpan`** 动态计算 `uniformScale = targetSize / maxSpan`；只要某形态展开或收拢改变了整体跨度，整把武器就被整体放大/缩小。
- 修复：`uniformScale` 改用**基础姿态（各部件 `p.transform()`，相对基础锚点逆矩阵）**计算的 `baseMaxSpan`，跨所有形态保持恒定。形态变化只由各部件自身的插值位置/旋转/自身 scale 表现。非 GUI 中心居中仍按当前包围盒中心，GUI 图标保持固定比例。
- 真机验证：构造形态 1 将部件沿 Y 移出 +1.8（改变整体跨度）的武器，测得 `root` 矩阵均匀缩放恒为 `0.5801105`，且屏幕实测柱体像素宽度在形态 0/1 均为 `1274..1442`（168px）完全一致。

### 11.3 新建蓝图/新建部件弹窗与武器类型下拉显示不全

- 根因汇总（LDLib2 2.2.52 实测）：
  1. `Selector.dialog` 下拉挂在 `ModularUI` **根节点**且样式 `zIndex(1)`，而工作台 `Dialog` 设了 `zIndex(300)` → 下拉被对话框挡住，只露出一两行（截图里只露出“重锤”）；同时下拉定位用 `LAYOUT_CHANGED` 时宽高尚未稳定，容易漂到别处；`Dialog.close()` 移除自身也**不会连带移除挂在根节点的 `Selector.dialog`**，留下孤儿浮层。
  2. `Selector` 的 `listView` / `scrollerView.viewContainer` 未显式设 `FlexDirection.COLUMN`（依赖样式表类名），样式表未命中时 Taffy 默认 `ROW` 把候选横向挤在一起；候选 Label 来自 `UIElementProvider.text`（`TextWrap.HOVER_ROLL`），窄盒里中文折成两行重叠（如“重”和“锤”分两行）。
  3. 我们的 `FittedDialog` 中 `bodyScroller` 无显式高度且内部 `TextField`/`Selector` 默认 `flexShrink=1`，在高度受限时被压缩与固定高标签重叠；`viewPort` 自带 5px 内边距与 `Sprites.BORDER` 浅色边框造成“弹窗内再套一层灰框”。
- 修复：
  - `FittedDialog` 增加 `maxBodyH` 与显式 `setBodyHeight(contentH)`，`viewPort` 背景透明、内边距 1px，`contentContainer` 顶对齐，`addContent` 强制直接子项 `flexShrink(0)`。
  - 新增 `InlineDropdown<T>`：按钮条 + **直接展开在弹窗自身布局流内的双列中文按钮网格**（每次展开一次性列出全部候选，不设根节点浮层、无 zIndex 遮挡、关弹窗零残留、随弹窗滚动）。点击条可开合、点选项回填并自动收起，父回调同步调整 `setBodyHeight` 保证展开后也不重叠。已用于新建蓝图（主武器类型）、新建部件（模板、父级）、形态页新增形态（武器类型）。
  - 顶栏主武器类型选择改为自绘 `TypeBarDropdown`：顶栏按钮 + 挂在 root 下 `zIndex=500` 的**显式 COLUMN 纵向 20px 高固定宽按钮列表**（按钮统一 `styleContainedButton` 使用 `TextWrap.HIDE`，杜绝折行），一次列出全部 10 个类型；捕获阶段根节点 `MOUSE_DOWN` 监听点击外部即关闭（按事件 `target` 判断，零屏幕坐标换算）。

### 11.4 验证记录

- 单元测试：`./gradlew clean test --no-build-cache` → **190 项全部通过**（含 `MeshOpsTest` 新增 `uniqueEdges`、射线顶点/边拾取用例）。
- 真机冒烟（临时脚手架测后已删除并逐字节 sha256 还原配置）**16/16 步全 PASS**：3D 手柄/线框/预览点渲染与相机特写截图、射线点击顶点与边自动填字段并切网格页、UI 边插入后新顶点自动选中为橙色手柄、新建蓝图弹窗标签/输入框不重叠、展开后 10 个中文类型全部在屏幕内且在确认按钮上方、真实鼠标点击选“弓”并点“创建”成功生成弓蓝图且弹窗干净关闭、顶栏类型下拉 10 项单行无重叠、新建部件弹窗与模板内联下拉/取消按钮、形态切换前后缩放矩阵与屏幕像素宽度完全不变。所有截图均已目检通过。

### 11.5 二次修正（真实 FormService 提交链下的体积变化 + 手柄大小/标签页可见性）

- **为什么上一轮只改 `p.transform()` 基准仍会体积变化**：真实按 V 切形态走 `FormService.requestSwitch` → 服务端在 `commitTick` 调 `FormService.apply`，把 `ASSEMBLY_PROGRESS.parts` 中每个 `PartState` 的 `transform()` 覆盖为当前形态的目标变换（`part.withTransform(targetTf)`）。上一轮渲染器虽把 `uniformScale` 改成按 `p.transform()` 计算，但 `progress.parts()` 恰是被覆盖的对象，导致提交瞬间 `baseMaxSpan` 与 `baseAnchorInv` 跳变，进而在切换动画中途或完成后改变整把武器的缩放与相对位置。
- **彻底修复**：
  - `WeaponForms` 新增纯函数 `basePartTransforms(List<PartState>)`：读取 `forms.get(0).partTransforms()`（成型时写入的原始形态 0 基础姿态；`forms` 列表在切换与精修中从不改写，只有 `currentIndex` 变化）。缺键才回退 `p.transform()`。
  - `WeaponBlueprintRenderer` 的 `baseAnchorInv`、`baseMaxSpan`/`uniformScale`、`targetTransforms` 兜底全部改用 `basePartTransforms`；`anchorInv`（握持对齐）仍随插值平滑变化，但缩放系数恒定。
  - 目标姿态末帧提取统一为 `WeaponFactory.targetTransformsFromAnimation` 委托 `FormAnimSupport.target`（内部按 tick 排序取最大 tick 关键帧，并支持 `*` 通配轨道），修复旧实现取 `keys` 数组最后一个元素（数组未排序时与动画编辑器/预览显示的末帧不一致）的问题。
- **手柄尺寸与显示范围**：
  - 手柄世界半长降为 `clamp(worldSpan * 0.022, 0.0025, 0.011)`（约为上一版的 40%），线宽同步调细；点选半径放大（顶点 `r*3.2`、边 `r*2.2`）保证小手柄也好点。
  - `syncMeshHandleOverlay` 增加 `meshTabPage.isDisplayed()` 判断（`TabView` 切页会切换内容页 `setDisplay`）：**只有当前激活右侧“网格”标签页时**选中部件才绘制线框与顶点手柄，切到属性/UV/形态页自动隐藏。
- **验证**：单元测试 192/192 通过（新增 `basePartTransforms` 在提交覆盖下不变、乱序关键帧按最大 tick 取值两条单测）；真机走真实 `FormService.requestSwitch` 完整链路（断言确认提交确实覆盖了 `ASSEMBLY_PROGRESS.parts`），在切换前、切换中、提交后、切回形态 0 各节点测得 `uniformScale` 完全恒定（均为 `0.53571427`），形态 1 各部件 `sx/sy/sz` 均为 1；属性页截图无手柄、网格页截图小尺寸手柄正常。冒烟脚手架已全部清理并逐字节还原配置。
