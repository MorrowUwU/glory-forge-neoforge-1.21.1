# 数据模型 / 蓝图 Schema / 配置 Schema

> 约定：所有 id 用 `ResourceLocation`（`namespace:path`）；体积单位 mb（毫升级，整数）；所有 Codec 用 `RecordCodecBuilder`，网络用 `StreamCodec`（`RegistryFriendlyByteBuf`）；数据包/网络里的枚举一律用小写字符串。

## 1. 运行时数据模型（Java record）

### 1.1 物品上（DataComponent）

| DataComponent | 类型 | 何时写入 | 说明 |
|---|---|---|---|
| `glory_forge:assembly_progress` | `AssemblyProgress` | 组装/替换/打磨/切形态 | 半成品与成品的完整部件树；服务端唯一真相 |
| `glory_forge:weapon_stats` | `WeaponStats` | 成型/切形态/打磨 | 结算后的属性 + ItemAbility 集合 + 当前形态 |
| `glory_forge:blueprint_file` | `BlueprintFile(name, byte[] zip)` | 玩家导入/保存蓝图 | ZIP 原始字节（上限配置），只读展示用 |

```java
public record AssemblyProgress(
    ResourceLocation blueprintId,     // 蓝图 ID（manifest.id）
    int blueprintVersion,             // manifest.formatVersion
    long partTreeHash,                // 部件树哈希（见 §4），会话与物品关联键
    ResourceLocation currentFormId,   // 当前形态（M6）
    List<PartState> parts,            // 部件列表（有序）
    int revision                      // 每次服务端修改 +1，用于乐观校验
) { public static final Codec<AssemblyProgress> CODEC = ...; public static final StreamCodec<RegistryFriendlyByteBuf, AssemblyProgress> STREAM_CODEC = ...; }
```

```java
public record PartState(
    String partId,                    // 蓝图内节点 id（manifest/parts 中唯一）
    String slot,                      // 槽位（模板 slot，如 blade / guard / grip）
    ResourceLocation templateId,      // 部件模板（数据包）
    String meshId,                    // 蓝图内 meshes/<meshId>.json
    int budgetMb,                     // 该部件体积预算（1000 / 800，可配）
    List<MaterialFill> fills,         // 已填充材料（ΣvolumeMb ≤ budgetMb）
    List<PartLink> links,             // 端口连接
    TransformData transform,          // 部件在武器空间中的变换
    boolean allowFloating,            // 魔法部件豁免浮空/连通
    @Nullable PolishRecord polish,    // 打磨结果（永久写入）
    List<Float> meshSize,             // M8 自定义尺寸（可空）
    List<GemInlay> gems               // 镶嵌宝石列表（可选字段，默认空列表，见 09-m8-notes §11.4）
) {}

public record MaterialFill(ResourceLocation materialId, int volumeMb, @Nullable String group, @Nullable String form) {} // group=对应 mesh 的材质组；form=填充形态 block/ingot（旧数据可空）
public record PartLink(String port, String toPart, String toPort) {}
public record TransformData(float px, float py, float pz, float qx, float qy, float qz, float qw, float sx, float sy, float sz) {}
public record PolishRecord(int qualityTier, float quality, int elapsedMs, long gridSeed) {} // qualityTier: 0 未打磨 / 3 优 / 2 良 / 1 差
```

```java
public record WeaponStats(
    Map<ResourceLocation, Double> attributes,   // Attribute id → 数值（服务端结算结果；同时写入 vanilla ATTRIBUTE_MODIFIERS）
    Set<ItemAbility> abilities,                 // 本形态的 ItemAbility 整包（含 axe_dig、sword_sweep 等）
    int toolLevel,                              // mining level（vanilla Tool.Rule 用）
    ResourceLocation formId,                    // 形态 id
    int revision
) {}
```

