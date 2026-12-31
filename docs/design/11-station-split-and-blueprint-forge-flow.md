# 11. 三工作台分工、Blender 式空蓝图建模、体积属性公式与锻造流程

本文覆盖本轮重构：蓝图绘制与武器组装拆分、第一人称切形态跳动修复、体积线性属性与材料体积规则、UV 拆分到锻造台、铁砧精修。

## 1. 三个工作入口

| 入口 | 方块 ID / 方块类 | 外观 | 打开的界面与功能 |
|---|---|---|---|
| **蓝图绘制台** | `glory_forge:blueprint_table`（`BlueprintTableBlock extends WeaponWorkbenchBlock`） | 原版钻石块贴图模型（`cube_all` + `minecraft:block/diamond_block`） | 建模编辑：新建图纸（只填名称）、顶栏武器类型条、部件增删、槽位设定、变换/网格变形（含边上加点，仅网格页显示小手柄）、外观纯色、材料白/黑名单、最差/完美属性区间预览、形态编辑。**无 UV 页、无材料填充与组装按钮**。 |
| **武器锻造台** | `glory_forge:weapon_workbench`（沿用现有方块与 BE，中文名改为“武器锻造台”） | 原工作台铁块外观 | 组装流程：顶栏 **选择蓝图**（本地蓝图库 `blueprints/*.json` 一键选定预览，也支持从文件导入）→ **材料**页逐部件设定制作材料（含材料消耗汇总）→ **UV** 页给材料绘制贴图 UV → 点 **组装成武器** 一次性验算扣料发武器（默认无小游戏）。隐藏新建建模、纯色/黑白名单编辑。 |
| **原版铁砧** | 原版 `AnvilBlock` | 原版铁砧 | 主手或当前手持成品银武右键铁砧：`AnvilRefineEvents`（HIGHEST 优先级）取消原版铁砧菜单并打开 `PlayerUIMenuType` 注册的 `glory_forge:anvil_refine` 锁外形精修界面（打磨、镶嵌宝石、刻铭文；不发工具槽会话）。非银武右键铁砧保持原版修复功能。 |

### 方块实体与网络守卫
- 两个工作方块共用 `WeaponWorkbenchBlockEntity`（`ModBlockEntities.WEAPON_WORKBENCH` 的 `Builder` 注册两个 validBlocks），`isStillValid` 检查 `instanceof WeaponWorkbenchBlock` 对子类成立，NetGuards 无需改动即可复用全部蓝图 C2S 包。
- `BlueprintTableBlock` 通过方块类型被客户端 Session 识别为 `stationMode = 0`（绘制台）或 `1`（锻造台），无方块实体时（铁砧）走 `forceRefine = true` 的 `stationMode = 2`。
- 服务端硬隔离：
  - 绘制台：禁止材料填充（`AssemblyService.fillPart` 拒绝）与组装（`requestAssembly`/`assembleDirectWithoutMinigame` 拒绝），禁止 UV 写入 op（`uv_set`/`uv_atlas`）。
  - 武器锻造台：UI 不显示新建/建模按钮；`set_part_material` 写材料计划 op 禁止在绘制台执行。
- 铁砧精修守卫：新增 `NetGuards.refineAllowed`（接受工作台 `BlockUIHolder` 或铁砧 `PlayerUIMenuType.PlayerUIHolder` 且通过限速），`C2SRefineWeaponPayload` 改用它；精修本身只改主手 `ItemStack` 组件不碰任何蓝图会话。

## 2. Blender 式蓝图绘制流程

1. **新建图纸**：绘制台顶栏左侧是武器类型下拉（自绘 `TypeBarDropdown`，10 种中文类型单列完整列出），点“新建图纸”弹窗**只有“图纸名称”输入框和当前类型只读提示**，不再放类型下拉。确认发 `create` op → `BlueprintEdits.createEmpty(...)`：
   - 初始 **0 部件**（空无一物），不再自动塞演示部件（`prepareForOpen` 的 `withDemoPart` 已移除）；
   - `manifest.requiredSlots` 设为 `WeaponTypeDef.effectiveCoreSlots()`；
   - 自动保存到本地蓝图库 `blueprints/<id>.json`（后续每次建模修改也自动保存，方便在武器锻造台一键选取）。
