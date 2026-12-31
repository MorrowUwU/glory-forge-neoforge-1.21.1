# M4 落地记录（打磨九宫格）

## 1. 数据模型

- 新增 `polish/PolishRecord(int qualityTier, float quality, int elapsedMs, long gridSeed)`（Codec 持久化）：
  `qualityTier`：3 优 / 2 良 / 1 差（0 仅用于“未打磨/失败”占位）；`elapsedMs` 为服务端 tick 用时；
  `gridSeed` 为本次九宫格排列种子。
- `PartState` 新增末位字段 `PolishRecord polish`（可空）：保留 9 参便捷构造器（`polish=null`，旧调用点/旧数据兼容）；
  `CODEC` 用 `PolishRecord.CODEC.optionalFieldOf("polish")`，**未打磨时不写该字段**，旧数据解析为 `null`；
  新增 `withPolish(...)` / `polished()`；`withTransform` / `withFills` 均保留 `polish`。
- `WorkbenchSession.withPartPolish(partId, record)`：不可变替换并 `revision + 1`，部件不存在或记录为空返回 `Optional.empty()`。
  已打磨不可覆盖的业务约束在 `PolishService` 里先校验（本方法只做数据替换）。
- **顺手修复 M3 遗留 bug**：`MaterialFill.CODEC` 原先把 `Optional<String>` 的 xmap 结果映射成裸 `null` 作为
  `RecordCodecBuilder` 字段，`group` 为 null 时（`allocate` 产生的普通填充）解码会触发 DFU `Optional.of(null)` NPE，
  导致带未分组填充的会话读档失败；改为字段保留 `Optional`、`apply` 里 `orElse(null)`（单测已覆盖）。

## 2. 纯逻辑（`polish` 包，两端共用）

- `PolishGrid`：
  - `arrangement(seed)`：自实现 SplitMix64 + Fisher–Yates，把 1..9 排列到 9 个格子（不依赖 `java.util.Random`，跨 JVM 确定）；
  - `expectedOrder(seed)`：正确点击顺序（格子下标序列，第 k 项是数字 k+1 所在格子）；
  - `isValidOrder(seed, byte[] order)`：长度必须为 9 且逐项等于 `expectedOrder(seed)`（缺次/重复/伪造/越界全部拒绝）。
- `PolishQuality`：
  - `Params(qualityFull, qualityGood, qualityPoor, fullThresholdMs, goodThresholdMs)`；
  - `evaluate(elapsedMs, params)`：`≤ fullThreshold → tier 3 / qualityFull`；`≤ goodThreshold → tier 2 / qualityGood`；
    其余 `tier 1 / qualityPoor`；负用时按 0 处理。

## 3. 服务端流程（`PolishService`，服务端主线程）

```
C2SRequestPolishStartPayload(partId)
  → NetGuards.workbench（容器菜单→BlockUIHolder→BE→isStillValid→限速）
  → 阶段必须 EDITING；无未过期的 PendingPolish；部件存在；part.polish()==null（否则 polish_used“不可恢复”）
  → attemptId = f(now, revision, partId)；seed = player.getRandom().nextLong()
  → BE.pendingPolish = PendingPolish(attemptId, partId, seed, startTick=now, expires=now+1200 ticks(60s))（transient，不持久化）
  → S2CPolishStartPayload(attemptId, seed, arrangement(seed), 3 档品质 + 2 个阈值)

C2SSubmitPolishPayload(attemptId, order, clientElapsedMs)
  → pending 存在且 attemptId 匹配、未过期（否则 polish_expired）
  → 阶段 EDITING、部件仍存在且未打磨
  → PolishGrid.isValidOrder(seed, order)（否则 polish_failed；本次挑战作废，不消耗槽位）
  → elapsedMs = max(0, now - startTick) × 50（客户端 elapsedMs 仅 DEBUG 日志）
  → tier/quality = PolishQuality.evaluate(elapsedMs, [polish] 配置)
  → session.withPartPolish(partId, PolishRecord(tier, quality, elapsedMs, seed))
  → 清 pendingPolish → setSession（BE update tag 回同步客户端）
  → S2CPolishResultPayload(true, quality, tier) + S2CNoticePayload("glory_forge.msg.polish_done", "quality=.. tier=.. elapsed=..ms")
失败：S2CPolishResultPayload(false, 0, 0) + S2CNoticePayload(原因 key, error=true)
```

- 重开界面（`prepareForOpen`）会清空 `pendingPolish`（放弃挑战、不消耗槽位，可立即重新开始）。
- 有未过期打磨挑战时 `AssemblyService.requestAssembly` 拒绝（`glory_forge.msg.polish_in_progress`），避免与迷宫互斥状态冲突。
- “槽位不可恢复”：`polish != null` 的部件再次 `requestStart` 直接 `polish_used`。挑战超时/顺序错误只清挑战，部件仍可重试。

## 4. 属性结算接入（`AttributeResolver`）

