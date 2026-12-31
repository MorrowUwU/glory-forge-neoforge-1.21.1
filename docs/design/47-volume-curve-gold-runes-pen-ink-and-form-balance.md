# 47. 体积曲线线性增长、金纹增幅/双铭文槽、换材清零、笔墨绘制与变形平衡

> 本文件更新并部分取代 docs/46 中的对应数值；改动后单测 303/303，冒烟 7/7。

## 1. 材料体积曲线（288 以上改为线性增加）

- 公式（`StatFormulas.gaussianFactor`）：
  - `V ≤ basisMb(288)`：`g(V) = exp(-0.5 × ((V − 288) / σ)²)`，默认 `σ = 288 × 0.75 = 216`（144mb=0.801；288mb=1）。
  - `V > 288`：`g(V) = V / 288`（线性增加：432=1.5、576=2、1000≈3.472），部件越大材料属性越高，由重量（密度×体积×模板倍率）与材料消耗作为限制。
- 影响范围：`AttributeResolver.computeBasis` 与 `resolvePartBaseInternal` 均走同一函数；金纹增幅体积曲线复用此函数。
- 单测更新：`NumericBalanceTest.volumeCurveDecaysBelowBasisAndGrowsLinearlyAbove`。

## 2. 金部件 / 金纹增幅 / 双铭文槽 / 超附魔上限

- `part/RuneTuning`：
  - `containsGold(part)`：部件 fills 中含 `glory_forge:gold` 即为金部件；金部件 `runeSlots = 2`，普通部件 1。
  - `goldRunePower(part) = g(goldVolume)`（多段 gold fill 合并）；`extraRuneLevels(parts) = floor(Σ goldRunePower)`，上限 `MAX_EXTRA_LEVELS = 5`。断点：144mb=0.80（0 级）、288mb=+1、576mb=+2、1000mb=+3。
  - 无金部件 extra=0；有金部件后所有铭文实际等级 = 基础等级 + extra。
- `Finish` 扩展第二铭文槽：`rune2/effect2/level2/lightness2/quality2/runeArt2/runeFace2/runeU2/runeV2/runeSize2`；Codec 以可选字段 `secondRune` 嵌套对象保存（旧存档/蓝图无此字段时默认空槽）。提供 `runeAt/levelAt/artAt/faceAt/uAt/vAt/sizeAt/hasRune/runeCount/totalLightness/withRuneAt`。
- `CraftServer`：
  - `start`：`runeSlot = request.point == 1 ? 1 : 0`；slot 1 需金部件否则提示「没有第二个铭文槽（需金部件）」；`Trial.point` 保存所选槽位（旧点数字段复用）；铭文预检笔墨（按模式/难度最高可达等级 + extra）。
  - `apply rune`：按所选槽位写入 `withRuneAt(slot, ...)`；同一槽覆盖旧铭文，另一槽保留；`Finish.level` 保存基础等级（不含金纹增幅）。
- `WeaponRefineService.commitParts` 统一调用新 `syncEnchantments(player, stack, parts)`：
  - 遍历全部部件两个槽位，按 `effect` 取各槽 `base + extra` 最大值；
  - `extra=0`（无金部件）：等级上限 `min(原版附魔上限, ...)`，不允许超过附魔上限；
  - `extra>0`（有金部件）：上限 `原版附魔上限 + extra`，因此可超过原版上限（如锋利 5 + 2 = 7）；`ItemEnchantments.Mutable` 支持到 255。
  - 换材/打磨/宝石/修复等任何经过 `commitParts` 的变更都会重建附魔，避免旧附魔残留。
- 风羽减重：`RuneTuning.totalLightness(finish, extra) = min(0.9, 槽位风羽减重合计 + extra × 每个风羽的 weight/level)`；`AttributeResolver` 重量乘 `(1−totalLightness)`。
- 界面/渲染/提示：
  - `CraftScreen.runeEditor`：金部件显示「铭文槽 1/2 · 切换」按钮；切换槽位载入该槽已刻纹饰或清空画布；预览同时显示另一槽已刻纹饰；右侧显示「金纹增幅 +N 级」、当前难度上限对应「墨 品级·玄砂墨 持N」「笔 -N耐 成功率%」。
  - `PartMeshRenderer.runeLayer(part)` 绘制两个槽位；`WeaponBlueprintRenderer`/`PartSceneObject` 发光判断用 `runeCount()>0`；tooltip 列出两槽铭文与生效等级及金纹增幅；精修页部件信息/灵纹槽 `n/槽数` 同步双槽。
- 单测：`RuneTuningTest` 5 项。

## 3. 换材一律不继承（打磨 / 宝石 / 铭文）

- 服务端 `CraftServer.apply` 的 `replace` 分支：
  `p.withFills(新).withPolish(null).withGems(List.of()).withFinish(Finish.NEW)`：
  - 清除打磨记录与打磨次数（`uses=0`，打磨槽恢复）、清除全部宝石、清除两个铭文槽及其纹饰/减重/光效状态，完整度回满 1.0；移除「新材料的宝石槽不足」拒绝逻辑；
  - `commitParts` 重建属性与附魔（旧附魔被移除）。
- 客户端 `openReplaceConfirm`：预览用同一变换计算 `效果变化`，弹窗红字提示「不继承：打磨记录、宝石镶嵌、铭文全部清除且不返还」。

## 4. 篆铭笔 / 玄砂墨（5 品级）与绘制成功率

