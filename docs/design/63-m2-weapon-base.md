# 63 M2 剑胚（基底分级）—— 组装阶段选择版（2027-01-01）

> `docs/60` 路线图 M2 已实现；**按用户反馈修订**：剑胚不再写入蓝图，改为在**武器组装（锻造台）**阶段按会话选择。
> 同一张蓝图（外形/部件不变）可以选不同剑胚反复锻造，无需为不同底料各做一张蓝图。
> **修订二**：底料并非免费——它由后续「材料锻造系统」产出，锻造时照常计入并消耗材料；数值改由 `config/glory_bases.json` 配置。

## 1. 数据：数据包内置 + 配置文件覆盖

### 1.1 数据包内置：`data/<ns>/glory/weapon_bases/<id>.json`

```json
{
  "displayName": "精胚", "tier": 2, "weaponType": "glory_forge:sword",
  "efficiency": 1.08, "extraBudgetMb": 300,
  "baseFills": [ { "material": "glory_forge:iron", "volumeMb": 600 } ],
  "description": "自带 600mb 铁底料，工艺 +8%，可额外填充 300mb。"
}
```

- `efficiency` 工艺系数夹 `[1.0, 1.15]`；`extraBudgetMb` 额外预算（夹 0..100000）；`baseFills` 底料（材料+体积+可选 `slot`，缺省主核心槽，最多 16 条）；`displayName/tier/weaponType/description` 同前。
- 随包 4 档剑：`rough_sword` 粗胚(+0%, 无底料, +0) / `fine_sword` 良胚(+4%, 铁400mb, +200) / `refined_sword` 精胚(+8%, 铁600mb, +300) / `superb_sword` 宝胚(+12%, 铁800mb, +400)。

### 1.2 配置文件：`config/glory_bases.json`（`WeaponBaseConfig`，热重载）

首次访问自动生成（内容与随包 4 档一致），整合包可在此调整**底料数值**、工艺系数、额外预算，或追加新剑胚而不必写数据包：

```json
{
  "bases": [
    {
      "id": "glory_forge:refined_sword",
      "name": "精胚",
      "weaponType": "glory_forge:sword",
      "tier": 2,
      "efficiency": 1.08,
      "extraBudgetMb": 300,
      "baseFills": [ { "material": "glory_forge:iron", "volumeMb": 600 } ],
      "starterSample": "",
      "description": "底料 600mb 铁，工艺 +8%，可额外填充 300mb。"
    }
  ]
}
```

- 按修改时间热重载，保存后下一次读取即生效；整份 JSON 写坏（或字段类型错误）时保留上一份有效配置并写日志。
- 合并规则（`WeaponBaseConfig.merged()`）：数据包内置剑胚 + 配置条目；**同 id 配置覆盖内置**，新 id 直接追加；未出现在配置里的内置剑胚照常可用。
- 条目校验：`id`、`weaponType` 必填且合法；`efficiency` 缺省 1.0（使用时夹 `[1.0,1.15]`）；`extraBudgetMb` 缺省 0（夹 0..100000）；`baseFills` 每条需合法材料 id 与正整数 `volumeMb`（夹到预算上限），`slot` 可省略/留空=主核心槽，最多 16 条；否定/非法材料/非法体积的条目跳过并告警；重复 id 后者覆盖前者；最多 64 条剑胚。
- 代码入口：`WeaponBaseConfig.all()/get(id)/merged()/parse(raw)/merge(builtin, overrides)/invalidate()`；`WeaponBaseRules.availableFor/resolveSelected` 与 `BlueprintService` 的 `set_base` 校验均改走配置合并后的总表。

## 2. 选择与作用位置

- **会话字段**：`WorkbenchSession` 新增 `Optional<ResourceLocation> baseId`（codec optional `"base"`，旧会话缺省为空；随方块实体同步到客户端并持久化）。`withBaseId(id)` 设置/清除；`withBlueprint` 换蓝图时若新武器类型不适用则自动清除；其它会话修改保留选择。
- **入口**：锻造台（组装页 `stationMode == 1`）顶栏按钮「剑胚」→ 弹窗列出「无剑胚」+ 当前武器类型可用剑胚（显示工艺、底料总量、额外预算；当前选中带 ✓），点击发送新 op `set_base`；服务端校验 `matchesType`，非法报 `unknown_base`，成功通知 `base_selected/base_cleared`。选择仅存在台面会话，不写进蓝图，不消耗物品。
- **视觉**：左栏标题下「剑胚 <名称> · 工艺 +x%」（未选隐藏）；成品 tooltip「剑胚：<名称>（工艺 +x%）」。
- 新建蓝图弹窗恢复为纯名称 + 类型（不再含剑胚选择）；`BlueprintManifest` 不再有 `base` 字段；旧蓝图若带多余 `base` 字段会被忽略。

## 3. 结算规则（`WeaponBaseRules`）

