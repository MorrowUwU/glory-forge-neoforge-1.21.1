# 24. 数值完善：逐部件独立扣料、正态体积曲线、核心倍率、密度重量与模板增益

本文覆盖本轮数值体系重构。所有数值均可在数据包 JSON 或服务端 TOML 配置文件中调整，纯函数集中在
`material/StatFormulas.java` 与 `material/AttributeResolver.java`。

## 1. 每个部件的材料消耗独立计算

- `MaterialCostCalculator.compute`：**逐部件独立**汇总填充体积，同部件内同物品（同单位体积）先合并体积，
  再按 `ceil(总体积 / 单位体积)` 向上取整折算物品数量；不同部件各自向上取整后再跨部件累计。
- 示例（铁锭 144mb）：
  - 两个部件各 50mb 铁 → 部件 A `ceil(50/144)=1`，部件 B `ceil(50/144)=1` → 合计 **2 个铁锭**（不会合并成 100mb 只算 1 个）；
  - 同一部件内两次 50mb 铁（不同材质组） → 合并 100mb → `ceil(100/144)=1` → 1 个铁锭；
  - 材料消耗按标签规则：金属沿用阈值（≤288mb 用锭：288mb 铁 = 2 铁锭；>288mb 用块：289mb 铁 = 1 铁块）；木材每 1000mb 1 个橡木原木（288mb → 1 个原木，1001mb → 2 个原木）；其他标签每 144mb 1 个对应物品；魔法独立配置，详见 docs/design/28。
- 该规则同时作用于锻造台「组装消耗」预览与服务端真实扣料（两处共用同一 `compute`）。

## 2. 标准正态体积分布（材料属性）

材料 JSON 的 `attributeBasis`：

```json
"attributeBasis": {
  "basisMb": 288,
  "sigmaMb": 0,
  "values": { "attack": 2.0, "durability": 250.0 }
}
```

- 部件内同种材料的填充体积合并为 `V`，其属性贡献倍数：

  `g(V) = exp(-0.5 * ((V - basisMb) / sigma)^2)`

  即均值 μ = `basisMb`（默认 288）、标准差 σ = `sigmaMb`（>0 时使用），否则 σ = `basisMb × TOML gaussianSigmaRatio`
  （默认 0.75 → 216）。曲线峰值归一到 1（V = basisMb 时材料提供 `values` 的 1 倍），两侧按标准正态形状对称衰减。
- 材料属性贡献 = `values[a] × g(V) × 核心倍率 × 损耗系数 × 打磨系数`，最终再乘以迷宫品质系数（与旧版一致）。
- `attributeBasis.values.weight` 在新体系中**不再使用**，重量改由顶层 `density` 计算（未配置 `density` 的旧材料仍可回退线性 weight 值）。
- `specialBonuses`（如铁的 sturdy 耐久 +5%）在新体系仍按 `full` 触发。

## 3. 核心部件 1.2 倍属性

- 核心槽位 = 主核心槽位（`WeaponTypeDef.effectiveCoreSlot()` 取 `coreSlots` 第一个槽位）+ `grip`（详见 docs/design/25）；
  每个核心槽位只允许一个部件，grip 既是核心部件也是浮空检验基准。
- 每个核心槽位上的**第一个核心部件**（主核心部件与握柄各一个），其材料属性贡献额外乘以 `coreAttributeMultiplier`（默认 **1.2**）；
  核心部件的多个子部件（使用其它槽位）、同槽位重复部件与其它槽位均为 1.0。核心倍率**不作用于重量**、部件模板增益、宝石与武器类型加成。

## 4. 武器重量与重量扣攻速

- 材料 JSON 顶层新增 `density`（密度，单位 g/cm³，适配已内置材料）：

  `重量(kg) = Σ density × 材料体积(mb) / 1000 × weightScale × 部件模板 weightMultiplier`

  - 重量只按实际填充体积与密度计算，不受迷宫品质、打磨、损耗影响；核心倍率也不放大重量。
- 重量攻速惩罚：超出免罚重量 `weightFreeKg`（默认 0.25kg）后，每 kg 扣 `weightAttackSpeedPenaltyPerKg`（默认 0.15）最终攻速：

  `最终攻速 = baseAttackSpeed(4.0) + 材料/模板/武器类型攻速偏移 − max(0, 重量 − weightFreeKg) × 每秒每kg惩罚`

  随后夹到攻速下限 `minAttackSpeed`（默认 **0.5**，即攻速最低为 0.5）。`WeaponStats.attackSpeed` 保存相对
  `baseAttackSpeed` 的偏移，面板攻速 = `baseAttackSpeed + attackSpeed`。
- 当前内置材料密度（g/cm³）：

