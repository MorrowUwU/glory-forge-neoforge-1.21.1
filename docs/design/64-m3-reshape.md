# 64 M3 改形（精修页成品后同拓扑微调）＋ 剑胚物品占位（2027-01-01）

> `docs/60` 路线图 M3 已实现；同日补上 M2 遗留的**剑胚物品占位**（`glory_forge:weapon_base`）。

## 1. 剑胚物品占位（`WeaponBaseItem`）

- 新物品 `glory_forge:weapon_base`（占位贴图 `weapon_base.png` + 模型；创造页「glory」按 `WeaponBaseConfig.merged()` 的剑胚列表各生成一个带组件条目，按 `tier` 排序）。
- 单个物品 + 数据组件 `WEAPON_BASE_ID`（`String`，`ModDataComponents`）区分剑胚：粗胚/良胚/精胚/宝胚以及配置/数据包追加的新剑胚；`getName` 显示定义里的 `displayName`，tooltip 显示工艺、底料清单、额外预算、说明与用途。
- **消耗**：`AssemblyService.forge` 在结算校验阶段（含 quality<0 预检）检查——选了剑胚且生存模式时需持有 ≥1 个同名剑胚物品，否则 `glory_forge.msg.missing_base_item`（详情为剑胚名）；成功结算时（与材料同一处）消耗 1 个，创造模式免。底料材料仍照常计料扣除（上轮已改）。
- 客户端：`missingMaterials` 把缺少的剑胚作为一行（图标用带组件的占位物品栈）加入缺料弹窗；`computeCostSummary` 的所需材料追加「剑胚 <名称>×1」，缺货计入红字缺料。
- 入口：`WeaponBaseItem.stackFor / baseIdOf / defOf / count / consumeOne`。

## 2. 几何（`MeshOps.reshape`）

- `MeshOps.reshape(mesh, sx, sy, sz, taper)`：以包围盒中心为基准按轴缩放；锥度取包围盒**最长轴**，起端系数 1.0、末端 `1+taper`，作用于垂直该轴的两轴（`taper ∈ [-0.95, 0.95]`，业务层限制 `[-0.5, 0.5]`）；顶点坐标 `round4` 并校验 `±MAX_COORD`。
- **顶点数、面数、面索引、uvFace 全部不变**（同拓扑）：铭文（face + 面内 u/v）、宝石（face + u/v + 法线贴合）自动跟随；打磨瑕疵按 `partId+faceCount` 种子重算同样跟随。

## 3. 规则（`PartReshape`，纯函数）

- 幅度：`sx/sy/sz ∈ [0.75, 1.25]`（`MIN_SCALE/MAX_SCALE`），`taper ∈ [-0.5, 0.5]`；至少一项变化（`valid`）。
- 体积比 `ratio = volume(newMesh) / volume(oldMesh)`；`scaleFills` 每条 fill `round(旧体积 × ratio)`（至少 1mb，保留 `group/form`）。
- 预算：`newBudget = max(旧预算, 新 fills 总量)`，超过 `BlueprintEdits.MAX_BUDGET_MB` 拒绝（`-1`）；**放大自动抬高预算，缩小不回退**。
- 补料：`extraNeeds(before, after)` 仅比较同下标 fill 的**正增量**，按 `MaterialCostRules.quoteForVolume(def, form, extraVolume)` 折算物品与数量（金属 144mb/锭向上取整）；**缩小不退料也不收料**。
- `scaleMeshSize`：部件记录的 `meshSize` 按 (sx, sy, sz) 同步缩放。

## 4. 服务端结算（`CraftServer`，kind `"reshape"`）

- `show("reshape", part)`：允许列表加入 `reshape`；详情首行提示规则，其余沿用 `Care.details(fills)`。
- `start`：`reshape` 直接即改即结（无小游戏/试炼）：`PartReshape.valid` 校验 → 构造 `Trial("reshape", ...)`（`Trial` 新增 `sx/sy/sz/taper` 字段）→ `apply(t, 1f)`。
- `CraftPacket.Request` 末尾新增 `sx, sy, sz, taper`（旧 20 参构造兼容默认 1,1,1,0）。
- `apply` 的 `case "reshape"`：
  1. 从 `WEAPON_MESHES` 取该部件网格 JSON（`part.meshId()`，缺省 `meshes/<partId>.json`）解析 `PartMeshData`；
  2. `MeshOps.reshape` → 体积比 → `scaleFills` → `newBudget`（超限报错）；
  3. 生成新 `WeaponMeshes`（替换该 key 的 JSON，保留 `materialLooks/handAnchor/handPoseOffset`）放入 `pendingMeshes`，等 `enough()` 通过后再写回组件（缺料中止时不会只改了一半）；`cost()` 记入补料；
  4. 部件 `withFills/withBudgetMb/withMeshSize`；打磨/铭文/宝石/Finish 全部保留；
  5. `commitParts` 重算属性与形态基础、`WeaponReach.computeForStack` 用新网格得到新攻击距离、`WeaponToolComponents.applyAll` 与附魔同步；`bill` 统一扣除补料；结果提示「改形完成 · 长×1.20 宽×1.00 厚×1.00 锥度+0.20 · 补料 铁锭 ×1」。

## 5. 客户端编辑页（`CraftScreen`）

- 精修页「加工入口」新增「改形 · 外形微调」（与「修复 · 查看用料」同排），点击 `CraftScreen.open("reshape", partId, "")`。
- `shapeEditor`：左栏 长(Y)/宽(X)/厚(Z) 步进 5%、锥度步进 10% 的 `- / +` 按钮与数值条 + 「重置」；中间 3D 预览实时烘焙改形后的网格（`BakedPartMesh.bake` + 缓存 key），支持右键旋转/滚轮缩放与窗口裁剪；右栏显示体积倍率、面板攻击距离前后值（`ClientWorkbenchUI.previewReachAfterMesh`）、属性差（复用 `previewWeaponDiff`，跳过 reach）、补料清单与持有量（不足红字）。
- 底部「确认改形」→ 发送 `start/reshape` 带 sx/sy/sz/taper；成功或失败消息由 `receive` 关闭叠层并在工作台底部状态栏显示；`refineStackSignature` 加入 `WEAPON_MESHES` 哈希，改形后精修场景立即重建新网格。

## 6. 测试与验收

- 新增 `ReshapeTest` 6 项：缩放保持拓扑/UV/包围盒与体积比、锥度沿最长轴（Y 轴与 X 轴）、fills 缩放与预算只升不降、补料只收正增量（铁 29mb→1 锭、缩小不收、多材料仅收放大项）、幅度校验、拉长后 `effectiveReach` 提升。
- 全量单测 **368/368 通过**；jar 15:00 重建（含 `WeaponBaseItem`、`PartReshape`、`weapon_base` 资源）。
- 未实机验证项：精修页「改形」入口与编辑页布局、`- / +` 调整与 3D 预览实时变形、改形后铭文/宝石是否仍贴面、攻击距离/属性变化是否符合预期、缺料提示与扣料、创造模式免料。
