# 27. 变形规则重做（非主形态 65%~85%、差异度、惩罚降低）与模型攻击距离

> 注：整体差异度 D 及其配置已于 `docs/design/49-remove-transform-difference-and-recheck-form-balance.md` 删除，非主形态类型加成现固定为 `类型加成 × ratio × 0.75`（再无 D）。

## 1. 主形态 / 非主形态

- **主形态** = 形态下标 0（蓝图第一个形态 / 成型时的武器类型）；其余形态（下标 ≥1）为**非主形态**。
  `FormRules.isPrimaryIndex(index)` 判定。
- 形态切换仍按五步顺序（`FormSwitcher.switchForm`）：剥离旧类型加成 → 继承基础 → 写入新形态 → 施加新类型加成 → 整包替换 abilities。

### 1.1 主形态（切回主形态）

- 完整继承主形态基础（`AttributeResolver.resolvePartBase`：材料正太体积贡献含核心槽位 1.2 倍、部件模板
  `attributeBonuses`、宝石、损耗/打磨/品质、重量含模板 `weightMultiplier`），全额 100%；
- 主形态武器类型 `attributeBonuses` 全额计入；重量攻速惩罚不降低；`baseAttack` 正常叠加；耐久 × `durabilityMultiplier` 后 floor。

### 1.2 非主形态

- **移除原有槽位与模板加成的继承**：改从 `AttributeResolver.resolvePartBaseRaw` 继承——只含材料属性（**不含**核心槽位
  1.2 倍率与部件模板 `attributeBonuses`）、宝石、重量（物理重量仍按模板 `weightMultiplier`，不随形态变化）。
  避免主形态的槽位/模板加成与新一轮加成叠加。
- **所有生效加成按 65%~85% 计入**：比例由制作完美度 quality（0..1）线性决定：
  `ratio = 0.65 + (0.85 - 0.65) × quality`（`FormRules.bonusRatio`）。
  材料/宝石继承值与新模板加成均乘该比例。
- **新形态武器模板属性加成按整体差异度计入**：`计入程度 = D`（0..1），最终该加成 = `targetBonus × D × ratio`。
- **攻速重量惩罚降低 20%~40%**：降低比例 `reduction = 0.20 + (0.40 - 0.20) × quality`
  （`FormRules.speedPenaltyReduction`），惩罚倍率 = `1 - reduction`（0.60~0.80），由
  `StatFormulas.finalAttackSpeedOffset(rawOffset, weight, penaltyMultiplier, params)` 应用；再夹到 `minAttackSpeed`。
- 旧材料（legacy，无 `attributeBasis`）走相同比例与差异度规则，但不额外叠加 `baseAttack` 与重量惩罚（与旧版兼容）。

### 1.3 整体差异度 D

- 逐部件比较「当前形态变换」与「目标形态变换」：`FormRules.transformDifference(a, b, params)`：
  - 位置：`dPos = clamp01(距离 / differencePositionRef)`（默认参考 0.5 格）
  - 旋转：`dRot = clamp01(四元数夹角 / π)`（0°→0，180°→1）
  - 缩放：`dScale = clamp01(max(|s'ᵢ/sᵢ - 1|) / differenceScaleRef)`（默认参考 0.5）
  - 合成：`d = 1 - (1-dPos)^(wPos/Σw) · (1-dRot)^(wRot/Σw) · (1-dScale)^(wScale/Σw)`
    （默认权重 0.4/0.4/0.2；任一维度完全改变即 d=1，部分改变平滑叠加）
- 整体差异度 `overallDifference` = 各部件 d 的算术平均（仅单侧存在的部件不计，空表为 0）。
- 目标形态与当前形态完全相同时 D=0 → 新模板加成不计入（防止无变形切换刷模板加成）。

## 2. 非主形态禁用连锁

- `WeaponToolComponents.applyAll` 读取物品 `WEAPON_FORMS.currentIndex()`：非主形态经
  `MaterialMining.applyFormChainRule(profile, primary)` 强制 `chainMine=false`（范围连锁 `AreaMiner` 不再触发）；
  切回主形态时按主形态类型与材料恢复。
- `TreeFeller`（斧形态砍树）同样在非主形态直接跳过。
- 武器 tooltip 挖掘行：非主形态显示「单格挖掘（非主形态不连锁）」。

## 3. 武器攻击距离（模型实际长度）

- 新增属性键 `reach`（显示「攻击距离」，单位「格」），`WeaponReach` 纯函数计算：
  - 起点 = **握持锚点部件中部**：锚点网格包围盒中心经该形态变换后的位置；锚点解析：声明锚点 → `grip` → `handle` → 首个部件。
  - 长度 = 当前形态所有部件实际网格顶点中距起点最远者的欧氏距离（含部件缩放/旋转/平移）；无网格时回退 `meshSize` 包围盒 8 角点。
  - 结果 `round1` 四舍五入保留一位小数。
