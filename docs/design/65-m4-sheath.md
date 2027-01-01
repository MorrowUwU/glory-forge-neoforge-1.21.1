# 65 M4 刀鞘（sheath 部件 + 入鞘腰间/背后渲染）（2027-01-01）

> `docs/60` 路线图 M4 已实现；同时完成 M4/M5 前置「显示层抽离」的最小版本（共享网格缓存与部件绘制函数）。

## 1. 槽位与规则

- **槽位 `sheath`**：`SlotRoles.SHEATH = Role(0, 0, 1.0, 0)`（攻击/耐久/固定攻速全 0），`roleFor("sheath")`、`hasSlotRole("sheath")=true`；鞘的子部件沿连接链继承同样为 0（`resolve` 中祖先为 SHEATH 时不再折减）。
- **标准鞘模板**：`data/glory_forge/glory/part_templates/standard_sheath.json`（slot `sheath`，预算 288/432，默认方块 0.10×0.85×0.06，端口 top/bottom，材料标签 wood/metal，无模板属性加成）。
- **重量**：`Rules.sheathWeightFactor`（`config/glory_craft.json`，默认 0.35；旧配置缺字段时回填），只乘鞘部件自身材料重量。属性结算中鞘部件：材料属性不并入（`computeBasis` / `resolvePartBaseInternal` 跳过）、模板加成/宝石加成不计、鞘材料体积也不计入整把武器的材料体积曲线（`weaponVolumeByMaterial` 排除鞘），因此加鞘不改变主体攻击/耐久，只按 0.35 计重。
- **校验豁免**（鞘本身是套在刃外的独立外观件）：
  - `ConnectivityValidator`、`PartProblemAnalyzer.componentsOfRequired`：不要求连通、不标 DISCONNECTED；
  - `FloatingCheck`：不判物理浮空；
  - `OverlapValidator.findTooMuchOverlap`、`PartProblemAnalyzer` 重叠：鞘与任何部件的重叠都不报；
  - `WeaponReach`：攻击距离/锚点解析忽略鞘部件（`resolveAnchorId` 不会选鞘）。
- **槽位列表**：不加入 `WeaponTypeDef.effectiveSlots()`（避免形态专精基准/起始模板受鞘影响），而是在 `BlueprintEdits.createEmpty` 的 `slotTemplates`、`setPrimaryWeaponType` 的允许槽位、客户端快捷槽位/槽位条/新建部件槽位列表末尾追加 `sheath`；`createStarter` 默认部件不会自动选鞘。

## 2. 入鞘展示数据（`stowed`）

- 新记录 `BlueprintStowed(anchor, transform)`：`anchor ∈ {waist_left, waist_right, back}`（未知回落左腰），`transform` 为武器空间→身体挂点的相对姿态（`TransformData`，缺省 IDENTITY）。
- `BlueprintManifest` 新增 optional `stowed`（Codec `stowed` 可选；旧 JSON 无该字段解析为空，所有从旧清单重建的路径保留 `m.stowed()`；兼容 10/11 参构造器）。
- `BlueprintEdits.withStowed(bp, stowed|null)`；服务端 op `set_stowed`（`anchor` 为空/`none` 清除；校验挂点与位置范围 ±4）。
- 成品：`WeaponFactory.create` 把 `manifest.stowed` 写入组件 `WEAPON_STOWED`；拓本 `WeaponBlueprint.fromWeaponStack/fromWeaponData` 读回 `WEAPON_STOWED` 重新写进蓝图 manifest。

## 3. 渲染

- **公共底座（最小抽离）**：`WeaponBlueprintRenderer` 的网格缓存改为静态（`meshCache`/`cachedMesh`），新增 `static drawParts(...)` 供手持/GUI 与入鞘渲染共用（含贴图、贴纸、宝石、铭文、光泽层）。
- **手持隐藏鞘**：`renderByItem` 中非 `GUI` 上下文过滤掉 `sheath` 部件（刀出鞘），GUI 图标保留鞘显示全貌；包围盒/缩放按实际绘制部件计算，无鞘时完全等价于原逻辑。
- **入鞘态**：`StowedWeaponRenderer`（`RenderPlayerEvent.Post`，`Dist.CLIENT`）：
  - 开关 `GloryConfig.SHEATH_ON_BODY`（`[render] sheathOnBody`，默认 true）；
  - 选武器：主手是「带 `WEAPON_STOWED` 且含 `sheath` 部件」的成品武器时不挂（正持在手上）；否则按副手 → 物品栏/快捷栏顺序取第一把满足条件的成品武器；
  - 姿态链（复刻 `LivingEntityRenderer.render` 前缀）：`scale(player.getScale()) → RotY(180 - bodyYaw) → scale(-1,-1,1) → translate(0,-1.501,0) → model.body.translateAndRotate`，进入人体模型局部空间（+Y 向下、-Z 向前、+X 玩家左侧，1 单位 = 1 格）；
  - 挂点偏移：左腰 `(0.30, 0.62, 0.04)` / 右腰 `(-0.30, 0.62, 0.04)` / 背后 `(0.0, 0.42, 0.22)`；
  - `WeaponBlueprintRenderer.renderStowed`：以包围盒中心为锚点把整把武器归一到 1.05 高度，基准「武器 +Y 向上 → 身体模型 +Y 向下」绕 Z 转 180°，再叠 `stowed.transform`；绘制全部部件（含鞘）。

