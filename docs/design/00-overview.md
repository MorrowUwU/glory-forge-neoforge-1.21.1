# Glory Forge 设计总览（M0 前基线）

> 状态：待确认。本文只描述设计，不含实现代码。确认后再按里程碑分阶段实施。
> 适用版本：Minecraft 1.21.1 / NeoForge 21.1.268 / Java 21 / LDLib2 2.2.52 / GeckoLib 4.9.6。

## 0. 环境与 API 核对结论（已实测）

| 项 | 结论 |
|---|---|
| JDK | `JAVA_HOME=E:\java\jdk-21_windows-x64_bin\jdk-21.0.7`，`gradle.properties` 中 toolchain 锁 21 |
| NeoForge | 从 21.1.209 升到 **21.1.268**（LDLib2 2.2.52 的 `neoforge.mods.toml` 要求 `[21.1.216,)`；GeckoLib 4.9.6 要求 `[21.1.150,)`） |
| LDLib2 | 锁 **2.2.52**，仓库 `https://maven.firstdark.dev/snapshots`，坐标 `com.lowdragmc.ldlib2:ldlib2-neoforge-1.21.1:2.2.52:all`（1.21.x 必须 `:all`） |
| GeckoLib | 锁 **4.9.6**，仓库 `https://dl.cloudsmith.io/public/geckolib3/geckolib/maven`，坐标 `software.bernie.geckolib:geckolib-neoforge-1.21.1:4.9.6` |
| 依赖声明 | `neoforge.mods.toml` 已加 `ldlib2 [2.2.52,)` 与 `geckolib [4.7,)`，均 `required`、`AFTER` |
| 编译验证 | `./gradlew compileJava` 已成功（首次 6m50s，增量 5s） |
| 网络修正 | 本机 `maven.neoforged.net` 被污染解析不可达：① `~/.gradle/init.d/neoforged-mirror.gradle` 把该仓库重写到 `https://maven.neoforge.far1sh.cn`（覆盖 MDG 私有 detached 配置）；② 镜像缺的 `net.neoforged:minecraft-dependencies:1.21.1` 由 `tools/gen-minecraft-dependencies.mjs` 从 Mojang 官方版本清单重建到工程 `local-maven/` |

### 两处必须纠正的 API 事实（直接影响需求 1/6/13/14）

1. **NeoForge 21.1.268 没有 `ToolActions` 类**。1.21.1 对应体系是
   `net.neoforged.neoforge.common.ItemAbilities`（常量：`AXE_DIG / PICKAXE_DIG / SHOVEL_DIG / HOE_DIG / SWORD_DIG / AXE_STRIP / AXE_SCRAPE / AXE_WAX_OFF / SHOVEL_FLATTEN / SHOVEL_DOUSE / SWORD_SWEEP / HOE_TILL / SHEARS_* ...`）
   与 `ItemStack#canPerformAction(ItemAbility)` → `Item#canPerformAction(ItemStack, ItemAbility)`（默认 `false`，各物品覆写）。
   `ItemAbility.CODEC` 是 `Codec<ItemAbility>`（按 name 字符串），可直接用于数据包 JSON 与 DataComponent。
   设计中的“ToolActions 整包替换”落地为：**每形态一份 `Set<ItemAbility>`，切换时整体替换**；另有 vanilla `DataComponents.TOOL`（`Tool` record：rules/defaultMiningSpeed/damagePerBlock）同步替换，决定挖掘速度与“正确工具”判定。