- 计算/更新时机：
  - 组装 `WeaponFactory.create`：按主形态变换 + 蓝图网格 + 组装锚点计算，写入 `WEAPON_STATS.attributes["reach"]`；
  - 形态切换 `FormService.requestSwitch`：按目标形态变换 + 物品内嵌 `WEAPON_MESHES` 计算并写入新形态 stats；
  - 精修 `WeaponRefineService.commitParts`：按当前形态重算并写回。
- 实际攻击距离生效：`MaterialMining.buildAttributeModifiers` 在存在 `reach > 0` 时添加
  `Attributes.ENTITY_INTERACTION_RANGE` 主手修饰符（ADD_VALUE = `reach - entityInteractionRangeBase`，基准默认 3.0，
  TOML `[stats] entityInteractionRangeBase` 可改），使面板实体交互距离等于模型量得的攻击距离。
  `ModularWeaponItem` tooltip 显示 `攻击距离: X.X 格`；蓝图属性预览「属性区间」最后一行显示 `攻击距离  X.X 格`。

## 4. 新增配置（`config/glory_forge-server.toml`）

| 段 | 键 | 默认 | 说明 |
| --- | --- | --- | --- |
| `[form]` | `nonPrimaryBonusMin` / `nonPrimaryBonusMax` | 0.65 / 0.85 | 非主形态生效加成比例（quality 0→1） |
| `[form]` | `nonPrimarySpeedPenaltyReductionMin` / `Max` | 0.20 / 0.40 | 非主形态攻速权重惩罚降低比例（quality 0→1） |
| `[form]` | `differencePositionRef` / `differenceScaleRef` | 0.5 / 0.5 | 差异度位置/缩放归一化参考值 |
| `[form]` | `differencePositionWeight` / `RotationWeight` / `ScaleWeight` | 0.4 / 0.4 / 0.2 | 差异度三维度权重 |
| `[stats]` | `entityInteractionRangeBase` | 3.0 | 玩家实体交互距离基础值（攻击距离修饰符 = reach − 该值） |

## 5. 验证

- 全量单测 **257/257** 通过：
  - `FormRulesTest`：65%~85% / 20%~40% 线性、差异度三维度与合成公式、整体差异度平均与缺失处理、参数清洗；
  - `FormSwitcherTest`：非主形态只用 raw 基础 × 比例、新模板加成 × 差异度 × 比例、移除旧槽位/模板加成继承、切回主形态全额恢复、攻速惩罚降幅随 quality、耐久倍率 floor、legacy 路径；
  - `NumericBalanceTest`：新体系非主形态切换数值、`resolvePartBaseRaw` 不含核心倍率/模板加成但保留物理重量；
  - `WeaponReachTest`：锚点中部起点、最远顶点距离、声明锚点覆盖、无网格回退、缩放/旋转变换、`withReach` 一位小数四舍五入、变换顺序；
  - `MaterialMiningAndAreaTest`：非主形态仅关闭 `chainMine` 其余不变、攻击距离修饰量 = reach − 3.0。
- 实机冒烟 **12/12 PASS**：
  - 蓝图属性预览显示「攻击距离 1.3 格」（截图确认无截断）；
  - 组装镐蓝图（blade 288mb + grip 144mb 铁）：primary `reach=1.3`，`ENTITY_INTERACTION_RANGE` 修饰符 `-1.7`，
    攻击 6.322 / 耐久 567，`WEAPON_MINING.chainMine=true`，tooltip 含 `攻击距离: 1.3 格` 与 `3×3 连锁`；
  - 切到非主形态 hoe（部件原位旋转 30° 并放大 1.3 倍，保持接触不浮空，差异度 > 0）：currentIndex=1，武器类型 hoe，
    abilities `hoe_dig,till,hoe_till`，`chainMine=false`（hoe 类型本身 chainMine=true 被非主形态关闭），
    `reach=1.4`（模型变长）/ 修饰符 `-1.6`，攻击 4.061 / 耐久 401（非主形态比例后降低）；
  - 切回主形态：pickaxe 恢复，`reach=1.3` / 修饰符 `-1.7` / `chainMine=true`，abilities 恢复。
- 冒烟脚手架、测试世界、测试蓝图已清理，`build.gradle` / `GloryForgeClient.java` / `run/options.txt` 已按 sha256 还原，
  `prepareClientRun` 确认无 quickPlay 残留。
