# 46. 当前数值设计总览（平衡审查用）

> 注：部件槽位与模板数值已按 `docs/design/50-slot-template-redesign-icon-and-text-cleanup.md` 重做（各类型独立槽位、每槽 2 个模板、标准中性/特化取舍）；本文旧模板表仅作历史快照。

> 注：部分数值已被 `docs/design/47-volume-curve-gold-runes-pen-ink-and-form-balance.md` 更新（288mb 以上线性增加、金部件金纹增幅与双铭文槽、换材清零全部加工、笔墨绘制、非主形态类型加成 ×0.75）。

> 数值来源：`data/glory_forge/glory/{materials,part_templates,weapon_types}/*.json`、`craft/Rules.java`（默认 `config/glory_craft.json`，设为 A）、`GloryConfig.java` 默认值（设为 B）、`GemCatalog` / `GemStyleCatalog` 默认行。最后核对：2026-12-29。

## 1. 属性结算公式（标准正态体积体系）

部件内同种材料填充体积合并为 V（mb）：

- 材料体积系数：`g(V) = exp(-0.5 * ((V - basisMb) / σ)^2)`，`basisMb = 288`，`σ = σMb（未写时=288×0.75）= 216`。
  峰值：288mb=1.000、144/432mb=0.801、576mb=0.411、800mb=0.060、1000mb=0.0044。
- 材料贡献：`values[a] × g(V) × 核心倍率 × 部件打磨完整度系数 × 武器品质`。
  - 核心槽位 = 主核心槽位（剑/镐/等 blade，斧 axe_head）+ grip；每个核心槽位仅**第一个**部件 ×1.2（不作用于重量、模板、宝石、类型加成）。
  - 部件打磨完整度系数 `part.power() = integrity^1 × (1 + 打磨品质 × 0.25)`；未打磨=1。
  - 铁 `sturdy`：品质≥1.0 时，该材料耐久贡献 ×1.05（新体系未检查是否填满预算）。
- 宝石：固定属性直接并入材料项后同乘品质（攻击/攻速/耐久）；重量宝石 `×品质` 直接加到总重量；宝石不受核心/打磨/完整度影响。
- 最终属性：
  - 攻击 `= 1.0 + 材料及宝石攻击×品质 + Σ模板攻击 + 武器类型攻击`
  - 耐久 `= floor((材料及宝石耐久×品质 + Σ模板耐久 + 类型耐久) × 类型durabilityMultiplier)`
  - 攻速（面板）`= clamp(4.0 + 材料/宝石攻速×品质 + Σ模板攻速 + 类型攻速 − max(0, 重量kg − 0.25) × 0.15, ≥0.5)`
  - 重量 `= Σ 密度 × mb / 1000 × 模板weightMultiplier × (1 − 风羽lightness)`（不受品质/打磨影响）
  - 攻击距离 `reach` = 握柄锚点包围盒中心到当前形态最远顶点的距离（保留 1 位小数），交互距离修饰符 = `reach − 3.0`。
- 品质（锻造完成度 q）：材料项（含宝石）线性乘 q；基础攻击 1、模板加成、类型加成不乘 q。

## 2. 材料（峰值=288mb，品质1/未打磨；`attributeBasis.values`）

| 材料 | 峰值攻击 | 峰值耐久 | 密度 g/cm³ | 288mb 重 kg | 硬度 | 宝石槽 | 修复点/件 | 修复完整度损耗 | 标签/形态 | 288mb 消耗 | 挖掘(等级/速度/范围) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---|---|---|
| oak_log 橡木原木 | 0 | 50 | 0.70 | 0.20 | 1 | 1 | 60 | 7% | wood / block 1000 | 1 原木 | wood / 2 / 1 |
| end_stone 末地石 | 2.0 | 320 | 2.50 | 0.72 | 4 | 2 | 130 | 4% | magic / block 1000 | 1 末地石 | stone / 3 / 3 |
| diamond 钻石 | 3.0 | 1561 | 3.52 | 1.01 | 5 | 3 | 320 | 3% | metal / ingot 144, block 1000 | 2 钻石 | diamond / 8 / 5 |
| iron 铁 | 2.0 | 250 (+5% sturdy) | 7.87 | 2.27 | 3 | 2 | 100 | 5% | metal / ingot 144, block 1000 | 2 铁锭 | iron / 6 / 3 |
| copper 铜 | 1.5 | 240 | 8.96 | 2.58 | 2 | 2 | 85 | 5.5% | metal / ingot 144, block 1000 | 2 铜锭 | copper(石级掉落) / 4 / 3 |
| netherite 下界合金 | 4.0 | 4062 | 16.0 | 4.61 | 6 | 3 | 500 | 2% | metal / ingot 144, block 1000 | 2 下界合金锭 | netherite / 9 / 5 |
| gold 金 | 0.0 | 180 | 19.3 | 5.56 | 1 | 3 | 65 | 6% | metal / ingot 144, block 1000 | 2 金锭 | gold / 12 / 3 |