2. **`BlockUIMenuType.openUI(ServerPlayer, BlockPos)` 要求 `Block` 实现 `BlockUIMenuType.BlockUI`，而不是 BlockEntity**（已用字节码确认：`blockState.getBlock() instanceof BlockUIMenuType.BlockUI`）。
   满足“BlockEntity 实现 `IContainerUIHolder`”的写法是：
   - `WeaponWorkbenchBlock extends BaseEntityBlock implements BlockUIMenuType.BlockUI`，`createUI(BlockUIHolder h)` → 取 `h.player().level().getBlockEntity(h.pos())` 强转 `WeaponWorkbenchBlockEntity` 后委托 `be.createUI(h.player())`；
   - `WeaponWorkbenchBlockEntity implements IContainerUIHolder`：`ModularUI createUI(Player)`、`boolean isStillValid(Player)`；
   - 右键（`useWithoutItem`，服务端）调用 `BlockUIMenuType.openUI(serverPlayer, pos)`。
   - LDLib2 用内置 `LDMenuTypes.BLOCK_UI`（`MenuType<ModularUIContainerMenu>`），且其 `ClientProxy` 已通过 `RegisterMenuScreensEvent` 注册 `ModularUIContainerScreen`，**不需要我们再注册 MenuType / Screen**；`ModularUIContainerMenu`、`ModularUIContainerScreen` 直接由 LDLib2 提供。若二期需要带自定义槽位的菜单，再用 `DeferredRegister<MenuType<?>>` 注册。

---

## 1. 模块清单

| # | 模块（包） | 职责 | 关键类 | 里程碑 |
|---|---|---|---|---|
| 1 | `registry` | 注册方块/物品/BlockEntity/DataComponent/CreativeTab/网络 | `GloryForge`（主类）、`ModBlocks`、`ModItems`、`ModBlockEntities`、`ModDataComponents`、`ModCreativeTabs` | M0 |
| 2 | `config` | 服务端 TOML；数据包 JSON 注册表（材料/武器类型/部件模板） | `GloryConfig`、`GloryDatapackReloadListener`、`MaterialRegistry`、`WeaponTypeRegistry`、`PartTemplateRegistry` | M0/M1 |
| 3 | `blueprint` | `.gfblueprint` ZIP 读写、校验、版本迁移、部件树与蓝图纯函数编辑、服务端操作白名单 | `Blueprint`、`BlueprintPart`、`BlueprintEdits`、`BlueprintIO`、`BlueprintValidator`、`BlueprintService` | M1/M8 |
| 4 | `geometry` | 网格/材质/UV 三段分离的多面体几何模型、操作与烘焙、射线拾取 | `PartMeshData`、`MeshJson`、`MeshOps`、`UvOps`、`BakedPartMesh`、`MeshRaycast` | M1/M2/M8 |
| 5 | `material` | 材料定义、体积预算、损耗模型、属性与特殊加成解析 | `MaterialDef`、`VolumeBudget`、`LossModel`、`AttributeResolver`、`SpecialBonusDef` | M1/M3 |
| 6 | `part` | 部件状态、部件树、连接图与重叠校验、打磨结果、哈希 | `PartState`、`PartTree`、`PartConnections`、`ConnectivityValidator`、`OverlapValidator`、`PartTreeHash` | M1/M3 |
| 7 | `assembly` | 组装会话、迷宫生成/回放校验、品质乘数、成型 | `AssemblySession`、`MazeGenerator`、`MazeRules`、`MazeReplay`、`QualityMath`、`AssemblyService` | M3 |
| 8 | `polish` | 九宫格打磨会话、用时→品质 | `PolishSession`、`PolishRules` | M4 |
| 9 | `replace` | 部件替换流程（复用组装；重置打磨；对比数据） | `ReplaceService`、`ReplacePreview` | M5 |
| 10 | `weapon` | 成品物品、DataComponent、属性与工具能力、成品生成 | `ModularWeaponItem`、`AssemblyProgress`、`WeaponStats`、`WeaponFactory`、`WeaponAbilities` | M3 |
| 11 | `form` | 多形态武器：形态定义、切换流程、属性继承、时间轴、浮空校验 | `FormState`、`FormSwitcher`、`FormTransition`、`AttrInheritance`、`FormTimeline`、`FloatingCheck` | M6 |
| 12 | `workbench` | 工作方块/BlockEntity、会话与部件状态序列化（材料直接从玩家背包消耗，不设库存） | `WeaponWorkbenchBlock`、`WeaponWorkbenchBlockEntity`、`WorkbenchSession` | M2/M3 |
| 13 | `net` | C2S/S2C 包、校验、限速 | `GloryNetwork`、`payload/*`、`RateLimiter` | M2→M6 |
| 14 | `client.ui` | LDLib2 UI：工作台、蓝图/多面体/UV 编辑器、迷宫、九宫格、替换、形态 | `WorkbenchUI`、`ClientWorkbenchUI`、`UvCanvasWidget`、`MazeGameUI`（内嵌于工作台 UI 流程） | M2→M8 |
| 15 | `client.scene` | SceneEditor 场景对象（多面体渲染、面拾取、选中高亮、手持手臂预览） | `PartSceneObject`、`HandAnchorSceneObject`、`PartMaterialResolver`、`PartMeshRenderer` | M2/M8 |
| 16 | `client.render` | GeckoLib 游戏内手持渲染、蓝图多面体渲染与形态插值、triggerable 动画 | `WeaponBlueprintRenderer`、`WeaponGeoModel`、`WeaponGeoRenderer` | M6/M8 |
| 17 | `util` | Codec/StreamCodec 辅助、哈希、常量 | `GloryCodecs`、`Hashes` | M0 |

