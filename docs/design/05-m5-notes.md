# M5 落地记录（部件替换流程）

> 需求 11：替换：同组装流程；旧材料不返还；替换后重置该部件打磨；UI 常驻不可逆提示与属性对比。
> 当前原型：会话中只有演示部件 `blade`（标准方块）。新增数据包模板 `glory_forge:heavy_blade`（同槽位 `blade`，预算 [1000, 800]，尺寸 0.24×1.05×0.10）作为可替换目标。

## 1. 语义（当前原型）

- 替换对象：会话中的某个已有部件（`partId`），用同槽位的数据包模板 + 允许预算重建出一个“新部件”：
  - `partId / slot / links / transform` 沿用旧部件（位置不变，动画/连接图仍成立）；
  - `template / budget / mesh("cube") / allowFloating(取新模板)` 更新；
  - **旧部件的 fills 全部丢弃（旧材料不返还，不退回背包）**；
  - 新部件需要新材料：按本次选择的 `form`（`block`/`ingot`）用 `MaterialForms.fillQuote(def, form, budgetMb)` 报价，从玩家主背包+副手扣除对应物品；
  - 打磨：`[replace] resetPolish=true`（默认）→ 新部件 `polish=null`；`false` → 沿用旧部件的 `polish`。
- “同组装流程”：替换请求先对替换后的部件树做 `AssemblyRules`（必需槽位/连通/重叠/损耗）校验，再进入同一套迷宫（`S2CMazeStartPayload` / `C2SMazeSubmitPayload`），服务端按种子重建并重放；**迷宫通过后**才扣新部件材料并提交替换；失败/超时/重开 UI 都不扣材料、旧部件原样保留。
- 属性对比：在同一迷宫品质 `quality` 下分别用 `AttributeResolver` 结算替换前（旧部件树）与替换后（新部件树），`ReplaceDiff.diff` 输出并集属性（按名称排序）的 `before/after/delta`。

## 2. 服务端流程

```
C2SRequestReplacePayload(partId, templateId, budgetMb, materialId, form)
  → NetGuards.workbench（菜单→BlockUIHolder→BE→isStillValid→令牌桶）
  → clearExpiredPending(now)；有进行中打磨挑战 → polish_in_progress；阶段 EDITING；无 pendingMaze/pendingReplace
  → 旧部件存在；模板存在且 slot 相同；budgetMb 在 template.budgetOptionsMb 中
  → MaterialDef / form 报价成功；背包(主背包+副手)数量 ≥ units
  → buildReplacementPart(old, templateId, template.allowFloating, budgetMb, [new MaterialFill(materialId, quote.volumeMb, null, form)], resetPolish)
  → replacePart(parts, partId, newPart) → AssemblyRules.validate(...)（失败按错误 key notice）
  → PendingReplace(attemptId, partId, newPart, materialId, form, itemId, units, polishReset, expires) + PendingMaze(同 attemptId, seed, faces=6*部件数, expires)
  → session.withPhase(MAZE) → S2CMazeStartPayload

C2SMazeSubmitPayload(attemptId, moves, collisions)
  → AssemblyService.submitMaze 发现 pendingReplace.attemptId == attemptId → ReplaceService.submitMaze
  → 校验 pending/expiry/阶段；重建迷宫 + MazeReplay（碰撞数一致且到终点）
  → 复核旧部件仍存在；替换后的部件树再次 AssemblyRules 校验；复核背包数量
  → quality = QualityMath.quality(collisions, penalty, floor)
  → before = AttributeResolver.resolve(旧部件树, weaponType, quality, loss)
    after  = AttributeResolver.resolve(新部件树, weaponType, quality, loss)（!ok → loss_too_high）
  → 先算 committed = session.withReplacedPart(partId, newPart).withPhase(EDITING)
  → 扣物品（consumeItem）→ setChanged + inventoryMenu.sendAllDataToRemote（自定义菜单不带背包槽位）
  → setPendingReplace(null)/setPendingMaze(null)/setSession(committed)
  → S2CReplaceResultPayload(true, partId, quality, polishReset, ReplaceDiff.diff(before, after))
    + notice("glory_forge.msg.replaced", "quality=.. polishReset=..")
```

