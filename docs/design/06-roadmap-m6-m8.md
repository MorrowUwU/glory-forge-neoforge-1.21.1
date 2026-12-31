# 后续路线（M6 / M7 / M8）与“多面体 UV 编辑器”说明

> 状态（2026-12-25）：**M0–M8 全部完成**。M8 蓝图编辑器 + Blockbench 式多面体建模/UV 编辑器已落地并验证，实现与实测记录见 `09-m8-notes.md`。

## 1. M6：多形态武器 + 工具能力 + 动画 + 按键切换（已完成，见 07-m6-notes.md）

- **形态数据**：武器记录可用形态列表（每形态绑定 `weaponType` + 部件 Transform 快照 + 切换动画 id）。原型先以数据包 `weapon_types`（剑/斧）作为可用形态，后续接蓝图 `manifest.forms`。
- **切换五步固定顺序**（纯函数 `FormSwitcher` + 单元测试）：
  1. 剥离旧 `weaponType` 加成；
  2. 按部件位移继承基础属性（静止 × `form.staticInherit` 默认 0.50；位移 > `form.movedEpsilon` × `form.movedInherit` 默认 1.00；可配）；
  3. 写入新形态属性；
  4. 施加新 `weaponType.attributeBonuses`；
  5. 替换 `WeaponStats.abilities`（整包替换，旧能力不残留）。
- **持久化**：基础属性/每部件贡献在成型时写入物品 DataComponent；`AssemblyProgress.parts` 更新为新形态的部件 Transform。
- **时间轴**：`FormTimeline` 解析关键帧（`pos/rot/scale/tick/easing`）与 `commit_form` 标记（提交形态的精确 tick）；映射到 GeckoLib `triggerableAnim`；仅动画前后静态端点做浮空校验（魔法部件豁免）。
- **GeckoLib 4.9.6**：`ModularWeaponItem implements GeoItem`（`GeoItemRenderer` + `DefaultedGeoModel` + 自带 `geo`/`animation` 资源）；游戏内手持渲染与切换动画走 GeckoLib，编辑器预览仍走 LDLib2 `SceneEditor`。
- **按键**：`KeyMapping`（默认 `V`，可在控制里改键）+ `RegisterKeyMappingsEvent` + 客户端按键消费发 C2S；服务端按玩家 + tick 做动画期间锁定（`form.lockDuringAnimation`）。
- **工具能力**：`canPerformAction(ItemStack, ItemAbility)` 已按 `WeaponStats.abilities` 工作；斧形态 `canFellTree` + 服务端砍树（相连原木 BFS 上限 64、每块 1 耐久、潜行禁用，数值入 TOML/数据包）。

## 2. M7：加固与性能基线（已完成，见 `08-m7-notes.md`）

- C2S 边界复核（partId 1..64、form ≤32 非空、moves/collisions 范围、notice UTF-8 256 码点安全截断）；动画锁与令牌桶限速；
  不可变会话单部件路径级替换（100 部件拖拽其余 99 个保持同实例）；性能基线与示例蓝图已记录；tooltip 增加当前形态行。
- mod id 由 `glory_mod` 更名为 `glory_forge`；`models/item/modular_weapon.json` parent 改为 `builtin/entity` 以启用 GeckoLib 手持渲染。

## 3. M8：蓝图编辑器 + 多面体 UV 建模（已完成，见 `09-m8-notes.md`）

下表“落地现状”列对应实际完成内容（按 M8.1 数据核心 → M8.2 网格/UV 编辑 → M8.3 手持锚点与 I/O 推进）：

| 能力 | 原计划 | 落地现状（已验证） |
|---|---|---|
| 蓝图编辑 | 新建/保存/导入蓝图 UI；`WorkbenchSession` 持有真实蓝图与部件树 | `ClientWorkbenchUI` 顶栏 New/Import/Export/Check + Undo/Redo；`WorkbenchSession.blueprint` 内嵌完整 `Blueprint`，`BlueprintService` 服务端白名单权威编辑 |
| 部件树/文件夹 | 每部件一个文件夹 + 子部件列表；新建部件/子部件、删除、重命名；绑定模板与预算 | 左栏 DFS `parent` 缩进树（`H`/`F`/`P` 徽标）+ `+Part`/`+Child`/`Del`/`Rename`/`To root`；绑定模板、预算与 `parentSelector` |
| 部件属性面板 | 材料白名单、`allowFloating`、槽位/端口 | `PartTemplateDef.allowsMaterial`（`allowedMaterials`/tags）过滤材料按钮；`allowFloating` 与必需槽位 Toggle、`slot`/`budget`/`parent` 编辑、端口 `link_parts`/`clear_links` |
| 多面体几何 | `BakedPartMesh` 网格/材质组/UV 集分离；新增/拉伸/删面、顶点与尺寸编辑；`PartSceneObject` 按 mesh 渲染 | `MeshOps` + `mesh_*` 服务端操作；`PartSceneObject` 用 `BakedPartMesh` 按组贴图/tint 渲染并支持多面体面拾取（`MeshRaycast`） |
| UV 编辑器 | 每面 UV 矩形拖动/数值，只改 `mesh.uv` 不重烘 `mesh`；按 `fills[].group` 绑定材料贴图；撤销/重做 | `UvCanvasWidget`（atlas 绘制、左键拖角/平移/选面、右键转 90°、数值 Apply/+90/Full 0-1、Undo UV/Redo UV）；`uv_set` 只改 UV 集；全局与 UV 独立撤销栈 |
| 手持锚点 | 设置“手持部件”，渲染 3D 手臂模型对齐握持位置 | `set_hand_anchor` + `HandAnchorSceneObject` 3D 手臂预览；成品 `WeaponBlueprintRenderer` 按锚点矩阵对齐手持/图标并做形态 450ms 插值 |
| 蓝图 I/O | 编辑器保存/加载 `.gfblueprint`；与物品/会话关联（`blueprintId + partTreeHash`） | 本地 `<gameDir>/blueprints` 导出/文件选择导入 + 服务端 ZIP 字节导入导出；`AssemblyProgress.partTreeHash`（`PartTreeHash` FNV-1a 64）与 tooltip/底栏展示 |
