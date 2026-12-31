# 54. 装备编辑器改进待办清单（先记录，后续逐条实现）

> 来源：对照《全职高手》原著「装备编辑器」设定（第 529/530/1089 章等：工具人人有、图纸/模板是核心资产、有模板复制成型 vs 无模板打磨面板手作、稀有材料只撑关键部件且越复杂越依赖、形态独立不叠加、55 级起每形态打一种低阶技能、图纸可复写、名字系统生成；原著无编辑器等级/属性点）与 2026-12-30 讨论、玩家补充。
> 状态：**A 已实现（2026-12-30）**；**C、D 已实现（2026-12-31，`docs/56`）**；**E、F、G 已实现（2026-12-31，`docs/57`）**；B 暂缓；H、I 仍为远期。

优先级建议（实现顺序，可按玩家意愿调整）：**A 打磨改版 → B 基础载体 → C 模板复制 → D 形态计成本 → E 复杂度×材料品级 → F 图纸署名/展示/自动名（纸本流程已有） → G 装配流程图 → H/I 远期**。

---

## A. 打磨系统改版（玩家点名，优先）

### A1 规则：打磨无次数限制，每次打磨选一个方向提升（参考 Tetra 打磨）

**现状**
- `PartState.polish` 存单个 `PolishRecord(qualityTier, quality, elapsedMs, gridSeed)`；`PolishService.requestStart` 遇到 `part.polished()` 永久拒绝，一个部件只有一次打磨（`PolishRecord`/`PolishQuality`/`PolishGrid`/`PolishService`）。
- 九宫格 1→9 点击计时：`elapsedMs ≤ fullThreshold` 优（×1.0）/ ≤ good 良（×0.7）/ 其余差（×0.4）。
- `PartState.powerOf()` 使用打磨品质乘数：完整度^exp × (1 + 打磨品质 × 0.25)；`AttributeResolver` 用 `part.power()`；换材 `CraftServer.apply replace` 清空打磨（保持）。

**目标**
- 打磨可重复（无次数限制），每次打磨 = 一次小游戏结算 + **玩家选择一个提升方向**；
- 方向对应现有属性管线：如 锋锐→攻击、轻量化→重量/攻速、致密→耐久、匀质→完整度（具体方向表待定）；
- 收益递减/软上限：同方向叠加越多单次收益越低或上限封顶，避免无限打磨无限变强；可设总体上限或每方向独立上限；
- 失败/失误只影响本次收益（或扣完整度），不再锁死打磨槽；
- `PartState.polish` 需改为「多方向累积 + 历史记录」结构（Codec 兼容旧存档：旧 `PolishRecord` 迁移为首条方向记录）；`Finish`/预览/换材 diff/精修页属性显示同步。

**待定**
- 每次打磨是否消耗材料/工具（砂纸/磨石/现有材料？创造模式免料规则沿用）；是否仍保留优/良/差品质档；
- 每次打磨次数是否计入复杂度/时间成本；是否允许对已打磨部件继续打磨不同方向；
- 与「打磨品质」旧字段的迁移映射。

**涉及**：`polish/PolishRecord`、`PolishQuality`、`PolishService`、`PartState`、`craft/Trial`、`CraftScreen`（打磨页）、`AttributeResolver` / 文本与 tooltip、单测（`CraftTrialTest`、打磨相关）。

### A2 打磨演绎：瑕疵生成与消除（不改部件原几何）+ 工序语言

**玩家约束（2026-12-30 定）**：打磨**不得改变玩家原本设计的部件几何**；改为部件表面自动生成不规则小突起「瑕疵」，打磨的过程就是把这些瑕疵消除掉，露出原本的设计。

**规则草案**
- 部件成型后（锻造 / 换材 / 模板复制 / 载体导入）按确定性种子生成瑕疵集：`seed + count + cleared`（不写入部件几何，只是叠加渲染层），数量与强度可随复杂度 / 材料粗糙度 / 模板 / 品质波动；
- 瑕疵表现：贴面小凸块 / 尖刺 / 毛刺（三角锥、低多边形，法线朝外，颜色取材质色略亮或略暗，可略随机位移与大小），挂在 `PartMeshRenderer` 分层渲染（参考 `gemLayer` / `runeLayer` 贴面做法），预览/打磨页可见；
- 每次打磨开一局：九宫格每格对应一处/一组瑕疵，按工序顺序点击 = 打磨消除该处；一局清除全部瑕疵 → 部件进入「抛光」状态（可触发 A3 光泽）；未清完按消除比例给本次品质系数，下次可继续磨；
- 九宫格工序名保留（粗磨 → 琢孔 → 拉线 → 整平 → 抛光），只做步骤文案/视觉标签；**删除**此前「边缘收缩 / 孔洞出现 / 顶点微扰」方案；
- 与 A1「无次数限制」对齐：瑕疵初始生成一次、逐局减少直到清空；清空后继续打磨不新增几何瑕疵，只给方向收益（抛光维护，小加成或仅转移方向）。

