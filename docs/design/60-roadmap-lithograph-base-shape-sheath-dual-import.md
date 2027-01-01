# 60 功能路线图：武器拓本（橙武→蓝图）、剑胚、改形、刀鞘/双持、外部导入（2027-01-01 规划）

> 状态：**仅规划，未实现**。以后按里程碑逐条落地，每条独立可验收。
> 运行环境前提（用户确认）：**不做独立服务器**，面向单个整合包（单机 / 局域网联机 / 整合包同款环境联机），只需保证多人游戏里渲染与逻辑正常。
> 已定基调："其他按 AI 建议定" → 剑胚 = 自带底料 + 工艺系数 + 潜力上限；改形只在精修页、同拓扑变形、缩小不退料；导入默认"自带贴图 + 材料色调"；拓本不返还武器、不再在锻造时消耗橙武。

---

## 0. 总览与顺序

| 里程碑 | 内容 | 依赖 | 工作量 | 主要实机验证点 |
|---|---|---|---|---|
| **M1 武器拓本 + 橙武/样本** | 战利品橙武（本模组 3D 武器）录入 → 消耗 → 蓝图；内置样本与掉落预设 | 无 | 小~中 | 录入流程、蓝图可用、蓝图体积（**已实现，见 `61-m1-weapon-lithograph.md`**） |
| **M2 剑胚（基底分级）** | 粗胚/良胚/精胚/宝胚：**组装阶段**按会话选择；底料（计料消耗）、工艺系数、预算上限（不写入蓝图）；数值可在 `config/glory_bases.json` 配置 | M1（可选样本作起始形） | 中 | 组装页选择、底料计入所需材料、属性系数、配置文件（**已实现，见 `63-m2-weapon-base.md`**） |
| **M3 改形（成品后形状微调）** | 精修页对部件同拓扑缩放（长/宽/厚 75%~125%）+ 锥度；按体积补料、缩不退料；攻击距离/属性重算 | 无（依赖 M2 基线） | 中 | 几何、结算、编辑页、铭文/宝石不错位（**已实现，见 `64-m3-reshape.md`**） |
| **M4 刀鞘** | `sheath` 槽位 + 标准鞘模板；手持隐藏鞘、未持时挂腰/背（stowed 挂点与姿态）；鞘零攻零耐、轻量化、免重叠/连通/浮空校验 | 公共绘制抽离 | 中 | 校验豁免、手持隐藏、RenderPlayerEvent.Post 身体挂点、多人可见（**已实现，见 `65-m4-sheath.md`**） |
| **M5 双持形态** | 形态内按部件分组（左手组 + 右手组）、各自锚点与握姿偏移；第三人称左手组渲染（不镜像/不占副手物品）；副手空时攻速加成与副手追击 | 公共绘制 | 中 | 校验、攻击距离只取右手组、规则与渲染、编辑器双持弹窗/预览（**已实现，见 `66-m5-m6-dual-wield-and-import.md`**） |
| **M6 外部导入** | `glory_import/` 的 OBJ + 同名 PNG → 逐角 UV / 内嵌贴图 / 外观三策略；动态纹理注册；上限抬高 | M4 公共绘制（可选） | 中~大 | OBJ 解析、数据往返、动态纹理、多人可见、超限提示（**已实现，见 `66-m5-m6-dual-wield-and-import.md`**） |

建议按 **M1 → M2 → M3 → M4 → M5 → M6** 逐条做；M3/M4 可按你的兴趣提前，M6 工程与风险最大放最后。
每个里程碑统一收尾：单测新增 + 全量单测通过 + jar 重建 + 涉及渲染/交互的做实机冒烟（模板 `SmokeRunner_old.java`）。

### 贯穿约束

- 所有新字段一律 **Codec optional + 旧数据缺省兼容**；旧蓝图/旧成品不得失效。
- 严禁 `new Item` 造物品实例；复用原版/现有单例。
- 客户端只做展示，数值与消耗服务端权威（沿用 `NetGuards`、`BlueprintService.applyOp`、`CraftServer` 校验）。
- 蓝图/成品能进 NBT 与物品组件的数据都受包体与 `MAX_EMBED_BYTES` 限制，新功能要给出上限与超限提示。

---

## M1 武器拓本（橙武 → 蓝图）

