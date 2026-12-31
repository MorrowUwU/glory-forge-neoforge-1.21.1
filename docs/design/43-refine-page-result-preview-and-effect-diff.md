# 43 精修页信息架构重做（参考天工院）：结果预览、槽位直达、结算条、效果变化、说明与记录


> **修订（docs/44）**：蓝图绘制台与武器组装台套用同一套「槽位直达条 + 底部结算条 + 成品预估 + 说明/记录」；手持银武非潜行右键武器台改为打开组装页，精修入口提示只保留在铁砧。
日期：2026-12-29

参考外部界面「天工院」的布局思路（左输入 / 中实体与槽位 / 右结果预览 / 底结算条），在不改整体铜金主题的前提下，
把精修页从「操作按钮平铺 + 文字状态」重做成「先看结果、再选入口」的结构，并补齐换材/镶嵌的**效果变化预览**。

## 1. 精修页右栏：「成品预览」+「加工入口」

`ClientWorkbenchUI.buildRefineLayout` / `refreshRefineAll`：

- **成品预览**（顶部卡片，`refineStatsBox`）：按参考界面的词条分组思路，把属性分成三组显示：
  - `进攻`：攻击（`%.2f`）· 攻速（`StatFormulas.panelAttackSpeed` 终值 `%.2f`）· 攻击距离（`reach`，存在时 `%.1f 格`）
  - `生存`：耐久（`%.0f`）
  - `机动`：重量（`%.2f kg`）
  数值经 `Care.scaled(stack, stats)` 取值，与物品 tooltip 一致；`statRow(tag, text, color)` 为「组名 + 可换行数值」两列。
- **最近变化**（`refineDeltaLabel`）：以 `AssemblyProgress.revision` 变化为触发，比较前后两次 `WeaponStats.attributes()`
  （`ReplaceDiff.diff`），把加工/打磨/镶嵌/换材带来的属性增减显示为 `最近变化：攻击 +1.68 · 攻速 -0.32 · 耐久 +3202 · 重量 +2.11`；
  存在「变差」项（重量上升或其余下降）时用警告色，否则用绿色；首次打开或无变化时隐藏。
- **加工入口**：按钮收成 2 列网格 + 一行次级入口：
  - 第一行：`九点打磨` / `铭文 · 灵纹槽`
  - 第二行：`宝石 · 嵌灵位` / `更换部件材料`
  - 第三行：`切换铭文光效` / `切换宝石光效`
  - 第四行：`修复 · 查看用料`（整行）
- **选中部件卡片**：`选中 part_2 · 槽位 grip` + 完整度/已用打磨槽/铭文/光效/Shift 材料详情（`refinePolishLabel` 移入同一卡片）。
- 其下保留「宝石（已镶嵌列表）」与「武器题字」两段，逻辑不变（`staged()` 动态解锁题字）。

## 2. 中间 3D 预览下方：槽位直达条

- `center` 改为纵向布局：`editor`（flex 1）+ `refineSlotBar`（20px）。
- 三个可点击槽位按钮（`slotChip`，均分宽度）：
  - `打磨 · 未打磨 / 已用 n / 已优 ×q.qq` → 打开 `CraftScreen.open("polish", selectedId, "")`
  - `灵纹槽 · 空 / 已刻`（`finish.runeArt` 非空或 `rune` 非空或 `runeFace>=0`）→ `CraftScreen.open("rune", selectedId, "")`
  - `嵌灵位 · n/cap`（`cap = gemSlotCap(sel)`，按材料 `gemSlots` 取最小值，缺省为 `GEM_MAX_PER_PART`；与服务端 `CraftServer.slots` 一致）
    → `CraftScreen.open("gem", selectedId, defaultGemId())`
- 每次 `refreshRefineAll` 随选中部件/材料变化刷新文本。

## 3. 底部固定结算条

`buildRefineBottomBar()`（仅精修页替换原 `buildBottomBar()`）：

- 第一行：`statusLabel`（加工结果/失败原因，沿用 `setStatus` / `hintStatus`）。
- 第二行：属性摘要 `攻击 X · 攻速 Y · 重量 Z kg · 耐久 W`（`refineBottomSummary`）+ `品质 0.xx`（`hashLabel`，固定宽 58px，
  颜色加深为 0xFF4E3D28）+ 主操作 `完成并取走`（`refineTakeButton`，仅台面有成品 `staged()` 时显示）。
- 「完成并取走」从顶栏移到结算条右侧；顶栏保留武器名 + `说明` / `记录` / `关闭`。