2. **新建部件（默认方块）**：点 `+部件` / `+子件` 弹窗选择：
   - **部件槽位**：中文下拉列出当前武器类型 `slots`（如 `剑刃（blade）`、`护手（guard）`、`握柄（grip）` 等），模板由槽位自动匹配 `findTemplateForSlot`；
   - **初始体积**：默认 `288`，快捷按钮 `144 / 288 / 432 / 1000`，校验必须为 **1000 或 144 的整数倍**（服务端在绘制台同样校验）；
   - 默认尺寸 `0.3×0.3×0.3` 标准立方体（可改），生成后自动分配一种**循环调色板纯色**区分部件，且**紧贴**相邻部件摆放（`touchingBeside`/`touchingBelow` 2mm 贴合，避免旧 `placementBeside` 0.2m 间隙导致物理浮空黄框无法组装）。
3. **核心槽位红名与硬校验**：
   - `WeaponTypeDef` 新增可选 `coreSlots`（JSON 字段 `coreSlots`，剑=`["blade"]`、斧=`["axe_head"]`、其他新武器类型默认 `["blade"]`，未配时回退 `slots` 第一个）。
   - 部件树行标签：属于核心/必需槽位的部件**名字红色 `0xFFFF5252`**，其余部件**白色 `0xFFFFFFFF`**。
   - 组装前 `AssemblyService.mergedRequiredSlots` 合并类型核心槽位与蓝图必需槽位，`AssemblyRules` 强制每个核心槽位至少有一个部件，否则报 `REQUIRED_SLOT_MISSING` 拒组装。
4. **右侧属性设定**：
   - 槽位输入框设定或点中文快捷按钮（剑刃/护手/握柄/剑首）直接发 `set_slot`；预算、允许浮空、父级层级可改；
   - **外观纯色**：10 色色板，点击发 `set_part_color` 写入 `PartConfig.previewColorArgb`，绘制台所有部件按纯色渲染（白色混凝土贴图乘色），直观区分部件不代表材料；
   - **材料白/黑名单**：点“过滤模式”循环 `不限 → 白名单 → 黑名单`，下方 6 材料按钮点击把该材料加入/移出名单（`√` 在名单内、`·` 不在）→ `set_part_filter` 写 `PartConfig`（`materialFilterMode` + `materialFilterIds`）。模板白名单仍然生效，与部件过滤取交集（`PartMaterialRules.allowsMaterial`）；
   - **属性范围预览（整机）**：显示 `最差情况` 与 `完美锻造` 两行（攻击 / 耐久 / 攻速偏移）。未填材料的部件按所选“参考材料”（可点击循环 6 材料）以部件预算体积估算。口径：最差取品质系数 0.6、打磨系数 0.4、当前未填满损耗系数；完美取品质 1.0、打磨 1.0、满填无损耗 1.0（`AttributeResolver.previewRange`）。

## 3. 属性公式：按体积线性累加（288mb 基准）

`MaterialDef` 新增可选字段 `attributeBasis`（默认空 `values` 表示未启用，启用时按体积线性）：

```json
"attributeBasis": {
  "basisMb": 288,
  "values": { "attack": 6.0, "durability": 250.0, "weight": 2.0 }
}
```
- **贡献公式**：每份材料填充对属性 `a` 的贡献 = `values[a] × (fill.volumeMb / basisMb)`；**武器材料总属性 = 所有部件贡献之和**（不再除以部件 `budgetMb`）。在 `attributeBasis` 模式下不叠加武器类型固定 `attack` 加值，保留 `attackSpeed` 攻速偏移与 `durabilityMultiplier` 耐久倍率；宝石/精修固定加成在材料贡献后叠加（`AttributeResolver.resolve` / `resolvePartBase` 与 `FormSwitcher` 兼容）。
- **未配置 `attributeBasis` 的旧材料**：仍走原 budget 比例权重公式（因此现有旧单元测试与旧自定义数据包零回归）。
- 当前内置 6 材料数值配置（`basisMb` 均 = 288）：

| 材料 | 每 288mb 基础攻击 | 每 288mb 耐久 | 换算举例 |
|---|---|---|---|
| 铁 `iron` | 6.0（1 倍铁剑攻击） | 250（铁剑耐久） | 1 铁锭 144mb = 3.0 攻击 / 125 耐久（0.5 倍铁剑）；288mb = 1 倍 |
| 铜 `copper` | 5.0 | 240 | 1 锭 144mb = 2.5 攻击 |
| 金 `gold` | 4.0 | 180 | 1 锭 144mb = 2.0 攻击 |
| 钻石 `diamond` | 7.0（1 倍钻石剑攻击） | 1561 | 1 单位钻石 144mb = 3.5 攻击 |
| 下界合金 `netherite` | 16.0 | 4062 | **1 锭 144mb = 8.0 攻击 / 2031 耐久（完整下界合金剑数值）** |
| 橡木原木 `oak_log` | 1.5 | 50 | 1 个原木体积 1000mb（消耗规则按 wood 标签配置，见 docs/28） |