> 17 个模块都在**单个 Gradle 工程**内按包划分；不拆多 module（无必要，且 LDLib2/GeckoLib 都是整包依赖）。

## 2. 包结构

```
com.morrow.glorymod
├── GloryForge.java                  # @Mod 主类（已从 EpicFightGlory 重命名）
├── GloryForgeClient.java            # 客户端入口（Dist.CLIENT）
├── registry/                        # ModBlocks / ModItems / ModBlockEntities / ModDataComponents / ModCreativeTabs
├── config/
│   ├── GloryConfig.java             # ModConfigSpec（SERVER）
│   └── data/                        # MaterialDef / WeaponTypeDef / PartTemplateDef + Registry + ReloadListener
├── blueprint/                       # Blueprint* / BlueprintIO / BlueprintValidator / BlueprintMigrations
├── geometry/                        # PartGeometry, MeshData, UvSet, MaterialGroup, PartMeshBaker, BakedPartMesh
├── material/                        # LossModel, VolumeBudget, AttributeResolver, SpecialBonusDef
├── part/                            # PartState, PartTree, PartConnections, ConnectivityValidator, OverlapValidator, PartTreeHash
├── assembly/                        # AssemblySession, MazeGenerator, MazeReplay, QualityMath, AssemblyService
├── polish/                          # PolishSession, PolishRules
├── replace/                         # ReplaceService, ReplacePreview
├── weapon/                          # ModularWeaponItem, AssemblyProgress, WeaponStats, WeaponFactory, WeaponAbilities
├── form/                            # FormSwitcher, FormTransition, AttrInheritance, FormTimeline, FloatingCheck
├── workbench/                       # WeaponWorkbenchBlock, WeaponWorkbenchBlockEntity, WorkbenchSession
├── net/
│   ├── GloryNetwork.java            # PayloadRegistrar 注册 + 方向
│   ├── payload/c2s/ ...             # record + StreamCodec + handler
│   ├── payload/s2c/ ...
│   └── RateLimiter.java
├── client/
│   ├── ui/                          # WorkbenchScreenUI, BlueprintEditorUI, MazeGameUI, PolishGridUI, ReplaceUI
│   ├── scene/                       # PartSceneObject(extends SceneObject implements ISceneRendering), SceneModel
│   ├── render/                      # WeaponGeoRenderer, WeaponGeoModel, WeaponGeoItem
│   └── input/                       # ModKeyMappings (KeyMapping + RegisterKeyMappingsEvent)
└── util/                            # GloryCodecs, Text, MathUtil
```

资源：

```
src/main/resources/
├── data/glory_forge/glory/materials/*.json           # 材料体积/属性/特殊加成
├── data/glory_forge/glory/weapon_types/*.json        # 槽位模板/加成/ItemAbility
├── data/glory_forge/glory/part_templates/*.json      # 部件模板（allowFloating 等）
├── assets/glory_forge/lang/zh_cn.json, en_us.json
└── assets/glory_forge/textures/...
```