> `DataComponents.TOOL`（`Tool`）由 `WeaponFactory`/`FormSwitcher` 依 `WeaponStats` 与武器类型配置重建并写入堆栈（挖掘速度、正确工具判定用），与 `abilities` 同进同退。

### 1.3 耐久与渲染绑定（2026-12-24 追加确认）

**耐久按所用材料加权**（`AttributeResolver#resolveDurability`，服务端计算）：

```
partDur(p)   = Σ_fill ( fill.volumeMb / part.budgetMb × material.attributes["durability"] )
             × lossCoefficient(p) × polishMultiplier(p)        // 损耗/打磨对耐久的系数沿用各自规则
weaponDur    = floor( Σ_p partDur(p) × weaponType.durabilityMultiplier )    // durabilityMultiplier 默认 1.0
```

- 材料未定义 `durability` 视为 0；`lossCoefficient` 来自 `LossModel`，打磨未完成视为 1.0（打磨只改品质系数，不改体积）。
- 结果写入 `WeaponStats.attributes["durability"]`，并同步到 `DataComponents.MAX_DAMAGE`/`MAX_STACK_SIZE` 相关的耐久设置（成品创建时写入 `DataComponents.MAX_DAMAGE`，对象为 `ModularWeaponItem`，不叠加原版工具耐久）。

**部件按所用材料材质渲染**：

- 数据包 `MaterialDef.texture`（`ResourceLocation` 贴图，`tint` 乘色默认 `[1,1,1,1]`）是材质外观唯一来源；
- 面 → 材质组 `group` → `PartState.fills` 中 `fill.group == group` 的填充 → 该材料 `texture + tint`；未指定 `group` 时取该部件体积最大的填充；都没有时回落到网格 `uv.atlas`。
- UV 仍由网格 `uv` 决定（只控制“贴哪块”），材质只决定“用哪张贴图/什么颜色”；换材料不需要改网格与 UV。编辑器（`PartSceneObject`）与 GeckoLib 渲染器都走同一个 `PartMaterialResolver.resolve(part, meshGroup)`。

### 1.4 材料直接从玩家背包消耗（2026-12-24 改版，删除工作台库存）

- **不再有**会话库存（原 `WorkbenchSession.materialStockMb`、存入/分配流程、`Deposit`/`Allocate` 网络包全部删除）。
  旧存档里残留的 `materialStockMb` 字段解码时被忽略；部件上已有的 `fills` 保留。
- **填充 = 直接计算 + 直接扣背包**：`C2SFillPartPayload(partId, materialId, form)`；
  `form` 取 `"block"`（方块）或 `"ingot"`（锭），对应数据包 `MaterialDef.items[form]` 的物品。
  - 填充量：`units = floor(部件剩余预算 / MaterialDef.volumes[form])`，至少 1 单位；`filled = units × 单位体积`；
    例：iron 预算 1000mb → block 消耗 1 个铁块（1000mb）；ingot 消耗 6 个铁锭（864mb，剩 136mb）。
  - 预算 800mb 时 block 不足 1 个方块（拒绝），ingot 扣 5 个锭（720mb）。
  - 校验顺序：阶段 EDITING → 部件存在 → 材料/形态有效 → 报价成功 → 背包（主背包 items + 副手 offhand）数量足够
    → 先用 `WorkbenchSession.withPartFill` 算出新会话 → 再 `consumeItem` 扣物品 → `setSession` 同步；
    任一失败都不扣物品（原子）。
  - 蓝图部件创建/实例化时使用 `MaterialForms.exactQuote(def, form, volumeMb)`：`volumeMb` 必须整除单位体积
    （蓝图 fill 的 `form` 字段可选，例：`{"material":"glory_forge:iron","volumeMb":864,"form":"ingot"}` → 6 锭）。
- **成品**：组装不再额外扣材料（填充时已扣）；成型后 `withClearedFills` 清空部件 fills，防止同一批填充重复组装。
- 服务器其余结算（材料属性、耐久加权、损耗、打磨、迷宫品质）不变。