备注：金 JSON 的 `attributes.attackSpeed:0.2` 在新体系未被读取（只读 `attributeBasis.values`）。材料 `attributes.weight` 同样不参与（重量由 density 算）。

## 3. 材料消耗规则（B `[material_cost]`）

- 金属：部件内该材料累计体积 ≤288mb → `ceil(V/144)` 个锭；>288mb → `ceil(V/1000)` 个块（例：288mb=2 锭，289mb=1 块）。
- 木材：`ceil(V/1000)` 原木；魔法：`ceil(V/1000)` 对应物品；其他：`ceil(V/144)`。
- 每部件内同材料先合并体积再独立向上取整；不同部件各自取整后累加。
- 换材消耗按 `part.budgetMb`（整个预算）报价，不是按原填充体积。

## 4. 部件模板

| 模板 | 槽位 | 预算选项 mb | 允许材料 | 攻击 | 攻速 | 自重倍率 |
|---|---|---|---:|---:|---:|
| standard_blade | blade | 1000 / 800 | metal | 0 | 0 | 1.00 |
| heavy_blade | blade | 1000 / 800 | metal | +1.0 | −0.20 | 1.25 |
| standard_guard | guard | 288 / 144 | metal | 0 | +0.10 | 0.90 |
| heavy_guard | guard | 288 / 144 | metal | +0.5 | −0.15 | 1.30 |
| standard_grip | grip | 800 / 600 | metal, wood | 0 | +0.10 | 0.90 |
| wrapped_grip | grip | 800 / 600 | metal, wood | 0 | +0.20 | 0.85 |
| standard_pommel | pommel | 144 / 288 | metal | 0 | +0.10 | 0.80 |
| weighted_pommel | pommel | 144 / 288 | metal | +0.4 | −0.20 | 1.40 |
| standard_handle | handle | 800 / 600 | metal, wood | 0 | +0.10 | 0.90 |
| standard_axe_head | axe_head | 1000 / 800 | metal | +0.5 | 0 | 1.00 |
| heavy_axe_head | axe_head | 1000 / 800 | metal | +1.2 | −0.25 | 1.25 |
| magic_core | core | 1000 | magic（可浮空） | 0 | 0 | 1.00 |

模板预算选项为 UI 快捷值；蓝图允许 1..100000mb 任意初始预算。

## 5. 武器类型（类型加成为固定值，不乘品质/打磨）

| 类型 | 槽位（核心=*） | 攻击 | 攻速 | 耐久倍率 | 工具/能力要点 |
|---|---|---:|---:|---:|---|
| sword 剑 | blade*, guard, grip, pommel | +3.0 | −1.0 | 1.0 | 挖掘 1.5、2/块；能力 sword_dig, sword_sweep |
| axe 斧 | axe_head*, handle, grip | +6.0 | −3.2 | 1.0 | 挖掘 1.8、2/块；可伐木（≤64 原木） |
| pickaxe 镐 | blade*, grip | +1.0 | −2.8 | 1.0 | 挖掘 4.0、1/块；连锁矿（≤36 块） |
| shovel 锹 | blade*, grip | +1.5 | −3.0 | 1.0 | 挖掘 4.0、1/块；连锁 |
| hoe 锄 | blade*, grip | 0 | −3.0 | 1.0 | 挖掘 4.0、1/块；连锁 |
| shears 剪刀 | blade*, grip | 0 | −1.6 | 1.0 | 挖掘 5.0、1/块；连锁 |
| mace 重锤 | blade*, grip | +5.0 | −3.4 | 1.2 | 原版重锤行为 |
| trident 三叉戟 | blade*, grip | +8.0 | −2.9 | 1.0 | 近战=攻击；投掷/激流；远程/投掷伤害用 stats.attack |
| bow 弓 | blade*, grip | +1.0 | 0 | 1.0 | 箭伤害下限 = 攻击×0.80 |
| crossbow 弩 | blade*, grip | +3.0 | 0 | 1.0 | 箭伤害下限 = 攻击×0.85 |