## 3. 核心类 / 接口（关键签名）

### 3.1 方块与 UI 宿主（已对照 LDLib2 2.2.52 字节码）

```java
public class WeaponWorkbenchBlock extends BaseEntityBlock implements BlockUIMenuType.BlockUI {
    @Override public ModularUI createUI(BlockUIMenuType.BlockUIHolder holder) {
        // 从 holder.player().level().getBlockEntity(holder.pos()) 取 BE 并委托
        return ((WeaponWorkbenchBlockEntity) holder.player().level().getBlockEntity(holder.pos())).createUI(holder.player());
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (pl instanceof ServerPlayer sp && l.getBlockEntity(p) instanceof WeaponWorkbenchBlockEntity) {
            BlockUIMenuType.openUI(sp, p);   // 服务端打开；客户端自动收到 ModularUIContainerMenu + ModularUIContainerScreen
            return InteractionResult.CONSUME;
        }
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
}

public class WeaponWorkbenchBlockEntity extends BlockEntity implements IContainerUIHolder {
    @Override public ModularUI createUI(Player player) { ... }   // 两端各构建一次（客户端读 BlockEntity 同步的会话）
    @Override public boolean isStillValid(Player player) { ... }
    // WorkbenchSession: blueprint + weaponType + parts(fills) + phase + revision（无材料库存）
}
```

### 3.2 武器物品

```java
public class ModularWeaponItem extends Item {          // 不继承 SwordItem/AxeItem
    @Override public boolean canPerformAction(ItemStack stack, ItemAbility ability) {
        return WeaponAbilities.has(stack, ability);   // 读 WeaponStats#abilities
    }
    // 非 GeoItem：GeckoLib 渲染通过 client 侧 GeoRenderProvider 代理（M6），服务端不感知渲染
}
```

> GeckoLib 渲染注册方式（已验证 4.9.6）：`GeoItemRenderer<T extends Item & GeoAnimatable>` 是 `BlockEntityWithoutLevelRenderer`；通过 `GeoRenderProvider#getGeoItemRenderer()` 提供，物品侧实现 `GeoItem`（`createGeoRenderer(Consumer<GeoRenderProvider>)`、`registerControllers(AnimatableManager.ControllerRegistrar)`、`getAnimatableInstanceCache()`）。`ModularWeaponItem` 在 M6 实现 `GeoItem`；M3 先用物品模型占位，渲染层不进入服务端逻辑。

### 3.3 校验与服务（全部服务端权威）

```java
public final class ConnectivityValidator {     // 部件连接图
    public static ValidationResult validate(PartTree tree, double overlapThreshold); // 非魔法部件必须连通；魔法部件 allowFloating 跳过
}
public final class LossModel {
    public static float apply(int budgetMb, int filledMb, LossCurve curve, float startPercent, float maxLossPercent); // 返回属性系数或拒绝
}
public final class MazeGenerator {
    public static MazeInstance generate(long seed, int faceCount, MazeRules rules);  // 面数→复杂度
}
public final class MazeReplay {
    public static boolean verify(MazeInstance inst, byte[] packedMoves, int reportedCollisions); // 服务端重放校验
}
public final class FormSwitcher {
    // 固定顺序：stripOldBonus → inheritByDisplacement → writeNewFormAttrs → applyNewTypeBonus → replaceAbilities
    public static SwitchResult switchForm(ServerPlayer player, ItemStack stack, ResourceLocation targetFormId);
}
```

## 4. 里程碑与验收清单

> 每个里程碑都要求：`./gradlew compileJava` 通过；给出文件路径/类名/关键方法；可运行、可验证（含手工验收入口）。

### M0 工程脚手架与依赖（已基本完成）
交付：`gradle.properties`（neo 21.1.268 / ldlib2 2.2.52 / geckolib 4.9.6）；`build.gradle`（仓库 + 两依赖 + 镜像 + local-maven）；`neoforge.mods.toml` 依赖声明；主类更名 `GloryForge`/`GloryForgeClient`。
验收：
- [x] `./gradlew compileJava` BUILD SUCCESSFUL
- [x] `neoforge.mods.toml` 生成物含 ldlib2、geckolib 依赖（`build/generated/sources/modMetadata`）
- [ ] `./gradlew runClient` 能进主菜单（需要你本机图形环境跑一次；无显示环境不跑）
- [ ] 清理模板示例内容（example_block/item/tab，M0 提交里做）