### 1.2 部件树哈希（会话↔物品关联）

```
partTreeHash = fnv1a64( canonical(sort(parts, by partId)) )
canonical(part) = partId|slot|templateId|meshId|budgetMb|fills(sorted)|links(sorted)|transform(量化到 0.001)|allowFloating
```

- 只对**结构**做哈希（不含 polish / revision / 当前形态），这样打磨、切形态不会打破关联；
- 会话（BlockEntity）记录 `(blueprintId, partTreeHash, itemStackId 引用)`；物品 `AssemblyProgress` 同字段；UI 打开时校验不一致则拒绝续接。

## 2. 蓝图文件 `.gfblueprint`（ZIP 容器）

```
manifest.json
parts/<partId>.json
meshes/<meshId>.json
animations/<animId>.json
```

硬规则：路径不允许 `..`、绝对路径、反斜杠；单文件 ≤ `network.maxBlueprintBytes`；总解压 ≤ 4×；`manifest.json` 必须是第一个校验项。

### 2.1 `manifest.json`

```json
{
  "formatVersion": 1,
  "id": "glory_forge:iron_longsword",
  "name": "Iron Longsword",
  "author": "player",
  "primaryWeaponType": "glory_forge:sword",
  "forms": [
    { "formId": "glory_forge:sword", "weaponType": "glory_forge:sword", "switchAnimation": "animations/switch_sword_axe.json" },
    { "formId": "glory_forge:axe",   "weaponType": "glory_forge:axe",   "switchAnimation": "animations/switch_sword_axe.json" }
  ],
  "slotTemplates": { "blade": "glory_forge:blade", "guard": "glory_forge:guard", "grip": "glory_forge:grip" },
  "requiredSlots": ["blade", "grip"],
  "parts": ["parts/blade.json", "parts/guard.json", "parts/grip.json"]
}
```

- `slotTemplates` 绑定**槽位模板**，不冻结模型：模板来自数据包（`glory_forge:blade`），约束该槽位允许的部件模板/端口/连接规则。
- `requiredSlots` 缺失 → 服务端拒绝成型（需求 7）。

### 2.2 `parts/<partId>.json`

```json
{
  "id": "blade",
  "slot": "blade",
  "template": "glory_forge:standard_blade",
  "mesh": "meshes/blade.json",
  "budgetMb": 1000,
  "allowFloating": false,
  "fills": [{ "material": "glory_forge:iron", "volumeMb": 864, "group": "body", "form": "ingot" }],
  "transform": { "pos": [0, 0.5, 0], "rot": [0, 0, 0, 1], "scale": [1, 1, 1] },
  "ports": [
    { "id": "base", "pos": [0, 0, 0] },
    { "id": "tip",  "pos": [0, 1.2, 0] }
  ],
  "links": [{ "port": "base", "to": "grip", "toPort": "top" }]
}
```

- `models/…`不允许出现：部件只引用 `meshes/…` 与数据包 `template`。
- 非魔法部件必须出现在连通图里；魔法部件 `allowFloating=true`（模板或数据包定，玩家改不了）豁免。

### 2.3 `meshes/<meshId>.json`（网格 / 材质 / UV 三者分离）

```json
{
  "formatVersion": 1,
  "meshId": "blade",
  "mesh": {
    "vertices": [[0,0,-0.05], [0.05,0,-0.05], [0.05,0.15,-0.05], [0,0.15,-0.05], [0,0,0.05], [0.05,0,0.05], [0.05,0.15,0.05], [0,0.15,0.05]],
    "faces": [
      { "vertices": [0,1,2,3], "group": "body", "uvFace": 0 },
      { "vertices": [4,7,6,5], "group": "body", "uvFace": 1 }
    ]
  },
  "materials": {
    "groups": { "body": { "tint": [1.0, 1.0, 1.0, 1.0], "renderLayer": "solid" } },
    "binding": "from_fills"
  },
  "uv": {
    "sets": {
      "default": {
        "atlas": "glory_forge:textures/part/blade.png",
        "faces": [
          { "rect": [0.0, 0.0, 0.25, 0.25], "rot": 0 },
          { "rect": [0.25, 0.0, 0.5, 0.25], "rot": 0 }
        ]
      }
    },
    "activeSet": "default"
  }
}
```

