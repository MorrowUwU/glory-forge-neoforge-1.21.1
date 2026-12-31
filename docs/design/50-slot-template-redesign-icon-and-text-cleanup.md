# 50. 武器槽位 / 部件模板重做、蓝图图标确认与文案清理

> 注：预算预设已由 `docs/design/52-cost-rework-slot-roles-complexity-and-overcharge.md` 改为 288/432/576 中心；槽位方向系数取代核心 1.2。

> 注：重锤后续新增核心槽 `mace_core`（固定材料沉重核心），见 `docs/design/51-mace-core-slot-and-heavy-core.md`。

## 1. 蓝图自定义图标（确认已持久化）
- `BlueprintManifest.iconPng`（Base64 PNG 字符串，`Codec.STRING.optionalFieldOf("iconPng","")`）随 `manifest.json` 一起保存：
  - 蓝图绘制台「上传图标」经 `set_icon` → `WeaponIconData.decodeAndValidate`（PNG、≤32KB、1~128px）→ `BlueprintEdits.withIcon`；
  - 蓝图库 `blueprints/<id>.json`（`BlueprintIO.toJsonString` 含 manifest）与 `.gfblueprint` ZIP 均保存该字段，导入/导出/重开保留；
  - 组装时 `WeaponFactory.create` 把 `manifest.iconPng` 写入成品 `WEAPON_ICON` 组件，物品栏用 `WeaponIconRenderer` 显示平面图标；
  - `BlueprintIOTest.iconPngRoundTripsThroughZipAndJson` 校验 ZIP 与蓝图库 JSON 往返均保留图标。

## 2. 部件槽位重新设计（按武器类型命名）
不再让弓/弩/镐/锹/锄/锤/三叉戟/剪刀共用「剑刃 blade」槽：

| 武器类型 | 槽位（主核心槽在前，grip 统一为握柄） | 说明 |
|---|---|---|
| 剑 sword | blade, guard, grip, pommel | 保持不变 |
| 斧 axe | axe_head, handle, grip | 保持不变（handle 改名「长柄」） |
| 镐 pickaxe | pickaxe_head, handle, grip | 新增镐头 / 长柄 |
| 锹 shovel | shovel_head, handle, grip | 新增锹头 / 长柄 |
| 锄 hoe | hoe_head, handle, grip | 新增锄头 / 长柄 |
| 重锤 mace | mace_head, handle, grip | 新增锤头 / 长柄 |
| 三叉戟 trident | trident_head, handle, grip | 新增戟头 / 长柄 |
| 剪刀 shears | shear_blade, grip | 剪刃 |
| 弓 bow | bow_limb, grip | 弓臂 |
| 弩 crossbow | crossbow_body, grip | 弩身 |

- `WeaponTypeDef.effectiveSlots()` 仍自动保证 `grip` 存在且为核心槽之一；`coreSlots` 指向各自主核心槽。
- 槽位显示名优先读语言键 `slot.glory_forge.<slot>`（`ClientWorkbenchUI.slotLabel`），无语言文件时回退内置中文。
- 中文名按原版用语：剑刃/护手/握柄/剑首/斧头/长柄/镐头/锹头/锄头/锤头/戟头/剪刃/弓臂/弩身。
- 旧蓝图若仍写 `blade` 槽/模板不会被删除数据（`standard_blade` 等仍存在），但新建蓝图按新槽位生成。

## 3. 部件模板数值重做
原则：每个槽位 2 个模板，**标准型为中性基准，重型/特化型以「攻击↑ 攻速↓ 自重↑」或「攻速↑ 攻击↓ 更轻」做取舍**，不再出现严格被支配的模板（原 `wrapped_grip` 速度更高且更轻，完全压制 `standard_grip`；`standard_axe_head` 免费 +0.5 攻击，也不统一）。