### M1 配置 + 数据包 + 蓝图格式
交付：`GloryConfig`（TOML，SERVER）；`MaterialDef/WeaponTypeDef/PartTemplateDef` + codec + ReloadListener；`Blueprint`/`BlueprintIO`/`BlueprintValidator`/`BlueprintMigrations`（ZIP：manifest/parts/meshes/animations，formatVersion=1）；`LossModel`、`MazeRules`、`AttributeResolver` 纯函数；JUnit 单测（解析/校验/迁移/损耗）。
验收：
- [ ] 非法 ZIP（路径穿越/超限/缺 manifest/未知 formatVersion）被拒绝且给明确错误码
- [ ] 合法样例 `.gfblueprint` 可往返读写（读→写→读 等价）
- [ ] 材料/武器类型/模板 JSON 修改后 `/reload` 生效（或重启生效）
- [ ] 单测通过（`./gradlew test`）

### M2 工作方块 + UI 宿主 + 会话库存 + SceneEditor 3D 编辑器原型
交付：`WeaponWorkbenchBlock/BlockEntity`（IContainerUIHolder + BlockUI 桥）；`ModularUI` 主界面（左：部件树 `TreeList`；中：`SceneEditor`；右：`Inspector` 属性面板）；`PartSceneObject`（`ISceneRendering` 渲染标准方块部件）；`ModKeyMappings`；会话库存持久化（退出 UI 不丢、重进恢复）。
验收：
- [ ] 服务端/客户端都能打开工作台 UI（`BlockUIMenuType.openUI`），关闭后重开状态仍在（BlockEntity 持久化）
- [ ] SceneEditor 内可见 1 个标准方块部件，`TransformGizmo` 可平移/旋转/缩放
- [ ] 拖拽时只更新当前部件 Transform，不重建场景树；记录性能基线（部件数/帧耗时）
- [ ] `SceneEditor` 中不经过 GeckoLib

### M3 材料体积/损耗 + 连接校验 + 迷宫组装 + 成品
交付：`VolumeBudget`（1000/800 预算，铁锭 144mb/铁块 1000mb）；`LossModel` 接入属性结算；**耐久按材料加权结算（§1.3 公式）**；**材质渲染数据链（MaterialDef.texture/tint + MaterialDef + fills[].group → PartMaterialResolver）在编辑器预览（M2）与游戏内渲染（M6）共用**；`AttributeResolver`；`ConnectivityValidator`/`OverlapValidator`；迷宫 `MazeGenerator/MazeReplay` + `MazeGameUI`（C2S 提交、服务端重放校验）；`WeaponFactory` 生成成品（`AssemblyProgress` + `WeaponStats` + `DataComponents.ATTRIBUTE_MODIFIERS` + `MAX_DAMAGE`）。
验收：
- [ ] 必需槽位缺失 → 不可成型（服务端拒绝并提示）
- [ ] 非魔法部件断开 → 拒绝；`allowFloating=true` 的魔法部件豁免
- [ ] 损耗超 `maxLossPercent` → 拒绝；未超时按配置线性/阶梯影响属性
- [ ] 迷宫：零碰撞=1.0；品质 = clamp(1 - collisions*penalty, floor, 1.0)；伪造碰撞数/超范围被服务端重放识别
- [ ] 成品物品带完整数据；拆开不复制属性/材料

### M4 打磨九宫格（已完成，实现记录见 `04-m4-notes.md`）
交付：`PolishGrid`/`PolishQuality`（纯逻辑）+ `PolishService`（服务端 `PendingPolish` + 判题）；`PolishGridUI` 面板（`ClientWorkbenchUI` 内）；结果永久写入 `PartState.polish`，槽位不可恢复。
验收：
- [x] 1-9 随机排列，按序点击；用时映射 1.0/0.7/0.4（阈值走配置）
- [x] 服务端校验点击序列完整性（缺次/重复/伪造拒绝）；用时以服务端开始→提交 tick 为准
- [x] 打磨后属性变化即时反映；已打磨槽位再次进入显示“不可恢复”

