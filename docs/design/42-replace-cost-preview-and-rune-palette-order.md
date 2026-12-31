# 42 更换部件材料「先预览、后扣料」与铭文调色盘按配置顺序排布

日期：2026-12-29

## 1. 更换部件材料改为与组装一致的「先预览、算消耗、最后扣料」

### 问题
- 旧流程：`openReplacePicker` 中点击某个材料图标即关闭窗口，并直接发送 `CraftPacket.Request("start","replace", partId, "材料id|形态", ...)`；
  服务端 `CraftServer.start` 对 `replace` 不经过试炼，当 `q.mode()==0` 立即 `apply(t,0)`，在 `apply` 中调用 `cost(...)` 并在结尾 `consumeItem` 扣料。
  玩家点击图标时既看不到消耗明细、也没有确认步骤，相当于「点了就扣」。

### 修改
- `ClientWorkbenchUI.openReplacePicker`
  - 点击材料图标不再直接发请求，改为先 `d.close()`，再 `openReplaceConfirm(partId, materialId, name, def, quote)`；
  - 顶部说明文字更新为「点击图标预览消耗；确认后才扣除材料（与组装一致）」。
- 新增 `ClientWorkbenchUI.openReplaceConfirm(...)`（256px 宽 `FittedDialog`）
  - 标题「更换部件材料 · 预览」；
  - 内容：`部件 <partId> → <材料名>`、`生效形态 <form> · 体积 <volumeMb>mb · 完整度回满 · 保留模板与打磨`、
    「消耗材料（确认后才扣除，旧材料不返还）」、按 `MaterialCostRules.quoteForVolume(def, null, part.budgetMb())` 计算出的
    `· <物品名> ×N   持有 M`（不足时红字并追加「材料不足：还差 X 个」）；
  - 底部说明「确认后才会扣除材料并立即更换；取消不会消耗任何材料」；
  - 按钮：`取消`（仅关闭弹窗、不发送任何请求）；`确认更换（扣除材料）`（材料不足时置灰，点击后发 `start/replace` 请求，
    由服务端 `apply` 重新校验白名单与报价、在结算末尾 `consumeItem` 扣除材料）。
- 服务端结算逻辑不变（`CraftServer.apply` 的 `replace` 分支：校验 `PartMaterialRules.allowsMaterial`、重新算价、校验宝石槽位后
  `cost(itemId, units)`，最后 `bill.forEach(consumeItem)` 统一扣料），因此「预览的数量」与「实际扣除的数量」使用同一套
  `MaterialCostRules` 规则，不会出现偏差。
- 说明：`CraftScreen` 中的 `replace` 页（「部件换材 · 滚轮翻页 · 点击确认换材（结算时扣料）」）为旧试炼残留界面，
  因 `replace` 在 `CraftServer.start` 中走 `apply` 立即结算，正常流程不会再进入该页；文案同步改为「点击确认换材（结算时扣料）」。

## 2. 铭文调色盘按 `RunePattern.PALETTE` 配置顺序排布

- 上一版（docs/41）为 8 列 × 2 行、色块 16px，颜色顺序在视觉上被压成两行、与配置顺序不对应，显得杂乱。
- 现改为 **5 列 × 3 行**、色块 24×14（间距 28/18），严格按 `RunePattern.PALETTE` 索引 1..15 从左到右、从上到下排布：
  - 第 1 行：1 蓝 `#64B5F6`、2 橙 `#FFB74D`、3 绿 `#81C784`、4 红 `#E57373`、5 紫 `#BA68C8`
  - 第 2 行：6 青 `#4DB6AC`、7 黄 `#FFF176`、8 粉 `#F06292`、9 浅灰 `#CFD8DC`、10 蓝灰 `#78909C`
  - 第 3 行：11 靛蓝 `#5C6BC0`、12 亮青 `#4DD0E1`、13 黄绿 `#D4E157`、14 棕 `#A1887F`、15 白 `#FFFFFF`
- 前 10 色与建模页「外观颜色」同序，且同为 5 列，两个界面颜色位置一一对应；「橡皮/清空」按钮下移到色盘下方
  （y=222），「当前：颜色 n」仍显示在旁；底部提示改为「左键绘制 · 右键擦除 · 15 色按调色盘顺序排布」。

## 3. 验证

- 单元测试全量通过（见构建输出）。
- 实机冒烟 7/7 PASS（「新的世界」副本，使用存档中的银武）：
  - `02_pick_allowed_material`：存档中 `part_1` 为浮空魔法部件（仅末地石可用），`part_2`（握柄）允许 6 种金属材料，自动选中 `glory_forge:netherite`；
  - `03_replace_preview`：打开预览确认窗后持有数量仍为 64（未扣料），截图 `t2_replace_preview` 显示部件/形态/消耗/确认按钮；
  - `04_confirm_replace`：点击确认后服务端结算，状态栏「加工完成」，部件材料变为 `glory_forge:netherite`，持有数量 64→62（扣除 ×2 下界合金锭）；
  - `05_open_rune_editor` / `06_click_palette_order`：铭文编辑页 5×3 色盘按顺序排布，点击第 15 色（第 3 行第 5 列）= brush 15、
    第 11 色（第 3 行第 1 列）= brush 11、第 6 色（第 2 行第 1 列）= brush 6，并在画布写入第 6 色；截图 `t4_rune_palette_order` / `t5_rune_palette_order_after`。
- 冒烟脚手架（`SmokeRunner`、`build.gradle` quickPlay、`GloryForgeClient` 钩子、`smoke_world`、`build/smoke-*`、`run/config/glory_craft.json`）已清理还原。
