# M7 落地记录（持久化/网络加固、mod id 更名与性能基线）

## 1. 网络与 C2S 边界加固

- `S2CNoticePayload`：紧凑构造器使用 `truncateUtf8(value, 256)` 按码点安全截断（不切断多字节 UTF-8 字符），
  防止超长服务端提示触发客户端解码异常；`PayloadCodecTest` 断言超长输入被截断而非抛错。
- 变形请求（`FormService`）：令牌桶限速 + `PendingSwitch` 校验 + 动画锁 `lockUntil`；非主手银武/无形态表/锁定中均拒绝并回提示。
- 部件变换（`WeaponWorkbenchBlockEntity.updatePartTransform`）：`partId` 长度限制 `1..64`；仅 `EDITING` 阶段且
  无 `pendingMaze` / `pendingReplace` / `pendingPolish` 时允许修改。
- 材料填充（`AssemblyService.fillPart` 与 `ReplaceService`）：`form` 非空且长度 `≤ 32`（`block`/`ingot`）。
- 迷宫提交（`AssemblyService.submitMaze` 与 `ReplaceService`）：`moves != null`、`reportedCollisions >= 0`
  且 `reportedCollisions <= moves.length`，再由服务端回放（`MazeReplay`）权威校验。

## 2. 材质与形态显示补充

- `ModularWeaponItem.appendHoverText` 新增**当前形态**一行（青色，`tooltip.glory_forge.current_form`），
  读取 `WEAPON_FORMS.currentForm().weaponType()`；类型名走 `weapon_type.<namespace>.<path>` 本地化并回退到 path。
  新增中英文键：`weapon_type.glory_forge.sword`（剑/Sword）、`weapon_type.glory_forge.axe`（斧/Axe）。
- 补充数据包模板 `data/glory_forge/glory/part_templates/standard_grip.json`（`slot: grip`，端口 `top`/`bottom`），
  使示例蓝图引用的 `standard_grip` 模板在数据包中存在。

## 3. 模组 ID 更名 `glory_mod` → `glory_forge`

- `gradle.properties` `mod_id`、Java `GloryForge.MODID`、网络 payload channel、语言键、数据包/资产目录、
  `glory_forge.mixins.json`、配置与文档全部改为 `glory_forge`（Java 包名 `com.morrow.glorymod` 保持不变）。
- 手持物品模型 `assets/glory_forge/models/item/modular_weapon.json` 的 parent 改为 `builtin/entity`（并设
  `gui_light: front`），否则原版 `iron_sword` 父模型会覆盖 GeckoLib `BEWLR` 渲染，导致变形动画在手持时不生效。
- 构建注意事项：Gradle `compileJava` 的 `FROM-CACHE` 曾恢复出旧 `MODID` 内联常量（`GloryForgeClient` 注解内仍是
  `glory_mod`），导致 JUnit 启动报 `mod with id glory_mod ... does not exist`。处理：删除 `build/classes` 与
  IDEA 残留输出目录 `out/`（`out/production/...` 也会被测试运行时的模组扫描拾取），并用 `--no-build-cache clean test`。
- **旧存档提醒**：存档中的方块/物品/数据组件 ID 由 `glory_mod:*` 变为 `glory_forge:*`，旧测试存档中的旧 ID 物品不会自动迁移。

## 4. 示例蓝图

- `docs/examples/iron_longsword.gfblueprint`（同步测试资源 `src/test/resources/glory_forge/examples/iron_longsword.gfblueprint`）：
  `blade`（`standard_blade`，铁锭 864mb，`form: ingot`）+ `grip`（`standard_grip`，铁锭 720mb），端口链接与
  `animations/switch.json` 齐全；`BlueprintIOTest.shippedExampleBlueprintIsValid` 验证 ZIP 读取与 `BlueprintValidator.validate` 通过。

## 5. 性能基线（100 部件场景，本机 JDK 21.0.7 单次实测，宽松断言防数量级退化）

| 指标 | 实测值 | 测试断言上限 |
|---|---|---|
| `withPartTransform` 单部件拖拽 ×200（其余 99 部件保持同一实例） | 3504 us（17.52 us/op） | < 2 s |
| `PartTreeHash` ×50（100 部件） | 53,515 us | < 1,000,000 us |
| `ConnectivityValidator` 连通性 | 165 us | < 1,000,000 us |
| `OverlapValidator` O(n²) 重叠检查 | 892 us | < 2,000,000 us |
| `AttributeResolver` ×20（100 部件） | 13,113 us（655.65 us/op） | < 2,000,000 us |
| `AssemblyRules` 综合校验 | 1,715 us | < 2,000,000 us |
| 迷宫生成 + 600 步回放 | 2,313 us | < 3,000,000 us |

> 注：首次 JIT 冷启动包含类加载/编译开销，数值偏高；同 JVM 热身后会显著下降。当前单部件拖拽走不可变
> `WorkbenchSession.withPartTransform` 路径级替换（仅重建目标 `PartState` 与外层 List 引用），满足“只重算 1 个部件”。

## 6. 测试与验收状态

- `./gradlew --console=plain clean test --no-build-cache`：**129 个测试全部通过（0 failures / 0 errors / 0 skipped）**。
- 复制/防叠加：填充/替换直接按形态扣背包、旧材料不返还、组装后清空 fills（`clearedFillsCannotBeReassembledWithoutNewMaterials`）。
- 实机 `runClient` 冒烟（已通过）：模组列表加载 `Glory Forge 1.0.0 (glory_forge)`，`Registered SyncedAnimatable for class ... ModularWeaponItem`，
  按键 `switch_form (default V)` 注册成功，客户端正常进入主界面（`Sound engine started`），`latest.log` **0 条 ERROR**（测试后已手动关闭进程）。