**待定**：每部件瑕疵数上限与和复杂度的关系；是否允许某类材料（如宝石/魔法件）不出瑕疵；被清空后再次打磨是否产出少量「新磨痕」（倾向不做，避免惩罚重复打磨）。

### A3 抛光光泽 / PBR 可行性

**结论：真 PBR 不做；可做轻量「伪光泽」。**
- 现状渲染走原版 `RenderType`（`entityCutoutNoCull` / `entityTranslucent` / `eyes`），无自定义 shader；原版无粗糙度/金属度通道，真 PBR 需依赖光影（Iris/OptiFine）且对实体 BER 支持不稳，兼容风险高。
- 替代方案（按成本）：
  1. **轻量（推荐先做）**：抛光后部件叠加一层微亮半透明高光层（静态或缓慢脉动，参考铭文发光层写法），或对已抛光部件启用原版附魔光泽式扫光（`PartMeshRenderer` 已有 `getFoilBufferDirect` 用法）；强度进 TOML 可关。
  2. **中量**：逐帧按 视线·法线 算的 additive 镜面高光层（`eyes` + `entityTranslucent` 组合，同 `runeLayer` 三遍思路），光泽强度随打磨等级/方向提高；需每帧动态顶点（缓存 + 仅精修/手持可见时启用），性能需实测。
  3. **不做**：PBR 贴图组（albedo/normal/roughness/metal）与光影联动。

---

## B. 新建蓝图的「基础载体」

**现状**：`BlueprintEdits.createStarter(type)` 直接生成全部核心槽部件与材料占位；蓝图只有部件几何，没有载体概念。

**目标**（玩家 + AI 讨论稿）
- 新建蓝图时多一步「基础载体」选择：**原版武器**（铁剑、木棍、弓等，复用原版单例物品，严禁 `new Item`）或 **空载体**；
- 载体自带初始属性（按原版物品：攻击/耐久/材料等），并**占用可塑性预算**：载体越强、自带材料越多，留给后期稀有材料/铭文/宝石的空间越少；
- 载体影响槽位初始形状：例如铁剑载体 → `blade` 槽自带一个基础刃形（可直接用、可改、可替换）；空载体 → 空白，完全自画；
- 两条路线：普通铁剑起步 → 慢慢养成为银武（低起点高潜力）；高级载体 → 高起点低潜力；与原著「用普通材料起步逐步加料」逻辑一致。

**待定**
- 载体定义表（新建 datapack `carriers/` 或 TOML）：物品→初始部件/槽位、初始形状（引用哪个 mesh/几何生成规则）、材料与体积、初始属性、占用预算比例；
- 载体是否需额外消耗对应物品（组装时扣载体物品，还是载体的材料体积并入现有材料消耗）；
- 换材能否把载体材料换掉（换掉=回到空载体还是保留形状）；载体是否计入复杂度/锤数；
- `BlueprintManifest` 新增可选 `carrier` 字段（缺省=空载体，旧蓝图兼容）；新建流程 UI 与 `createStarter` 改造；图标/预览/`WeaponFactory` 初始属性合成。

**涉及**：`blueprint/BlueprintManifest`、`BlueprintEdits.createStarter`、新载体数据类与加载、`ClientWorkbenchUI` 新建蓝图流程、`BlueprintValidator`、`AssemblyService`、`WeaponFactory`、测试（载体缺省兼容）。

---

## C. 部件模板与模板复制（原著「模板复制成型」）

> **已实现（2026-12-31）**：实现细节与测试见 `56-part-templates-and-form-cost.md`；模板随蓝图 manifest 保存（蓝图级模板库），核心槽模板不可复制，复制品材料在锻造结算时按整武器同材料合计扣料。

**现状**：部件树每个子部件都需独立建模；`part_templates` 是数据包系统模板，无玩家自建模板、无「复制实例」功能。

**目标**（玩家 + AI 讨论稿）
- 选中已完成部件/子部件 →「设为模板」（保存几何、材料、槽位、锚点、变换基准）；
- 对模板「复制」：在材料槽投入对应体积材料（沿用 `MaterialCostRules` / 整把武器同材料合计），生成**几何相同、材料相同**的新部件实例；支持**批量 N 个**（缺料时复用 `openShortageDialog` 缺料弹窗）；
- 复制品：打磨 / 铭文 / 宝石槽位为空，需单独精修——「复制省的是建模，不省的是后续精修」，保留资源决策；
- 与 B 载体初始形状、A 打磨方向兼容；蓝图级模板库可合并为同一能力（部件库跨蓝图复用，解决每张蓝图重画剑刃）。

