# M3 落地记录（材料 / 校验 / 迷宫 / 成品）

## 1. 数据与物品

- `PartState` 新增 `links: List<PartLink>`（默认空，兼容旧 NBT）；新增 `withFills/remainingMb`。
- `WorkbenchSession` 字段扩展为：`blueprintId, weaponType, requiredSlots, parts, materialStockMb, phase(EDITING|MAZE), revision`；
  方法：`withDeposit / withAllocated / withPhase / withClearedFills`。旧存档缺省字段按默认值补齐。
- 物品 `glory_forge:modular_weapon`（`ModularWeaponItem extends Item`）：
  - DataComponent：`glory_forge:assembly_progress`（AssemblyProgress：blueprintId/weaponType/parts/revision）、
    `glory_forge:weapon_stats`（WeaponStats：attributes/abilities/weaponType/quality），持久化 Codec + `ByteBufCodecs.fromCodecWithRegistries` 网络同步；
  - `canPerformAction(ItemStack, ItemAbility)` 读 `WeaponStats.abilities()`（即需求中的 ToolActions，1.21.1 为 ItemAbility）；
  - `WeaponFactory.create` 同时写入原版 `DataComponents.MAX_DAMAGE = floor(durability)`、`DAMAGE=0`。
- `PartTreeHash`：对部件树规范串做 FNV-1a 64（变换量化 0.001；用于会话↔物品关联）。

## 2. 组装服务端流程（AssemblyService）

```
deposit(materialId)   : 扫描背包 IRON_INGOT×144 / IRON_BLOCK×1000 → 消耗物品 → session.withDeposit
allocate(partId, mat, mb): clamp(请求, 库存, 部件剩余预算) → withAllocated（同材料合并）
requestAssembly       : 阶段/过期检查 → AssemblyRules.validate（必需槽位→连通→重叠→损耗）
                        → 通过：生成 attemptId+seed（Random）+ 60s 过期 + faces = 6 × 部件数
                        → phase=MAZE，下发 S2CMazeStartPayload（含全部迷宫参数，客户端不可改难度）
submitMaze(attemptId, moves[], reportedCollisions):
                        服务端用同 seed 重建迷宫 → MazeReplay 逐步重放
                        拒绝：attempt 失效/过期、moves 超 maxSteps、方向非法、重放碰撞数 ≠ 上报、未到终点
                        通过：quality = clamp(1 - collisions*penalty, floor, 1.0)
                              → AttributeResolver.resolve(parts, weaponType, quality, lossParams)
                              → WeaponFactory.create(...) → 放入背包（满则掉落）
                              → session.withClearedFills()（清空部件填充，防重复组装复制材料/属性）
```

- 迷宫复杂度：`level = faces / facesPerLevel`，`cols/rows = min(max, base + 2*level)`；完美迷宫（DFS carve）保证 start→goal 必达。
- `wallDensity` 配置暂未使用（完美迷宫按尺寸控难度），留待后续难度调优。
- 重叠判定：AABB 相交体积 / 较小部件体积（忽略旋转，M3 近似）。

## 3. 网络包（M3 新增）

| 方向 | 包 | 说明 |
|---|---|---|
| C2S | `C2SDepositMaterialPayload(materialId)` | 存入铁材（原型只支持 `glory_forge:iron`） |
| C2S | `C2SAllocateMaterialPayload(partId, materialId, volumeMb)` | 截断 + 预算校验后填充 |
| C2S | `C2SRequestAssemblyPayload()` | 请求进入迷宫组装 |
| C2S | `C2SMazeSubmitPayload(attemptId, byte[] moves, collisionCount)` | moves 上限 4096 字节 |
| S2C | `S2CMazeStartPayload(...)` | seed/faces/全部迷宫参数/penalty/floor |
| S2C | `S2CMazeResultPayload(ok, quality, collisions, messageKey)` | 结算 |
| S2C | `S2CNoticePayload(messageKey, detail, error)` | 校验失败/存入/填充反馈 |

统一守卫 `NetGuards.workbench(ServerPlayer)`：`ModularUIContainerMenu` → `BlockUIHolder` → BE → `isStillValid` → 令牌桶限速。

## 4. 客户端 UI（ClientWorkbenchUI）

- 右栏新增：库存 Label、`Deposit iron` / `Fill selected` / `Assemble` 按钮、状态栏；收到 S2C 后刷新标签。
- 迷宫面板（与 SceneEditor 互斥可见）：用 `ColorRectTexture` 小方格渲染（墙/路/玩家蓝/终点金）+ Up/Right/Down/Left 按钮；
  本地记录 moves 与碰撞数，到达终点自动提交 `C2SMazeSubmitPayload`；结算后切回编辑器并刷新填充/库存显示。

## 5. 已知取舍 / 待办

- 材料存入只支持铁（`minecraft:iron_ingot` / `iron_block` → `glory_forge:iron`）；通用材料→物品映射留到蓝图/配方阶段。
- 面数按“每标准方块部件 6 面”计；接入 `BakedPartMesh` 后改为真实面数。
- 重放判定到达终点后即提交；未做“失败后重试同一 attempt”，失败/过期后阶段回到 EDITING 需重新点击组装。
- M4 打磨、M5 替换、M6 形态/M5+ 工具行为未实现（`WeaponStats.abilities` 已可被 `canPerformAction` 读取）。