grip 恒为核心槽位（每个核心槽位只能 1 个部件）；所有类型必需槽位 = 核心槽 + grip。

## 6. 工艺试炼（A）

- 难度 0/1/2 = 普通/困难/极限；品质上限分别 **0.70 / 0.90 / 1.00**。
- 通用兜底：`保底跳过` q=0.20（免费）；`专家` q=0.85（钻石×1）；`大师` q=1.00（下界之星×1）。
- 完成试炼的品质有下限 `floor=0.25`（保底直接给 0.20 不走 floor）。
- **锻造（锤击）**：`锤数 = clamp(2 + ceil(orders/2) + ceil(faces/18), 1, 10)`（orders=总材料填充条数，faces=总网格面数）；可花烈焰棒×1 `追加 +2 锤`（上限 10）。
  摆锤周期 `max(1150, 2450 − 260×难度 − 45×等级)` ms；
  等级 = 各部件 `max(slotLevel + 材料硬度)` 的最大值（slotLevel：blade/head=2、handle=1、其余=1）。
  命中判定 `d=|sin| / window`，`window = 1/(1 + 0.22×难度 + 0.06×等级)`：`d≤0.19` 完美 +1.00，`d≤0.44` 良好 +0.65，否则失误 +0.05；品质 = 平均分（夹到难度上限与 floor）。
- **铭文（灵纹迷宫）**：行数 `clamp(3 + 难度 + floor(等级/4), 3, 7)`；等级额外加 `符文槽等级 + floor(faces/12)`；13 列网格，需按顺序经过节点；撞墙每次 −8%（wallPenalty），超时按 `(用时/目标−1)×45%` 扣；目标用时 `max(12000, 行数×16×950/(1+难度))` ms；单步最短 25ms、窄门最短 95ms。
- **打磨（九点）**：先预览 900ms；按 1→9 点击；目标间隔 650ms；用 `(末击−首击)/(8×650)` 超时扣 45%；陷阱格（按 0）每次 −0.12，奖励格（按 10）一次 +0.06 并重排；单次点击最短间隔 40ms。
- **打磨次数**：每部件 2 次（polishSlots）；第二次品质上限 0.90；新结果覆盖旧结果；打磨加成 `1 + 打磨品质×0.25`（q=1→+25%，0.7→+17.5%，0.2→+5%）。
- **铭文效果**：品质 q 决定等级 `q<0.2?0:max(1, floor(q×maxLevel))`；同一武器同附魔取各部件最高等级；每部件 1 枚覆盖旧铭文；模板只要求背包持有、不消耗。

| 铭文 | 模板（持有） | 消耗 | 附魔/效果 | 最高等级 | 权重（lightness） | 阈值 |
|---|---|---|---|---:|---:|---:|
| 裂锋 | edge_plate | 青金石×3 | 锋利 | 5 | 0 | 0.2 |
| 恒钢 | steel_plate | 青金石×2 | 耐久 | 3 | 0 | 0.2 |
| 疾掘 | dig_plate | 青金石×3 | 效率 | 5 | 0 | 0.2 |
| 风羽 | wind_plate | 紫水晶碎片×2 | 无附魔，减重 | 2 | 0.45（q×0.45） | 0.2 |

## 7. 宝石（精修「宝石·嵌灵位」，直接镶嵌无试炼，消耗×1）