**待定**
- 模板存放：随蓝图保存 / 蓝图库独立部件库 / 两者皆可；模板是否绑定槽位（伞面子部件复制到多槽位）；
- 复制是否计入复杂度与锤数（复制 N 个相同子部件 → 复杂度/锤数应随之上升，参考 `Complexity` 的 `parts` 与顶点面数）；
- 模板几何是否可编辑（编辑模板 vs 只读快照）；批量上限与创造模式免料。

**涉及**：`part/PartState` / `PartLink`、`blueprint/BlueprintPart`、`AssemblyService`、`CraftServer`（若走试炼流程）、`ClientWorkbenchUI` 部件树操作、`ModDataComponents`/Codec、单测（复制几何/材料/空精修槽）。

---

## D. 形态声明计入成本（上一轮讨论 #1）

> **已实现（2026-12-31）**：每个额外形态折算虚拟变形机构（+2.0 复杂度并计入虚拟部件项）；`WeaponFactory.buildForms` 有蓝图时不再因空 forms 回退全武器类型。详见 `56-part-templates-and-form-cost.md`。

**现状**：`BlueprintValidator` 只校验 `manifest.forms()` 的 `formId` 引用；`Complexity.Info` 只按顶点/面/填充组，额外形态零成本；非主形态已有限制 `FormRules.NON_PRIMARY_TYPE_BONUS_SCALE=0.75` 与 90% 专精上限。另 `WeaponFactory.buildForms(stats, parts)` 在蓝图无 forms 时回退为「数据包所有其他武器类型」形态（需复核旧蓝图 `forms=[]` 是否走该路径）。

**目标**：每个额外形态折算一个虚拟「变形机构」计入复杂度/基础锤数，或要求实体机构材料（每形态至少 N mb 金属/机构件）；保证「形态多=泛用但单形态更弱、更贵、更难锻」。

---

## E. 复杂度 → 材料品级门槛

> **已实现（2026-12-31，见 `docs/57`）**：材料品级 1~5（橡木原木1、铜/铁2、金/末地石3、沉重核心/钻石4、下界合金5），单件复杂度 1~2/3~4/5~6/7~8 对应需 1/2/3/4 品；每缺 1 品品质上限与完整度上限 ×0.85（最低 0.50）。

**现状**：复杂度只影响锤数/试炼节奏；材料只看白名单。**目标**：高复杂度部件（高顶点面数/多子部件）需要更高品级材料支撑，不满足则品质/完整度上限打折——对应原著「越复杂越依赖稀材」。需先定材料品级表（笔墨已有 神/灵/玄/凡/下品，材料稀有度未分级）。

---

## F. 图纸增量（纸本流程已实现，只做署名/展示/命名；原「原件/抄本」区分撤回）

> **已实现（2026-12-31，见 `docs/57`）**：新建蓝图/打印入门图纸写入玩家名；纸本 tooltip 与蓝图库条目加作者/形态/部件/校验摘要；成品银武自动名（品质词·主材类型·额外形态数），来源行显示蓝图名。

**已实现（核对 `PaperPlans.java`、`WeaponWorkbenchBlock.java`）**
- 纸 `Items.PAPER` + 右键**绘制态**蓝图绘制台 → `PaperPlans.print`：把当前台面蓝图（空则 `starter_sword`）序列化为 JSON 写入 `weapon_blueprint` 物品 `GloryPlan` 自定义数据（含 `HandAnchor` / `HandPose`），消耗 1 张纸（创造不消耗），命名「图纸：<蓝图名>」，并把 draft 留在台面 session；
- `weapon_blueprint` 右键**非绘制态**台 → `PaperPlans.load`：导入台面 session（`freshPartStatesForImport` 重建部件状态）；
- `BlueprintManifest.author` 字段已存在（Codec 可选，缺省空）；蓝图库 `blueprints/<id>.json` 自动保存、`.gfblueprint` 导入导出已存在。