## 4. 材料消耗规则（按标签配置，详见 docs/28）

材料 JSON 只保留 `volumes` / `items` 形态物品映射与 `tags` 标签分类；消耗规则统一在服务端 TOML `[material_cost]` 中按标签配置：

- `metal`（金属）：部件内该材料累计体积不超过 `metalThresholdMb`（默认 288）消耗锭（默认每 144mb 1 个），超过消耗块（默认每 1000mb 1 个）。
- `wood`（木材，仅橡木原木 `oak_log`）：每 `woodUnitMb`（默认 1000mb）消耗 1 个原木。
- `magic`（魔法）：独立标签单独配置 `magicUnitMb`（默认 1000mb/个），不归入其他分类。
- 其他标签（未标记 metal/wood/magic 的材料或自定义标签）：每 `otherUnitMb`（默认 144mb）消耗 1 个对应物品。
- 所有规则按部件内同材料累计体积向上取整、逐部件独立计算。

## 5. UV 拆分到武器锻造台

- 蓝图绘制台右栏标签为 `属性` / `网格` / `形态`（**无 UV 页**），部件纯色用于区分外形；服务端同时拦截绘制台 UV 写入 op。
- 武器锻造台右栏标签为 `材料` / `UV`：在 UV 页给部件绘制贴图 UV（`uv_set` / `uv_atlas` 写回会话蓝图 `meshes`），组装时 `WeaponFactory.create` 将含新 UV 的蓝图网格写入成品 `WEAPON_MESHES`，成品武器渲染即使用锻造台绘制的 UV。未填材料部件在锻造台预览显示纯色，填了材料的部件立即显示材料贴图与 UV 效果。

## 6. 第一人称切换形态“跳动闪一下”修复

- **根因 1（重装备动画）**：NeoForge `IItemExtension.shouldCauseReequipAnimation` 默认实现为 `!oldStack.equals(newStack)`。切换形态时 `FormService.apply` 同时更新多个组件导致 `equals` 不相等 → `ItemInHandRenderer.tick` 将 `mainHandHeight` 压到 0、换掉 `mainHandItem` 再抬起（表现为手下沉弹一下/闪一下）。
  - **修复**：`ModularWeaponItem` 重写 `shouldCauseReequipAnimation` → 仅当 `slotChanged || oldStack.getItem() != newStack.getItem()` 返回 true，同一把武器切形态/精修/掉耐久不再触发重装备下沉。
- **根因 2（动画插值缓存 key 变化）**：`WeaponBlueprintRenderer.interpolate` 原用 `GeoItem.getId(stack)` 做 `switchStates` key；若背包同步后 id 分配时机或 stack 状态变化导致 key 变了，会新建空 `fromMap` 状态使插值 `t=1` 瞬间跳到目标。
  - **修复**：key 改为由 `WeaponForms.forms` 列表内容（不含 `currentIndex`）与部件 id 序列计算的稳定 key；配合此前已固定的基础姿态 `uniformScale`（`basePartTransforms` 读 `forms[0]`，不受提交覆盖 `progress.parts` 影响），切换平滑无闪跳。
- 真机验证：60 tick 逐帧采样第一人称 `ItemInHandRenderer.mainHandHeight`，切换期间**恒为 1.0（最小值 1.0，从未跌破 0.95）**。

## 7. 如何适配新材料 / 新武器类型（补充本轮字段）

- 新材料 JSON 放在 `data/glory_forge/glory/materials/<id>.json`：
  - 复制 7 内置材料之一改 `displayName`、`items`/`volumes`（`volumes` 键就是 `form` 名，可自定义如 `"nugget"`）、`tags`（决定消耗规则分类）、`attributeBasis.values`（每 `basisMb` 的属性值）与 `mining`。
  - 部件可用形态以 `volumes`/`items` 里实际配置的键为准；消耗形态与数量由 `MaterialCostRules` 按标签规则计算（详见 docs/28）。
- 武器类型 JSON 在 `data/glory_forge/glory/weapon_types/<id>.json`：
  - `slots` 为该类型可用槽位列表（新建部件下拉来源）；`coreSlots` 为必须包含的核心槽位（部件树红名、缺它拒组装）。
- 自检命令：`./gradlew clean test --no-build-cache`（本里程碑 198 项单测全绿，含新增 `NewMaterialRulesTest` 5 项：铁 288/144 基准、下界合金 1 锭 8 攻击 2031 耐久、超 144 用块扣铁块与其他材料拒超 144、白/黑名单过滤、空蓝图核心槽位与默认方块物理贴合组装校验及 config 序列化往返）。
