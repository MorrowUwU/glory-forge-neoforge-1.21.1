# M6 落地记录（形态系统 + 工具能力 + 动画 + 按键）

## 1. 数据模型

- 新增 `weapon/WeaponForm(ResourceLocation weaponType, String animationId, Map<String, TransformData> partTransforms)`：
  一个形态绑定一个 `weaponType`（决定属性加成与 ItemAbility 整包）、切换动画键与各部件在该形态下的 Transform。
- 新增 `weapon/WeaponForms(List<WeaponForm> forms, int currentIndex, Map<String, Map<String, Double>> partBaseAttributes)`：
  武器可用形态表、当前形态、每部件“成型期基础属性”（含材料/满填/损耗/打磨/迷宫品质，**不含**武器类型加成）。
- 新 DataComponent `glory_forge:weapon_forms`（`ModDataComponents.WEAPON_FORMS`，持久化 + `ByteBufCodecs.fromCodecWithRegistries` 同步）。
- `AttributeResolver.resolvePartBase(parts, quality, lossParams)`：逐部件基础属性（四舍五入 3 位），损耗超限部件不贡献。
- `WeaponFactory.create` 写入形态表：形态 0 = 当前 `weaponType`（部件保持现有 Transform）；其余形态来自数据包其他
  `weapon_types`（按 id 排序），部件变换用演示规则 `alternateTransform(t, 35°)`（绕 Z 35°、上移 0.08、缩放 0.86/1.12/0.86，保证合法）。
  `WeaponFactory.applyDurability(stack, stats)` 统一写 `MAX_DAMAGE`。
- `ModularWeaponItem implements GeoItem`：`createGeoRenderer` 返回 `GeoItemRenderer`（模型 `client/render/WeaponGeoModel`，
  资源 `assets/glory_forge/geo/modular_weapon.geo.json` 与 `animations/modular_weapon.animation.json`，贴图暂用 `minecraft:textures/item/iron_sword.png`）；
  `registerControllers` 注册控制器 `"form"` 与 `triggerableAnim("switch", RawAnimation.begin().thenPlay("switch"))`；
  `GloryCommonSetup` 在 `FMLCommonSetupEvent` 调用 `GeoItem.registerSyncedAnimatable(ModItems.MODULAR_WEAPON.get())`。

## 2. 切换五步固定顺序（`form/FormSwitcher`，纯函数）

1. 剥离旧 `weaponType` 加成（基础取自 `partBase`，本身不含类型加成；结果不包含旧加成与旧能力）；
2. 按部件位移继承（`form/AttrInheritance`）：静止 × `[form] staticInherit`（默认 0.50）、移动 × `[form] movedInherit`（默认 1.00）；
   位移判定 `isMoved(old,new,epsilon)`：位置距离 > eps 或四元数差异 `1-|dot|` > eps 或缩放差 > eps；
3. 写入新形态属性（继承后的基础值）；
4. 施加新 `weaponType.attributeBonuses`，耐久再做 `floor(× durabilityMultiplier)`；
5. 整包替换 ItemAbility 列表（新类型 `abilities` 原样替换，旧能力不残留）。
- 返回 `Result(ok, stats, trace)`，`trace` 记录五步日志（`FormService` 写 INFO 日志便于验收）。

## 3. 时间轴与端点浮空（`form/FormTimeline`、`form/FloatingCheck`）

- `FormTimeline(id, durationTicks, tracks(Keyframe...), markers)`：关键帧（tick + pos/quat/scale）与 `commit_form` 标记；
  `commitTick(fallback)` 取最早 `commit_form` 并夹在 `[0, durationTicks]`；`sample(partId, tick, fallback)` 线性插值；`trackFor` 先精确 partId 再通配 `"*"`。