**结论**：原著「图纸可复写流转」的纸本机制已经落地，不需要再新做「原件/抄本」二分（纸本本身就是副本、导入后还可改绘重印，符合「抄录/研究」直觉）。F 降级为三项小增量：
1. **作者自动写入**：新建/保存蓝图时 `author` 自动填玩家名（JSON 缺省兼容），`BlueprintManifest.author` 不再恒为空；
2. **纸本与库内蓝图展示**：tooltip / 蓝图库条目补 作者、形态数、部件数、武器类型、校验状态摘要；纸本物品与库条目视觉区分（来源标记）；
3. **成品银武自动名**：成品目前无 `CUSTOM_NAME`，tooltip 来源显示蓝图名；可做系统按特点生成银武称号（主材/形态数/品质/最高铭文等组合词），与蓝图名并存（蓝图名=图纸名，银武名=成品名）。

## G. 装配流程图（低成本）

> **已实现（2026-12-31，见 `docs/57`）**：组装页左栏底部显示「装配顺序 1 主核心 → 2 握柄 → …」（SlotRoles.assemblyOrder 根+BFS，纯展示）。

组装页「检查蓝图 → 锤击」之间，按 `SlotRoles` BFS 连接顺序展示装配步骤条；复杂度越高步骤越多；不改变数值，只增强原著味与信息量。

## H. 重铸升阶（远期，成本最高）

原成品追加材料/图纸升阶，提升品质上限或解锁新形态；与换材清零、存档兼容冲突，最后做。

## I. 形态专属铭文/特效（远期）

原著 55 级起每形态可打一种低阶技能；可作为「某铭文只在特定形态生效」，但会加重双槽/金纹/附魔复杂度，暂缓。

## J. 明确不做

- 编辑器等级 / 熟练度、属性点自由分配（原著没有，易数值堆叠）；
- 材料作废式高惩罚失败（近期在降负：缺料弹窗、换材先预览、创造免料；失败继续用品质/完整度打折表达）。

---

## 实现记录：A 打磨改版（2026-12-30 已完成）

**A1 规则**
- `craft/Rules` 新增：`polishGain=0.12`、`polishMax=0.25`、`polishCost="minecraft:flint"`、`polishCostAmount=1`；旧 `polishSlots`/`retryCap`/`polishBonus` 字段保留仅兼容，不再参与新逻辑。`GloryConfig [polish] gloss=true` 控制 A3 光泽层。
- 新数据 `polish/PolishState(edge, dense, swift, lightness, sessions, cleared, total, polished)` 取代 `PartState.polish` 的 `PolishRecord`；Codec 兼容旧 `{qualityTier,quality,elapsedMs,gridSeed}`（读入为 `edge=dense=swift=quality×0.25`、`polished=true`）。旧 `PolishService` 入口改为直接拒绝（旧网络包保留），`PolishRecord` 仅剩常量引用。
- `PartState`：`integrityPower()`、`polishFactor(attr)`（attack→1+edge / durability→1+dense / attackSpeed→1+swift / 其他取三向平均）、`weightPolishFactor()`（1−lightness）、`power(attr)`。
- `AttributeResolver`：四种结算分支（computeBasis / computeLegacy / resolvePartBaseInternal / resolvePartBaseLegacy）都改为按属性乘 `integrity × 打磨方向系数`；重量单独乘 `weightPolishFactor`（legacy 把 weight 当属性时也走轻化方向）；`previewRange` 不含打磨（最差品质 0.6、完美品质 1.0）。
- `polish/PolishRules`（纯函数）：`directionGain(cur,q,gainPerFull,max)=q×gainPerFull×max(0,1−cur/max)` 截断剩余空间；`spotsCleared(remaining,q)=1+floor(q×2)`（1~3 处）；`apply(...)` 一次打磨同时推进方向加成、消除瑕疵与抛光标记。`CraftServer` 的 `polish` 分支无次数限制、启动消耗磨料、方向取请求 `point`（0..3）、结果提示方向与 `瑕疵 c/t`；换材仍 `withPolish(null)` 清零。

**A2 瑕疵层（不改原几何）**
- `polish/Blemishes`：种子由 `partId+meshId+slot+fills(material,volume)` FNV 混合；总数 3~6；未填材料（如蓝图草稿）不生成；`spots(part,faceCount)` 确定性给每个瑕疵 面/u/v/半径/高度/边数(3~5)/自转角/明暗。
- `PartMeshRenderer.blemishLayer(pose, buffer, mesh, part, light[, clearedOverride])`：按 `FaceBasis` 把面内 (u,v) 映射到本地切平面，绘制 3~5 边不规则小突起（尖端略偏心的三角锥，侧面较暗、尖端提亮，`entityCutoutNoCull` 白贴图着色，QUAD 补重复尾顶点）；按 `cleared` 跳过已磨去的瑕疵。已接入 `CraftScreen` 预览、`PartSceneObject`（手持/精修 3D）、`WeaponBlueprintRenderer`。
- `CraftScreen` 打磨页改为宽面板：左 4 方向按钮（当前加成）+ 瑕疵进度/磨料/上限说明；中 3D 预览（滚轮缩放、右键旋转）；右 5 组工序（1-2 粗磨、3-4 琢孔、5-6 拉线、7-8 整平、9 抛光）与四向加成；底部难度/开始打磨/保底/专家/大师。九宫格试炼页左侧 3D 预览随 `t.next/9` 进度预览瑕疵逐个消失，右侧九宫格（可选 0 陷阱 / 10 重排+），下方「放弃并重选 / 保存并返回」。