- 三个顶层块 `mesh` / `materials` / `uv` **独立存取**：UV 编辑只改 `uv`，不重烘 `mesh`；换材料只改 `parts[].fills`，不碰 mesh/uv。
- `mesh.faces[].group` 关联 `materials.groups`；实际材质外观来自数据包材料（`MaterialDef.texture` + `MaterialDef.tint`，按 `fills[].group` 绑定；见 §1.3）。`groups[].tint` 作为网格侧乘色，再乘材料 tint。
- `materials.binding` 固定 `"from_fills"`（M1 校验）；UV 与材质解耦：换材料不改 mesh/uv。
- 也支持 `"kind": "standard_cube"` 简写成方块（`size:[w,h,d]` + 6 面默认 UV），编辑器新建标准方块子部件用。

### 2.4 `animations/<animId>.json`

```json
{
  "formatVersion": 1,
  "id": "switch_sword_axe",
  "durationTicks": 14,
  "tracks": [
    { "part": "blade", "keys": [
      { "tick": 0,  "pos": [0, 0.5, 0], "rot": [0, 0, 0, 1], "scale": [1, 1, 1], "easing": "ease_in_out" },
      { "tick": 14, "pos": [0, 0.4, 0], "rot": [0, 0, 0.7071, 0.7071], "scale": [0.8, 1.1, 0.8], "easing": "ease_out" }
    ]}
  ],
  "markers": [
    { "tick": 7, "type": "commit_form", "formId": "glory_forge:axe" }
  ]
}
```

- 至少 1 个 `commit_form` 标记（提交形态的精确 tick）；服务端按该 tick 切换属性/ItemAbility，客户端只看动画。
- 导出 GeckoLib 时映射为 `AnimationController#triggerableAnim(name, RawAnimation)`，动画键名沿用 `id`。

### 2.5 版本迁移

`formatVersion` 当前 = 1；`BlueprintMigrations.migrate(JsonObject, int from)` 逐级升级（`1→2` 等）。未知/更高版本 → 拒绝并提示升级模组，不猜测。

## 3. 数据包 JSON（`data/glory_forge/glory/...`）

### 3.1 材料 `materials/*.json`

```json
{
  "displayName": "Iron",
  "volumes": { "ingot": 144, "block": 1000 },
  "items": { "ingot": "minecraft:iron_ingot", "block": "minecraft:iron_block" },
  "attributes": { "attack": 2.0, "durability": 250.0, "weight": 1.0 },
  "specialBonuses": [
    { "id": "glory_forge:sturdy", "attribute": "durability", "value": 0.05, "appliesFrom": "full" }
  ],
  "allowFloating": false,
  "texture": "glory_forge:textures/material/iron.png",
  "tint": [1.0, 1.0, 1.0, 1.0]
}
```

- `texture` 为部件渲染时该材料的贴图（必填，缺失时记录警告并回落网格 atlas）；`tint` 为可选 ARGB 乘色，默认白（不染色）。

- `volumes` 是可用形态 → 每单位体积（mb）；`items` 是形态 → 对应物品 id（如 `ingot→minecraft:iron_ingot`、`block→minecraft:iron_block`）。
  填充材料时按形态换算并**直接从玩家背包消耗对应物品**（见 §1.4）。`allowFloating` 也可写在部件模板上，二者任一为 true 即豁免。

### 3.2 武器类型 `weapon_types/*.json`