- 演示时间轴 `demoSwitch()`：14 ticks（0.7s），tick 7 `commit_form`（formId=axe），通配轨道 3 个关键帧；动画键 `"switch"`。
- `FloatingCheck.isEndpointValid(parts, tolerance)`：只校验端点（切换前/后的静态部件树，过程不判）；魔法部件（`allowFloating`）豁免；
  非魔法部件必须与至少一个其他部件 AABB 接触（间距 ≤ `[form] floatingTolerance`，忽略旋转，与 OverlapValidator 一致）；单部件视为整体通过。

## 4. 服务端流程（`form/FormService`，服务端主线程）

```
C2SRequestFormSwitchPayload（默认按键 V）
  → RateLimiter.tryAcquire
  → 手持必须是 ModularWeaponItem，且有 WEAPON_STATS / ASSEMBLY_PROGRESS / WEAPON_FORMS，forms.size() ≥ 2
  → 动画锁：若 [form] lockDuringAnimation 且 now < pending.lockUntilTick → actionbar form_locked
  → target = forms[(currentIndex+1) % n]；目标 weaponType 必须存在于数据包
  → 目标部件树 = 当前部件按 targetForm.partTransforms 应用 Transform；逐部件算 moved
  → FloatingCheck 校验切换前、切换后两个端点（失败 → form_floating）
  → FormSwitcher.switchForm(...)（失败 → form_failed）
  → 记录 PendingSwitch(commitTick = now + timeline.commitTick(7), lockUntilTick = now + 14)
  → GeoItem.getOrAssignId + 同步背包（sendAllDataToRemote）→ ModularWeaponItem.triggerAnim(player, id, "form", "switch")
  → actionbar form_switching

ServerTickEvent.Post
  → 对每个 PendingSwitch：now ≥ commitTick 且未提交 → apply：
      写 WEAPON_STATS（新属性/能力/目标 weaponType）、WEAPON_FORMS（currentIndex+1）、
      ASSEMBLY_PROGRESS（weaponType=目标类型、parts=目标部件树、revision+1）、MAX_DAMAGE 并把伤害夹到 < max；
      setChanged + inventoryMenu.sendAllDataToRemote；INFO 日志记录 attributes/abilities/trace；actionbar form_switched
  → now ≥ lockUntilTick 清除 pending（动画期间拒绝再次切换；重开/退游清理）
```
- 失败/锁定均不修改物品；动作栏消息走原版 `displayClientMessage(Component.translatable(key), true)`。

## 5. 按键（客户端）

- `client/input/ModKeyMappings.SWITCH_FORM`：默认 `V`（`GLFW_KEY_V`），category `key.categories.glory_forge`，可在控制设置改键。
- `ClientKeyEvents`（MOD 总线，Dist.CLIENT）注册按键；`ClientInputHandler`（GAME 总线，Dist.CLIENT）在 `ClientTickEvent.Post`
  消费 `consumeClick()` 后发送 `C2SRequestFormSwitchPayload`。

## 6. 工具能力与斧形态砍树

- `ModularWeaponItem.canPerformAction` 已读 `WeaponStats.abilities()`（形态切换整包替换后，旧形态能力自然返回 false）。
- `tool/TreeFeller`（GAME 总线 `BlockEvent.BreakEvent`）：手持银武且 `abilities.contains("axe_dig")`、当前 `weaponType.canFellTree()==true`、
  破坏 `minecraft:logs` 时，按 6 邻接 BFS 收集连通原木（上限 `[tool] fellTreeMaxBlocks` 默认 64）；第 1 块由原版流程破坏，
  其余 `level.destroyBlock(pos, true, player)` 逐块掉落，每块 `tool.hurtAndBreak(1, serverPlayer, MAINHAND)`；潜行时禁用；递归守卫防重入。
- `GloryConfig` 新增 `[tool] fellTreeMaxBlocks = 64`（1..256）。

## 7. 数据包/网络/资源

- 网络：新增 `C2SRequestFormSwitchPayload`（空载荷，`glory_forge:request_form_switch`），注册于 `GloryNetwork`。
- 资源：新增 `assets/glory_forge/geo/modular_weapon.geo.json`、`assets/glory_forge/animations/modular_weapon.animation.json`；
  中英文语言新增按键名/分类与 8 条形态提示。