### M5 替换流程（已完成，见 `05-m5-notes.md`）
交付：`replace/{ReplaceService, ReplaceDiff, AttrDiff}` + 替换材料弹窗与结果弹窗（`ClientWorkbenchUI`）；**替换的是材料**（如铁刃→金刃），模板/预算/变换不变；复用组装校验与迷宫（同一 `S2CMazeStart`，提交按 attemptId 路由）；新材料按 block/ingot 直接扣背包；旧材料丢弃不返还；打磨按 `[replace] resetPolish` 决定是否清空。
验收：
- [x] 属性对比面板显示 替换前/后 关键属性 diff（`Replace result` 弹窗逐行 `attr: before -> after (delta)`）
- [x] 替换后该部件 `polish` 清空（`resetPolish=true` 默认；false 时沿用旧打磨），其他部件不受影响
- [x] 旧材料不返还（旧部件 fills 直接丢弃，不退回背包；新部件材料单独按形态从背包扣除）

### M6 形态系统 + ItemAbility + 时间轴 + 按键切换（已完成，见 `07-m6-notes.md`）
交付：`weapon/{WeaponForm, WeaponForms}`（形态表 DataComponent `weapon_forms`、每部件基础属性）；`form/{FormSwitcher, AttrInheritance, FormTimeline, FloatingCheck, FormService}`；`ModularWeaponItem implements GeoItem` + `WeaponGeoModel` + geo/animation 资源；`C2SRequestFormSwitchPayload`；`client/input/{ModKeyMappings, ClientKeyEvents, ClientInputHandler}`（默认 V）；`tool/TreeFeller` + `[tool] fellTreeMaxBlocks`；动画期间锁定；GeckoLib `triggerableAnim("switch", ...)`。
验收：
- [x] 切换顺序可日志验证：旧加成剥离→按位移继承→写新形态→新类型加成→整体换 ItemAbility（trace + INFO 日志 + FormSwitcherTest）
- [x] 切换后旧形态 ItemAbility 不残留（FormSwitcher 单测断言 abilities 仅含新类型）
- [x] 动画期间拒绝再次切换（锁定：pending lockUntilTick，`form_locked`）
- [x] 仅校验动画前后端点浮空；魔法部件豁免（FloatingCheckTest；FormService 只校验前后两棵树）
- [x] 斧形态可砍树（TreeFeller：连通原木 BFS 上限 64、每块 1 耐久、潜行禁用）；剑/镐/锹/锄通过 `canPerformAction` 读取 abilities
- [ ] 实机验证（手持银武按 V 播放动画、commit tick 更新属性、斧形态砍树）待本机图形环境确认

### M7 持久化加固 / 网络限速 / 性能与收尾（已完成，见 `08-m7-notes.md`）
交付：C2S 边界校验补齐（partId/form 长度、moves/collisions 上限、notice UTF-8 安全截断）；物品 tooltip 当前形态行；`standard_grip` 模板；mod id 统一更名 `glory_forge`；示例蓝图 `docs/examples/iron_longsword.gfblueprint`；`M7HardeningPerfTest` 性能基线。
验收：
- [x] 高频包触发限速而非卡服；恶意包（超长字符串、非法 partId/form 长度、越界碰撞数）被拒绝或安全截断
- [x] 物品复制/属性叠加测试：填充/替换只扣背包新材料、旧材料不返还，清空填充后不可再次组装
- [x] 性能:100 部件场景拖拽只替换 1 个部件（其余 99 个实例不变），基线数值已记录在 `08-m7-notes.md` §5
- [x] 单测 129 个全绿（`--no-build-cache clean test`）；更名后无 `glory_mod` 残留

