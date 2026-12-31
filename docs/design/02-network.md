# 网络包列表（NeoForge 1.21.1 CustomPacketPayload）

> 注册：`RegisterPayloadHandlersEvent`（`modid = glory_forge`，版本 "1"）；每个包 `record XxxPayload(...) implements CustomPacketPayload` + `StreamCodec<RegistryFriendlyByteBuf, ...>`（`STREAM_CODEC`）+ `Type<XxxPayload>`。
> 方向：C2S 用 `playToServer`，S2C 用 `playToClient`。
> 原则：**所有 C2S 都在服务端重新校验**（数量、体积、损耗、结果范围、形态合法性、是否仍处于同一会话/物品）；每个玩家一个 `RateLimiter`（令牌桶，`network.maxRequestsPerSecond`，超限丢弃并计日志）。

## 1. C2S（客户端 → 服务端，全部需校验）

| 包（record） | 字段 | 服务端校验 | 阶段 |
|---|---|---|---|
| `ImportBlueprintPayload` | `String name, byte[] zip` | 大小≤`maxBlueprintBytes`；ZIP 条目白名单/无路径穿越/解压比≤4；`manifest` 解析 + `formatVersion` 迁移；`id` 合法；写入会话并记 `(blueprintId, partTreeHash)` | M1/M2 |
| `SaveBlueprintPayload` | `byte[] zip`（编辑器保存） | 同上；且只允许覆盖当前会话拥有的蓝图 | M2 |
| `SelectPartPayload` | `String partId` | partId 存在 | M2 |
| `UpdatePartTransformPayload` | `String partId, TransformData t` | 数值有限、`|pos|≤16`；随后触发连接/重叠重校验（可延迟到请求成型时） | M2 |
| `UpdatePartUvPayload` | `String partId, String uvSet, int faceIdx, float u0,v0,u1,v1` | faceIdx 合法；uv 在 [0,1] 矩形内 | M2 |
| `FillPartPayload` | `String partId, ResourceLocation materialId, String form, String group, int units` | **2026-12-25 更新（见 `09-m8-notes` §11.2）**：只写入材料计划 `fills` 并同步蓝图声明，**不再扣背包物品**；主手持有成品武器时拒绝。只有 `RequestAssembly` 组装成武器时才汇总所有 fills 一次性验算背包（任一不足 0 扣除）并扣料发放成品。小游戏默认关闭时直接无迷宫组装 | M3 |
| `RefineWeaponPayload`（`glory_forge:refine_weapon`） | `String action, String partId, ResourceLocation itemId, int index, String text` | **2026-12-25 新增**：手持成品武器经 `NetGuards.workbench` 进入专用精修。`action ∈ {polish, socket_gem, remove_gem, inscribe}`，只改主手武器组件（部件 polish/gems 或武器铭文 `WEAPON_INSCRIPTION`），绝不改蓝图/外形；同时主手持武器时所有变换/蓝图/fill 包服务端拒绝 | M8+ |
| `RequestAssemblyPayload` | `String slotOrNull`（整个武器 or 单槽位） | 必需槽位齐；连接图连通（魔法豁免）；重叠 ≤ 阈值；损耗 ≤ maxLossPercent | M3 |
| `SubmitMazePayload` | `int attemptId, byte[] packedMoves, int collisionCount, int elapsedMs` | attemptId 匹配且未过期；moves 长度 ≤ `mazeMaxSteps`；**服务端按种子重放**，重算碰撞数必须等于上报值；结果范围 0..movesLen | M3 |
| `RequestPolishStartPayload` | `String partId` | 部件存在；未打磨过（或按规则可重磨）；会话状态允许 | M4 |
| `SubmitPolishPayload` | `int attemptId, byte[] order, int elapsedMs` | attemptId 匹配；`order` 是 1..9 的排列且=服务端生成的随机排列（完整/无重复）；用时以服务端 `startTick→now` 计算为准（客户端 elapsedMs 仅日志） | M4 |
| `RequestReplacePayload` | `String partId, ResourceLocation materialId, String form` | 换材料不改模板：阶段 EDITING 且无进行中迷宫/打磨；部件存在；材料存在；`MaterialForms.fillQuote(def, form, part.budgetMb)` 成功（block→方块 / ingot→锭）；主背包+副手数量足够；替换后部件树跑 `AssemblyRules` → 下发 `maze_start`（提交仍走 `C2SMazeSubmitPayload`，按 `attemptId` 路由） | M5 |
| `RequestFormSwitchPayload` | `ResourceLocation targetFormId` | 目标形态在武器形态列表；未处于动画锁；前置端点浮空校验通过 | M6 |
| `AckFormAnimationPayload` | `ResourceLocation formId`（可选，用于提前结束） | 只接受当前正在切换的形态；服务端自身有超时兜底，客户端 ack 不改变权威结果 | M6 |

