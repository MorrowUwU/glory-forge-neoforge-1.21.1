# 52. 造价体系重做、槽位方向系数、复杂度与追加锤超 1.0 品质

> 承接 docs/47（体积曲线 ≤288 正态递减 / >288 线性 `V/288`、金纹增幅、笔墨、换材清零、变形 0.75 系数）与 docs/50（槽位/模板重做）、docs/51（重锤核心槽）。

## 1. 造价：真实性与游戏性统一（金属全按锭、整武器合计）

**原设计问题**（实测数据）：
- 金属 `>288mb` 强制按整块（1000mb 当量 = 9 锭）计价：289mb 从 2 锭跳到 9 锭；432/576/1000 同为 1 块，中间档被 1000 完全压制；
- 1 块 = 1000mb 而 9 锭 = 9×144 = 1296mb，块反而比 9 锭“少料”，导致只用锭时永远比块便宜；
- `g(V)` 与取整都按部件独立：4 个 144mb 铁剑共 4 锭（Σg=3.2），3×288+144 共 7 锭（Σg≈3.8），拆成小件更省料、还白拿每件宝石槽/铭文槽/模板加成。

**修改**：
- **金属统一按锭计价**：`MaterialCostRules.choose` 对 `metal` 一律用锭 `ceil(V / metalIngotMb)`（默认 144mb），不再有 288 阈值跳块；`metalThresholdMb` / `metalBlockMb` 仅保留 TOML 占位。
- **块与锭等量**：5 种金属材料（iron/copper/gold/diamond/netherite）的 `volumes.block` 由 1000 改为 **1296**（9 锭 × 144mb）；块只作为体积形态，不再单独计价。
- **整把武器同材料合计**：`MaterialCostCalculator.computeStrict` 先按材料汇总所有部件体积，再统一 `ceil` 报价；4×144mb 与单 576mb 同价 4 锭。`MaterialCostRules.fillQuote` 随 `choose` 一并改为按锭填充（界面不再出现 289→块）。
- **体积曲线也按整武器同材料合计**：`AttributeResolver`（`computeBasis` 与 `resolvePartBaseInternal`）先求 `weaponVolumeByMaterial`，`g(V_total)` 只算一次；各部件贡献 = `材料基值 × g(V_total) × (部件内该材料体积 / V_total) × 槽位方向系数 × 打磨系数`。异种材料各吃各自的总量曲线；重量仍按各部件实际体积与模板自重倍率计算。
- **预算预设以 288 为中心**：
  - 标准主件 `standard_*`：`[288, 432, 576]`，重型 `heavy_*`：`[432, 576, 288]`（重型默认更大更重）；
  - 握柄 `[288, 432]`；长柄 `standard [288,432,576]` / `heavy [432,576,288]`；
  - 护手 `standard [144,288]` / `heavy [288,144]`；剑首 `standard [144,288]` / `weighted [288,144]`；
  - 重锤核心 `[144]`；初始部件预算取第一项（主核心标准默认 288，不再是 1000）；界面快捷按钮改为 `144 / 288 / 432 / 576`。

**典型结果（铁、标准模板、品质 1）**：

| 配比 blade/guard/grip/pommel | 总铁量 | 铁锭消耗 | 重量 | 攻击 | 攻速 | DPS |
|---|---:|---:|---:|---:|---:|---:|
| 288/144/288/144 | 864mb | 6 | 6.23kg | 10.0 | 2.70 | 27.0 |
| 576/144/288/144 | 1152mb | 8 | 8.51kg | 12.7 | 2.36 | 30.0 |
| 1000/144/288/144 | 1576mb | 11 | 11.84kg | 16.7 | 1.86 | 31.0 |

大件仍有“单发更高、更慢、更贵”的收益，但 DPS 增长趋于平缓、重量惩罚显著，288~576 为实用区间。

## 2. 槽位方向系数（`material/SlotRoles`，取代核心统一 ×1.2）

| 槽位 | 攻击系数 | 耐久系数 | 固定攻速 |
|---|---:|---:|---:|
| 主核心（blade / axe_head / pickaxe_head / shovel_head / hoe_head / mace_head / trident_head / shear_blade / bow_limb / crossbow_body） | 1.35 | 1.05 | 0 |
| 重锤核心 `mace_core` | 1.10 | 1.80 | 0 |
| 握柄 `grip`（核心槽，偏攻速） | 0.80 | 0.80 | +0.20 |
| 护手 `guard` | 0.75 | 1.00 | +0.05 |
| 剑首 `pommel` | 0.85 | 0.75 | +0.10 |
| 长柄 `handle`（非核心，偏耐久） | 0.90 | 1.10 | +0.05 |
| 自定义 / 辅助（含同核心槽重复的后续部件） | 0.70 | 0.80 | 0 |

- 只作用于材料 `attributeBasis` 属性（攻击/耐久/攻速），不作用于模板加成、宝石、武器类型加成、重量、品质、打磨；固定攻速按部件加一次、不随品质/打磨缩放，计入 `templateTotals`（`resolvePartBase` 主形态含、`resolvePartBaseRaw` 不含）。
- 核心槽（`WeaponTypeDef.effectiveCoreSlots()`）上只有按部件顺序的**第一个**部件享受核心槽方向（主核心 / 重锤核心 / 握柄）；同核心槽重复部件按辅助槽处理；护手/剑首/长柄等非核心槽位可按槽名重复使用并保持各自方向（模板装配的多护手等）。
- `StatFormulas.Params.coreAttributeMultiplier` 与 TOML `coreAttributeMultiplier` 仅保留兼容，不再参与结算；`FormRules` 变形比例/惩罚继续 clamp01 品质。

