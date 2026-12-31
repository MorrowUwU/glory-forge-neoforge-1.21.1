# 53. 攻击距离原版修正、创造模式免材料、子部件按父部件继承方向

> 衔接 docs/52（造价/槽位方向/复杂度/追加锤）。本轮同时解释编辑器右下角诊断计数的含义。

## 1. 编辑器诊断计数「错 · 警 · 红 · 黄」含义

- **错**：`BlueprintValidator.validate` 的 `ERROR` 条数；**警**：其余（`WARN`）条数。常见 ERROR：必需槽位缺失（`REQUIRED_SLOT_MISSING`，例如缺 blade/grip/mace_core）、部件 id 重复、mesh 引用不存在、预算/填充体积非法或超预算（`BUDGET_EXCEEDED`）、`transform` 非有限数或缩放 ≤0/四元数非法、端口重复、自连接、连接目标不存在/端口未知、形态切换动画标记错误。
  WARN：部件槽位未在 `manifest.slotTemplates` 声明等。
- **红**：3D 预览中带红色错误描边的部件数（`OVERLAP` 重叠超阈值 / `BLUEPRINT` 蓝图结构或变换错误指到该部件 / `NO_MATERIAL` 未填材料；蓝图绘制台设计页会过滤 `NO_MATERIAL`）。
- **黄**：带黄色描边的部件数（`DISCONNECTED` 连接图断连 / `FLOATING` 物理浮空）。
- 截图「错 1 · 警 0 · 红 0 · 黄 0」表示蓝图校验有 1 条 ERROR，但它没有落到具体部件的 3D 描边上（典型为蓝图级问题，如必需槽位缺部件）。点顶栏「检查蓝图/检查」可看具体条目。

## 2. 攻击距离基于原版攻击距离修正

原实现：`修饰量 = 模型长度 − 3.0`，玩家最终攻击距离 = `3.0 + (模型长度 − 3.0) = 模型长度`；而模型长度通常仅 0.7~1.5 格，远低于原版 3.0 格，导致攻击距离过短。

新规则（`WeaponReach.effectiveReach / reachModifierAmount`，配置 `[stats]`）：
- `entityInteractionRangeBase`（默认 3.0）= 原版实体交互距离基准；
- 新增 `reachReferenceLength`（默认 1.0 格）= 视为“标准长度”的模型长度；
- 修饰量 = `max(0, 模型长度 − 参考长度)`；
- **面板攻击距离 = 原版基准 + 修饰量**。
- 例：1.1 格标准剑 → 3.1 格；2.2 格长武器 → 4.2 格；短于 1.0 格的武器保持原版 3.0 格不被倒扣；修饰量为 0 时不写 `ENTITY_INTERACTION_RANGE` 修饰符。
- 显示统一改为面板值（物品 tooltip、组装页最差/完美属性、精修页属性、换材/宝石效果变化里的「攻击距离」）；`stats.reach` 仍保存模型长度，存档与模型派生逻辑不变。

## 3. 创造模式不扣材料（方便测试）

- 服务端：`AssemblyService.consumeItem` 在创造模式直接返回；`AssemblyService.forge` 跳过缺料校验；`CraftServer.enough()` 创造模式恒真；`CraftServer.rune()` 跳过符文模板持有校验；`start` 跳过笔墨预检；`apply` 铭文绘制在创造模式不要求/不消耗笔与墨且成功率 100%；`WeaponRefineService.addGem` 跳过宝石持有与扣除。
- 客户端：`missingMaterials` 返回空（点击「组装成武器」直接进入锻造，不弹缺料窗）；`computeCostSummary` / `updateCostPreview` 不标缺料；底栏显示「消耗 …（创造模式不消耗）」；换材确认窗在创造模式直接允许确认（仍会预览消耗清单）。
- 锻造/精修/换材/镶嵌/铭文仍会给出消耗清单，只是不校验也不扣除。

## 4. 子部件按父部件继承方向（`SlotRoles.resolve`）

原实现所有自定义槽子部件统一按辅助槽 0.70/0.80，与挂在哪个部件下无关。现在：
- 预设槽位（blade 等各主核心、grip、guard、pommel、handle、mace_core）仍按槽位自身方向；
- **非预设槽位（自定义/子部件）**：沿 `PartState.links()` 连接图（无向 BFS）找最近的预设槽位祖先，按 `childOf` 折减继承，每深一层再折减一次（最多 4 层）；找不到祖先或无连接回退 0.70/0.80。
- `childOf(parent)`：`new = 1 + (parent − 1) × 0.6`（固定攻速 ×0.6）：

| 挂接父部件 | 攻击 | 耐久 | 固定攻速 |
|---|---:|---:|---:|
| 主核心（blade 等） | 1.21 | 1.03 | 0 |
| 重锤核心 `mace_core` | 1.06 | 1.48 | 0 |
| 握柄 `grip` | 0.88 | 0.88 | +0.12 |
| 护手 `guard` | 0.85 | 1.00 | +0.03 |
| 剑首 `pommel` | 0.91 | 0.85 | +0.06 |
| 长柄 `handle` | 0.94 | 1.06 | +0.03 |
| 孤立 / 无连接 / 同核心槽重复 | 0.70 | 0.80 | 0 |

- 示例：剑刃 288mb + 挂刃子件 144mb（铁合计 432mb，g=1.5）攻击 = 1+3+2×1.5×(288/432×1.35 + 144/432×1.21) ≈ 7.91；握柄 288 + 挂握柄子件 144 攻击 ≈ 7.42 且固定攻速 +0.20+0.12。
- `AttributeResolver.computeBasis` 与 `resolvePartBaseInternal`（`includesCoreSlotAndTemplateBonuses=true` 时）统一使用 `SlotRoles.resolve(parts, effectiveCoreSlots)`；`resolvePartBaseRaw` 仍全部中性。

## 5. 测试

- 更新 `MaterialMiningAndAreaTest`（reach 修饰量新公式）、`WeaponReachTest`（新增 `effectiveReach` 用例）、`SlotRolesTest`（`childOf` 各父件系数、`resolve` 挂刃/挂握柄/孤立/预设槽）。
- 新增 `NumericBalanceTest.subPartInheritsDirectionFromItsParentPart`。
- 全量单测 **321/321 通过**；jar 重建（14:52）。未做实机冒烟。
