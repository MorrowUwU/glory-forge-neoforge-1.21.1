# 58 打磨第二版：随机正态品质 + 抛光粉、取消难度、瑕疵渲染一致（2026-12-31）

## 1. 瑕疵渲染与进入试炼后不一致（根因与修复）

- **根因一**：`CraftServer.start` 发出的试炼 `CraftPacket.View` 把 `faces` 写成 0；`CraftScreen` 重建后 `v.faces()==0`，`polishSessionSpots()` 以 `Math.max(1,v.faces())=1` 调 `Blemishes.spots(part, faces)`。`Blemishes.spots` 的面分配与内部随机流依赖 `faceCount`（`next % faceCount`、`faceCount-1`），所以服务端/编辑页（真实面数）与试炼页（1 面）生成出**位置与类型序列都不同**的瑕疵。
  - 修复：`CraftServer.start` 的 `View` 改为 `faces=forge?0:faces(part,false)`、`slots=forge?0:slots(part)`；客户端 `polishSessionSpots()` 优先取 `preview.mesh().faces().size()`（与 3D 渲染网格一致），缺失时回退 `v.faces()`。
- **根因二**：进入/退出试炼时 `CraftScreen` 被重建，`previewRot`/`previewZoom` 重置为默认，试炼页预览矩形（142 @ y34）与编辑页（150 @ y38）不同，导致位置观感跳变。
  - 修复：`CraftScreen.receive` 在切换前保存当前打磨页的 `previewRot`/`previewZoom`，新实例 `kind=polish` 时恢复；试炼页预览统一为 `x+162,y+38,150×150`。

## 2. 取消难度分级、随机正态品质

- 打磨不再有普通/困难/极限难度（编辑页难度按钮移除；`Trial.quality` 对 polish 不再使用 `caps[difficulty]`/`floor`/`errors`）。
- `Trial.polishQuality(Rules)`：`mean = polishQualityMean + (polishCharm>0 ? polishPowderMeanBonus : 0)`，`q = clamp(mean + z×sigma, polishQualityMin, 1.0)`，`z=clamp(nextGaussian,-3,3)`，使用 `seed ^ 0x9E3779B97F4A7C15` 的 `Random` 生成，**同一局确定性**。首次清理与提升打磨都用随机品质；提升打磨仍乘 `polishImproveScale=0.4`。
- 失误判定取消：`acceptPolish` 不再累加 `errors`（错工具/空处/已修好/错阶段只给反馈，不扣品质、不消耗材料——`lastStepValid=false` 仍控制扣料）；试炼页移除「失误」显示。
- `Rules` 新增（`glory_craft.json`，旧配置缺字段自动回填默认）：`polishQualityMean=0.55`、`polishQualitySigma=0.18`、`polishQualityMin=0.35`、`polishPowderMeanBonus=0.20`、`polishPowder="glory_forge:polish_powder"`。
- `CraftServer.apply("polish")` 完成提示追加「品质 0.xx」；`gainQ = q`（两模式）。

## 3. 抛光粉（可选道具）

- 新增物品 `glory_forge:polish_powder`（抛光粉 / Polishing Powder，占位贴图 + 模型 + 创造标签，无配方）。
- 编辑页底部「抛光粉 ×1」开关（`usePowder`，✓ 表示启用）；`begin` 时非创造玩家先本地校验数量；请求复用 `extraGroups=1` 表示启用；服务端 `CraftServer.start` 校验并 `cost(polishPowder,1)`（与其它 bill 一起在结算时扣除），`Trial.polishCharm=1` 把品质分布均值从 55% 提到 75%，提高落在高品质区间的概率。
- 左栏状态区新增「品质均值 55%（粉 +20%）」（启用后按 75% 显示）。

## 4. 界面调整

- 编辑页底部：`开始清理瑕疵 / 开始打磨`（182）+ `抛光粉 ×1` 开关（124）+ Shift 提示；无难度按钮。左栏增加品质均值行，结果提示（notice）移至 y=224 最多两行，分隔线 y=248。
- 试炼页：移除「失误」行；左侧阶段/反馈/操作提示与泡沫/光点保持；预览尺寸与编辑页一致。

## 5. 测试

- `CraftTrialTest#polishMistakesDoNotPenalizeAndQualityIsSeededGaussian`：错工具/错阶段不加 errors、不推进、不扣料；完成品质在 `[polishQualityMin,1]`；同种子品质相同；抛光粉同种子不降低且 64 种子平均更高；提升打磨也使用随机品质。原 256 种子循环与 `TrialChecks` 改为范围断言。
- 全量 **345 / 345 通过**；jar 重建。
