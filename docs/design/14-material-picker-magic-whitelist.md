# 材料白名单/魔法材料、图标材料选择窗与可滚动武器类型列表

## 1. 材料白名单与魔法标签
- 玩家不再能在蓝图界面配置部件级材料白/黑名单（移除 `过滤预览` 页的过滤模式/名单按钮与 `set_part_filter` 服务端操作；`PartConfig.materialFilter*` 仅保留 JSON 兼容，不再参与判定）。
- `PartMaterialRules.allowsMaterial(part, tpl, materialId, def)`：
  - 默认（非魔法，`allowFloating=false`）部件：只能使用模板白名单（`allowedMaterials` / `allowedMaterialTags` 并集）内材料；模板未声明白名单时默认允许非魔法材料、排除 `magic` 标签材料。
  - 魔法部件（`allowFloating=true`）：只能使用带 `magic` 标签的材料，不再受模板白名单限制。
- 模板 JSON 白名单：`standard_blade`/`heavy_blade` → 标签 `metal`；`standard_grip` → 标签 `metal`、`wood`；`magic_core` → 标签 `magic`。
- 新增测试用魔法材料 `data/glory_forge/glory/materials/end_stone.json`（末地石，仅 `block` 形态 1000mb，物品 `minecraft:end_stone`，`tags:["magic"]`，288mb 基准属性）。
- 属性页/新建部件弹窗的开关改为正向 `魔法部件`（勾选 = `allowFloating=true`），新建时 `add_part` 携带 `allowFloating`。
- 锻造台 `set_part_material` 对 `allowAboveLimit=false` 的材料（如下界合金）自动把整件设定体积收窄到 `limitMb`。

## 2. 图标材料选择窗
- `ClientWorkbenchUI.openMaterialPicker`：点击材料按钮弹出 `FittedDialog`，标题「选择预览材料」/「选择制作材料」，副标题显示当前部件与规则（默认部件·白名单材料 / 魔法部件·仅魔法材料 / 材料种数）；5 列网格展示当前部件允许的材料，每格为 `ItemStackTexture` 材料物品图标（优先块形态，其次锭形态）+ 中文名，悬浮有材料名提示，当前项高亮边框；点击图标即关闭弹窗并回调。
- 蓝图绘制台 `属性预览` 页：删除过滤配置，仅保留「预览材料 xxx ▼」按钮 + 最差/完美属性区间；打开选择窗时按当前选中部件过滤允许材料；选中后立即刷新预览；切换部件时若当前预览材料不被新部件允许，自动回退到该部件允许的首个材料。
- 武器锻造台 `材料` 页：移除长材料列表（含 `+1` 形态小按钮与材质组输入），改为「选择材料 ▼ / 更换材料 ▼」按钮打开同一图标选择窗；选中后调用 `set_part_material` 以部件预算设满并关闭窗口，下方显示当前材料与 `组装消耗`。

## 3. 武器类型列表可滚动
- `InlineDropdown`（形态页「新增形态」武器类型以及新建部件弹窗的槽位/父级等）内部改为限高 `ScrollerView`（上限 96px），候选过多时在列表内滚动，弹窗高度按限高后的高度计算。
- 顶栏 `TypeBarDropdown` 弹窗同样改用限高滚动列表（上限 140px），并按弹窗实际高度钳制位置，避免类型多时超出屏幕。

## 4. 验证
- 单测：`NewMaterialRulesTest`（默认部件模板白名单、旧过滤字段失效、魔法部件仅 magic 标签允许）、`DatapackCodecTest`（末地石 magic 标签与块形态、标准剑刃 metal 白名单）、`MaterialMiningAndAreaTest`（材料总数 7 与末地石约束）等全量通过。
- 实机冒烟（临时脚手架，测后已删除并还原 build.gradle/GloryForgeClient/options.txt）：29/29 通过；截图确认属性预览选择窗（5 材料 / 末地石单材料）、组装页材料选择与末地石填充渲染、形态页下拉与顶栏下拉限高滚动。