**A3 抛光伪光泽（不做真 PBR）**
- `PartMeshRenderer.glossLayer`：仅 `part.polished()` 时绘制；`RenderType.eyes` 加色，按面法线与主光方向 `(0.32,0.52,0.79)` 点积调制强度，`defaultPulse` 缓慢脉动，强度系数 0.070~0.125，沿法线偏移 0.0012；`[polish] gloss` 可关。

**测试**：新增 `PolishStateTest`（7 项：旧 JSON 兼容、往返编解码、递减/封顶、瑕疵消除数、无限次打磨至抛光与上限、瑕疵确定性/不改几何、方向系数）；更新 `AttributeResolverTest` / `CraftTrialTest` / `ReplaceTest` / `WorkbenchSessionTest` / `BlueprintEditsTest`；全量 328 项通过。

## 第二轮反馈（2026-12-30 19:19）：瑕疵外观已改 + 交互式打磨设计草案 + 修复评估

### A2-v2 瑕疵外观（已实现）
- 尺寸缩小：半径 2.0%~4.8% 面短边（原 7%~13.5%），凸起高度 0.8%~2.0%（原 5.5%~12%），划痕长度 9%~18%。
- 6 种现实锻造常见瑕疵（14 张类型牌堆循环取用，毛刺只占 1/14，不再全是毛刺）：
  `SCRATCH 划痕`（细长暗条）、`OXIDE 氧化斑`（深褐两层层叠薄斑）、`DENT 锤印`（亮环 + 深色浅凹印）、`PIT 砂眼`（2~3 颗微小暗点）、`SLAG 夹渣`（低矮深灰小凸点）、`BURR 毛刺`（少量细小金属亮尖刺）。
- `Blemishes.Spot` 字段：face/u/v/size/height/kind/sides/twist/length/shade；`KIND_NAMES` 供后续小游戏匹配工序。
- `PartMeshRenderer.blemishLayer` 按 kind 分别绘制（`flatFan` 平面扇形 / `emitBump` 低凸起）；仍不改原几何、仍叠加层。

### A2-v3 打磨小游戏设计草案（待确认后实现，替换九宫格）
- **工序精简**：删除 琢孔、拉线（属金工/铸造浇口/拉丝，不是刃具锻造）。保留 4 道：`粗磨`（去氧化斑/夹渣/毛刺）→ `整平`（锤印/砂眼）→ `细磨`（划痕/上两道后的磨痕收尾）→ `抛光`（抛光油+布上光）。
- **瑕疵状态机**：每个瑕疵有 1~2 步：氧化斑/夹渣/毛刺 = 粗磨→细磨；锤印/砂眼 = 整平→细磨；划痕 = 细磨。待处理光点（脉动光环）→ 处理中（半亮）→ 完成消失。错工具或点干净部位 = 失误（闪红、抖一下，不加进度）。
- **3D 交互**：沿用当前可旋转/缩放的 3D 预览与 `pickOnPreview` 投影思路；把每个瑕疵中心投影到屏幕画光点，点选/点击命中（宽松半径）。工具栏在左侧或底部（数字键 1-4 切换），hover 光点显示瑕疵名+阶段，右侧常驻「瑕疵→工序」对照表。
- **抛光阶段（参考武器大师）**：瑕疵全部修完后进入上光：切「抛光油」在模型表面来回涂抹积累油膜（模型加一层油光）→ 切「抹布」擦亮 → 完成，进入抛光高光状态；未细磨就抛光按失误/低品质处理。
- **结算**：失误/用时/工序正确率决定本次品质 q（上限沿用 difficulty 0.7/0.9/1.0）；`q` 决定消除瑕疵数量与方向加成（沿用 `PolishRules`）；一次 session 处理完剩余瑕疵；已抛光后继续打磨 = 「养护抛光」（涂油→擦布小回合，只给方向加成，受 `polishMax` 递减限制）。方向仍开局前选、每次消耗磨料、无限次数、换材清零。
- **实现落点**：`craft/Trial` 新增/改造 polish 状态机（记录每步工序/位置/结果），`CraftPacket.Request` 复用 key/ms 等字段（可能加操作子类型），`CraftScreen` 打磨页改光点渲染/工具栏/命中检测，`TrialChecks`/`CraftTrialTest` 补规则测试。