- **底料 = 预铸但计费的填充材料**：`withBaseFills(sessionParts, baseDef, weaponType)` 在**结算视角**把 `baseFills` 追加到部件 fills 末尾，并把承底部件预算抬到 `max(原预算, 现有fills+底料, 底料+extraBudgetMb)`（≤ `MAX_BUDGET_MB`）；不改会话部件本身。底料因此照常计入属性与重量，也参与模板材料白名单/装配校验。
- **底料照常消耗材料**：`AssemblyService.forge` 用 `MaterialCostCalculator.computeStrict(effectiveParts, …)`（会话自选 fills + 剑胚底料）计算所需材料并一次性扣除；客户端「所需材料」、缺料弹窗/摘要、成本预览同样按 `effectivePartsFor(ws)` 计算，与服务端一致。底料只免去玩家手工往部件里填这一步，材料仍需备齐（后续由「材料锻造系统」产出底料的玩法在此基础上接入）。
- **工艺系数**：`AttributeResolver` 的 `materialEfficiency` 重载只乘材料派生项（含其品质/打磨倍率），不乘槽位固定攻速、模板额外加成、宝石、武器类型加成、重量。装配结算、`WeaponFactory.buildBlueprintForms`（逐部件形态继承基础）、`WeaponRefineService.commitParts`（换材/打磨/铭文/宝石）、`FormService` 形态切换与 `FormBalance.dedicatedReference` 专精基准、客户端预览/换材 diff 全部带上系数。
- **成品快照**：装配成功时 `WeaponFactory.create(..., baseSnapshot)` 写 `ModDataComponents.WEAPON_BASE`（`BlueprintBase(id,name,efficiency,baseFills)`）；后续精修/形态切换从该组件读取工艺系数。无剑胚则无组件（系数 1.0）。
- **预览**：组装页属性预估 `previewRange` 与所需材料/缺料/成本摘要均用 `effectivePartsFor(ws)`（会话 fills + 底料）与所选剑胚系数。

## 4. 涉及文件

- 新增：`config/data/WeaponBaseDef.java`、`blueprint/BlueprintBase.java`（成品 WEAPON_BASE 组件快照）、`blueprint/WeaponBaseRules.java`、`blueprint/WeaponBaseConfig.java`、4 份 `resources/data/glory_forge/glory/weapon_bases/*_sword.json`、`src/test/.../blueprint/WeaponBaseRulesTest.java`、`src/test/.../blueprint/WeaponBaseConfigTest.java`、本文件。
- 修改：`config/data/GloryData.java`、`GloryDataReloadListener.java`（`WeaponBases`）、`GloryForge.java`、`workbench/WorkbenchSession.java`（`baseId` + `withBaseId` + withBlueprint 过滤 + codec）、`blueprint/BlueprintService.java`（`set_base` op，create 恢复无剑胚）、`blueprint/WeaponBaseRules.java`、`material/AttributeResolver.java`（efficiency 重载）、`registry/ModDataComponents.java`（`WEAPON_BASE`）、`weapon/WeaponFactory.java`（按快照/效率生成形态与组件）、`assembly/AssemblyService.java`（会话剑胚 → 有效部件/校验/效率/快照，扣料按有效部件含底料）、`weapon/ModularWeaponItem.java`（tooltip）、`refine/WeaponRefineService.java`、`form/FormService.java`、`form/FormBalance.java`、`client/ui/ClientWorkbenchUI.java`（顶栏「剑胚」弹窗、左栏剑胚标签、属性预览/所需材料/缺料/成本摘要均含底料与系数）、`lang/zh_cn.json`、`lang/en_us.json`。
- 回退：`BlueprintManifest` 移除 base 字段与兼容构造；`BlueprintEdits` 删除 `createStarter(base)/withBase/stripFills`；`WeaponBlueprint` 不再携带剑胚；`PresetWeapons`/`ReplaceService` 不再读蓝图剑胚；蓝图 tooltip 移除剑胚行。

## 5. 测试

- `WeaponBaseRulesTest` 5 项：效率夹紧/剑胚按类型过滤排序/快照 Codec 往返/`resolveSelected`；`withBaseFills` 注入 fills、抬预算、不改入参、显式槽位、空底料原样返回、空 fills 部件可被底料覆盖；`WorkbenchSession` baseId 跨编辑保留、换武器类型清除、codec 往返与旧会话缺省为空；工艺系数只乘材料派生项（基值+旧线性体系、夹紧、`resolvePartBase` 同步）；底料计入属性结算（攻击/耐久/重量，系数另算，粗胚不可把空部件变可结算）。
- `WeaponBaseConfigTest` 4 项：默认配置解析出 4 档剑胚（底料材料/体积/工艺/预算）；覆盖/追加/非法条目跳过/字段清理（含 `slot` 去空白、非法材料与体积丢弃、重复 id 后者覆盖）；非法 JSON 返回 null 与空配置安全；`merge` 同 id 覆盖 + 新 id 追加 + 未覆盖保留。
- `WeaponBlueprintTest` 4 项（拓本不再携带剑胚）。
- 全量单测 **362/362 通过**；jar 重建含剑胚类、配置类与 4 份数据。
- 未实机验证项：组装页「剑胚」弹窗显示与选中 ✓、选择后所需材料包含底料、锻造时按含底料数量扣料、改 `config/glory_bases.json` 后立即生效、锻造出成品带 `WEAPON_BASE` 且 tooltip 显示、同一蓝图换剑胚重复锻造、精修/换材/形态切换后工艺系数保持。

## 6. 已知边界

- 仅随包 4 档剑胚（其它武器类型可在数据包追加 `weapon_bases/*.json`，或在 `config/glory_bases.json` 直接追加）。
- 剑胚仍是直接选择（不消耗对应物品/剑胚物品）；「材料锻造系统」如何产出底料/剑胚待后续设计，当前只保证底料照常计料。
- 还没做「低胚升阶 / 重铸」（docs/60 H）。
- 底料写入的部件预算在会话里看不到（会话部件预算不变），只在结算/预览时体现；装配页诊断仍按会话部件预算。
- `baseFills` 的材料应满足部件模板白名单；不满足时装配校验（`PartMaterialRules`）会拒绝并给缺料/材料错误。