```json
{
  "displayName": "Sword",
  "slots": ["blade", "guard", "grip", "pommel"],
  "attributeBonuses": { "attack": 1.0, "attackSpeed": -2.4 },
  "abilities": ["sword_dig", "sword_sweep"],
  "tool": { "miningSpeed": 1.5, "damagePerBlock": 2, "level": "stone" },
  "canFellTree": false,
  "durabilityMultiplier": 1.0
}
```

- `abilities` 使用 `ItemAbility.CODEC` 的 name 字符串（`sword_dig`、`axe_dig`、`axe_strip`、`pickaxe_dig`、`hoe_till`、`shovel_flatten`、`shovel_dig`...），加载时 `ItemAbility.get(name)`，未知能力记录警告并跳过。
- `canFellTree` 仅 `true` 的形态（斧）启用砍树。

### 3.3 部件模板 `part_templates/*.json`

```json
{
  "displayName": "Standard Blade",
  "slot": "blade",
  "allowFloating": false,
  "budgetOptionsMb": [1000, 800],
  "defaultCubeSize": [0.08, 0.9, 0.02],
  "ports": ["base", "tip"]
}
```

## 4. 服务端配置 `config/glory_forge-server.toml`（ModConfig.Type.SERVER）

```toml
[loss]
    # 损耗起始（%）：未填充比例低于此值不计损耗
    startPercent = 5.0
    maxLossPercent = 35.0            # 超过即不可成型
    curve = "LINEAR"                 # LINEAR | STEPPED
    # STEPPED 用："损耗%阈值=属性系数"，按阈值升序（ModConfigSpec 原生列表，避免嵌套数组）
    steps = ["10=0.9", "20=0.7", "30=0.4"]

[assembly]
    overlapThreshold = 0.15          # 部件 AABB/体积重叠占比上限，允许配置
    mazeBaseCols = 7
    mazeBaseRows = 7
    mazeFacesPerLevel = 4            # 面数→复杂度：每 N 面升一级
    mazeMaxCols = 33
    mazeMaxRows = 33
    mazeWallDensity = 0.30
    mazeMaxSteps = 600               # 服务端校验 moves 长度上限
    collisionPenalty = 0.05
    qualityFloor = 0.25

[polish]
    qualityFull = 1.0
    qualityGood = 0.7
    qualityPoor = 0.4
    fullThresholdMs = 1200
    goodThresholdMs = 2500

[minigames]
    enabled = false                  # 默认关闭小游戏（迷宫组装/九宫格打磨/替换迷宫），预留后续平衡玩法

[refine]
    gemMaxPerPart = 2                # 每个部件最多镶嵌宝石孔数（1..6）
    inscriptionMaxLength = 24        # 铭文最大字符数（4..40，自动过滤控制符与 § 格式码）
    gemDefinitions = [ ... ]         # 可选覆盖宝石目录："itemId=attr:value,..."，缺省用内置 6 种目录

[form]
    staticInherit = 0.5              # 部件静止时基础属性继承比例
    movedInherit = 1.0               # 部件有位移时继承比例
    movedEpsilon = 0.02              # 位移判定阈值（格）
    lockDuringAnimation = true
    checkFloatingEndpointsOnly = true  # 只校验动画前后静态端点
    floatingTolerance = 0.05          # 端点浮空容差

[replace]
    resetPolish = true
    returnOldMaterial = false        # 固定不返还

[network]
    maxRequestsPerSecond = 20        # 每玩家 C2S 限速
    maxBlueprintBytes = 2000000      # 蓝图 ZIP 上限（字节）

[budget]
    defaultBudgetMb = 1000           # 新建部件可选预算
    altBudgetMb = 800
```

> 需求 15 拆分：**TOML 只放规则数值**（继承比例、最大损耗、损耗起点、重叠阈值、碰撞惩罚、九宫格阈值、替换是否重置打磨）；**数据包 JSON 放内容**（材料体积/属性/特殊加成/allowFloating、武器类型槽位/加成/abilities）。