### K. 武器修复消耗评估（2026-12-30）
现状：`Care.repair` 对每个部件每种材料都按 `ceil(丢失耐久 / repairDurability)` 收 1 单位该材料最小单位（金属锭/木棍等），同物品取 max；`Care.worn` 每次修复把每个部件完整度减去材料加权 `integrityLoss`（木 7%/金 6%/铜 5.5%/铁 5%/石 4%/钻 3%/下界合金 2%）；`commitParts` 重算属性时 durability 属性受完整度乘数，`MAX_DAMAGE` 随之下降。

问题：
1. 每种材料都按「全部丢失耐久」计费 → 极小材料（如金护圈）也按整把武器的丢失量收整锭金，多材料武器被重复计费；
2. 完整度惩罚固定（~5%/次）与修了多少无关：修 1 点也扣 5% → 玩家宁愿坏到不能再用才修；
3. 完整度不可恢复且重算后最大耐久降低 → 越修越脆，存在隐性次数上限（约 10~18 次到 minIntegrity 0.1）；
4. 修复清单未预览修复后属性/完整度变化，确认按钮只写「部件完整度下降」；
5. 费用与武器造价的相对比例可能失衡（一次满修可能接近重造成本）。

建议（待讨论）：按材料耐久贡献/体积占比分摊修复料；完整度损失按修复比例 `lost/max` 缩放（或设上限）；确认前展示前后属性 diff（复用 `previewWeaponDiff`）；评估最大耐久是否应只由完整度决定还是固定；可加高成本「回火/重铸」恢复部分完整度作为长期消耗。

---

## 第三轮实现记录（2026-12-30 20:08）：A2-v3 交互打磨 + 修复重做

### A2-v3 交互式打磨（已实现）
- 工序工具化 `polish/PolishTools`：`粗砂纸(粗磨)`、`平锤(整平)`、`细油石(细磨)`、`抛光油(上油)`、`抹布(擦亮)`；步骤名只作工具名，功能写在 `HINTS` 提示文本里；每步消耗不同物品（新增占位物品 `coarse_paper` / `planishing_hammer` / `fine_whetstone` / `polishing_oil` / `cloth`，含占位贴图/模型/中英文名/创造标签）。
- 瑕疵处理链 `requiredSteps(kind)`：氧化斑/夹渣/毛刺 = 粗砂纸→细油石；锤印/砂眼 = 平锤→细油石；划痕 = 细油石；修完所有光点后进入「上油 5 次 → 擦亮 5 次」。
- `Trial` 新增 `polishMode/polishPhase/oil/wipe/pKind/pStage` 与 `initPolish` / `acceptPolish(tool,spot,ms)` / `polishSpotsLeft`；`CraftPacket.Request` 增 `spot/tool` 字段（保留旧构造）；`CraftServer.key` 按工具/光点处理并在提升模式逐次扣材料；`quality(polish)=1-errors×trapCost` 受难度上限约束。旧九宫格 polish 分支废弃，`TrialChecks`/`CraftTrialTest` 改测新流程。
- `CraftScreen` 打磨页重写：左侧 4 方向按钮 + 瑕疵/抛光/打磨度状态；中间 3D 预览（`blemishSpotsLayer` 绘制瑕疵 + 屏幕投影光点环、悬停显示瑕疵名与阶段）；右侧 5 工具按钮 + 当前工具功能提示 + 对应关系；试炼页左键点光点/模型表面使用当前工具，右键旋转、滚轮缩放、数字键 1-5 切工具；每步本地+服务端同规则 `acceptPolish`。
- **首次打磨免费**：`polishMode=0`（该部件仍有未清瑕疵）不要求打磨度、不消耗工具材料，完成清理全部瑕疵并直接抛光；已抛光后为 `polishMode=1` 提升打磨。
- **打磨度（Tetra 式积累）**：新增 `ModDataComponents.POLISH_CHARGE`(Float 0..1) 与 `polish/PolishCharge`。近战命中每次 `+polishChargePerHit(0.025)`（`ModularWeaponItem.postHurtEnemy`）；耐久损失按 `lost / 当前最大耐久 × polishChargePerDurability(1.0)`（`VanillaWeaponBehavior` 五处 `hurtAndBreak` 前调用）。提升打磨开局校验满 100%，完成时清零；配置在 `glory_craft.json`（`polishChargePerHit` / `polishChargePerDurability`）。Tooltip 在已有抛光部件或打磨度>0 时显示「打磨度 xx%」。
- **瑕疵只在打磨页面显示**：移除 `PartSceneObject` 与 `WeaponBlueprintRenderer` 的 `blemishLayer` 调用；`CraftScreen.renderPreview` 仅在 `kind=polish` 时调用 `blemishSpotsLayer(visiblePolishSpots())`，武器本体/其他页面不渲染瑕疵。