**目标**：战利品得到的橙武（它是本模组 3D 武器：`ModularWeaponItem` 成品栈，带 `WEAPON_MESHES` / `ASSEMBLY_PROGRESS` / `WEAPON_FORMS`）可以在蓝图绘制台「拓本」：**消耗该武器**，把模型、部件、材料/体积、形态、手锚点/握姿、2D 图标全部写进一张蓝图（并存入蓝图库）；之后只用蓝图锻造，锻造时**不再需要橙武本体**。

### 1.1 转换：`WeaponBlueprint.fromWeaponStack(ItemStack, author)`

- 前置校验：是 `ModItems.MODULAR_WEAPON`，`WEAPON_MESHES` 非空、`ASSEMBLY_PROGRESS.parts()` 非空且 ≤ `MAX_PARTS`，否则拒绝并提示。
- `meshes`：`wm.meshes()`（meshId → JSON 字符串）逐个 `JsonParser` 成 `JsonObject` → `Blueprint.meshes`。
- `parts`：`AssemblyProgress.parts()` 的 `PartState` → `BlueprintPart`：
  - `id/slot/template/mesh/budgetMb/allowFloating/fills/transform/links` 直接取；
  - `ports`：用 `defaultPorts(template, meshSize)` 重生成（成品只存了 `links`，没存端口；不补的话编辑页无法继续连线）；
  - `parent`：v1 置空（树关系可由 `links` 推导；编辑页/装配顺序都走 `SlotRoles.assemblyOrder`，不依赖 parent）。
- `forms`：`WEAPON_FORMS.forms()` → `BlueprintFormRef(formId="form_i", weaponType=wf.weaponType(), switchAnimation=i==0?empty:key)`；i>0 用 `FormAnimSupport` 生成动画（0 帧 = 形态 0 基础变换，末帧 = `wf.partTransforms()`）写进 `Blueprint.animations`，这样 `WeaponFactory.buildBlueprintForms` 的动画取目标变换链路原样成立。
- `manifest`：新蓝图 id（`glory_forge:relic_<n>` 或用户输入名）、`name = stack.getHoverName()`、`author = 玩家名`、`primaryWeaponType = 当前形态 weaponType`、`slotTemplates` 按槽位取各自 `template`、`requiredSlots` 取该类型 `effectiveCoreSlots()`、`parts = partIds`、`iconPng = WEAPON_ICON`、`partTemplates=[]`、格式版本取当前。
- **不继承**：打磨状态、铭文/笔墨、宝石镶嵌、完整度、随机品质——拓本得到的是"空精修"的蓝图（`freshPartStatesForImport(bp)`），属性由 `fills` 重新确定性结算；品质在下次锻造时按正常规则重新生成。原成品的"参考面板"可在 tooltip/蓝图库摘要里以静态文字保留（不参与结算）。
- 转换完走一遍 `BlueprintValidator`；`syncMagicBudgets` 后若非法（预算不足/重叠等）拒绝并提示具体问题码。

### 1.2 交互与端点

- 蓝图绘制台 UI 顶栏加「拓本」按钮（仅主手拿可拓本武器时可用）：点击 → 确认弹窗（列出将被录入的模型面数/材料清单，红字「此武器会被消耗，不返还」）→ 确认。
- 服务端：`BlueprintService` 新 op `lithograph_weapon`（`applyOp` 内部直接读 `player.getMainHandItem()`，客户端不能传物品）：
  - 生存模式 `shrink(1)`（不返还）；创造模式不消耗（方便复制）；
  - 生成 `Blueprint` → `PaperPlans` 抽出 `givePlan(player, bp)` 复用（产出 `WEAPON_BLUEPRINT` + `CUSTOM_DATA.GloryPlan`）并 `BlueprintLibrary.saveToLibrary(bp)`；
  - 同时把该蓝图设为当前台面会话（`be.setSession(...)`），玩家可立即编辑/装配。
- 体积：`PaperPlans.LIMIT` 500KB 与 `applyOp` 60 万字符上限要覆盖橙武网格（`WEAPON_MESHES.MAX_EMBED_BYTES` 256KB 的作品 JSON 约 300~400KB，接近上限）→ 拓本前先估算序列化字节数，超限明确提示（M6 会统一做上限调整与压缩）。

### 1.3 橙武/内置样本（数据驱动）

