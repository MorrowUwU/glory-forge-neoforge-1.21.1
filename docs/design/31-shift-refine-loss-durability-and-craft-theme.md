# 31. 精修入口与装扮统一、换材图标窗、跨形态耐久（合并后修正）

## 1. 精修（打磨）界面入口：手持银武 + Shift 潜行右键
- `AnvilRefineEvents.onRightClickBlock`：仍拦截原版铁砧交互，但仅在 `player.isShiftKeyDown()` 时打开 `glory_forge:anvil_refine`；未潜行时取消事件并在动作栏提示「手持银武潜行（Shift）右键可打开精修界面」，不弹原版铁砧。
- `WeaponWorkbenchBlock.useItemOn`：锻造台手持 `ModularWeaponItem` 同样仅在潜行时 `openEditor`（进入精修模式）；未潜行只提示、不打开界面。绘制台手持武器仍进入建模编辑（非精修），空手/其他物品逻辑不变。
- 文案：`bench.glory_forge.hint.refine` 同步为「潜行(Shift)右键精修手中的银武」/「Sneak-use to refine the held weapon」。

## 2. 材料损耗（说明，无行为改动）
- 定义：某部件 `lossPercent = (1 − filledMb / budgetMb) × 100%`（预算未被材料填充的比例），逐部件计算。
- 配置 `glory_forge-server.toml` `[loss]`：`startPercent=5`（≤5% 不扣属性）、`maxLossPercent=35`（超过即不可成型）、`curve=LINEAR`（`有效损耗 = lossPercent − 5`，系数 `1 − 有效损耗 / 95`；或 `STEPPED` + `lossSteps`）。
- 效果：
  - `>35%`：`LossModel.evaluate.allowed=false` → `AssemblyRules.validate` 报 `LOSS_TOO_HIGH`、`AttributeResolver.resolve` 失败；锻造试炼不会开始，工作台状态栏提示「材料损耗超限（未填满）」，**不扣任何材料**；该部件在检查/预览中红框提示。补足材料或降低预算即可解除。
  - `5%~35%`：允许成型但该部件材料属性按系数线性下降（例：20% 损耗 → 有效 15% → 系数≈0.842）；且未填满时不享受满填特殊加成。
  - 工艺 2.0 的 `AssemblyService.forge` 在开始试炼前与结算 `AttributeResolver.resolve` 时各校验一次，规则与旧流程一致。

## 3. 变形武器跨形态耐久（修一次全形态生效）
- 旧问题：`FormService.apply` 切换形态时把当前形态耐久上限改为目标形态 `durability`，却沿用旧绝对值 `priorDamage + switchCost` 并 clamp 到 `max−1`。当目标形态耐久上限更低时，未损坏的武器会被直接判成损坏；损坏判定依赖当前形态上限，看起来像每个形态都要各修一次。
- 修改：新增 `Care.switchDamage(priorDamage, oldMax, newMax, switchCost[, durabilityLock])`：
  - 损伤按比例折算到新上限：`carried = round(priorDamage × newMax / oldMax)`；叠加 `switchCost`（默认 5，`glory_craft.json` 可配）。
  - 上限保护：`min(newMax − 1, carried + switchCost, newMax − durabilityLock − 1)`，保证未损坏武器不会因为切换形态被直接判损坏。
  - `FormService.apply` 改用该结果设置 `DAMAGE`；损坏状态、修复（`CraftScreen` 的整件修复把 `DAMAGE` 置 0 并按部件扣完整度）仍是整把武器一份数据，修一次后任意形态均可使用；损坏武器仍禁止攻击/变形/切换（`Care.broken`）。
- 新增 `FormDurabilityCarryTest`：比例继承、`switchCost`、降低上限不损坏、锁定值变化、修复后全形态通用。

## 4. 更换部件材料：改回图标格子选择窗
- 精修页「更换部件材料」不再打开 `CraftScreen` 的文字列表，改为 `ClientWorkbenchUI.openReplacePicker(partId)`：
  - 与锻造台「选择制作材料」同一套 `FittedDialog` + 5 列图标格子（`ItemStackTexture` 渲染实际消耗物品图标：块/锭/原木等），下方显示材料名与 `×数量`。
  - 候选：当前部件允许的材料；按预算用 `MaterialCostRules.quoteForVolume` 计算生效形态与取整数量；跳过与当前填充完全相同的项；无可用材料时提示。
  - 悬停提示：材料名、消耗物品×数量（mb）、Shift 展开 `Care.details` 材料详情；标题金色、正文暖白、×数量暖铜金，与主题一致。
  - 点击图标立即提交 `CraftPacket.Request("start","replace",partId,materialId|form,…)`，沿用 `CraftServer` 替换结算（保留模板/打磨、完整度回满、扣料在结算时）。`CraftScreen` 的 `replace` 分支保留作协议兼容但不再由界面打开。

## 5. 新增界面统一复古铜金风格（docs/21）
- `CraftScreen`：由蓝黑/青色改为统一配色：遮罩暖深棕 `#1A120C`、外框暖铜 `#8B5E2A`、面板 `#241B13`、标题栏 `#33261A` + 铜金分隔线 `#9A6E32`、标题金 `#FFD98A`；按钮 `#5A4430`/hover `#73583B` + 铜边 `#B0803C`/hover 亮金边 `#F0BC68`；正文 `#F2E6CC`、提示 `#E0A84C`、次要 `#BFAE8C`。
- 小游戏：锤击轨道深红棕 `#5E2A24`、良好区铜色 `#B0803C`、完美区 `#A6D17D`、摆锤暖铜线；符文迷宫普通格 `#4A3826`（hover `#6B5233`）、已点亮 `#A6D17D`、待点亮 `#FFD98A`、玩家格暖白；打磨九宫格复用铜金按钮；标题为空部件时不再显示多余「/」。
- `BenchHints`：准星提示改为深棕底 `#241B13`（半透明）+ 1px 铜边 `#8B5E2A` + 左侧铜金强调条、标题金/正文暖乳白。

## 验证
- 全量单测 **273/273** 通过（新增 `FormDurabilityCarryTest` 3 项）。
- 实机冒烟 **11/11 PASS**：锻造台 UI/工艺面板/锤击试炼（新配色截图确认）→ 自动结算成品置台 → 重开精修 → 更换部件材料图标窗（含图标/数量/悬停，截图确认）→ 取走武器 → 非潜行右键工作台不打开界面 → 潜行右键打开精修界面（截图确认）。
- 冒烟后已还原 `build.gradle`、`GloryForgeClient.java`、`run/options.txt`，删除 `SmokeRunner.java`、测试世界、`build/smoke-*`、`run/config/glory_craft.json`、`build/moddev/clientRunProgramArgs.txt`；`prepareClientRun` 无 quickPlay。