## 3. 复杂度（顶点 + 面数 + 部件/填充组）

`craft/Complexity`（纯函数）：
- 单件：`c = clamp(1, 8, ceil(0.5 × V/8 + 0.5 × F/6))`（8 顶点 6 面方块 = 1；32 顶点 24 面 = 4；上限 8）；
- 整器：`C_eff = Σc + 0.5 × (P − 1) + 0.25 × G`（`P` 部件数，`G = Σ max(0, fills数 − 1)`）；
- 基础锤数：`H0 = clamp(baseHits + ceil(C_eff / complexityPerHit) + ceil((P + G) / partsPerHit), 2, maxBaseHits)`。

`Rules` 新字段默认值：`baseHits=2`、`complexityPerHit=4`、`partsPerHit=3`、`maxBaseHits=16`、`complexityPeriodMs=16`、`complexityWindowFactor=0.02`（旧 `ordersPerHit/facesPerHit` 删除，10 锤上限取消）。

- 验证：4 件标准方块仍为 6 锤（与旧规则一致）；1 件方块 4 锤；4 件 32 顶点 24 面为 9 锤；2 件中一件三层材料为 5 锤；大量复杂件封顶 16 锤。
- 摆锤周期 `max(minPeriodMs, periodMs − 难度×periodPerTier − 等级×periodPerLevel − round(C_eff×complexityPeriodMs))`；判定窗口分母 `+ C_eff × complexityWindowFactor`（窗口更窄、完美更难）。
- `CraftServer` 从蓝图/成品网格统计每件 `{vertices, faces}`（`MeshJson.fromJson`，缺省 8/6），`show()` 锻造信息改为「部件 N · 复杂度 X.X · 基础 H 锤」。

## 4. 追加锤与超过 1.0 的锻造品质

- `Trial` 新增 `baseHits`（前 baseHits 锤计入基础平均）、`extraGroups`（每组 +`extraHits`=2 锤）、`complexity`、`baseSum/extraSum`；旧构造器 `hits` 视为 baseHits（复杂度 0）保持兼容。
- 计分：
  - 基础锤：`baseSum/H0`，完美 +1、良好 +0.65、失误 +0.05，夹在 `[floor, min(1, caps[难度])]`；
  - 追加锤：单独计分 `extraSum`，完美 +1、良好 +0.65、失误 0，贡献 `extraSum × overchargePerHit`（0.25/锤 → 完美每锤 +0.25、良好 +0.1625、失误不涨不扣）；
  - 总品质 `min(maxQuality, max(floor, base + over))`；`maxQuality=1.5`：极限 1.0 + 1 组全完美 = 1.5，普通 0.7 + 1 组 = 1.2，2 组可用于弥补失误但不超过 1.5。
- 追加锤道具：`Rules.extra = "minecraft:blaze_rod"` **占位**，以后换昂贵物品只改该配置；`maxExtraGroups=2`（默认最多 2 组）。`CraftPacket.Request` 新增 `extraGroups`；`start` 的 `mode=4` 校验 forge、`extraGroups∈[1,maxExtraGroups]` 并把道具×组数计入账单校验；完成时 `key()` 按 `t.extraGroups` 计入账单，`apply` 实际扣除；保底/专家/大师跳过方式不可追加、不超过 1.0。
- `CraftServer.apply` 品质上限由 1 改为 `maxQuality`；`CraftScreen` 锻造页显示复杂度/基础锤、追加说明与「追加 1 组 / 追加 2 组」按钮，试炼中追加阶段标题显示「追加锤」。
- 品质 >1.0 的生效范围：材料攻击/耐久/攻速（×q）、宝石属性（×q）、`q≥1` 满材料特殊加成；仍按 ≤1.0 生效/封顶：铭文等级与风羽减重（`runeBaseLevel` 用试炼自身 q ≤ caps；金纹增幅仍是唯一破附魔上限途径）、变形比例与攻速惩罚、打磨品质。
- 平衡提示：烈焰棒很便宜，占位期 `maxExtraGroups=2` 已可让普通难度轻松越过 1.0；等昂贵材料实装后可按需调 `maxExtraGroups` / `overchargePerHit` / `maxQuality`。

## 5. 测试与验证

- 更新：`MaterialCostCalculatorTest`（金属锭线性、整武器合计、跨部件 4×144=576=4 锭）、`MaterialTagCostRulesTest`（无阈值跳块、fillQuote）、`NewMaterialRulesTest`（槽位方向、总计合计、拆件不套利、金属锭）、`NumericBalanceTest`（槽位方向 0.8/0.7/重复→辅助、raw 基础、合计取整）、`DatapackCodecTest`（金属块 1296、重型剑刃预算 `[432,576,288]`）。
- 新增：`ComplexityAndOverchargeTest`（物品复杂度/整器复杂度与锤数、摆速与窗口、追加锤超 1.0/良好/失误/封顶、无追加不超难度上限）、`SlotRolesTest`（方向表、重复核心→辅助、未识别→辅助）。
- **全量单测 317/317 通过**；`build/libs/glory_forge-0.2.0-1.21.1.jar` 重建（22:47），jar 内确认 `SlotRoles`/`Complexity` 与新模板预算/金属块体积 1296。
- 本轮未做实机客户端冒烟（改动集中在纯函数与数值结算，UI 仅锻造页按钮/文案）；如需可再补一次 forge 追加锤实机流程。