- 新增 `PresetWeapons`：读 `data/<ns>/glory/samples/<id>.json`（就是蓝图 JSON 或 zip），提供：
  - `build(id)`：用现有结算链（`AssemblyService`/`AttributeResolver`/`WeaponFactory.create`）把样本蓝图变成成品武器物品，可指定预设品质/精修；供创造标签页、命令 `/gloryforge sample <id>`、战利品函数使用；
  - 列表供新建界面「精选样本」选用（= docs/54 的 B 改为"形"，不带数值）。
- 战利品：新增 `glory_forge:preset_weapon` 掉落函数（参数：sample id、可选 quality）。README/`docs` 注明橙武定义方式；**不解析其他模组物品的模型**（见风险）。
- 第一个内置样本就用 `starter_sword` 模板跑通闭环：样本 → 武器物品 → 拓本 → 蓝图 → 再锻造。

### 1.4 测试/验收

- 单测 `WeaponBlueprintTest`：成品栈 → 蓝图 → `BlueprintIO.toJsonString/fromJsonString` 往返；parts/fills/forms/meshes 一致；`freshPartStatesForImport` 后无精修；`BlueprintValidator` 通过。
- 实机：`/gloryforge sample` 给武 → 拓本按钮 → 武器消失、拿到蓝图纸、蓝图库多一条 → 用蓝图装配/锻造成功，原武器数据（模型长度/攻击距离/材料）一致。

---

## M2 剑胚（基底分级）

**目标**：新建蓝图时选「剑胚」（粗胚/良胚/精胚/宝胚……数据驱动，按武器类型），高级胚 = **自带底料（少补料）+ 工艺系数（属性更好）+ 更高预算上限**，形成纵向分级；攻击力仍以材料为主，不和打磨/宝石/铭文叠乘区。

### 2.1 数据：`data/<ns>/glory/weapon_bases/<id>.json`

```json
{
  "displayName": "上等剑胚",
  "tier": 2,
  "weaponType": "glory_forge:sword",
  "efficiency": 1.06,
  "extraBudgetMb": 400,
  "baseFills": [ { "material": "glory_forge:iron", "volumeMb": 600 } ],
  "starterSample": "glory_forge:starter_sword",
  "description": "自带铁底料，留 60% 材料位"
}
```

- 新增 `WeaponBaseDef` record + `GloryData.weaponBases()` + `GloryDataReloadListener` 解析（仿 `WeaponTypeDef`）；提供 4 档剑胚样例（粗胚：无底料/1.00/无额外预算；良胚：1.04/铁 400mb；精胚：1.08/铁 600mb+预算；宝胚：1.12/铁 800mb+更大预算），其余武器类型可先共用一张 `blank`（1.00、无底料）。

### 2.2 规则（`WeaponBaseRules`，纯函数）

- `efficiency` 夹 `[1.0, 1.15]`：只乘**材料派生**的攻击/耐久（及有值的攻速材料项），不乘武器类型加成、宝石、铭文、打磨、品质——避免与现有乘区膨胀。
- `baseFills`：蓝图创建时写入主核心槽部件（或其 `baseFills` 指定槽位）的 `fills` 并计入 `budgetMb` 检查；同时**快照进 manifest**（`base.id/name/efficiency/baseFills/extraBudgetMb`），数据包改版不影响旧蓝图。
- 减料：装配结算时每种材料 `应扣 = max(0, 需求 − baseFills 同材料体积)`。实现为 `MaterialCostRules.waive(cost, baseFills)`，统一接进 `AssemblyService.forge`、`CraftServer` 成本预览、`Session` 缺料弹窗/摘要（客户端用 manifest 快照预估）。
- 换材：只换部件材料，`efficiency` 与底料豁免按蓝图快照不变（换掉底料材料不会让豁免变负，缺省豁免按材料 id 匹配，匹配不到即不减免）。

### 2.3 传递到成品与精修

- 成品需要带着 `efficiency` 走完后续换材/改形/形态切换的重算：新增 DataComponent `WEAPON_BASE`（`{id, efficiency, baseFills}`，`AssemblyProgress` 不动兼容），`WeaponFactory.create` 写入；`WeaponRefineService`/`ReplaceService`/`FormSwitcher` 所有重算材料的入口统一读它传给 `AttributeResolver` 的 `efficiency` 参数；tooltip 显示「剑胚：上等剑胚（工艺 +6%）」。
- 形态平衡：`FormBalance` 的 90% 专精基准按同一 efficiency 结算（同蓝图两侧同系数，天然一致）。