## 5. 数值与未决问题（2026-12-24：已全部按“默认”确认）

> 确认结果：下表“默认建议”全部生效；另追加两条规则并已写入 §1.3：
> ① 武器耐久 = 材料加权计算（`Σ 填充体积/budget × material.durability × 损耗系数 × 打磨系数 × weaponType.durabilityMultiplier`）；
> ② 部件渲染使用所选材料的材质（`MaterialDef.texture` + `tint`，按 `fills[].group` 绑定到网格材质组）。
> 以下保留为设计依据备查，后续如需改数值只改 TOML 配置即可。

| # | 问题 | 我的默认建议 |
|---|---|---|
| 1 | 蓝图如何进入游戏：客户端文件对话框选 `.gfblueprint` 上传给服务端（走 `C2SImportBlueprintPayload`，上限 2MB），还是只允许工作台内创建？ | 两者都要：导入 + 编辑器保存（保存后生成蓝图物品/写入会话） |
| 2 | 体积预算 1000/800 是每个新部件在 UI 里二选一，还是按槽位预设？ | 新建部件时选择，默认 1000，可选 800 |
| 3 | 铁锭→144mb 如何扣：按物品拆 mb（允许余数？如 1000mb 铁块=6 锭+136mb） | **2026-12-24 改版**：删除工作台库存/存入；填充时按形态整单位直接扣玩家背包：block→方块（1000mb/个）、ingot→锭（144mb/个），`units = floor(剩余预算/单位体积)`，蓝图精确填充要求整除 |
| 4 | 损耗曲线 LINEAR 的精确定义 | `lossPct = max(0, (1 - filled/budget)*100 - startPercent)`；系数 = `clamp(1 - lossPct/(100-startPercent), 0, 1)` 再乘属性 |
| 5 | STEPPED 档位默认值是否用上表 `[[10,0.9],[20,0.7],[30,0.4]]` | 用上表，可改 |
| 6 | 迷宫：面数→复杂度公式 | 尺寸 = `base + floor(faces / facesPerLevel)`（列行同增），密度固定；封顶 `maxCols/maxRows` |
| 7 | 打磨用时阈值（毫秒）与服务端计时粒度 | 以服务端 tick 计：`full ≤ 24 ticks (1200ms)`、`good ≤ 50 ticks`，其余为 poor |
| 8 | “九宫格随机排列 1-9，按序点击”里的“序” | 指按数字 1→9 顺序点击（数字随机摆放）；不是按某方向 |
| 9 | 重叠阈值判定方式 | 以部件 `mesh` 的 AABB 相交体积 / 较小部件体积 计算 |
| 10 | 属性条目集合（`attack`、`attackSpeed`、`durability`、`weight` 是否齐全？还有 `reach`/`armorPierce` 吗？） | 先 4 项：attack / attackSpeed / durability / weight；其余预留 |
| 11 | 多形态武器：形态列表放蓝图 `manifest.forms` + 数据包 `weapon_types`，切换键默认绑定？ | 默认 `V`（可改键）；一个武器 2~3 个形态，由蓝图声明 |
| 12 | 斧形态砍树：范围/耐久消耗/触发方式 | 砍倒相连原木（上限 64，可配），每块消耗 1 耐久；同 Shift 潜行可禁用 |
| 13 | 编辑器 M2 的能力边界 | M2：标准方块子部件可建/改尺寸/拖动 + UV 矩形编辑；自定义多面体仅渲染（编辑放 M3 前） |
| 14 | 半成品 `AssemblyProgress` 存在物品上 —— 蓝图本身是物品还是会话/世界数据？ | 蓝图文件进 BlockEntity 会话（导入后保存到会话）；蓝图“物品”仅作为可交易的蓝图凭证（带 id，不内嵌几何） |
