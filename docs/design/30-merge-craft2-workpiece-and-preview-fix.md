# 30. 合并 mod.zip 工艺分支（工艺 2.0：锻造试炼 / 部件状态）

## 来源与合并原则
- 合并来源：`C:/Users/14175/Downloads/mod.zip`（`mod/src/main`，335 个文件，含已编译 `glory-forge-0.3.0-1.21.1-r5.jar`）。
- 该压缩包与当前工程同源，已包含 docs/24–29 的数值、材料标签消耗规则、10 种形状与槽位选择；在其之上新增了整套「工艺 2.0」。因此以 **压缩包 `src/main` 覆盖共有文件 + 引入 40 个新文件** 的方式合并，当前工程独有的 `src/test`（41 个测试类）与 `docs` 保留并按新规则适配。
- 不合并压缩包中的过期构建元数据：`resources/META-INF/neoforge.mods.toml`（当前用 `templates/` 展开）、`resources/pack.mcmeta`、`build.gradle`（其依赖使用 `libs/` 本地 jar 与旧版 NeoForge 21.1.244）、`build/libs/*.jar`、`previews/`。

## 合并内容
### 1. 工艺小游戏（`com.morrow.glorymod.craft`）
- `Rules`：工艺配置 `config/glory_craft.json`（首次加载生成默认值；字段非法时回退默认），含难度上限 `caps[.7,.9,1]`、保底/精工/大师品质、锤击/符文/打磨参数、迷宫尺寸、打磨槽 `polishSlots=2`、切换耐久消耗 `switchCost=5`、损坏锁定 `durabilityLock=1`、`polishBonus=0.25`、`integrityExponent=1` 等；`Runes` 四个符文模板（裂锋/恒钢/疾掘/风羽 → `edge_plate/steel_plate/dig_plate/wind_plate` + 附魔效果/减重）。
- `Trial`：纯确定性试炼规则（两端同一套）；`forge` 摆锤区间、`rune` 迷宫逐格移动、`polish` 九点顺序 + 陷阱/奖励；输入仅按键/格子/毫秒与种子，不接受客户端分数。
- `TrialChecks`：不启动游戏的确定性回归入口（3 档 × 256 种子）。
- `CraftPacket` / `CraftServer` / `CraftScreen`：单一双向 JSON 载荷（`glory_forge:craft`，≤1024 字节请求），服务端按操作 `open/start/key/cancel/take` 校验（工作台守卫、容器/距离、延迟与漂移容差、修订号、扣料校验），客户端为叠在工作台上的独立 `Screen` 层，不关闭原容器。
- 结算：`forge` 成功后由 `AssemblyService.forge` 一次性验料/扣料并生成成品放入工作台台面（`WeaponWorkbenchBlockEntity.workpiece`）；`rune/gem/glow/sparkle/repair/replace` 直接改主手或台面武器部件。
- 旧流程：`C2SRequestPolishStartPayload` / `C2SSubmitPolishPayload` 不再注册；`C2SMazeSubmitPayload` 仅回「迷宫已过期」；`WeaponRefineService` 的 `polish/socket_gem/remove_gem` 返回「请使用新工艺面板」；`C2SRequestAssemblyPayload` 改为打开锻造试炼（`AssemblyService.requestAssembly` → `CraftServer.open(forge)`）。

### 2. 部件状态 `Finish` 与能力倍率
- `part/Finish`：`integrity(0..1)`、`uses`、`rune/effect/level`、`lightness`、`quality`、`point`（贴纸面/UV 格）、`glow`、`sparkle`；`PartState` 增加 `finish`（CODEC 可选默认 `Finish.NEW`）与 `withFinish/uses()`。
- `PartState.powerOf(Finish, PolishRecord)`（`power()` 委托）：`完整度^integrityExponent × (1 + 打磨品质 × polishBonus)`；未打磨只受完整度影响。`AttributeResolver` 三处品质系数改用 `part.power()`。
- 结算品质 `quality < 1` 时不享受材料特殊加成（`fullBonusMultipliers` 置空、满填加成同样要求 `quality>=1`）；宝石 `weight` 归入重量并按 `quality` 缩放；部件重量乘 `(1 - finish.lightness())`。
- `GemInlay` 新增 `point`（默认 22）；`MaterialDef` 新增 `repairDurability`(100)、`integrityLoss`(0.05)、`gemSlots`(-1 → 用 `GEM_MAX_PER_PART`)、`hardness`(2)，旧构造器保留；7 个材料 JSON 补这四个字段。
- `ModularWeaponItem`：不可附魔/铁砧附魔/铁砧修复；`damageItem/setDamage` 将耐久下限锁在 `durabilityLock`；损坏时禁用 `canPerformAction/use/useOn/interactLivingEntity/canAttackBlock`；tooltip 增加品质档位（普通/优良/卓越/完美）与逐部件完整度、铭文、损坏提示，属性按 `Care.scaled` 显示。
- `Care`（`@EventBusSubscriber`）：`broken/factor/scaled/refresh/repair/worn/details`；损坏禁止攻击与铁砧操作；`factor` 在耐久低于 `decayAt` 比例后线性衰减到 `minPower`；`repair` 按材料 `repairItem/repairDurability` 计算修复清单，修复时每部件按材料 `integrityLoss` 扣完整度。`WeaponToolComponents` 在 `<1` 时同步缩放属性/挖掘速度/禁用连锁。
- `FormService`：损坏禁止变形；切换形态消耗 `switchCost` 耐久。
- `MaterialCostCalculator.computeStrict`：任一材料无法计价即整单无效（`compute` 回退空表）；`AssemblyService.forge` 用其严格校验并支持追加道具（额外锤/保底等）。