### 2.4 UI

- 新建蓝图弹窗加「剑胚」下拉（按 weaponType 过滤，显示：名称 / 自带底料 / 工艺系数 / 额外预算）；`BlueprintEdits.createStarter(type, base)` 应用底料与预算；起始几何取 `starterSample`（有则用样本部件，无则默认模板）。
- 蓝图编辑顶栏/摘要显示当前剑胚；只能新建时选定（后续升阶留 H）。

### 2.5 测试/验收

- 单测 `WeaponBaseRulesTest`：efficiency 只乘材料项；`waive` 边界（需求 < 底料时只免需求、跨材料不串）；manifest 旧数据无 base 时 = 粗胚 1.0 零底料；创建带底料蓝图预算校验通过。
- 实机：分别用粗胚/宝胚锻同一把剑，对比攻击/耐久与扣料差异；换材后 efficiency 保持；工具提示正常。

---

## M3 改形（成品后形状微调）

**目标**：精修站对成品部件做**同拓扑**微调（不增删顶点/面）：长/宽/厚三轴比例 + 沿主轴的锥度。已镶铭文/宝石按 faceIndex+面内 uv 定位、打磨瑕疵按面索引与种子重算 → **都不错位**。

### 3.1 几何（`MeshOps` 纯函数）

- 复用 `MeshOps.scaleMesh` 思路新增 `MeshOps.reshape(PartMeshData, sx, sy, sz, taper)`：以部件局部原点为中心按轴缩放；`taper ∈ [-0.5, 0.5]`：沿最长轴（或指定轴）线性把垂直于该轴的截面从起端 1.0 缩放到末端 `1+taper`。顶点上限/坐标范围（±16）沿用现有约束。
- 体积比：`newVol / oldVol = MeshOps.volume(newMesh) / MeshOps.volume(oldMesh)`（现成 `MeshOps.volume`）。

### 3.2 结算（服务端 `CraftServer` 新 kind `"reshape"`）

- `CraftPacket.Request` 加 `partId, sx, sy, sz, taper`（optional/兼容构造）；精修页「完成并取走」之前的加工入口里进入，与 `replace` 同样走"预览 → 确认 → apply"。
- apply 步骤：
  1. 校验幅度 `sx/sy/sz ∈ [0.75, 1.25]`、taper ∈ [-0.5, 0.5]、部件存在；
  2. 生成新 mesh，算体积比 `r`；
  3. `fills` 各体积 `round(old × r)`（同步膨胀/收缩，不允许"拉长不涨料"）；若合计超过 `budgetMb` → 拒绝 `OVER_BUDGET`（提示先扩预算/换模板）；
  4. 需补料 = Σ `max(0, newFill − oldFill)` 对应材料；**缩小不退料**（用户已确认）；缺料 → `not_enough_items` 缺料弹窗；创造免料；
  5. 写回部件 mesh（`WorkbenchSession` 蓝图 meshes / 成品 `WEAPON_MESHES` 内嵌 JSON 对应条目）、`fills`、`meshSize`；
  6. 重跑重叠/连通/预算校验（同拓扑只挪位置，几何变了可能新重叠）；
  7. 复用 `WeaponRefineService` 重算链刷新 `WEAPON_STATS`（重量、攻击、攻速）、`WeaponReach`（模型长度变化 → 攻击距离）、耐久上限、`ATTRIBUTE_MODIFIERS`/`TOOL`；不改打磨/铭文/宝石/形态表（形态 targets 是变换，不随顶点缩放；需在 apply 后清理切换中的 pending）。
- 历史与 `PENDING_POLISH` 一样的"下一 tick 重开 View 留在精修页"提示「已改形：长 ×1.08，耗 铁锭 ×3」。

### 3.3 UI（`CraftScreen` 精修页）

- 「加工入口」网格加一格「改形」→ `shapeEditor` 页：左栏 4 条滑条（长/宽/厚/锥度）+ 数值框，中间 3D 预览（客户端本地对新 mesh 做 `BakedPartMesh.bake` 重建，消抖/缓存），右栏预估：模型长度、攻击距离、重量、攻击、攻速 前后值与差值（复用 `previewWeaponDiff` / `WeaponStats` 估算）；底部「确认改形」列出补料清单（不足禁用/点击弹缺料）。
- 蓝图编辑页：已支持顶点编辑/网格操作；参数化重开（记住 `PartShapeParams` 重建同形状）列为 M3 可选项，不阻塞。