失败路径：`S2CReplaceResultPayload(false, "", 0, false, [])` + `S2CNoticePayload(error key)`；会话回 `EDITING`、pending 清空、不扣物品。

## 3. 数据/网络/客户端

- `Requires`：无新持久化字段（会话结构不变；替换后的 `PartState` 直接随会话 update tag 同步）。
- 新增 `WorkbenchSession.withReplacedPart(partId, newPart)`（仅替换目标部件、revision+1；partId 不一致/不存在 → empty）。
- `WeaponWorkbenchBlockEntity` 新增 transient `PendingReplace`；`clearExpiredPending(now)` 统一清理过期迷宫/替换（替换与迷宫成对）；`prepareForOpen` 放弃未完成替换、不扣材料、不替换；`requestAssembly` 也会清理过期 pending 并拒绝在替换/迷宫进行中开始组装。
- 新包（已注册 `GloryNetwork`，协议版本仍 "1"）：
  - C2S `glory_forge:request_replace` → `C2SRequestReplacePayload(partId, templateId, budgetMb, materialId, form)`
  - S2C `glory_forge:replace_result` → `S2CReplaceResultPayload(ok, partId, quality, polishReset, diffs)`（`writeUtf(64)` + varint diff 数 ≤32 + 每项名称/三个 double）
- 客户端（`ClientWorkbenchUI`）：
  - 右栏新增 `Replace part` 按钮 → 居中选择弹窗（打开时 `activeGame=NONE`，遮罩拦截底层点击）：
    - **常驻不可逆提示**（红字两行）：`! Irreversible: old part's materials are NOT returned.` / `! Replaced part's polish is reset (by config).`
    - 候选按钮由 `GloryData.partTemplates()` 中与所选部件 `slot` 相同的模板 × `budgetOptionsMb` × `block/ingot` 生成（`MaterialForms.fillQuote` 可行才显示），如 `Standard Blade 1000mb [1x block]`、`Heavy Blade 800mb [5x ingot]`；点击即关闭弹窗并发 `C2SRequestReplacePayload`；另有 `Cancel`。
    - 若服务端接受 → 复用现有迷宫弹窗（`S2CMazeStartPayload`）；提交仍走现有 `C2SMazeSubmitPayload`，客户端无需区分模式。
  - `S2CReplaceResultPayload` → `finishReplace`：关闭迷宫弹窗；成功时 `PartSceneObject.refresh(part)` 用新模板尺寸/新填充材料贴图刷新（不重建场景对象），刷新 Inspector；弹出结果窗 `Replace result`：摘要行 + 不可逆提示 + 逐行 `attr: before -> after (delta)` + `Close`。
- `PartSceneObject` 字段改为可变并提供 `refresh(PartState)`（替换后只更新尺寸/贴图）。
- 数据包新增 `part_templates/heavy_blade.json`；语言新增 `glory_forge.msg.replaced` / `replace_failed`（zh/en）。

## 4. 测试（104 全绿，M5 新增 7 个）

- `replace/ReplaceTest`（5）：
  - `diffCoversUnionSortedAndComputesDelta`：并集/排序/before-only/after-only/空 null；
  - `buildReplacementPartResetsPolishByConfigAndDropsOldMaterials`：resetPolish true/false、旧 fills 不保留、id/slot/links/transform 保留、模板/预算/浮空更新；
  - `replacePartSwapsOnlyTargetAndKeepsListImmutable`；
  - `sessionWithReplacedPartUpdatesTargetAndRejectsInvalid`；
  - `replacementChangesAttributesAndDiffMatchesResolvers`：旧（方块满填+打磨0.7）vs 新（6锭864mb+打磨重置），与 `AttributeResolver` 结果自洽，attack/durability 有变化、attackSpeed 仅来自武器类型（delta 0）。
- `net/PayloadCodecTest`（+1）：`replace_result` 成功含 3 条 diff / 失败无 diff 往返且缓冲无剩余。
- `config/data/DatapackCodecTest`（+1）：实际 `heavy_blade.json` 从 classpath 解析（slot blade、预算 [1000,800]、尺寸/端口、allowFloating=false）。