## 4. 换材与镶嵌的「效果变化」预览

- 新增 `ClientWorkbenchUI.previewWeaponDiff(partId, UnaryOperator<PartState>)`（客户端本地估算）：
  取当前武器 `ASSEMBLY_PROGRESS` 与 `WEAPON_STATS`，对指定部件应用修改后分别用 `AttributeResolver.resolve(parts, weaponType, quality)`
  结算前后属性，再用 `ReplaceDiff.diff` 输出差值（过滤 0 变化；不含 `reach` 等模型派生项）。
- **换材确认窗**（`openReplaceConfirm`）：
  - 新增「效果变化（完成后）」段：逐条显示 `· 攻击 11.16 → 12.84（+1.68）` 等（攻速按 `panelAttackSpeed` 终值显示；
    增益绿 / 减益红，重量降低视为增益），并显示完整度回满、打磨保留（与 `CraftServer.apply` 的 replace 分支一致：
    `withFills + finish.update(1, uses, ...)`）。
  - 显示 `· 宝石槽 2 → 3`（按新材料的 `gemSlots`）；若新槽位少于已镶嵌数量，红字提示并禁用确认按钮。
  - 保留消耗材料、持有数、不足提示与取消/确认按钮；`bodyHeight` 随效果行数自适应。
- **宝石编辑页**（`CraftScreen.gemEditor`）：在宝石属性行下新增绿色 `镶嵌后 攻击 +X · 耐久 +Y`（`gemEffectPreview` 调用
  `previewWeaponDiff`，按当前槽位替换/新增预览宝石并带真实 `def.attributes()` 计算）；超宽自动按 116px 折行。
- 换材选择窗图标 tooltip 增加材料属性摘要（`formatAttrMap(def.attributes())`），便于卡片化快速比较。

## 5. 顶栏「说明」「记录」

- `openRefineHelpDialog()`：380→400px 弹窗「精修说明」，7 条单行要点：分组属性与最近变化、加工入口、效果变化先预览后扣料、
  槽位直达条、光效与修复、完成并取走、状态栏与记录。
- `openCraftLogDialog()`：360px 弹窗「工艺记录」，显示最近 10 条（倒序）操作结果与时间（`%tT`），错误红字；数据来自静态
  `CRAFT_LOG`（`ArrayDeque`，最多 12 条，1.2 秒内相同文本去重）：
  - `showCraftMessage(text)` 成功写入状态栏时 `recordCraftLog(text, craftMessageIsError(text))`；
  - `showNotice(payload)` 写入状态栏时 `recordCraftLog(text, payload.error())`。

## 6. 验证

- 单元测试全量通过（见构建输出）。
- 实机冒烟 9/9 PASS（「新的世界」副本，存档银武，选 `part_2` 握柄）：
  - `01/02`：精修页打开，成品预览 3 行分组属性（`攻击 11.16 · 攻速 2.12 · 攻击距离 0.8 格 / 耐久 828 / 重量 6.79 kg`），
    底部摘要、`品质 0.70`、初始无最近变化、槽位条 `打磨 · 未打磨 | 灵纹槽 · 空 | 嵌灵位 · 0/2`；截图 `u1_refine_result`。
  - `03/04`：换材选择窗打开；预览确认窗显示效果变化（`攻击 11.16 → 12.84（+1.68）`、`攻速 2.12 → 1.80（-0.32）`、
    `耐久 828 → 4030（+3202）`、`重量 6.79 → 8.90（+2.11）`、`宝石槽 2 → 3`）与消耗（下界合金锭 ×2，持有 64 未扣）；
    截图 `u2_replace_picker` / `u3_replace_confirm`。
  - `05`：确认后「加工完成」，材料变 `glory_forge:netherite`，持有 64→62，预览卡片出现 `最近变化：攻击 +1.68 · 攻速 -0.32 ·
    耐久 +3202 · 重量 +2.11`，槽位条更新为 `嵌灵位 · 0/3`；截图 `u4_after_replace_delta`。
  - `06/07`：「精修说明」与「工艺记录」（含刚才的「加工完成」）弹窗正常；截图 `u5_help_dialog` / `u6_log_dialog`。
  - `08`：宝石编辑页显示 `镶嵌后 攻击 +1.75 · 耐久 +21`；截图 `u7_gem_editor_effect`。
- 冒烟脚手架与临时产物已清理还原，`prepareClientRun` 无 quickPlay，jar 重新构建。