### 3.4 测试/验收

- 单测 `ReshapeTest`：reshape 体积比与 fills 缩放一致；缩放/锥度不改面索引与顶点数；越界被拒；补料只取正值；预算不足拒绝。
- 实机：改长后攻击距离与模型长度同步变；镶嵌的铭文/宝石位置仍贴面；重量/攻速变化正确；缺料弹窗。

---

## 公共底座 A：显示层抽象（M4/M5 前置）

`WeaponBlueprintRenderer.renderByItem` 目前把"解析 `WEAPON_MESHES` → 缓存 `BakedPartMesh` → 按 `PartState` 变换绘制 → 贴花层"全绑在物品上下文里。抽成：

- `WeaponModelDrawer.draw(poseStack, bufferSource, WeaponRenderData data, RenderView view, int packedLight, int packedOverlay)`：
  - `data`：`parts`、`meshes`（缓存 key 升为 stack+meshId 或内容 hash）、`materialLooks`、`anchorInv`、`uniformScale`；
  - `view`：要画的部件过滤（全部 / 排除 `sheath` / 仅 `sheath` 等）、变换覆盖、锚点、镜像/翻转参数。
- `renderByItem` 改成调用它；M4/M5 的挂钩复用同一函数与缓存。单元验证：现有物品/手持/图标渲染不变（实机对照）。

---

## M4 刀鞘（`sheath` 部件 + 入鞘腰间渲染）

**目标**：一把武器可以带刀鞘/剑鞘：编辑器正常建模一个 `sheath` 部件；手持时刀出鞘；武器收在快捷栏里（未持用）时，玩家腰间/背后挂着带鞘的整把武器。

### 4.1 数据与规则

- 槽位 `sheath`（`isValidSlot` 本就是正则放行）：新增 `standard_sheath` 部件模板（`part_templates/standard_sheath.json`，默认可放空/细长几何；几何照旧由样本或编辑器画）。
- `SlotRoles`：新增 `SHEATH = Role(0, 0, 1.0, 0)`（攻击/耐久系数 0，无固定攻速）；`roleFor("sheath")` 返回它；子部件沿链继承到 0；`hasSlotRole("sheath")=true`。
- 重量：`sheath` 槽部件重量按 `Rules.sheathWeightFactor`（默认 0.35，TOML `[craft]` 或 `[polish]` 邻位）计，避免外观件拖垮攻速。
- 校验：`OverlapValidator`/`ConnectivityValidator`/`PartProblemAnalyzer`/`FloatingCheck` 对 `slot=="sheath"` 的部件**不检查重叠与必须连通**（鞘本来就是套在刃外的独立件）；其余校验照旧。鞘不参与核心槽冲突、必需槽、形态槽位过滤与属性统计。
- `BlueprintManifest` 加 optional `stowed`：`{anchor:"waist_left"|"waist_right"|"back", transform:TransformData}`（缺省 null = 不显示入鞘态，旧蓝图不变）。transform 是"武器空间 → 身体挂点"的相对姿态，编辑器里用滑条/数值调，安排刀刃正好插进鞘里。
- `AssemblyService`：鞘的正常扣料、`fills` 体积照常（属性系数 0 所以不影响面板强度）；不缺料校验豁免。

### 4.2 渲染

- **手持/第一人称/GUI**：默认隐藏 `sheath` 部件（`weapon_type` 的属性与 tooltip 不变）；GUI 图标可画全部（入鞘外观，由 `RenderView` 区分）。形态可选字段 `sheathInOffhand`（拿鞘在手，v2 再做，先预留）。
- **入鞘态**：客户端 `RenderPlayerEvent.Post`（自己第三人称 + 其他玩家都触发）：
  - 触发条件：玩家主手不是该武器；扫描快捷栏/背包找到带 `stowed` 且含 `sheath` 部件的 `MODULAR_WEAPON`（优先主手→副手→快捷栏→背包，取第一把）；主手拿着别的同款则不挂（避免重复）。
  - 挂点矩阵：参考原版披风/鞘翅层写法，取 `event.getRenderer().getModel().body` 的位移与旋转平移到腰/背，再乘 `stowed.transform`；`uniformScale` 用该武器自身基准；调用 `WeaponModelDrawer.draw`（含所有部件或"鞘+柄"两组）。
  - 第一人称看不到腰间，无需处理；水下/鞘翅/潜行时照常挂，不另做状态机。