## 4. 编辑器 UI

- 槽位下拉/槽位条/快捷槽位自动出现「刀鞘」（`slotLabel("sheath")="刀鞘"`）。
- 「形态/手持」页新增「入鞘展示」面板：挂点下拉（不入鞘/左腰/右腰/背后）+ 位置/旋转 6 个数值框 + 「应用入鞘姿态」「清除入鞘」；改动走 `set_stowed` 并随蓝图同步。
- **入鞘 3D 预览模式**（已实现）：形态/手持页「入鞘展示」下新增复选按钮「预览入鞘状态」。开启后在 3D 场景里按 `stowed` 挂点/姿态把整把武器（含鞘）挂到**抽象人形参考**（半透明躯干+腿部方块，颈→躯干→腿，1 单位=1 格）上；视角自动取景到整个人形；姿态公式与游戏内 `renderStowed` 相同（武器 +Y 向上 → 身体模型 +Y 向下绕 Z 180°，绕 X 翻转 Y 映射到世界坐标，颈部基准点抬高 1.55 格）；修改挂点/姿态数值后场景即时刷新；关闭预览恢复蓝图装配坐标并移除参考方块。预览期间编辑手柄/拖动仍针对原始蓝图坐标（建议仅观察，不做顶点编辑）。

## 4.5 刀鞘连通桥接与失败提示修复（按玩家反馈，docs/65 修订）

- **问题**：玩家在绘制台先建了刀鞘，再把剑刃与握柄都连到刀鞘上（刃/握柄之间没有直接连接）；刀刃与握柄只通过刀鞘相连。原先刀鞘被排除在连通/接触图之外 → `AssemblyService.forge` 校验 `DISCONNECTED` 失败；`fail()` 只播失败音效并把错误写到工作台底部状态栏，而 `CraftScreen` 锤击叠层遮住了状态栏 → 表现为「只有音效、没有报错、无法组装」。
- **修复**：
  1. 刀鞘作为**连通/接触桥梁**：`ConnectivityValidator`、`FloatingCheck`、`PartProblemAnalyzer.componentsOfRequired` 将非魔法刀鞘节点纳入图（可传递连通与物理接触），但刀鞘自身仍不要求被连通、从不判浮空/DISCONNECTED；重叠仍豁免。
  2. **失败提示可见**：`ClientWorkbenchUI.Session.showNotice` 收到任意 error 通知时，若当前叠着 `CraftScreen` 先 `popGuiLayer()` 关闭叠层，让工作台底部状态栏的错误原因（含具体校验明细）直接可见。
  3. `CraftServer.start` 的 forge/精修就绪守卫不再静默 return，改为 `result("请先选择部件或检查主手武器")`。
  4. 语言文件补 `glory_forge.msg.missing_material`（中/英）。
- **实机复现与验证**：以真实客户端冒烟扫描玩家存档中的工作台会话（含该图纸：刀鞘 1291mb 橡木、刃 602mb、握柄 288mb，刃/握柄只连刀鞘）——修复前 `forge` 校验 `ok=false errors=[DISCONNECTED]` 且界面停在工艺层；修复后同图纸完整跑通：请求组装 → 锤击试炼 → 结算成功「锻造成型 · 品质 …」。冒烟后已删除临时驱动、还原 `build.gradle`/`GloryForgeClient.java`/`run/options.txt`、清理测试世界与冒烟蓝图、`prepareClientRun` 确认无 quickPlay 残留；`SheathTest` 新增「刀鞘作桥接连通/接触、无鞘仍报断连浮空」1 项。

## 5. 测试与验收

- 新增 `SheathTest` 6 项（含桥接）：槽位角色 0/0/无固定攻速与鞘子件继承；加鞘不加攻击/耐久、重量 = 主体 + 鞘×0.35；鞘/刃完全重叠且无连接时连通/浮空/重叠/装配校验/问题分析全部放行；鞘不影响攻击距离与锚点选择；`BlueprintStowed` codec/manifest 往返与旧 JSON 兼容、`createEmpty` 槽位模板含 sheath 且非必需槽、`withStowed` 设置/清除/其它编辑保留。
- 全量单测 **374/374 通过**；jar 15:52 重建（含 `BlueprintStowed`、`StowedWeaponRenderer`、`standard_sheath.json`；已清除冒烟驱动）。
- 已实机验证（单人集成服真实客户端）：含刀鞘图纸的完整锻造流程（载入→填料→组装→锤击→锻造成型）通过；编辑器入鞘预览为同一轮新增，建议实机目检外观位置。
- 未实机验证项（需第三人称）：腰间/背后刀鞘位置与朝向观感、坐下/潜行/攀爬时跟随身体、手持时鞘隐藏、GUI 图标含鞘、多人互相可见、`[render] sheathOnBody=false` 关闭。