| 宝石 | 属性 | 每部件槽位上限 |
|---|---|---:|
| 钻石 diamond | 攻击 +2.5、耐久 +30 | 材料 gemSlots |
| 绿宝石 emerald | 耐久 +50、攻速 +0.3 | 同上 |
| 紫水晶碎片 amethyst_shard | 攻击 +1.0、攻速 +0.8 | 同上 |
| 石英 quartz | 攻击 +1.5、攻速 +0.3 | 同上 |
| 青金石 lapis_lazuli | 耐久 +25、重量 −0.3 | 同上 |
| 回响碎片 echo_shard | 攻击 +3.5、耐久 −15 | 同上 |

- 材料槽位：oak 1；copper/iron/end_stone 2；gold/diamond/netherite 3。`GEM_MAX_PER_PART=2` 仅作为材料未定义槽位的回落，未封顶 3 槽材料。
- 槽位满了以后可替换旧宝石（默认 `destroyOld=true`，旧宝石销毁不返还）；可调整位置/大小/形状/贴图，不影响属性。
- 宝石属性叠乘武器品质（不乘打磨/完整度/核心）。

## 8. 维护类操作

- **修复**：把耐久损伤清零；每种材料按 `ceil(损失耐久 / repairDurability)` 取对应修复物品（同物品跨材料取 max，不同物品都要）；同时**所有部件**完整度按体积加权平均扣除材料 `integrityLoss`，最低到 0.1；完整度影响 `part.power()`。
- **低耐久衰减**：剩余耐久 ≥50% 时系数 1；低于 50% 线性降到 1 耐久的 0.1；系数乘攻击，并把整个面板攻速乘系数（`panel×k`）；剩余 ≤1 时判定损坏，不能攻击/使用（`durabilityLock=1`）。
- **换材**：按 `budgetMb` 扣新材料，旧材料不返还；完整度回满 1.0；保留打磨/使用次数；宝石槽不足则拒绝；新材料宝石槽足够时保留已镶宝石。
- **光效**：铭文光效/宝石光效切换免费。

## 9. 形态切换（B `[form]`）

- 形态数由蓝图 `manifest.forms` 决定，下标 0 为主形态。
- 切回主形态：继承完整主形态基础（含核心/模板/宝石/重量），比例 100%。
- 非主形态：只继承原始基础（去掉核心 1.2 与模板属性加成），整体 × `ratio`；`ratio = 0.65 + 0.20×q`（q=0→65%，q=1→85%）。
- 新形态类型加成 = 类型加成 × ratio × 0.75（原差异度 D 已删除，见 docs/49）；最终攻击/耐久/面板攻速再受完整槽位专精基准的 90% 上限约束（docs/48/49）。
- 非主形态重量攻速惩罚倍率 `= 1 − (0.20 + 0.20×q)`（q=0→0.80，q=1→0.60）。
- 切换耐久：按新/旧最大耐久比例继承当前损伤，再加 `switchCost=5` 点损伤，并保证不因低耐久上限直接损坏（最高留 1 点余量）。

## 10. A 规则默认值（`craft/Rules.java`，TOML `config/glory_craft.json`）

`caps=[0.7,0.9,1.0]`；`guarantee=0.20`、`floor=0.25`、`expertQuality=0.85`、`masterQuality=1.0`；`master=nether_star`、`expert=diamond`、`extra=blaze_rod`；
`baseHits=2`、`ordersPerHit=2`、`facesPerHit=18`、`extraHits=2`；
`periodMs=2450`、`minPeriodMs=1150`、`periodPerTier=260`、`periodPerLevel=45`；
`perfect=0.19`、`good=0.44`、`goodScore=0.65`、`missScore=0.05`、`windowPerTier=0.22`、`hardnessFactor=0.06`；
`slotLevels={blade:2,head:2,handle:1}`（其余默认 1）；
`facesPerLevel=12`、`mazeRows=3`、`mazeFacesStep=4`、`mazeMs=950`、`mazeMinMs=12000`、`wallPenalty=0.08`、`slowPenalty=0.45`、`minStepMs=25`、`narrowMs=95`、`toleranceMs=110`；
`polishMs=650`、`previewMs=900`、`minPointMs=40`、`trapCost=0.12`、`reward=0.06`、`trap=true`、`bonus=true`、`polishSlots=2`、`retryCap=0.9`、`polishBonus=0.25`；
`decayAt=0.5`、`minPower=0.1`、`integrityExponent=1`、`minimumIntegrity=0.1`、`durabilityLock=1`、`switchCost=5`；
`wallPenalty=0.08`、`slowPenalty=0.45`、`retryCap=0.9`。