| 品级(档位) | 名称 | 笔最大耐久 | 笔基础成功率 | 墨适用铭文等级 |
|---|---|---:|---:|---|
| 下品(0，最差) | 下品·篆铭笔 / 下品·玄砂墨 | 64 | 55% | 1~2 级 |
| 凡品(1，下) | 凡品·... | 128 | 70% | 3 级 |
| 玄品(2，中) | 玄品·... | 256 | 82% | 4 级 |
| 灵品(3，上) | 灵品·... | 512 | 92% | 5 级 |
| 神品(4，最好) | 神品·... | 1024 | 100% | ≥6 级（含金纹增幅超上限） |

- 物品：`ModItems.PEN_*`（5 个 `RunePenItem`，`stacksTo(1).durability(...)`）与 `INK_*`（5 个 `RuneInkItem`，堆叠 64），已加入创造标签与中英文语言键；占位贴图 `textures/item/pen_*.png` / `ink_*.png`（16×16）与 `models/item/*.json`。tooltip 显示品质（神品 最好 / 灵品 上 / 玄品 中 / 凡品 下 / 下品 最差）与规则说明。**暂未添加合成配方**。
- 绘制规则（`RuneTuning` + `CraftServer`）：
  - 目标等级 = 铭文基础等级 + 金纹增幅（extra）。
  - 笔耐久消耗 `penDurabilityCost(level) = max(2, level×2)`（等级越高消耗越多）。
  - 墨需求 `inkGradeForLevel`：1~2→下品、3→凡品、4→玄品、5→灵品、≥6→神品；需持有不低于需求品级的墨，优先消耗满足品级的最低级墨（节省高级墨）；一次消耗 1 个。
  - 笔选择：优先使用背包/副手中品级最高且剩余耐久足够本次消耗的笔；无可用笔或墨不足时在 `start` 预检阶段直接提示且不进入试炼。
  - 成功率 `successChance = max(5%, PEN_BASE_SUCCESS[笔档] − 20% × max(0, 需求墨档 − 笔档))`；笔越高越高，低级笔越级绘制高级铭文按每差一级 −20%。
  - 结算（`apply rune`，含试炼完成与保底/专家/大师）：无论成败先消耗笔耐久（耐久到上限则笔消失）与 1 个墨；失败时不写铭文，目标部件完整度 −10%（不低于 `minimumIntegrity=0.1`），返回失败提示并记录成功率；成功写入所选铭文槽并提示「铭文镌刻成功 · 名称 X 级（含金纹增幅 +N）」。
  - 成功/失败同样消耗本次符文材料（模板只需持有、青金石/紫水晶按配方扣除）。

## 5. 变形武器强度评估与调整

- 调整前实测（4 部件剑→其他类型，全部 288mb 铁、品质 1、未打磨、D=1）：
  - 专造：剑 12.8、三叉戟 13.8、斧 14.3、重锤 10.8、弓 6.8、弩 8.8（攻击，均含基础 1）。
  - 4 部件剑变形：三叉戟 14.6、重锤 12.05、弩 10.35、弓 8.65、斧 12.9。
  - 结论：四部件剑变形成少槽/高类型加成武器（尤其三叉戟）时同时超过「专造原武器」与「专造目标武器」；且 D 可由纯旋转/缩放/位移拉满，存在可刷满的强度漏洞。一般构造下非主形态仍比专造弱（如专造斧 14.3 > 剑变斧 12.9），问题集中在 4 部件→2 槽高加成类型。
- 调整：`FormRules.NON_PRIMARY_TYPE_BONUS_SCALE = 0.75`，`FormSwitcher` 非主形态类型加成系数改为 `ratio × D × 0.75`（材料继承比例 65%~85% 与重量攻速惩罚降低 20%~40% 不变）。
  - 调整后（同条件）：剑变三叉戟 12.9（专造三叉戟 13.8 / 专造剑 12.8）、剑变重锤 10.99（专造重锤 10.8）、剑变斧 11.62（专造斧 14.3）；三叉戟不再超模，另两类基本持平或偏低。弓/弩作为额外形态仍比低攻专造弓弩高，但低于专造剑本体，属于多用途副形态收益。
- 同步更新 `FormSwitcherTest`、`NumericBalanceTest` 的期望值。

## 6. 验证
- 单测 303/303 通过。
- 实机冒烟 7/7：金剑首 576mb 显示双铭文槽/额外 +2；第 2 槽大师铭刻裂锋成功，武器获得锋利 7 级（超过原版 5 级上限）、神品笔消耗 14 耐久、神品墨 −1；再刻风羽后两槽共存、整剑重量 11.16→3.156kg（金剑首减重 90%）；换材（金剑首→铁）后打磨/宝石/双铭文全部清空、附魔被移除、金纹增幅归零、笔不再消耗；物品名称与注册校验通过；截图 g1~g5 已检查后清理。
- 冒烟脚手架/测试世界/截图已还原清理。

## 7. 改动文件
- `material/StatFormulas.java`、`material/AttributeResolver.java`
- `part/Finish.java`、`part/RuneTuning.java`、`part/PartState.java`（经 withPolish/withGems 使用）
- `item/RunePenItem.java`、`item/RuneInkItem.java`、`registry/ModItems.java`、`registry/ModCreativeTabs.java`
- `craft/CraftServer.java`、`refine/WeaponRefineService.java`
- `client/ui/CraftScreen.java`、`client/ui/ClientWorkbenchUI.java`
- `client/render/PartMeshRenderer.java`、`client/render/WeaponBlueprintRenderer.java`、`client/scene/PartSceneObject.java`、`weapon/ModularWeaponItem.java`
- `form/FormRules.java`、`form/FormSwitcher.java`
- 资源：`textures/item/{pen,ink}_*.png`（10）、`models/item/{pen,ink}_*.json`（10）、`lang/zh_cn.json`、`lang/en_us.json`
- 测试：`RuneTuningTest.java`（新增）、`NumericBalanceTest.java`、`FormSwitcherTest.java`