## 5. 验收对照

- [x] 属性对比面板显示替换前/后关键属性 diff（`Replace result` 弹窗）
- [x] 替换后该部件 `polish` 清空（`resetPolish=true`；false 保留旧打磨），其他部件不受影响（单测覆盖）
- [x] 旧材料不返还：旧 fills 丢弃、不退回背包；新部件材料在迷宫通过后按形态从背包扣除（失败不扣）
- [ ] 实机交互（打开工作台 → Replace part → 选候选 → 走迷宫 → 结果窗）需本机图形环境确认；本轮仅编译/单测 + 启动冒烟

## 6. 已知取舍 / 待办

- 替换候选模板目前只按槽位过滤；候选列表固定使用演示材料 `glory_forge:iron`（后续蓝图/多材料扩展时由 UI 传入 `materialId`，协议已带该字段）。
- 替换后新部件已带本次填充的 fills；玩家可直接点 `Assemble` 生成新武器，也可再走 Fill 追加其他材料（受剩余预算约束）。
- 旧部件的打磨在 `resetPolish=false` 时沿用；若旧部件未打磨则新部件也未打磨。
- 回退点：替换仅在迷宫成功后提交，失败/超时/重开 UI 不改会话、不扣背包材料。

## 7. 启动冒烟

- `./gradlew runClient` 启动成功并进入存档：日志显示 `Loaded 1 material / 2 weapon types / 3 part templates`（含新增 heavy_blade），无注册/网络/数据包 ERROR（唯一 WARN 为 LDLib2 自带 sync_bench 方块模型缺失）；检查后已关闭测试客户端。


## 8. 语义更正（2026-12-24 晚，用户确认）：替换部件 = 替换材料，不是替换模板

- 更正原因：用户明确“替换部件是替换材料，比如从原来铁制剑刃变成金制”。
- 现在的替换语义：
  - 目标部件只更换 **材料填充**：`partId/slot/templateId/meshId/budgetMb/links/transform/allowFloating` 全部保持不变；
  - 新材料按原部件预算整单位填满（`MaterialForms.fillQuote(def, form, old.budgetMb())`）：预算 1000mb → `block` 消耗 1 个方块（1000mb）或 `ingot` 消耗 6 个锭（864mb）；预算 800mb → 仅 `ingot` 5 个（720mb）；
  - 旧部件的 fills 直接丢弃不返还；`[replace] resetPolish=true` 清空打磨，`false` 沿用；
  - 其余流程不变：`AssemblyRules` 校验替换后部件树 → 同一套迷宫（`C2SMazeStartPayload`，`C2SMazeSubmitPayload` 按 attemptId 路由）→ 通过才扣新材料并提交 → `Replace result` 窗口显示同一迷宫品质下替换前/后的属性 diff。
- 接口变化：
  - `C2SRequestReplacePayload(partId, ResourceLocation materialId, String form)`（去掉 templateId/budgetMb）；
  - `ReplaceService.buildReplacementPart(PartState old, List<MaterialFill> newFills, boolean resetPolish)`（不再改模板/预算）；
  - 客户端 `Replace part` 弹窗改为按 `GloryData.materials()` 列出候选（材料 × block/ingot，按部件预算计算），标题 `Replace material: <partId>`；与当前唯一填充完全相同的候选不显示。
- 数据包：新增 `materials/gold.json`（Gold：`ingot=144, block=1000`，`items` 对应 `minecraft:gold_ingot/gold_block`，属性 `attack=1.2, durability=90, weight=1.35, attackSpeed=0.2`，贴图 `minecraft:textures/block/gold_block.png`）；`iron.json` 贴图改为 `minecraft:textures/block/iron_block.png`（编辑器直接解析，不再靠回落）。
- 测试：`ReplaceTest` 改为铁→金换材料场景（模板/预算不变、旧填充丢弃、金攻速/重量/耐久与铁不同、diff 与 `AttributeResolver` 自洽）；`DatapackCodecTest` 增加实际 `gold.json` 解析。单测总数 **105** 全绿；`runClient` 启动到标题界面无 ERROR（新 `gold.json` 经单测与资源加载校验）。