## 11. B 配置默认值（`config/glory_forge-server.toml`）

- `[assembly]` overlapThreshold=0.15，floatingTolerance=0.05；`[tool]` fellTreeMaxBlocks=64，areaMineMaxBlocks=36。
- `[minigames] enabled=false`（只影响旧版 PolishService / 旧迷宫入口，当前 `CraftScreen` 锻造/铭文/打磨试炼未读取该开关）。
- `[form]` staticInherit=0.50，movedInherit=1.00，movedEpsilon=0.02；nonPrimaryBonusMin/Max=0.65/0.85；speedPenaltyReductionMin/Max=0.20/0.40；diff 权重 0.4/0.4/0.2。
- `[stats]` baseAttack=1.0，baseAttackSpeed=4.0，minAttackSpeed=0.5，coreAttributeMultiplier=1.2，gaussianSigmaRatio=0.75，weightScale=1.0，weightFreeKg=0.25，weightAttackSpeedPenaltyPerKg=0.15，entityInteractionRangeBase=3.0。
- `[material_cost]` metalThresholdMb=288、metalIngotMb=144、metalBlockMb=1000、woodUnitMb=1000、otherUnitMb=144、magicUnitMb=1000。
- `[refine]` gemMaxPerPart=2（回落值）、inscriptionMaxLength=24；`[budget]` defaultBudgetMb=1000、altBudgetMb=800；`[polish]` qualityFull/Good/Poor=1.0/0.7/0.4、fullThresholdMs=1200、goodThresholdMs=2500（旧打磨服务用）。

## 12. 参考算例与平衡观察点

- **基准剑**（全部 288mb 铁，品质 1.0，未打磨）：攻击 `1 + (2×1.2 + 2 + 2×1.2 + 2) + 3 = 12.8`（刃/护手/握柄/剑首）；耐久 `floor(315 + 262.5 + 315 + 262.5) = 1155`（铁 sturdy +5%）；重量约 `8.16kg`；面板攻速 `4 + 0 − 1.0 − 1.19 = 1.81`。满打磨（×1.25）后材料攻击 11 → 14.8、耐久 1443。
- **单材料超大预算**：288mb 是单材料属性峰值；1000mb 单材料 g≈0.0044（几乎无属性），但 289mb 就触发「1 块钱」消耗（288mb=2 锭，289mb=1 块）。同时 1000mb 预算可拆成约 3 份不同材料各 ~288mb，各自吃满峰值叠加。
- **宝石**：属性为固定值且只乘品质；回响碎片单颗 +3.5 攻击（只 −15 耐久）；3 槽材料每部件可镶 3 颗，多部件叠加（例如 4 部件 8~12 颗回响碎片 = +28~42 攻击），显著高于同体积材料贡献。
- **品质下限/保底**：试炼完成最低 0.25；保底直接 0.20；模板/类型/基础攻击不乘品质，trident +8、axe +6、mace +5 这类固定加成即使低品质也很高；普通难度上限仅 0.70，想上 0.9/1.0 需困难/极限或钻石/下界之星。
- **形态切换**：非主形态去掉核心/模板加成后再乘 65%~85%，但类型加成可再按 D 计入；低品质切换惩罚大、高品质更接近主形态。切换仅 5 点耐久损耗。
- **修理**：每次修复完整度按材料加权扣，最低 0.1（约剩 10% 材料属性，打磨后 ×1.25）；修复本身只按损失耐久/材料修复点扣物品，成本偏低，主要代价是永久完整度损失。
- **配置不一致点**：金 `attributes.attackSpeed` 未进入 `attributeBasis`；`GEM_MAX_PER_PART=2` 在材料 `gemSlots=3` 时不生效；`[minigames] enabled=false` 不会关闭 `CraftScreen` 的试炼。