### K 修复重做（已实现）
- `Care.repair`：按各材料「体积 × 耐久值」占比分摊丢失耐久，`units = max(1, ceil(lost × share / repairDurability))`，同修复物品求和，避免小材料按全额重复计费。
- `Care.worn(p, ratio)`：完整度损失 = 材料加权 `integrityLoss × lost/max`（修多少扣多少）；保留 `worn(p)` 兼容旧调用。新增 `repairRatio` / `previewLoss`，`CraftServer.show(repair)` 增加预计完整度下降与「最大耐久不变」提示。
- 最大耐久稳定：`PartState.power(attr)` 中 `durability` 不再乘完整度（仅乘致密方向打磨加成），`weight` 走轻化方向；`AttributeResolver` 四分支统一用 `part.power(attr)`；`powerOf` 同步。修复不再越修越脆；攻击等其余属性仍随完整度下降。
- UI 修复按钮文案改为「按清单修复（完整度按修复比例下降）」。

### 测试
- 新增 `PolishStateTest` 的工序映射 / 每步材料互异 / `improveSpots` 确定性（kind 序列与 faceCount 无关）测试；`CraftTrialTest` 与 `TrialChecks` 改为新打磨流程（错工具计失误、未清完不能上油、上油/擦亮次数、完成封顶、非法重复输入拒绝）。全量 **330/330** 通过；jar 20:08 重建。

## 第四轮反馈（2026-12-31 00:44）：光点裁剪 + 抛光油泡沫拖拽 + 提升打磨跳过瑕疵

- 光点/悬停文字：`drawPolishRings` 仅在光点屏幕投影落在 3D 预览窗口内时绘制；整层用 `enableScissor(pvX,pvY,pvX+pvSize,pvY+pvSize)` 裁剪并 `translate z=260` 置于 3D（z=160）之上，悬停标签也限制在预览窗口内，不再越界或被模型深度遮挡。
- 抛光油/抹布改为拖拽涂抹（刮卡式）：
  - 客户端 `buildFoamPoints(mesh)` 在网格各三角面内按面积随机采样 210 个世界坐标点（固定种子）；每帧按当前 `previewRot/previewZoom` 投影到屏幕，形成贴合部件 2D 轮廓的灰色泡沫层（跟随缩放/旋转），在 z=250 用 scissor 裁剪绘制，两档灰色像素泡+高光芯。
  - 上油阶段（phase 1）：选中抛光油并在预览内按住左键拖动，16px 半径内泡沫点被涂上（左键拖动 = 涂抹）；预览左上角 + 鼠标处显示抛光油图标；涂抹覆盖 ≥85% 时发送 `tool=OIL, spot=-2` 进入擦亮阶段（服务端 `acceptPolish` 校验并切 phase 2；客户端本地预演同规则）。
  - 擦亮阶段（phase 2）：进入时泡沫恢复为满涂层；选中抹布拖动擦除，剩余 ≤15% 时发送 `tool=CLOTH, spot=-3` 完成（服务端置 done）。
  - 工具不匹配时点击/拖动计失误（`errors++`）；提升打磨仍逐次消耗对应工具材料（OIL 一次、CLOTH 一次），首次清理免费。
- **提升打磨跳过瑕疵修理**：`Trial.initPolish(1, empty)` 直接 `polishPhase=1`，`polishMode==1` 的 `polishSessionSpots` 返回空（不渲染任何光点/瑕疵，也没有临时使用磨痕）；首次清理（mode 0）仍按 光点修瑕疵 → 上油 → 擦亮 完整流程。
- 服务端/协议：`Trial.acceptPolish` 对 phase1/2 支持 `spot=-1`（涂抹/误操作计数）与 `spot=-2/-3`（阶段完成）；`CraftServer.start` 提升模式 kinds 为空；其余打磨度/首次免费/材料规则不变。测试（CraftTrialTest/TrialChecks）同步，330/330 通过，jar 00:44 重建。

## 第五轮反馈（2026-12-31 00:58）：提升打磨简化 + 手动切工具 + 停留页面 + 首次仍耗材

