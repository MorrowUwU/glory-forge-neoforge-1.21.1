# 32. 删除损耗设定（未填满比例 / 5% 起点 / 35% 上限 / 属性衰减）

## 决定
- 复核结论：正常流程里「设定材料」按剩余预算向上取整并直接记满 `volumeMb = 剩余预算`，因此 `已填体积 == 预算`、损耗恒为 0；属性本身已按实际填入材料体积（新体系高斯因子 / 旧体系 `fill/budget` 比例）结算，再乘损耗系数属重复惩罚。仅「存档里带 fills 的蓝图被缩放/改网格」「旧部分填充协议或手改 JSON」等边缘路径才会出现未填，实际无玩法价值，故整体移除。
- 同时移除的还有 `>35% 拒绝成型`、`5% 起点`、`LINEAR/STEPPED` 曲线与 `lossSteps`、配置 `[loss]`。

## 具体改动
- 删除 `material/LossModel.java` 与测试 `LossModelTest`。
- `GloryConfig`：删除 `LOSS_START_PERCENT / LOSS_MAX_PERCENT / LOSS_CURVE / LOSS_STEPS` 与 `lossParams()`，不再生成 `[loss]` 配置段；开发环境 `run/config/glory_forge-server.toml` 旧 `[loss]` 段一并清掉。
- `AttributeResolver`：`resolve / resolvePartBase / resolvePartBaseRaw` 去掉 `LossModel.Params` 参数；删除 `lossCoeff`、`loss_too_high` 错误与 `GloryConfigSafeLoss`；新增 `missing_material:<partId>` 错误（详见下）。
- `AssemblyRules`：`validate` 去掉 `lossParams` 参数、枚举去掉 `LOSS_TOO_HIGH`；新增 `MISSING_MATERIAL`（部件 `filledMb() <= 0` 即未填任何材料时拒绝，保留原「清空填充无法直接成型」防呆）。
- `AssemblyService / ReplaceService / WeaponRefineService / FormService / WeaponFactory / PartProblemAnalyzer` 全部改为无损耗签名；`WeaponRefineService` 属性重算失败提示由 `loss_too_high` 改为 `invalid_material`。
- `PartProblemAnalyzer`：`LOSS` 代码改名 `NO_MATERIAL`（仅当部件未填任何材料时标红「未填充材料（无法成型）」），绘制台仍过滤该提示；`ClientWorkbenchUI` 删除 `safeLossParams/problemReasonTextWithLoss` 与全部损耗文案，保留 `MISSING_MATERIAL` 的组装规则文案。
- `Care.details` 删除「损耗 x% 起衰减，超过 y% 拒绝成型」一行；中英文 lang 删除 `glory_forge.msg.loss_too_high`。
- 行为：允许部分填充（按实际体积结算属性）；满填特殊加成仍要求 `filledMb >= budgetMb` 且结算品质 ≥1；没有材料的部件依旧不能成型/结算属性。

## 验证
- 全量单测 **266/266** 通过：
  - `AssemblyRulesTest`：`partialFillNoLongerRejectedByLossRule`（600/1000 通过）、`unfilledPartRejectedForMissingMaterial`（`MISSING_MATERIAL`）；
  - `AttributeResolverTest`：部分填充按比例结算（800→attack 2.6 / durability 200；600→2.2 / 150）、`missing_material` 拒绝空填充、部件基础含部分填充比例；
  - `M7HardeningPerfTest` 清空填充改为断言 `MISSING_MATERIAL` + 属性拒绝；`MagicAnimationBudgetTest` 只断言最大体积预算与填充量；`PartProblemAnalyzerTest` 改为断言 `NO_MATERIAL`；`ReplaceTest` 重量不再乘损耗系数。
- 实机冒烟 4/4 PASS：入门剑计划打开锻造台 UI → 检查弹窗文案仅「组装检查 / 蓝图校验 通过 / 组装规则 通过」无任何损耗字样 → 请求组装通过校验弹出工艺面板。
- 冒烟后已还原 `build.gradle`、`GloryForgeClient.java`；删除 `SmokeRunner.java`、测试世界、`build/smoke-*`、`run/config/glory_craft.json`、`build/moddev/clientRunProgramArgs.txt`；`prepareClientRun` 无 quickPlay。