- 每个部件取 `polishMultiplier = part.polish() == null ? 1.0 : part.polish().quality()`；
- `partValue(a) = partFill(a) × 满填特殊加成 × lossCoef(part) × polishMultiplier`，再乘迷宫 `quality` 后加武器类型加成；
- 耐久公式同样被 `polishMultiplier` 缩放后 `floor(× durabilityMultiplier)`；
- 武器类型加成不受打磨影响。
- 打磨后属性即时反映：结果写入 BE 会话 → 下次组装/查看时 `AttributeResolver` 直接生效；成品生成仍走 `WeaponFactory`。

## 5. 网络包（M4 新增 4 个，已注册到 `GloryNetwork`）

| 方向 | 包 | 字段 |
|---|---|---|
| C2S | `C2SRequestPolishStartPayload` | `String partId` |
| C2S | `C2SSubmitPolishPayload` | `int attemptId, byte[] order(≤16 字节，正确为 9), int elapsedMs` |
| S2C | `S2CPolishStartPayload` | `int attemptId, long seed, int[9] numbers, float qualityFull/Good/Poor, int fullThresholdMs, goodThresholdMs` |
| S2C | `S2CPolishResultPayload` | `boolean ok, float quality, int tier` |

## 6. 客户端（`ClientWorkbenchUI`）

- 右栏新增 `Polish selected` 按钮 → 发 `C2SRequestPolishStartPayload(selectedId/demo)`。
- 中栏新增九宫格面板（初始隐藏，与 SceneEditor / 迷宫面板互斥）：3×3 `Button` 显示 `numbers[cell]`；
  按 1→2→…→9 点击，点错只提示 `wrong order - next: N` 不推进；9 次完成后发送 `C2SSubmitPolishPayload(attemptId, order, 客户端用时)`；
  收到 `S2CPolishResultPayload` 隐藏面板回到编辑器。
- Inspector 增加 `polish:` 行：未打磨显示 `none`，已打磨显示 `tier N q=0.xx (elapsed ms)`；
  成功结算后由紧随其后的 `S2CNotice` 刷新状态栏并 `refreshLabels()`（此时 BE 同步已带 polish）。

## 7. 测试（86 用例全绿；M4 新增 17 个）

- `PolishGridTest`（7）：1..9 排列、同种子确定性、`expectedOrder` 指向正确格子、正确序列通过、
  长度不足/超长/null 拒绝、重复/越界拒绝、交换顺序/他种子答案伪造拒绝。
- `PolishQualityTest`（5）：0/1199/1200ms→优 1.0；1201/2500ms→良 0.7；2501ms 以上→差 0.4；负用时归零；自定义参数生效。
- `AttributeResolverTest`（+3）：良 0.7 缩放属性与耐久且类型加成不变；差 0.4 × 损耗 × 迷宫品质叠加；多部件各自系数独立。
- `WorkbenchSessionTest`（+2）：`withPartPolish` 只改目标部件/revision+1/空参拒绝/transform·fills·clearFills 保留 polish；
  `PolishRecord` 编解码往返 + 旧数据无 `polish` 字段解析为未打磨、编码省略字段。

## 8. 验收清单对照

- [x] 1-9 随机排列、按序点击；用时映射 1.0/0.7/0.4（阈值走 `[polish]` 配置）
- [x] 服务端校验点击序列完整性（缺次/重复/伪造拒绝）；用时以服务端开始 tick → 提交 tick 为准
- [x] 打磨结果永久写入 `PartState.polish`；已打磨部件再次请求提示“槽位不可恢复”
- [x] 属性结算接入打磨系数（含耐久加权公式），单测覆盖
- [ ] 实机交互（打开工作台点 `Polish selected` 走完 9 格）需本机图形环境确认；本轮只做启动冒烟

## 9. 已知取舍 / 后续

- 一次挑战有效期 60s（硬编码 `PolishService.ATTEMPT_TIMEOUT_TICKS`；后续如需可提升为 TOML 配置）。
- 每个部件只有一个打磨槽位（`PartState.polish` 单条记录），未做多槽位/多轮打磨。
- 面板点击容错：客户端忽略错误点击并由服务端二次校验；未做“点错即失败”的硬核模式。
- M5 替换流程将复用 `withPartPolish` 语义：由 `[replace] resetPolish` 决定替换后是否清空打磨。

## 10. 实机反馈修复：S2C notice/maze_result 解码失败导致断线

- 现象（22:21 实机）：服务端一给客户端发 `glory_forge:notice`，客户端即报
  `Failed decoding custom payload glory_forge:notice: IndexOutOfBoundsException` 并断开连接（踢回标题界面）。
- 根因：`S2CNoticePayload` 与 `S2CMazeResultPayload` 使用了 1.21.1 `FriendlyByteBuf` 继承自 Netty 的
  `writeCharSequence/readCharSequence`（**不带长度前缀、按字节数读**，读写不对称）；先前 M3 冒烟只到主菜单，
  没触发过发包，所以 M3 一直带着这个隐患。
- 修复：两个包改用 `writeUtf(str, 256)` / `readUtf(256)`（VarInt 长度前缀 + UTF-8）。
- 回归：新增 `net/PayloadCodecTest`（4 个用例）——notice ASCII/空 detail 往返、中文+长 detail 经字节切分后重建缓冲往返、
  超 256 字节 detail 在编码端抛错而不是产出坏包、maze_result 往返；并断言解码后缓冲无剩余字节。