> 说明：`RequestAssemblyPayload` 成功后服务端回 `MazeStartPayload`（M3）；迷宫进行中拒绝一切修改类 C2S（会话 `phase = MAZE` 互斥）。

## 2. S2C（服务端 → 客户端）

| 包（record） | 字段 | 用途 | 阶段 |
|---|---|---|---|
| `SessionSyncPayload` | `ResourceLocation blueprintId, long partTreeHash, int revision, Phase phase` | 轻量状态（大块内容走 LDLib2 DataBinding/SimpleBinding 同步或按需请求） | M2 |
| `BlueprintSyncPayload` | `byte[] zip`（或 JSON 压缩体） | 打开编辑器/客户端需要渲染部件时下发蓝图 | M2 |
| `ValidationErrorPayload` | `int code, String messageKey` | 统一错误码：`REQUIRED_SLOT_MISSING / DISCONNECTED / OVERLAP_TOO_HIGH / LOSS_TOO_HIGH / BUDGET_EXCEEDED / NOT_ALLOWED_NOW / RATE_LIMITED / INVALID_STATE` | M2+ |
| `MazeStartPayload` | `int attemptId, long seed, int cols, int rows, int startIdx, int goalIdx, float collisionPenalty, float qualityFloor, int maxMoves` | 客户端用**同一套** `MazeGenerator(seed)` 本地生成迷宫并玩；服务端也生成用于校验 | M3 |
| `MazeResultPayload` | `boolean ok, float qualityMultiplier, int collisionCount, float lossBefore, float lossAfter` | 结果与新的损耗反馈 | M3 |
| `PolishStartPayload` | `int attemptId, long seed, int[] numbers` | `numbers[9]` 为随机排列的 1..9（服务端生成，客户端只展示/收集点击） | M4 |
| `PolishResultPayload` | `boolean ok, float quality, int tier` | 打磨结果（同时写回部件数据） | M4 |
| `ReplaceResultPayload` | `boolean ok, String partId, float quality, boolean polishReset, List<AttrDiff> diffs` | 替换结果；`AttrDiff(attribute, before, after, delta)` 为同一迷宫品质下替换前/后属性（并集、按名排序）；失败时 `ok=false, diffs=[]`，原因由 notice 给出 | M5 |
| `FormSwitchStartPayload` | `ResourceLocation formId, String animationId, int durationTicks` | 客户端触发 GeckoLib 动画（`triggerAnim`）并锁定本地输入/UI 提示 | M6 |
| `FormSwitchDonePayload` | `ResourceLocation formId, Map<ResourceLocation,Double> attributes, List<String> abilities` | 动画结束/提交后刷新物品 tooltip/UI 缓存 | M6 |

## 3. 校验与防作弊要点

1. **服务端重放优先**：迷宫与九宫格的结果不是“信客户端数字”，而是用 seed 在服务端重建并重放输入；客户端上报的 `collisionCount` 只用于一致性比对。
2. **数值边界**：体积全部 `int` 且 `0 < v ≤ budgetMb`；坐标/旋转 `Float.isFinite`；枚举用 `ByIdMap`/`ResourceLocation.tryParse`，解析失败即拒绝。
3. **原子性**：材料扣减/返还/部件修改在 `BlockEntity` 内单线程（服务端主线程）完成，先校验后落盘；任何异常不产生半更新。
4. **会话绑定**：所有 C2S 先校验 `player` 打开的 `AbstractContainerMenu` 是 LDLib2 的 `ModularUIContainerMenu` 且 `uiHolder` 是同一 `WeaponWorkbenchBlockEntity`（距离 ≤ 8 格、`isStillValid`），再取会话。
5. **限速**：`RateLimiter.tryAcquire(player, 1)`；高频包（`UpdatePartTransformPayload` / `UpdatePartUvPayload`）在客户端做 50ms 合并节流 + 服务端令牌桶双重保险。
6. **大包**：`byte[]` 用 `ByteBufCodecs.byteArray(maxBlueprintBytes)`；超过上限直接断连（NeoForge 的 codec 会在解码阶段拒绝）。
