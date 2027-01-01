# 61 M1 武器拓本（战利品橙武 → 蓝图）+ 内置样本（2027-01-01）

> `docs/60` 路线图 M1 已实现。未做改动之外的项目（M2~M6 仍未实现）。

## 1. 流程

1. 内置/战利品橙武：数据包 `data/<ns>/glory/samples/<id>.json`（就是蓝图内嵌 JSON 原文：`{manifest, parts, meshes, animations}`）。
   - 样本在服务器/客户端资源重载时读入 `GloryData.samples()`（`GloryDataReloadListener.Samples`，`BlueprintIO.fromJsonString` 校验失败则跳过并告警）。
   - 生成成品：`PresetWeapons.build(id, quality)` → `BlueprintEdits.toPartStates(bp, [])`（带的 fills 即材料需求）→ `AttributeResolver.resolve` → `WeaponFactory.create(..., blueprint, handAnchor, IDENTITY)`。
   - 入口：创造页 `glory` 标签页末尾自动追加全部样本武器（1.0 品质）；管理员命令 `/gloryforge sample <id> [quality]`（`GloryCommands`，权限 2）。
   - 随包样本：`glory_forge:starter_sword`（入门剑：刃/握柄各 288mb 铁，共 4 铁锭）。
   - 名称/品质/最终属性/能力由 `config/glory_presets.json` 配置（热重载，字段与接口见 `docs/62`）；**战利品掉落不在模组内实现**，整合包自行用掉落表/脚本调用接口或命令。
2. 拓本：**蓝图绘制台**顶栏「拓本」按钮（仅 `stationMode == 0`，按钮在新建旁，宽度 34；顶栏单行阈值 390→430）。
   - 客户端弹窗读取主手 `MODULAR_WEAPON` 的 `WEAPON_MESHES` / `ASSEMBLY_PROGRESS`，显示部件/网格/材料填充摘要与红字「此武器会被消耗且不返还；打磨/铭文/宝石需在成品上重新精修」；主手不是可拓本武器则只显示提示与关闭。
   - 确认后发 `C2SBlueprintOpPayload("lithograph_weapon", "{}")`；服务端 `BlueprintService.applyOp` 新分支：
     1. 仅蓝图绘制台可用（`not_design_table` 拒绝）；
     2. `WeaponBlueprint.fromWeaponStack(hand, "relic_<时间36进制>", "", 玩家名)`；
     3. `PaperPlans.encode` 字节数 > `LIMIT(500_000)` 拒绝 `too_large`；
     4. 生存消耗主手 1 个（创造不消耗）；生成蓝图纸（`PaperPlans.createPlanItem`，带 `HandAnchor`/`HandPose`）塞入背包或掉落，并同步背包槽位（-2 通道，同装配逻辑）；
     5. `BlueprintLibrary.saveToLibrary(bp)` 写本地 `blueprints/`；
     6. 台面会话切到拓本蓝图（`withBlueprint + withHandAnchor(武器手锚点或默认) + withHandPoseOffset(原握姿)`；会话部件由 `toPartStates` 派生、携带蓝图 `fills`）；`BenchEffects.DONE`；通知 `glory_forge.msg.lithographed`。

## 2. 转换规则（`WeaponBlueprint`）