| 槽位 | 标准模板（基准） | 特化模板（取舍） |
|---|---|---|
| blade | standard_blade：无修正，自重 ×1.0 | heavy_blade：攻 +1.0，攻速 −0.20，自重 ×1.25 |
| axe_head | standard_axe_head：无修正（原 +0.5 取消） | heavy_axe_head：攻 +1.2，攻速 −0.25，自重 ×1.25 |
| pickaxe_head | standard_pickaxe_head：无修正 | heavy_pickaxe_head：攻 +0.8，攻速 −0.20，自重 ×1.20 |
| shovel_head | standard_shovel_head：无修正 | heavy_shovel_head：攻 +0.7，攻速 −0.15，自重 ×1.20 |
| hoe_head | standard_hoe_head：无修正 | heavy_hoe_head：攻 +0.6，攻速 −0.15，自重 ×1.15 |
| mace_head | standard_mace_head：无修正 | heavy_mace_head：攻 +1.2，攻速 −0.30，自重 ×1.35 |
| trident_head | standard_trident_head：无修正 | heavy_trident_head：攻 +1.0，攻速 −0.20，自重 ×1.20 |
| shear_blade | standard_shear_blade：无修正 | heavy_shear_blade：攻 +0.5，攻速 −0.10，自重 ×1.15 |
| bow_limb | standard_bow_limb：无修正 | heavy_bow_limb：攻 +0.6，攻速 −0.10，自重 ×1.15 |
| crossbow_body | standard_crossbow_body：无修正 | heavy_crossbow_body：攻 +0.8，攻速 −0.15，自重 ×1.20 |
| guard | standard_guard：攻速 +0.10，自重 ×0.90 | heavy_guard：攻 +0.50，攻速 −0.15，自重 ×1.30 |
| grip | standard_grip：攻 +0.10，攻速 +0.05，自重 ×0.90 | wrapped_grip：攻速 +0.20，自重 ×0.85 |
| handle | standard_handle：攻速 +0.10，自重 ×0.90 | heavy_handle：攻 +0.30，攻速 −0.10，自重 ×1.15 |
| pommel | standard_pommel：攻速 +0.10，自重 ×0.80 | weighted_pommel：攻 +0.40，攻速 −0.20，自重 ×1.40 |
| core | magic_core（魔法浮空部件，保持） | — |

- 新模板 JSON 全部包含 displayName / slot / budgetOptionsMb / defaultCubeSize / ports / allowedMaterialTags / attributeBonuses / weightMultiplier。
- `Rules.slotLevels` 默认表同步所有主核心槽为 2 级（其余 1 级）。
- `DatapackCodecTest.everyShippedWeaponSlotHasStandardTemplateAndEveryUsedSlotOffersChoices` 校验每个出厂武器类型的每个有效槽位都有 `standard_<slot>` 模板且至少有 2 个模板可选。
- `FormBalanceTest` 继续对 90 组类型对验证：变形武器攻击/耐久/面板攻速 ≤ 完整目标槽位专精武器的 90%。

## 4. 文案清理
- 删除「组装时才扣料 / 结算才扣料 / 扣除材料 / 旧材料不返还 / 永久消耗 / 按配置…」等生硬机械提示，改为自然表述，例如：
  - 铁砧提示：「潜行右键铁砧可精修银武」；
  - 组装台准星提示：「空手右键选择材料」；
  - 换材界面：「更换材料将恢复完整度，并清除打磨、宝石与铭文」「取消不会消耗任何材料」；
  - 缺料弹窗：「补齐后即可开始锻造。」；
  - 状态栏统一去掉 `"+ "` / `"! "` 程序化前缀（`setStatus` 与工艺记录同步剥离，仅用颜色区分成功/失败）。
- 删除调试/开发类提示：`logs/latest.log` 排查指引、`小游戏暂时关闭（后续作为平衡玩法完善）`、组装说明中的「结算条/扣料」内部术语。
- 原版工具箱用语统一：剑刃/护手/握柄/剑首/斧头/长柄/镐头/锹头/锄头/锤头/戟头/剪刃/弓臂/弩身；武器类型名保持 剑/斧/镐/锹/锄/剪刀/重锤/三叉戟/弓/弩。
- 来源蓝图 tooltip 去掉无意义的 `#hash` 内部编号，只显示蓝图名。

## 5. 验证
- 全量单测 307/307 通过（含图标往返、槽位/模板完整性、变形 90 组）。
- jar 重建。