| 材料 | density | 峰值攻击 (288mb) | 峰值耐久 (288mb) |
|---|---|---|---|
| `oak_log` 橡木原木 | 0.70 | 0.0 | 50 |
| `end_stone` 末地石 | 2.50 | 2.0 | 320 |
| `diamond` 钻石 | 3.52 | 3.0 | 1561 |
| `iron` 铁 | 7.87 | 2.0 | 250（sturdy +5%） |
| `copper` 铜 | 8.96 | 1.5 | 240 |
| `netherite` 下界合金 | 16.0 | 4.0 | 4062 |
| `gold` 金 | 19.3 | 0.0 | 180 |

> 说明：`values` 现在是「叠加在基础攻击 1 与武器模板增益之上的材料增量」：橡木原木 0 攻击 + 剑模板 3 = 原版木剑
> `1+3`，铁 2 → 铁剑 `1+3+2=6`，钻石 3 → 7，下界合金 4 → 8，金 0 → 4。

## 5. 武器模板数值增益（原版参照）

攻击 = `baseAttack(1.0) + 材料攻击×品质 + 部件模板攻击增益 + 武器类型 attributeBonuses.attack`，
武器类型加成不再被跳过，且不受品质/打磨影响。`weapon_types/*.json` 的 `attributeBonuses` 现配置：

| 类型 | attack 增益 | attackSpeed 偏移 | 木级面板（材料=橡木原木，288mb） |
|---|---|---|---|
| `sword` 剑 | +3.0 | −1.0 | 攻击 1+3 = 4，攻速 4−1 = 3.0 |
| `axe` 斧 | +6.0 | −3.2 | 攻击 1+6 = 7，攻速 4−3.2 = 0.8 |
| `pickaxe` 镐 | +1.0 | −2.8 | 攻击 2，攻速 1.2 |
| `shovel` 锹 | +1.5 | −3.0 | 攻击 2.5，攻速 1.0 |
| `hoe` 锄 | 0.0 | −3.0 | 攻击 1，攻速 1.0 |
| `mace` 重锤 | +5.0 | −3.4 | 攻击 6，攻速 0.6 |
| `trident` 三叉戟 | +8.0 | −2.9 | 攻击 9，攻速 1.1 |
| `bow` 弓 | +1.0 | 0.0 | 攻击 2 |
| `crossbow` 弩 | +3.0 | 0.0 | 攻击 4 |
| `shears` 剪刀 | 0.0 | −1.6 | 攻击 1，攻速 2.4 |

> 木剑和木斧使用 288mb 橡木原木（重量约 0.20kg，不超过免罚重量 0.25kg），因此面板严格等于上表示例
> 「木剑 1+3 / 4-1、木斧 1+6 / 4-3.2」。材料没有 `attributeBasis` 的旧数据仍走旧版线性公式与旧类型加成规则。

## 6. 部件模板数值差异、修复与切换

- `part_templates/*.json` 新增可选字段：

```json
"attributeBonuses": { "attack": 1.0, "attackSpeed": -0.2 },
"weightMultiplier": 1.25
```

  `attributeBonuses` 每部件叠加一次（不受品质/打磨/损耗缩放），`weightMultiplier` 缩放该部件的材料重量。
- 修复护手/剑首模板显示错误：此前没有 guard/pommel/axe_head/handle 模板，`findTemplateForSlot` 回退到
  `standard_blade`。现新增专属模板（均为可配置 JSON）：
  - 护手：`standard_guard`（攻速 +0.1，自重 ×0.9）、`heavy_guard`（攻击 +0.5，攻速 −0.15，自重 ×1.3）
  - 剑首：`standard_pommel`（攻速 +0.1，自重 ×0.8）、`weighted_pommel`（攻击 +0.4，攻速 −0.2，自重 ×1.4）
  - 斧刃：`standard_axe_head`（攻击 +0.5，自重 ×1.0）、`heavy_axe_head`（攻击 +1.2，攻速 −0.25，自重 ×1.25）
  - 斧柄：`standard_handle`（攻速 +0.1，自重 ×0.9）
  - 握柄新增 `wrapped_grip`（攻速 +0.2，自重 ×0.85），与 `standard_grip` 区分；`standard_blade`/`heavy_blade` 保持不变并补上数值字段。
  - 语言键：`part_template.glory_forge.<模板id>`（中文：标准护手 / 重型护手 / 标准剑首 / 配重剑首 等）。
- `BlueprintEdits.templatesForSlot(slot)` 返回该槽位可用模板（`standard_<slot>` 优先，其余按 id 排序）；
  `findTemplateForSlot` 取首个，从而 guard → `standard_guard`、pommel → `standard_pommel`、axe_head → `standard_axe_head`、handle → `standard_handle`。
- 模板可切换：新增服务端 op `set_part_template`（`partId`, `template`；仅蓝图绘制台允许，锻造台/精修仍按形状编辑操作拒绝）。
  `BlueprintEdits.withPartTemplate` 更新部件 `template`、按模板 `slot` 同步部件槽位，并更新 `manifest.slotTemplates`；保留预算/网格/材料计划，
  支持撤销重做与蓝图库自动保存。