- 输入只读物品组件：`WEAPON_MESHES`（内嵌网格 JSON）、`ASSEMBLY_PROGRESS`（部件）、`WEAPON_FORMS`（形态）、`WEAPON_ICON`（2D 图标）；不依赖世界。
- 另提供纯数据入口 `fromWeaponData(wm, progress, forms, iconPng, name, idPath, author)` 便于单测。
- 网格：每个部件的 `meshId` 经 `MeshJson.fromJson` 校验并 `MeshJson.toJson` 归一化写回 `Blueprint.meshes`；meshId 非法时回退 `meshes/<partId>.json`。缺失/非法分别报 `missing_mesh` / `invalid_mesh`。
- 部件：保留 id/slot/template/budgetMb/allowFloating/fills/transform/config/links；`ports` 按模板 `defaultPorts` 重建；模板未知（如自定义部件模板 `pt_*`）时按 `links` 引用补出端口；指向不存在部件/自身的链接丢弃；`parent` 置空（树关系按 links 推导）。
- 形态：`WEAPON_FORMS.forms` → `BlueprintFormRef`；主形态 `switchAnimation` 为空，其余形态按 `partTransforms` 生成 `animations/switch_form_i.json`（0 帧=形态 0 基姿，末帧=该形态目标变换，`commit_form` 标记在中段），`BlueprintIO.fromJsonString` 往返自校验。
- 清单：`primaryWeaponType = forms[0].weaponType`（无形态时取 `progress.weaponType`）；`name = 传入名 > 物品悬停名 > id`（≤64）；`iconPng` 继承 `WEAPON_ICON`；`requiredSlots` = 当前类型核心槽中实际存在的槽位（无则首部件槽位）；`slotTemplates` 按槽位取模板；`partTemplates` 空。
- **不继承**：打磨状态、铭文、宝石、完整度、随机品质；拓本蓝图导入会话即空精修（属性按 fills 重新结算，品质锻造时重算）。

## 3. 界面与语言

- 新按钮「拓本」、弹窗「武器拓本」；`localizeNoticeDetail` 增加错误码：`not_design_table / not_weapon / no_mesh_data / no_parts / missing_mesh / invalid_mesh / invalid_part / too_large / invalid_blueprint`。
- 语言键（zh_cn/en_us）：`glory_forge.msg.lithographed`、`glory_forge.msg.lithograph_failed`。

## 4. 涉及文件

- 新增：`blueprint/WeaponBlueprint.java`、`weapon/PresetWeapons.java`、`workbench/GloryCommands.java`、`resources/data/glory_forge/glory/samples/starter_sword.json`、`src/test/.../blueprint/WeaponBlueprintTest.java`。
- 修改：`blueprint/BlueprintService.java`（`lithograph_weapon` 分支）、`blueprint/BlueprintEdits.java`（`defaultPorts` 改 public）、`workbench/PaperPlans.java`（public + `LIMIT`/`createPlanItem`/`encode`/`decodePlan`）、`config/data/GloryData.java`（samples）、`config/data/GloryDataReloadListener.java`（`Samples`）、`GloryForge.java`（注册 Samples + 命令监听）、`registry/ModCreativeTabs.java`（样本武器）、`client/ui/ClientWorkbenchUI.java`（拓本按钮/弹窗/顶栏阈值/错误码文案）、`lang/zh_cn.json`、`lang/en_us.json`。

## 5. 测试与构建

- `WeaponBlueprintTest` 4 项：成品数据→蓝图→JSON 往返且端口/链接/fills/mesh 保留、空精修；多形态生成切换动画并可再次驱动 `WeaponFactory.buildBlueprintForms`；非法输入错误码；随包样本资源合法、fills 非空、可结算属性、`PresetWeapons` 可枚举解析。
- 全量单测 **349/349 通过**；jar 重建含 `WeaponBlueprint`/`PresetWeapons`/`GloryCommands` 与样本资源。
- **未做实机冒烟**（需实机验证：`/gloryforge sample glory_forge:starter_sword` → 蓝图桌顶栏「拓本」→ 武器消失、拿到蓝图纸且蓝图库新增 → 用该蓝图纸/蓝图库装配锻造成功；创造页样本武器条目可见）。

## 6. 已知边界

- 使用自定义部件模板（`pt_*`）的武器：武器组件不携带 `partTemplates` 快照，拓本后模板引用可能不在数据包里（端口已按链接补齐、几何与 fills 完整）；若需要完整保留自定义模板定义，需要后续给成品增加 `partTemplates` 组件。
- 拓本蓝图 JSON 字节数上限 500KB（`PaperPlans.LIMIT`），超限拒绝并提示；大型模型需等 M6 的上限/压缩调整。
- 不做「外部其他模组物品」的模型转换（只支持带本模组 `WEAPON_MESHES` 组件的武器）。
- 战利品掉落函数有意不做（由整合包自建掉落）；预设武器属性用 `config/glory_presets.json` 设定，接口见 `docs/62`。