- 现有数据包 `weapon_types/sword.json`（abilities `sword_dig,sword_sweep`，attack+1.0 / attackSpeed-2.4）与
  `axe.json`（abilities `axe_dig,axe_strip,axe_scrape,axe_wax_off`，attack+2.0 / attackSpeed-2.9，canFellTree=true）作为双形态数据来源。

## 8. 测试（124 全绿，M6 新增 19 个）

- `form/FormTimelineTest`（4）：演示时间轴 duration/commit_form/通配轨道、关键帧线性插值与端点夹取、最早 commit_form 与边界夹取、精确轨道优先与无轨道回落。
- `form/AttrInheritanceTest`（3）：位置/旋转/缩放位移判定、移动/静止不同继承系数、参数夹取与缺失标记按静止。
- `form/FormSwitcherTest`（4）：剑→斧五步顺序 + 旧能力不残留 + trace 顺序；反复切换不叠加旧类型加成；耐久乘数后 floor；未知类型失败。
- `form/FloatingCheckTest`（4）：单部件通过、远离的非魔法部件失败、接触/容差生效、魔法部件豁免。
- `weapon/WeaponFormsTest`（3）：WeaponForms 编解码往返/当前形态/越界索引、`alternateTransform` 合法且判定为移动。
- `material/AttributeResolverTest`（+1）：`resolvePartBase` 不含类型加成、应用品质、损耗超限不贡献。

## 9. 验收对照

- [x] 切换顺序可日志验证（INFO `Form switch scheduled ... trace=[1..5]` 与 `Form switched ... attributes/abilities/trace`）
- [x] 切换后旧形态 ItemAbility 不残留（FormSwitcher 单测断言仅含目标 abilities）
- [x] 动画期间锁定（commit/lock 窗口内再次请求返回 `form_locked`；`isLocked` 可查）
- [x] 仅校验动画前后端点浮空；魔法部件豁免（FloatingCheck 单测；FormService 只对前后部件树各调一次）
- [x] 斧形态可砍树（TreeFeller 监听原木破坏；6 邻接 BFS + 64 上限 + 每块 1 耐久 + 潜行禁用）
- [ ] 实机验证（手持银武按 V：应播放 GeckoLib `switch` 动画、属性/能力/最大耐久在 tick 7 更新、旧斧能力消失、斧形态砍树）需本机图形环境；本轮做启动/资源加载冒烟

## 10. 已知取舍 / 后续

- 形态表原型由数据包 `weapon_types` 生成（`sword` ↔ `axe`），第二形态的部件变换用演示规则（整机旋转/缩放）；
  完整“蓝图 `manifest.forms` + 每个形态独立部件 Transform + 动画 JSON 轨道/`commit_form` 解析”放在 M8 蓝图编辑器接入。
- 未做多形态状态同步 S2C 包：属性改动通过 `inventoryMenu.sendAllDataToRemote()` 同步物品组件；动画由 GeckoLib 自带网络包触发。
- Geo 模型/动画 JSON 为最小演示资源（单骨骼 blade 立方体 + 0.7s 旋转上移动画），美术资源后续替换。
- 形态切换动画锁定为玩家级（按 UUID 的 pending 表）；服务器重启/玩家离线会清空 pending，不会留下半切换状态（物品仅在 commit 时写入）。
- 多部件武器的静态/移动混合继承已由纯逻辑与单测覆盖；演示单部件武器在切换时因演示变换判定为移动（100% 继承）。

## 11. 启动冒烟（23:29）

- `runClient` 启动到标题界面，日志确认：
  - `Registered key mapping: switch_form (default V)`
  - `Registered modular weapon as synced GeckoLib GeoItem`
  - 无 ERROR / 资源解析异常（GeckoLib geo/animation 资源无报错；唯一 WARN 为 LDLib2 自带 sync_bench 方块模型缺失）。
- 冒烟后已关闭测试客户端；按 V 的实际动画/属性切换/砍树需本机进存档验证（手持银武按 V）。