- UI（属性页顶部）：蓝色绘制台显示「模板」内联中文下拉（列出当前槽位可用模板），下方显示模板数值摘要
  （如 `攻击 +0.5 · 攻速 -0.15 · 自重 ×1.30`）；锻造台材料页只读显示模板中文名与数值摘要。
- 形态切换：`FormSwitcher.switchForm(..., basisModel)` 在 `AttributeResolver.usesBasis(parts)` 为 true 时采用新体系：
  继承后的部件基础 + 新武器类型加成 + 基础攻击 1，重量不随继承衰减，并按总重量重新计算攻速惩罚与下限；旧材料保持旧行为。

## 7. 全部可配置项

### 7.1 服务端 TOML（`config/glory_forge-server.toml` → `[stats]`）

| 键 | 默认 | 说明 |
|---|---|---|
| `baseAttack` | `1.0` | 玩家空手基础伤害（攻击 = baseAttack + 材料/模板/类型增益） |
| `baseAttackSpeed` | `4.0` | 面板基础攻速；最终攻速 = baseAttackSpeed + 偏移，下限 `minAttackSpeed` |
| `minAttackSpeed` | `0.5` | 攻速最低值（默认 0.5） |
| `coreAttributeMultiplier` | `1.2` | 核心槽位部件材料属性倍率 |
| `gaussianSigmaRatio` | `0.75` | 材料未写 `sigmaMb` 时的标准差比例（σ = basisMb × ratio） |
| `weightScale` | `1.0` | 重量换算系数（kg = density × mb / 1000 × weightScale） |
| `weightFreeKg` | `0.25` | 免罚重量（kg） |
| `weightAttackSpeedPenaltyPerKg` | `0.15` | 每超出 1kg 扣除的最终攻速 |

### 7.2 数据包 JSON

- `materials/<id>.json`：`density`、`attributeBasis.basisMb` / `attributeBasis.sigmaMb`（可选）/ `attributeBasis.values`（峰值属性）。
- `weapon_types/<id>.json`：`attributeBonuses`（所有属性现在都会叠加，含 attack 与 attackSpeed）、`durabilityMultiplier`。
- `part_templates/<id>.json`：`attributeBonuses`、`weightMultiplier`、白名单、默认尺寸、端口、预算选项。
- 语言：`assets/glory_forge/lang/zh_cn.json` / `en_us.json` 的 `part_template.glory_forge.<id>`。

## 8. 属性显示与工具提示

- 蓝图绘制台「属性预览」采用逐行排版：`最差` / `完美` 各为一组多行文本，每组标题下每个属性独占一行
  （`攻击  X.XX`、`攻速  Y.YY`、`重量  Z.ZZ kg`、`耐久  D`），其中攻速为最终面板攻速（`baseAttackSpeed + attackSpeed`）。
- 成品武器 tooltip：`攻速: 2.7（4 − 1.3）`、`重量: 2.27 kg`；`MaterialMining.buildAttributeModifiers` 的攻速修饰符按
  `baseAttackSpeed + offset − 4.0` 换算并夹到 `minAttackSpeed − 4.0` 下限，保证面板攻速最低为 0.5。
- 逐部件基础属性（`AttributeResolver.resolvePartBase(parts, weaponTypeId, quality, loss)`）保留材料/模板/重量/宝石贡献，
  供形态继承与精修重算使用（旧 3 参数重载保留兼容）。

## 9. 验证

- 单测：更新 `NewMaterialRulesTest` 为高斯+核心+类型加成预期；新增 `NumericBalanceTest` 覆盖逐部件独立扣料、
  正态曲线对称与峰值、核心 1.2 倍（重量不放大）、密度重量与攻速惩罚、攻速最低 0、木剑/木斧模板数值、
  部件模板数值差异、`withPartTemplate` 切换与 `slotTemplates` 同步、形态切换新体系、出厂 JSON 模板/材料/武器类型配置。
- 实机冒烟（11/11 PASS）：绘制台新建剑蓝图（blade/guard/grip），护手默认显示「标准护手 ▼ / 攻速 +0.1 · 自重 ×0.90」，
  下拉切到「重型护手」后摘要变为「攻击 +0.5 · 攻速 -0.15 · 自重 ×1.30」；属性预览完美行为
  `攻 11.30 · 速 1.90 · 重 7.25kg · 耐 892`（3 部件默认铁，含核心 1.2 倍、铁 sturdy+5% 与重型护手模板增益）。
  锻造台加载后模板只读显示「重型护手」与相同摘要，三部件各设 288mb 铁时组装消耗显示 `铁块×3`（逐部件各 1 个）；
  给予 5 个铁块并组装成功后：成品 `attack=11.3, durability=892, attackSpeed=-2.1（面板 1.9）, weight=7.253`，
  背包剩余 2 个铁块（消耗 3 个），tooltip 显示 `攻速: 1.9（4 − 2.1）` 与 `重量: 7.25 kg`；截图目检属性页/预览/锻造台消耗。