### 3. 台面方块、纸本蓝图与视听反馈
- `WeaponWorkbenchBlock`：新增 `facing` 水平朝向（放置/旋转/镜像 + 体素形状，`blueprint_table` 4 向斜面形状）；客户端 ticker 驱动 `BenchEffects.tick`；移除方块掉落台面 `workpiece`；右键逻辑统一到 `openEditor`（`accessible` 校验台面归属、异常兜底提示与日志）。
- `BenchEffects`：服务端 `blockEvent(73)` 触发客户端 18 tick 工具动画与粒子/音效（`WORK/DONE/FAIL`）。
- `BenchToolRenderer`：为工作台/绘制台注册方块实体渲染器，渲染 `block/stylus`（绘图笔）与 `block/smith_hammer`（锻锤）两个独立模型并按 `BenchEffects.tip` 轨迹运动。
- `PaperPlans`：绘制台手持纸右键「出图」生成 `weapon_blueprint`（写入 `CUSTOM_DATA.GloryPlan` 蓝图副本、手持锚点/姿态，上限 500KB）；锻造台手持蓝图右键载入设计（并复位材料计划）；`BenchHints` 在准星下方按目标方块/手持物显示操作提示。
- 新物品与资源：`weapon_blueprint`（武器蓝图）、`edge_plate/steel_plate/dig_plate/wind_plate` 四个符文模板（贴图、模型、合成配方）；`blueprint_table/weapon_workbench` 新体素方块模型与朝向 blockstate、`smith_hammer/stylus` 模型、`bench_*.png` 贴图、`loot_table/blocks/blueprint_table.json`、`recipe/*.json`、`advancement/recipes/stations.json`、`tags/block/mineable/*`、中英文本地化（`bench.glory_forge.*` 等）。
- `PartMeshRenderer.stickers/decal`：在 `Finish.point` 指定面上以 `entityCutoutNoCull` 贴符文/宝石小图标（微偏移防 z-fighting，符文 `glow`/宝石 `sparkle` 用满亮度）；`PartSceneObject`、`WeaponBlueprintRenderer` 与 `PartMeshRenderer` 接入；`ClientWorkbenchUI` 精修页改为「九点打磨 / 铭文·符文沟槽 / 光效开关 / 修复 / 更换材料」入口并支持 Shift 材料详情。

### 4. 预览修复（合并时发现并修正）
- 压缩包 `ClientWorkbenchUI.ensurePreview` 延迟创建场景时只调用 `createScene(...).setTickWorld(false)` 而未登记渲染核心，LDLib2 `Scene` 不会调用世界渲染回调，导致工作台/精修页 3D 预览空白。
- 修复：保留「延迟初始化 + 不滴答世界」，仅登记锚点周围 3×3×3 的最小渲染核心（`previewCore(anchor)`）并 `useCacheBuffer()`；实机冒烟确认预览正常显示部件与平台。
- `ReplaceService.replacePart(parts, partId, replacement)` 工具方法恢复（旧测试依赖）。

## 验证
- 全量单测 **270/270** 通过：原 267 项按新规则更新 4 处断言（`AttributeResolverTest` 打磨 → 能力倍率、品质 <1 不享特殊加成；`ReplaceTest` 换材后重量按新公式重算），新增 `craft/CraftTrialTest`（3 档 × 256 种子确定性、十锤/九点/陷阱奖励/错误输入、`powerOf` 公式）。
- 实机冒烟 **8/8 PASS**（`runClient --quickPlaySingleplayer smoke_world`）：模组加载与配方 6 条齐全 → 服务端写入入门剑蓝图与铁块材料计划打开锻造台 UI（3D 预览截图正常）→ 请求组装弹出工艺面板 → `CraftScreen` 进入锤击试炼（4 锤）→ 自动按摆锤绿区完成试炼并结算，成品置于台面 → 重新打开工作台进入精修模式（完整度/铭文/光效/打磨入口与「完成并取走」可见）→ `take` 将武器放入背包、台面清空。
- 冒烟后已还原 `build.gradle`、`GloryForgeClient.java`、`run/options.txt`，删除 `SmokeRunner.java`、测试世界、`build/smoke-*`、`build/moddev/clientRunProgramArgs.txt` 与运行生成的 `run/config/glory_craft.json`；`prepareClientRun` 参数无 quickPlay。
