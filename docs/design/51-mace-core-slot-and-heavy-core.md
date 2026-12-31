# 51. 重锤核心槽（mace_core · 沉重核心）与 handle / grip 定位说明

## 1. 重锤新增核心槽 `mace_core`
- `weapon_types/mace.json`：`slots = ["mace_head","mace_core","handle","grip"]`，`coreSlots = ["mace_head","mace_core"]`。
- `WeaponTypeDef.effectiveCoreSlots()` 由“主核心槽 + grip”扩展为“全部声明的 coreSlots（主核心槽在前）+ grip”：
  - 重锤核心槽 `mace_core` 为**必需且唯一**的核心槽（`BlueprintEdits.isCoreSlotConflict` 限制每槽只允许一个部件）；
  - 享受核心槽 1.2 倍材料属性加成；
  - 新蓝图 `createEmpty` / `createStarter` 的必需槽位包含 `mace_core`；`createStarter` 初始生成全部核心槽部件（重锤为 3 件：mace_head / mace_core / grip），不再只生成 2 件；
  - 组装 `AssemblyService.mergedRequiredSlots` 同样要求 `mace_core`。
- 新模板 `standard_mace_core.json`：
  - `slot: mace_core`，`budgetOptionsMb: [144]`，`defaultCubeSize: [0.20,0.20,0.20]`，`ports: [top, bottom]`；
  - `allowedMaterials: ["glory_forge:heavy_core"]`（只允许沉重核心），`allowedMaterialTags: []`；
  - 无额外模板属性，自重倍率 1.0；本地化名「重锤核心」。
- 新素材 `materials/heavy_core.json`（沉重核心）：
  - `volumes: {"item":144}`、`items: {"item":"minecraft:heavy_core"}`、`tags: ["core"]`；
  - 属性基准 `basisMb 144`：攻击 1.5、耐久 320、密度 12.0（每 144mb 约 1.728kg）；`hardness 5`、`gemSlots 1`、`repairDurability 160`、`integrityLoss 0.03`；
  - 消耗：`core` 标签走 other 规则，144mb = 1 个原版 `minecraft:heavy_core`。
- 文案：`slot.glory_forge.mace_core` / `part_template.glory_forge.standard_mace_core` =「重锤核心」，
  `material.glory_forge.heavy_core` =「沉重核心」。

## 2. 变形专精基准适配
- `FormBalance.relevantParts` 合成缺失槽位时：若标准模板只允许单一材料（`allowedMaterials.size()==1` 且无 tags），
  基准使用该固定材料与模板预算（重锤核心 = 沉重核心 144mb），不再使用源武器主导材料；
- 计算合成缺失槽位的代表材料时，排除这类固定材料槽位，避免重锤的 144mb 核心拉低常规部件平均体积；
- `FormBalanceTest` 90 组类型对继续校验：专精基准 == 真实完整专精武器，变形攻击/耐久/面板攻速 ≤90%。

## 3. `handle` 与 `grip` 是否重复
**不重复，按用户要求不做修改。**
- `grip`（握柄）：所有武器类型共有的**核心槽位**（`effectiveCoreSlots` 始终含 grip）；每个武器只能有 1 个；
  材料属性享受核心槽 ×1.2；同时是浮空/接触检测的基准部件、默认手持锚点与缺省锚点优先项；
  模板：`standard_grip` / `wrapped_grip`。
- `handle`（长柄）：仅斧/镐/锹/锄/重锤/三叉戟拥有的长杆部件，**不是核心槽位**（无 1.2 倍、不参与核心独占校验），
  不影响浮空基准与手持锚点；模板：`standard_handle` / `heavy_handle`。
- 结论：二者分别承担“核心握持基准”与“长柄主体材料”两个不同定位，保留现状。

## 4. 测试
- 新增 `MaceCoreRequirementTest`：重锤槽位/核心槽/初始蓝图必需槽、模板仅允许沉重核心、144mb 消耗 1 个 `minecraft:heavy_core`。
- 更新 `DatapackCodecTest`（重锤 2 核心槽/有效 3 核心槽；`standard_mace_core` 单模板与材料限制）、
  `MaterialMiningAndAreaTest`（沉重核心材料解析，共 8 种材料）、`FormBalanceTest`（重锤核心基准）。
- 全量单测通过，jar 重建。