- **提升打磨（mode=1）界面与工具**：`improvePolish()` 判定；工具面板只显示 2 个工具「1 抛光油 / 2 抹布」（数字键 1/2 映射、无粗砂纸/平锤/细油石及瑕疵对应表），提示只显示当前工具功能与「每步消耗 1 个对应工具材料」；左侧/试炼页隐藏难度、品质上限与失误计数；`Trial.quality` 对提升打磨固定返回 1，`acceptPolish` 在提升模式下不再累计失误。
- **打磨数值调低**：`Rules.polishImproveScale=0.4`，提升打磨的方向加成 = `polishGain × 0.4 × (1−cur/max)`（首次清理仍按 `polishGain`）；`CraftServer.apply` 提升模式按 `gainQ=1` 结算。
- **取消自动切换工具**：`playPolish/advancePolish` 不再在阶段切换时改 `polishTool`；只在进入页面时给初始工具（清理=粗砂纸，提升=抛光油/擦亮=抹布），阶段切换后需玩家手动点工具/按数字键。
- **完成后不退出页面**：`CraftServer.apply` 打磨结束不再 `result()` 关闭界面，而是下一 tick 通过 `PENDING_POLISH` 发送 `View("polish", part, ..., trial=null, message=结果)`；`CraftScreen.receive` 对 `kind=polish && trial==null && message 非空` 重开为打磨编辑页并把结果作为 `notice` 显示在页面左侧（普通编辑页照旧展示状态）。`onServerTick` 处理该队列。
- **首次打磨免费=无需打磨度，不是免材料**：`CraftServer.key` 去掉 `polishMode==1` 限制，清理与提升模式的每次有效操作都扣除对应工具材料（创造模式除外）；UI 文案改为「首次清理无需打磨度 / 提升打磨需打磨度满 100%」「每步消耗 1 个对应工具材料」，清理试炼页去掉"免费"等表述。
- 文本清理：去掉「泡沫覆盖」等生硬表述改为「已涂抹 xx%」「泡沫剩余 xx%」；试炼页左栏改为直白的阶段/模式/提示。
- 测试 330/330 通过；`TrialChecks` 慢速用例改 mode0；jar 重建。

## 第六轮修正（2026-12-31 01:02）：彻底取消自动切抹布

- 原因 1：试炼页的预览左上角图标和鼠标跟随图标按阶段所需工具 `need` 绘制，涂满后立即变成抹布；改为始终按当前选中工具 `polishTool` 绘制。
- 原因 2：涂抹达标切到擦亮阶段时 `foamDragging` 仍为 true，继续拖动会以 `erase=true` 擦除泡沫（等效自动切抹布）；`advancePolish/playPolish` 阶段变化时置 `foamDragging=false`，`mouseDragged` 中校验 `polishTool == 阶段所需工具`，不匹配则不擦除并结束拖拽。
- 提升打磨（mode=1）用错工具：不发包、不换工具、不消耗材料，仅本地提示「当前需要抛光油/抹布」。
- 服务端扣料改为只对有效步骤：`Trial.lastStepValid`（正确推进/上油/擦亮完成才为 true），`CraftServer.key` 仅在 `lastStepValid` 时消耗工具材料；失误/错工具/空处操作不再白扣材料。
- 测试：`CraftTrialTest` 增加 lastStepValid 断言（错工具/错误阶段 false，正确步骤 true，提升模式错工具无失误不消耗）；全量 330/330；jar 01:02 重建。

## 第七轮修正（2026-12-31 01:14）：打磨页提示与布局

- 完成态无效提示：试炼页在 `t.done || polishPhase>=3` 时不再绘制「点击光点操作」「按住左键拖动…」「右键拖动旋转…」和预览下方的阶段文字，也不显示已完成的光点环，只保留左侧「完成/抛光完成」与结果，随后服务端下一 tick 重开编辑页。
- 编辑页布局重排（460×306）：
  - 左栏 x10..154：标题 y28、4 个方向按钮 y40+i×23（144×20）；y138 左栏分隔线；状态区依次「瑕疵 x/y · 已抛光」「打磨度 xx%」「提升打磨需打磨度满 100%/首次清理无需打磨度」「每步消耗 1 个对应工具材料」「方向上限 +25.0%」；`notice` 从 y216 起；
  - 中栏预览 150×150（x162,y38），下方两行「滚轮缩放 · 右键旋转」「缩放 xx%」；
  - 右栏工具 x324（标题 y27）；
  - 底部 y244 全宽分隔线，按钮 y252：抛光后「开始打磨」宽 290，未抛光「难度 140 + 开始清理瑕疵 142」，右侧并排「按住 Shift / 查看材料」两行。
- 单测 330/330；jar 01:14 重建。
