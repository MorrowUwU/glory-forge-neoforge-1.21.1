# 55 缺陷修复 F1~F7（2026-12-31）

来源：项目审计修复清单（同包 `E:\mc\glory forge-neoforge-1.21.1` 的 F1~F7 对比说明），本轮在当前工程逐项落地。
验证：全量单测 **333 / 333 通过**（原 330 + 新增 3 项），`jar` 重建。

| 编号 | 问题 | 修改文件 |
|---|---|---|
| F1 | 形态切换期间切手会把 build 复制/串写到另一把武器 | `form/FormService.java` |
| F7 | 换低耐久材料可能把武器直接判成损坏 | `craft/Care.java`、`refine/WeaponRefineService.java` |
| F2 | 单步划痕修好后仍显示未完成、可重复点击 | `craft/Trial.java`、`client/ui/CraftScreen.java` |
| F6 | 耐久耗尽后仍继续连锁砍树/挖矿 | `tool/TreeFeller.java`、`tool/AreaMiner.java` |
| F3 | 服务端允许删除主形态，manifest 与 forms[0] 类型矛盾 | `blueprint/BlueprintEdits.java`、`blueprint/BlueprintValidator.java`、`blueprint/BlueprintIssueText.java` |
| F4 | 预算可低于几何体积，用极少材料换完整属性 | `blueprint/BlueprintService.java`、`blueprint/BlueprintEdits.java`、`blueprint/BlueprintValidator.java`、`blueprint/BlueprintError.java`、`blueprint/BlueprintIssueText.java` |
| F5 | 打磨度只在部分耐久消耗处累计 | `weapon/ModularWeaponItem.java`、`weapon/VanillaWeaponBehavior.java`、`form/FormService.java` |

## 要点

- **F1**：`PendingSwitch` 绑定发起时的快捷栏槽位 `selected`、物品栈引用与 `ASSEMBLY_PROGRESS.revision`；提交时任一变化即放弃并提示失败，不再写错武器或覆盖已被编辑的武器。
- **F5**：`ModularWeaponItem.damageItem` 统一累计打磨度（仅按实际扣除 `applied`，创造模式不计），移除 `VanillaWeaponBehavior` 五处显式调用；形态切换用 `setDamageValue`，单独按 `nextDamage − carriedDamage` 的切换损耗补记一次。
- **F7**：`Care.resizeDamage(prior, oldMax, newMax[, lock])` 按旧上限比例折算损伤；原本已损坏（剩余 ≤ lock）保持损坏，未损坏至少保留 lock+1 点耐久；`WeaponRefineService.commitParts` 改用它。旧 `switchDamage` 保持用于形态切换（比例 + 切换消耗）。
- **F2**：`Trial.polishRequiredSteps(i)` / `polishSpotDone(i)` 按 `PolishTools.requiredSteps(kind).length` 动态判定完成；`polishSpotsLeft`、`acceptPolish` 与 `CraftScreen` 的 `visiblePolishSpots` / `polishSpotAt` / `drawPolishRings` 全部改用，单步划痕修一次即消失。
- **F6**：`TreeFeller` / `AreaMiner` 入口与循环检查 `Care.broken(tool)`（银武耐久被夹在损坏线前，物品永不 `isEmpty`）；`AreaMiner` 改为每破坏一格立即扣 1 耐久，损坏即停。
- **F3**：`removeForm` 直接拒绝删除 `forms[0]`；`BlueprintValidator` 增加「forms[0].weaponType 必须等于 primaryWeaponType」校验（`INVALID_FORM`），并补中文提示映射。
- **F4**：`set_budget` 服务端操作一律拒绝；`withPartBudget` 与 `BlueprintValidator.validatePart` 校验预算不低于几何体积（魔法浮空部件用动画最大预算 `computeMaxBudgetMb`）；新增 `BlueprintError.INVALID_BUDGET` 及中文提示「体积预算与几何不符 / 体积预算 $1mb 低于几何体积 $2mb」。ZIP 导入与快照恢复会以 `INVALID_BUDGET` 拒绝低于几何体积的历史蓝图。

## 新增测试

- `CraftTrialTest#singleStepScratchSpotCompletesImmediately`
- `FormDurabilityCarryTest#resizingDurabilityKeepsProportionAndBrokenState`
- `BlueprintEditsTest#budgetBelowGeometryIsRejectedByEditValidatorAndImport`
- `BlueprintEditsTest#linkClearFormsAndSnapshotJsonWork` 追加：主形态不可删除；`forms[0]` 类型与 `primaryWeaponType` 不一致时返回 `INVALID_FORM`。

## 未做实机验证

F1、F5、F6 的真实服务端玩家/世界路径只通过编译与单测覆盖；本轮按约定未启动客户端冒烟。