- 配置 `[render] sheathOnBody=true` 可关。

### 4.3 编辑器 UI

- 部件槽位下拉自动出现 `sheath`（可选槽，不占必需槽）；新增「入鞘展示」小面板（挂点下拉 + 姿态数值/滑条 + 预览开关「手持 / 入鞘」）。
- 3D 预览「入鞘」模式：按 `stowed` 姿态把整把（含鞘）以身体抽象锚点摆出来看效果（不画玩家模型也能对位）。

### 4.4 测试/验收

- 单测：`SlotRoles` 鞘部件零攻零耐；`BlueprintManifest.stowed` codec 往返与缺省；含鞘蓝图校验无 FLoating/Overlap 误报；重量系数生效。
- 实机（必须）：多人（局域网）第三人称看到彼此腰间挂鞘；手持时鞘隐藏；空手/切换快捷栏时出现与消失无闪烁；背盾/披风时遮挡可接受。

---

## M5 双持形态（把主形态拆成主手/副手两把，不占副手物品）

**目标**：蓝图的一个形态（或主形态）可标为「双持」：双持形态下部件按「右手组 / 左手组」拆开——主手渲染主手组，左手渲染左手组，两组**各有自己的锚点部件与手持姿态**，外观是两把可以形状/长短/样式都不同的武器（直接从主形态拆出来）；**不做镜像复制**，不需要副手物品，副手为空时生效。

### 5.1 数据

- `BlueprintFormRef` 加 optional `dual`（缺省 null = 单持），同步进 `WeaponForm`/`WeaponForms`：
  - `dual: { offhandParts: [partId...]（左手渲染的部件）, offhandAnchorPartId: 左手锚点部件（必须属于 offhandParts）, offhandPoseOffset: TransformData }`；
  - 右手组 = 其余部件；右手锚点/姿态沿用蓝图已有的 `handAnchorPartId` + `handPoseOffset`（与单持同一套，不另加字段）；
  - `offhandPoseOffset` 语义与 `handPoseOffset` 完全一致（左手握点相对左手锚点部件的局部平移+旋转），编辑器可调，使左手怎么握、朝哪都对准；
  - 形态切换动画照旧驱动 `partTransforms`，切换完成后才进入分组渲染（见 5.3）。
- 约束：`offhandParts` 非空且是真子集（否则没有右手组）；`offhandAnchorPartId ∈ offhandParts`；旧形态/旧组件缺省 → 单持兼容。

### 5.2 规则

- 生效条件：主手持有本武器 + 当前形态 `dual != null` + 副手为空；否则按单持渲染且不给加成。tooltip 当前形态行追加「· 双持（副手空时生效）」。
- 攻击距离：双持形态只按右手组模型长度计算（副手组不改变攻击距离）；`WeaponReach` 按 `offhandParts` 过滤后的部件集合算。材质/重量/耐久等属性仍按全部部件结算（拆的是渲染与持握，不是把属性拆成两套）。
- 攻速/伤害：`FormRules` 新参数 `dualSpeedBonus=0.20`、`dualSecondStrike=0.35`（TOML `[form]` 可调）；主手命中后若条件成立且目标仍存活 → 追加一次 `攻击×0.35` 的副手打击（同伤害源同攻击者、不触发击退/横扫、不再连锁追加、4 tick 内部冷却）。非主形态仍受 90% 专精上限；双持允许作为主形态（形态 0）或非主形态。

### 5.3 渲染