### M8 蓝图编辑器 + Blockbench 式多面体建模与 UV 编辑器（已完成，见 `09-m8-notes.md`）
交付：`geometry`（`PartMeshData`/`MeshJson`/`MeshOps`/`UvOps`/`BakedPartMesh`/`MeshRaycast`）多面体/材质组/UV 集分离模型；`BlueprintPart.parent` 部件树与 `BlueprintEdits`/`BlueprintIO` 纯逻辑编辑与导入导出；`WorkbenchSession` 内嵌真实 `Blueprint` 与 `handAnchorPartId`；`BlueprintService` 白名单操作 + `C2SBlueprintOpPayload`/`C2SImportBlueprintPayload`/`C2SRequestExportBlueprintPayload`；按材质组填充 `C2SFillPartPayload`（`group` + `units` 1 单位/尽量填满）；`ClientWorkbenchUI`（已全面汉化：顶栏 新建/导入/导出/撤销/重做/重命名/检查/组装、左栏层级缩进部件树、中栏 `PartSceneObject` 多面体场景与玩家实时皮肤手臂锚点预览、右栏 属性/网格/UV/形态 四页与 `UvCanvasWidget`）；`WeaponBlueprintRenderer` 成品多面体手持/图标渲染与形态插值；`AssemblyProgress.partTreeHash` 关联（`PartTreeHash`）。
验收：
- [x] 蓝图新建/导入 `.gfblueprint`（先本地预校验 + 服务端 `BlueprintIO.read` 权威校验）/导出保存 UI 可用，撤销/重做快照保留材料填充不复制材料
- [x] 部件树支持子部件缩进层级、新建/子部件/删除/重命名/调父级、模板与预算绑定、材料白名单过滤、`allowFloating`、槽位/必需槽位、`link_parts`/`clear_links`
- [x] 多面体编辑（重置方块/缩放/移顶点/拉伸/删面/加面/改面 group）在 3D 场景按 `BakedPartMesh` 渲染；UV 画布拖动角点/整体/数值/旋转只改 `mesh.uv` 不重烘 `mesh`
- [x] `fills[].group` 绑定材料贴图与 tint（编辑器与成品共用 `PartMaterialResolver`），支持同部件多材质组分次填充（修复首组吃光预算缺陷）
- [x] `handAnchorPartId` 设置与 3D 手臂预览；成品手持/图标/形态切换按锚点对齐并渲染多面体，`blueprintId + partTreeHash` 关联在物品 tooltip 与编辑器底栏展示
- [x] 单测全绿（`--no-build-cache clean test`）；真实 `runClient` 冒烟（含 LDLib2 `InputDriver` 真实鼠标点击树按钮/材料按钮/UV 画布与形态切换）通过，详见 `09-m8-notes.md` §8
- [x] 组装迷宫中断恢复加固：弹窗固定标题栏 `×`、取消挑战/重走迷宫按钮、ESC 经 `ScreenEvent.KeyPressed.Pre` 只关弹窗/对话框不关工作台；服务端 `PlayerContainerEvent.Close` 与重开 `prepareForOpen` 强制复位未完成挑战；迷宫未过期时重发组装或本地弹窗丢失自愈重发同 attemptId 迷宫（见 `09-m8-notes.md` §10）
- [x] 变形端点物理浮空检测（`FloatingCheck` + `FormService` 双端点检查）已在服务端生效；组装阶段为 `links` 连接图连通校验（不查物理间距），边界说明见 `09-m8-notes.md` §10.4
- [x] 流程重构与成品精修（见 `09-m8-notes.md` §11）：小游戏默认关闭（`[minigames] enabled=false`）；蓝图填充只写材料计划不扣背包，`组装成武器` 一次性验算并扣料发成品；主手持成品右键工作台进入锁外形专用精修（直接打磨/镶嵌宝石/刻铭文）；形态切换关键帧动画编辑器与预览去倾斜；重叠/断连/蓝图错误/损耗超限部件 3D 红框描边；检查弹窗单关闭按钮

## 5. 需要你确认的数值与未决问题

见 `docs/design/01-data-and-schema.md` §5 汇总表（下面同步列出）。
