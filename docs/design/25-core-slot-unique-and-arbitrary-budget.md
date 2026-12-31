# 25. 核心槽位（主核心 + grip）每槽位唯一与任意初始体积

> 修正说明：需求原话「核心槽位只允许一个，核心槽位的子部件可以有多个，但不再享受核心部件的加成」经确认为
> **每个核心槽位只允许一个部件**；`grip`（握柄）**仍然是核心部件**（享受 1.2 倍材料属性加成、进入必需槽位），
> 同时继续作为浮空检测基准与默认手持锚点。

## 1. 核心槽位 = 主核心槽位 + grip，每个核心槽位只允许一个部件

- `WeaponTypeDef.effectiveCoreSlot()`：主核心槽位，取显式 `coreSlots` 的第一个合法槽位；未配置时取 `slots` 第一个槽位。
- `WeaponTypeDef.effectiveCoreSlots()`：返回 `[主核心槽位, "grip"]`（去重，grip 始终为核心槽位）。
- 10 个内置 `weapon_types/*.json` 的 `coreSlots` 只声明主核心槽位：`sword`→`["blade"]`、`axe`→`["axe_head"]`、其余→`["blade"]`；
  `grip` 仍由 `effectiveSlots()` 保证存在于所有武器类型槽位中，并由规则层恒加入核心槽位。
- 新建蓝图 `createEmpty` 的 `requiredSlots` = 核心槽位（如剑 `["blade", "grip"]`、斧 `["axe_head", "grip"]`）。
  核心部件的子部件使用其它槽位（`guard`/`pommel` 等），可以有任意多个。
- 默认部件创建顺序：`createStarter` 与 UI `pickDefaultNewPartSlot` 顺序为核心槽位（主核心槽位 → grip）→ 其余槽位。
- 浮空检验（`FloatingCheck`）与默认手持锚点（`WorkbenchSession.defaultHandAnchorId`）仍以 `grip` 为基准，无 grip 时回退 `handle`/首个部件。

## 2. 核心部件 1.2 倍：每个核心槽位上的第一个部件

- `AttributeResolver`（`computeBasis` 与 `resolvePartBase`）通过 `corePartIds(parts, type)` 选出核心部件集合：
  对每个核心槽位（主核心槽位 + grip），取该槽位按部件顺序的**第一个**部件。
- 只有核心部件集合内的部件材料属性 × `coreAttributeMultiplier`（默认 1.2）；主核心部件与 grip 各享一次 1.2 倍。
- 其它所有部件（核心部件的多个子部件、同核心槽位后添加的空蓝图遗留部件等）均按 1.0 计算，不享受核心加成。
- 核心倍率依旧不作用于重量、部件模板增益、宝石与武器类型加成。形态切换继承的 `partBase` 已按此规则固化。

## 3. 核心槽位唯一性校验（每个核心槽位一个部件）

- `BlueprintEdits.isCoreSlotConflict(bp, ignorePartId, slot)`：`slot` 属于 `effectiveCoreSlots()`（主核心槽位或 grip）
  且蓝图中已有其它部件占用同一槽位时返回冲突。
- `BlueprintEdits.addPart` / `withPartSlot` / `withPartTemplate` 均拒绝产生同核心槽位的第二个部件；
  非核心槽位的子部件不受限制（可多个）；其它非核心槽位仍可自由设置。
- `BlueprintService` 在 `add_part` / `set_slot` / `set_part_template` 前显式检查并提示：
  `核心槽位只允许一个部件（其余部件请作为子部件使用其他槽位）`。
- UI 快捷槽位弹窗点击核心槽位（含 grip）时若已被其它部件占用，客户端直接提示并阻止发送；
  部件树与快捷槽位弹窗中 coreSlots（主核心槽位 + grip）按既有规则标红。
- 旧蓝图若同核心槽位存在多个部件，属性结算只给第一个 1.2 倍，其余按 1.0 处理，不报错。

## 4. 允许新建任意初始体积（移除 144 / 1000 整数倍限制）

- 移除 UI 新建部件弹窗与服务端 `add_part` 的 `budget == 1000 || budget % 144 == 0` 校验；
  初始体积允许为 `1 ~ MAX_BUDGET_MB(100000)` 内任意整数（快捷按钮 144/288/432/1000 保留）。
- `BlueprintEdits.addPart` 仍按请求 `budgetMb` 与长宽比反推初始方块尺寸，保证初始几何体积与预算一致；后续网格变化仍自动重算预算。
- 材料消耗按部件独立 `ceil(体积 / 单位体积)`（如 73mb 铁 = 1 个铁锭），正态体积曲线与重量公式均支持任意整数体积。

### 性能影响

不存在性能问题：`budgetMb` 只是参与属性/重量/损耗/材料换算的标量整数，运行期计算为每部件每材料的 O(1) 浮点/整数运算；
几何与渲染开销只取决于网格顶点/面数量，与预算数值大小无关；任意体积也不会增加存储或网络包大小（仍是一个 int 字段）。

## 5. 验证

- 单测（232/232 通过）：`NumericBalanceTest` 覆盖主核心 blade 与 grip 各享 1.2 倍、仅第一个 blade/grip 部件享 1.2 倍、
  非核心子部件 1.0、grip 第二部件被拒、任意体积（73/137mb）；`TemplateSwitchBindingTest`（requiredSlots=[核心+grip]）、
  `DatapackCodecTest`（每类型声明 1 个主核心槽位，effectiveCoreSlots=主核心+grip）、`NewMaterialRulesTest`（grip 预览享 1.2）。
- 实机冒烟（见下方记录）：创建剑蓝图，`blade_a` 初始体积 73、`grip_a` 137、两个护手子部件 211/288 均被接受；
  再添加第二个 `blade` 或第二个 `grip` 部件被拒绝并提示 `核心槽位只允许一个部件…`；`coreSlotListForCurrent` = `[blade, grip]`；
  快捷槽位弹窗剑刃与握柄同时标红并截图确认。