- 公共绘制 `WeaponModelDrawer.draw(..., RenderView)` 增加：`RenderView.partFilter`（按 partId 子集绘制）、`anchorPartId`、`poseOffset`（原实现写死主锚点）；每组的缩放基准用该组自身基础变换（同主形态现有算法）。
- 主手（`WeaponBlueprintRenderer`）：当前形态双持且副手空时只画右手组（过滤 `offhandParts`），用右手锚点/姿态；非双持形态照旧画全部部件。
- 第三人称左手（自己 + 其他玩家）：`RenderPlayerEvent.Post` 中若主手武器处于双持生效状态，用左手组 + `offhandAnchorPartId` + `offhandPoseOffset` 对齐到 `leftArm` 绘制。**左手就是蓝图里拆出来的另一把，不画镜像/复制体。**
- 第一人称：`RenderHandEvent` 主手事件里右手只画右手组（原路径过滤即可）；左手组用复刻的原版左手常量变换画在左手位置。先做第三人称，第一人称对照原版左手持握实机调姿后再定是否保留。
- 不生效/不拆分的上下文：副手有物品（原版正常画副手物品）、该武器本身在副手、展示框、GUI/物品图标（只画整把主形态）；这些上下文统一按单持整把 + 主锚点渲染，避免双锚点。
- 形态切换：动画进行中维持插值，待 `currentIndex` 稳定进入双持形态再分组；切出双持立即恢复整把，避免半把/残影。

### 5.4 编辑器 UI

- 形态页每形态加「双持」开关；开启后出现：
  - 部件列表逐行「右手 / 左手」切换（写 `offhandParts`）；
  - 「左手锚点」下拉（仅在左手组内选）+ 左手握姿平移/旋转（滑条或数值）+「以此为准」按钮；
  - 3D 预览：双持形态下同时显示右手组（右锚点）与左手组（左锚点+左手姿态），左手组可单独拖动调位、滚轮缩放；切形态看拆分动画。
- 校验：左手锚点不在左手组 / 左手组为空或占满全部部件 / 部件不存在 → 前端禁用并提示，服务端 apply 与 `BlueprintValidator` 同样拒绝（新错误码 `INVALID_DUAL`）。

### 5.5 测试/验收

- 单测：`BlueprintFormRef.dual` codec 往返与旧数据缺省 null；`offhandParts`/锚点校验拒绝非法组合；`WeaponReach` 双持只取右手组；`FormRules` 双持攻速/封顶；副手非空或非双持形态时规则关闭；`WeaponFactory` 透传 `dual`。
- 实机（必须，多人）：左手拿的是蓝图里另一把样式的剑（不是复制或镜像）；左右手握住位置/朝向各自可调且互不影响；副手放盾时左手剑消失并回单持；攻击距离只随右手组变化；切换形态无残留、无闪烁。

---

## M6 外部导入（OBJ/PNG → 部件）

**目标**：玩家用 Blender 等建模软件导出 `.obj` + `.png`，放进游戏目录 `glory_import/`，在蓝图编辑器的网格页一键导入为部件网格；贴图随蓝图/成品数据走，整合包多人环境里所有人都能看到。

### 6.1 导入入口与解析

- 入口：编辑页网格区「导入模型」按钮 → 弹出 `glory_import/` 文件列表（`刷新` 重新扫描；不做原生文件对话框，跨平台稳）；选 `.obj`，同目录同名 `.png` 自动当作贴图；可再选缩放目标长度（默认 0.6m）。
- `ObjImporter`（纯 Java，服务端也跑一遍做校验）：
  - 解析 `v` / `vt` / `f`（支持 `v`、`v/vt`、`v//vn`、`v/vt/vn`；N 边形扇形三角化）；`g`/`o` → 材质组名（缺省 `body`）；忽略 `vn`/`mtllib`。
  - 焊接：位置+uv 相同的顶点合并；去退化面；面数/顶点数上限检查（见 6.4）。
  - 归一：缩放使最长 AABB 边 = 目标长度，包围盒中心移到原点；按坐标范围再夹一次。
  - 绕序：按有向体积/质心判内外，整体翻转使面朝外。
  - 产出 `PartMeshData`：有 `vt` → 逐角 UV；无 `vt` → 沿用现有按面图集格（材料染色）。

### 6.2 数据扩展：逐角 UV + 内嵌贴图 + 外观策略

