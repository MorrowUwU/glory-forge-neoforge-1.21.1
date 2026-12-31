# 28. 按材料标签统一的消耗规则（橡木原木 / 金属阈值 / 魔法独立）

## 1. 材料标签分类与旧引用清理
- 所有内置材料 JSON 均带明确 `tags` 分类，作为消耗规则依据：
  - `metal`：铁、铜、金、钻石、下界合金；
  - `wood`：仅橡木原木 `oak_log`；
  - `magic`：末地石（独立分类，不归入 metal/wood/other）；
  - 其他标签（任意未标记 metal/wood/magic 的自定义标签，或无标签材料）统一归入 `other` 规则。
- 材料 ID 使用 `glory_forge:oak_log`（橡木原木）；只保留原木形态：`volumes={"block":1000}`、`items={"block":"minecraft:oak_log"}`，贴图 `oak_log`。
- 已彻底删除旧的小单位材料形态及所有配置引用（物品映射、`volumeRule`、`formLabels`、语言键、测试、文档），无残留。

## 2. 标签消耗规则（TOML `[material_cost]` 统一配置）
- `metalThresholdMb`（默认 288）：金属标签组件内该材料累计体积不超过阈值 → 消耗锭；超过 → 消耗块。
- `metalIngotMb`（默认 144）：金属锭单位体积（mb / 1 个锭）。
- `metalBlockMb`（默认 1000）：金属块单位体积（mb / 1 个块）。
- `woodUnitMb`（默认 1000）：木材标签每 1000mb 消耗 1 个原木。
- `otherUnitMb`（默认 144）：其他标签每 144mb 消耗 1 个对应物品。
- `magicUnitMb`（默认 1000）：魔法标签作为独立标签单独配置，每 1000mb 消耗 1 个对应物品，不归入其他分类。
- 所有规则均按部件内同材料累计体积 **向上取整**（`ceil(体积 / 单位体积)`）；每个部件独立计算后再跨部件按物品累加。
- 实现：`MaterialCostRules`（`Params`/`kindOf`/`effectiveForm`/`unitMb`/`quoteForVolume`/`fillQuote`）；材料 JSON 已移除每材料 `volumeRule` 字段，`MaterialDef` 不再包含 `VolumeRule`。
- `magic` 可以与其他标签并存（如 `["metal","magic"]`、`["wood","magic"]` 或自定义标签 + `magic`），不互斥；`PartMaterialRules.isMagicMaterial` 仍识别 magic 标签（可用于魔法部件）。
- 消耗规则优先级：`metal` → `wood` → `magic` → `other`；即同时带 metal/wood 时按对应规则消耗，未带 metal/wood 的 magic 材料（含 magic + 自定义标签）走独立配置的 magic 规则，不归入 other 的 144。
- 相关路径统一走该规则：`MaterialCostCalculator.compute/entryForFill`、`BlueprintService.set_part_material`、`AssemblyService.fillPart`、`ReplaceService`、客户端更换材料弹窗（每个材料仅显示生效形态与向上取整数量）。

## 3. 示例
- 288mb 铁（`metal`）→ 2 个铁锭；289mb 铁 → 1 个铁块；1001mb 铁 → 2 个铁块。
- 288mb 橡木原木（`wood`）→ 1 个原木；1000mb → 1 个；1001mb → 2 个。
- 任一自定义标签材料（`other`）288mb → 2 个对应物品；289mb → 3 个。
- 288mb 末地石（`magic`，独立 1000mb/个）→ 1 个末地石（不走 other 的 144 规则）。

## 4. 验证
- 新增 `MaterialTagCostRulesTest`：标签分类（含 magic 与 metal/wood/自定义标签并存的优先级与消耗结果）、金属阈值/木材 1000/其他 144/魔法独立、自定义 TOML 参数覆盖、同部件累计与跨部件独立向上取整、`fillQuote` 形态单位。
- 更新 `MaterialCostCalculatorTest`、`NewMaterialRulesTest`、`NumericBalanceTest`、`MaterialMiningAndAreaTest`；全量单测 267/267 通过。
- 实机冒烟 13/13 PASS：
  - 材料加载校验：`oak_log` 仅 block 原木 1000mb 且 tags=["wood"]；全部 7 种材料均带分类标签（金属 5 为 metal、末地石为 magic、原木为 wood）；旧材料 ID 不存在；`MaterialCostRules.params()` 读取 TOML 默认值（288/144/1000/1000/144/1000）。
  - 288mb 剑刃 + 144mb 握柄设铁：消耗显示「铁锭×3」，5 铁锭+2 铁块组装后剩 2 铁锭、铁块不变（构造并扣除 3 铁锭）。
  - 1001mb 部件设铁：消耗显示「铁块×2、铁锭×1」（ceil(1001/1000)=2 块）。
  - 1001mb 部件设橡木原木：消耗显示「橡木原木×2、铁锭×1」；288mb 设橡木原木：消耗显示「橡木原木×1」（ceil(288/1000)=1 个），界面不再出现旧木板物品。
  - 冒烟产物已清理、受保护文件按 sha256 还原、`prepareClientRun` 确认无 quickPlay。