- 当前单测总数 **90**，全绿。

## 11. 实机 UI 反馈修复（22:28）：Inspector 文字重叠 + 小游戏弹出式小窗

- 现象：右侧 Inspector 多行文字（`%n` 的单个 Label）行高只算一行，文字压到下方按钮上；迷宫打开时九宫格标题与迷宫标题叠在一起，迷宫按钮无响应。
- 根因：
  1. LDLib2 `Label` 不按 `\n` 自动撑高；多行塞进一个 `Label` 会溢出覆盖后续控件。
  2. 旧版把编辑器/迷宫/打磨三个面板作为 center 的兄弟节点靠 `setVisible` 切换，布局与命中测试互相干扰（隐藏面板/其它子节点抢占或错位）。
- 重构 `ClientWorkbenchUI`：
  - Inspector 拆成 5 个固定高度（11px）单行 Label（title/slot/filled/pos/polish），右栏 `gapRow(2)`；不再使用 `%n`。
  - 迷宫、打磨改为**独立居中弹窗**：根容器上的绝对定位遮罩（`TaffyPosition.ABSOLUTE` + 100%×100% + 半透明黑 `ColorRectTexture(0xB0000000)` + `zIndex(100)`）内居中固定尺寸小窗（`Sprites.BORDER`）；弹窗通过 `root.addChild/removeChild` 动态挂载，退出即移除，不依赖 `setVisible`。
  - 遮罩 `allowHitTest=true` 且 zIndex 最高：弹窗期间拦截全部底层点击，彻底避免按钮互相拦截。
  - 迷宫格尺寸按窗格自适应（≤12px，大迷宫自动缩小）；打磨窗显示 3 档品质提示并重建按钮引用。
  - `PolishService` 成功提示 detail 缩短为 `q=1.00 tier=3 950ms`，避免状态栏超宽。
- 新增 `run-client.bat`（工程根目录双击即可启动客户端，等同 `gradlew runClient`）。
- 启动后 `PartSceneObject` 正常绘制，90 单测全绿（UI 改动不涉及单测逻辑）。

## 12. 材料流程改版（2026-12-24 晚，用户确认）：删除工作台库存，直接消耗玩家背包

- 删除：`WorkbenchSession.materialStockMb` 与 `stockOf/withDeposit/withAllocated`；`C2SDepositMaterialPayload`、`C2SAllocateMaterialPayload`（文件删除、`GloryNetwork` 取消注册）；右栏 `Iron stock` 标签与 `Deposit iron` 按钮。
- 新增：
  - `config/data/MaterialDef` 增加 `items: Map<String, ResourceLocation>`（形态→物品）；`iron.json` 增加
    `"items": {"ingot":"minecraft:iron_ingot","block":"minecraft:iron_block"}`。
  - `material/MaterialForms`（纯函数）：`fillQuote(def, form, remainingMb)`（`units=floor(remaining/unit)`）、
    `exactQuote(def, form, volumeMb)`（蓝图填充：要求整除）、`Quote(itemId, form, units, volumeMb, unitMb)`。
  - `MaterialFill` 增第 4 字段 `form`（block/ingot，可空兼容旧数据）；`BlueprintFill` 增 `form`（Optional，可空）；
    `BlueprintValidator` 拒绝空白 form 字符串。
  - `WorkbenchSession.withPartFill(partId, materialId, volumeMb, group, form)`（不查库存；同材料+形态+group 合并；校验剩余预算）。
  - `C2SFillPartPayload(partId, materialId, form)`；`AssemblyService.fillPart`：计算报价 → 校验主背包+副手物品数量
    → 先算新会话 → 扣物品 → `setSession`；反馈 `notice(filled, "1x iron_block +1000mb")`。
  - 客户端右栏按钮改为 `Fill: Block` / `Fill: Ingot`；新增 Inspector 行 `use: 6x ingot`；无填充显示 `use: -`。
  - 语言键：移除 `no_items/deposited/allocated/alloc_failed`，新增 `filled/fill_failed/not_enough_items`。
- 规则：部件是方块就消耗方块（1000mb/个），是锭就消耗锭（144mb/个）；蓝图 fill 带 `form` 字段。填充时即扣，
  组装只做校验+迷宫+成型（成型后清 fills 防复制）；任何失败不扣物品。
- 背包同步：LDLib2 的 `ModularUIContainerMenu` 不携带玩家背包槽位，扣物品后调用
  `player.inventoryMenu.sendAllDataToRemote()`（containerId=0 → 客户端 `handleContainerContent` 更新 `inventoryMenu`）避免客户端背包残留。
- 测试：新增 `MaterialFormsTest` 5；`WorkbenchSessionTest` 重写填充/合并/预算/旧存档兼容（`materialStockMb` 忽略）/打磨保留等；
  `DatapackCodecTest` 断言 `items` 解析；`BlueprintIOTest` 断言 fill `form` 往返。全部单测 97 个通过（含实际 iron.json 解析测试）。