- **逐角 UV**：`PartMeshData.MeshFace` 增 optional `List<float[]> cornerUvs`（null = 现有 `uvFace→rect` 材质染色模式）。`MeshJson` 读写 `face.uv`（每角 `[u,v]` 数组）；`BakedPartMesh`/`PartMeshRenderer`/`WeaponBlueprintRenderer`/`PartSceneObject`/`CraftScreen` 绘制时优先用逐角 UV。旧 JSON 不写该字段，全部走原路径。
- **内嵌贴图**：mesh JSON 根新增 optional `textures: { name: "<base64 png>" }`；`materials.groups.<g>` 增 optional `texture: "name"`、`tintFromMaterial: bool`。
  - 三种外观（按材质组设置，编辑器材质组面板下拉「外观：材料 / 自带贴图+材质色 / 仅自带贴图」；导入有 PNG 时默认**自带贴图+材质色**）：
    1. 材料（现状）：图集按材料取贴图；
    2. 自带贴图+材料色调：纹理用内嵌 PNG，材质 tint 做乘色——保留美术同时换材仍有变化；
    3. 仅自带贴图：外观锁定，换材只改数值。
  - 传递：`WeaponMeshes` 目前只带 `meshes`（JSON 字符串），内嵌贴图随 mesh JSON 天然进入 `WEAPON_MESHES` 与蓝图，**不需要额外同步通道**。
- **客户端动态纹理** `ImportedTextures`：
  - `resolve(byte[] png)` → sha1 → `ResourceLocation("glory_forge", "dynamic/" + hash)`；未注册时 `NativeImage.read` + `DynamicTexture` 在渲染线程注册进 `TextureManager`；进程内静态缓存；`PartMaterialResolver.forItem` 对带内嵌贴图的组返回该 `ResourceLocation`（并保留 tint）。
  - 资源重载后若被注销，按需重注册（渲染前检查 `textureManager.getTexture(loc)`）。
- 限制：单张 PNG ≤ 64KB 且 ≤ 256×256（客户端导入时用 `ImageIO` 缩放/量化到限内）；单蓝图/单武器内嵌总字节受 `WEAPON_MESHES.MAX_EMBED_BYTES` 约束。

### 6.3 上限与体积

- `PartMeshData.MAX_VERTICES 512 → 2048`、`MAX_FACES 1024 → 2048`（实测内存/烘焙耗时；超标导入直接提示减面或缩放）。
- `WeaponMeshes.MAX_EMBED_BYTES 256KB → 512KB`；`BlueprintService.applyOp` JSON 上限同步放宽并给出超限的明确报错（不静默失败）；`PaperPlans.LIMIT` 同步评估。
- 网格 JSON 序列化小数位统一 4 位（`PartMeshData.round4`），减少体积。

### 6.4 测试/验收

- 单测 `ObjImporterTest`：三角/四边/多边形、分组、焊接、归一尺寸与体积、绕序翻转、无 vt 回退、超大面数拒绝；`MeshJson` 逐角 UV + textures 往返；外观枚举缺省=材料。
- 实机（必须）：Blender 导出一个带贴图小模型 → 导入 → 编辑页/锻造后手持渲染正确；换材外观按所选策略变化；多人（局域网）另一客户端能看到同样模型与贴图；动态纹理不泄漏（反复导入/切资源包）。

---

## 7. 风险与待确认

1. **橙武来源**：M1 只支持"本模组组件字段里的 3D 武器"（`WEAPON_MESHES` 网格 + `ASSEMBLY_PROGRESS` 部件），即模组自身的预设橙武/样本；若你设想的橙武是**别的模组**的 3D 物品，需要另行按其格式做转换（GeckoLib/原版 JSON/其它格式），不在本计划内。
2. **数据体积**：NBT/物品组件同步与自定义包上限是外部导入与大型橙武的主要瓶颈；M6 先测量再用上限兜底，必要时网格 JSON 用短键/压缩。
3. **改形与贴花**：只做同拓扑变形（缩放/锥度），不做增删面；这样铭文/宝石/打磨光点不错位。若玩家想要"删/加面"仍回编辑页。
4. **双持数值**：`dualSecondStrike=0.35`、`dualSpeedBonus=0.20` 是初值，需实机打怪体感后调；副手空才生效这一条同时约束了强度与视觉一致性。
5. **刀鞘豁免**：鞘部件豁免重叠/连通是为"套在刃外"服务；鞘属性为 0 且重量打折，没有堆件收益，但需确认编辑器内不会被用来夹带其它几何（可限制 `sheath` 槽仅 1 个部件 + 体积上限）。
6. **第一人称双持/腰间鞘**：第一人称双持靠复刻原版左手常量变换，易穿模；先交付第三人称，第一人称实机调后再定是否保留。
7. **旧内容清理**：旧迷宫/旧打磨/旧换材残留与 `Rules.extra` 占位、打磨工具/抛光粉/笔墨无合成配方，可另开一条小任务收尾（未含在本路线图里程碑内）。
