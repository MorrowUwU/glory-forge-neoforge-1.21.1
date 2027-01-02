# EntityStudio（ES）最小验证自动化（docs/68）

日期：2027-01-02

对应路线图：`docs/67-uchigatana-sheath-dbe.md` 的后续——把 DBE 动画方案评估中的 EntityStudio 最小验证做成一条命令可跑的自动脚本。

## 1. 组成

| 文件 | 作用 |
|---|---|
| `tools/es_verify.py` | 编排脚本：备份/准备测试世界 → 运行 `gradlew runEsVerify` → 收集截图/日志 → 打印自动总结 → 还原环境 |
| `src/main/java/com/morrow/glorymod/client/verify/EsVerifyRunner.java` | 客户端内 5 步自动探针（仅 `-Dglory.esverify=true` 时由 `GloryForgeClient` 反射安装；`jar` 排除该包） |
| `src/main/java/com/morrow/glorymod/client/render/WeaponRenderProbe.java` | 轻量渲染探针（默认 `ENABLED=false`，正常游戏零行为变化），记录 BEWLR / 腰间入鞘 / 第一人称取消调用次数 |
| `build.gradle` → `runs.esVerify` | 专用运行配置：`client()` + `--quickPlaySingleplayer es_verify_world` + `-Dglory.esverify=true` + `-Dglory.esverify.out=<project>/build/es-verify` |

用法（Git Bash / PowerShell 均可）：

```bash
python tools/es_verify.py            # 启动开发客户端自动跑 5 步并打印总结（约 1 分钟）
python tools/es_verify.py --tests    # 先跑全量单测再验证
python tools/es_verify.py --keep-world   # 保留测试世界便于手动复查
```

退出码：`0` 全部 PASS；`1` 有 FAIL/SKIP；`2` 未产出报告（启动失败/超时）。
产物在 `build/es-verify/`：`report.md`、`report.json`、`screenshots/esverify_*.png`、`latest.log`（客户端日志副本）、`client-run.log`（Gradle 输出）。

脚本不会污染日常开发配置：
- `run/options.txt` 运行前备份、结束后还原（相机模式 / hideGui / FOV 会被验证改动）；
- `run/saves/es_verify_world` 为一次性复制（从 `新的世界` 或最新存档复制，带 `.es_verify_marker`，结束即删除；同名无 marker 的目录不会被删）；
- `run/config/glory_craft.json` 若运行前不存在则结束后删除；
- ES 自己的 `run/serverconfig/es-server.toml`、`run/config/photon-client.toml` 等首次生成后保留（属于正常模组配置）。

## 2. 5 步自动验证内容

| 步骤 | 内容 | 判定（探针/断言） |
|---|---|---|
| 1 环境与加载 | 读取 `ModList` 中 es/photon/kilagraph/minebox3d/ldlib2/geckolib 版本 | `es` 已加载（否则中止后续步骤） |
| 2 挂载 ES 玩家模型 | 服务端控制台执行 `/es mount @s body es:player`；搭测试石台并把玩家传送过去；第三人称截图 | `ESMounts` 中存在 `body` 且 prefab=`es:player`；`ESEntityRuntime.instance(player,"body") != null`（树已构建） |
| 3 手持打刀（出鞘） | 内存中按 `glory_forge:uchigatana` 生成测试打刀（blade/sheath/grip 铁填充，不写蓝图库/配置）放主手；第三人称后/前截图 | `SheathState.requiresSheath && isDrawn`；`WeaponRenderProbe` 记录到非 GUI 的 BEWLR 绘制（ES 手持层确实调用了我们的渲染器）；`stowedSheathOnly>0`（腰间空鞘渲染生效） |
| 4 收刀 / 第一人称 / 自动拔刀 | 4a 客户端发 `C2SRequestSheathPayload(false)`；4b 切第一人称；4c 第三人称后/前；4d 生成盔甲架并调用 `ServerPlayer.attack` 触发 `AttackEntityEvent` | 4a `WEAPON_DRAWN=false`；4b 第一人称 `RenderHandEvent` 被取消且无 BEWLR 绘制；4c `stowedFull>0` 且无手持绘制；4d 自动变回 `drawn=true`、空鞘挂腰与手持刀身都重新绘制 |
| 5 卸载恢复 | 控制台执行 `/es unmount @s body`；第三人称截图 | `body` 挂载已移除；原版渲染下 `RenderPlayerEvent.Post` 与 BEWLR 手持、空鞘挂腰都恢复调用 |

输出报告按 5 个分组展示，组内包含 10 条细项（如 4a/4b/4c/4c2/4d）的 PASS/FAIL 与探针计数。

### 实现中踩到的两个坑（已修）

- **hideGui 会跳过第一人称手部渲染**：`GameRenderer` 在 `options.hideGui=true` 时根本不调用 `ItemInHandRenderer`，导致第一人称入鞘检查变成“0 次取消也是通过”的假阳性。现 4b 步骤强制 `hideGui=false`，4c 起恢复 `hideGui=true`；实测 `fpHandCanceled=154`。
- **渲染探针要能收到被取消的 `RenderLivingEvent.Pre`**：ES 用 `RenderLivingEvent.Pre` 取消原版玩家模型；探针监听器必须 `receiveCancelled=true` 才能看到 ES 的取消次数（否则一直是 0）。

## 3. 实机验证结果（2027-01-02 16:09，`python tools/es_verify.py`）

- 版本：`es=21.0.0.6.beta`、`photon=3.0.0`、`kilagraph=21.1.0.22`、`minebox3d=21.1.0.8`、`ldlib2=2.2.54.a`、`geckolib=4.9.6`
- 结果：**10 PASS / 0 FAIL / 0 SKIP**（日志中 ES/Photon/本模组相关 ERROR 行 0 条）
- 关键观察：
  - 内置 `es:player` 默认挂载 flags=`skin`（`HIDE_HOST_RENDER`，不接管移动），ES 取消原版玩家模型 `317/317` 次；但 `PlayerRenderer.render` 在 `super.render` 之后仍照常触发 **`RenderPlayerEvent.Post`**（317 次）——因此 `StowedWeaponRenderer` 不需要改动即可在 ES 模型下挂腰。
  - ES 手持物品由 prefab 的 `InventoryRendererComponent` → `VanillaDrawing` → 原版 `ItemRenderer.renderStatic` 绘制；我们的 BEWLR `renderByItem` 被以 `thirdperson_righthand` 调用（约 208 次/35 tick），**ES 玩家模型可直接渲染本模组的蓝图武器**，无需迁移到 ES 挂点渲染。
  - 出鞘：手部画刀身 + 腰间画空鞘；入鞘：主手不画 + 腰间画整把带鞘；第一人称入鞘时主手 `RenderHandEvent` 取消 154 次且无 BEWLR 绘制；攻击自动拔刀后两种渲染都恢复。
  - 卸载后 `body` 挂载移除，原版手持与腰挂渲染恢复正常（`rlCanceled` 从 ~317 回落到 0~1）。
  - 截图目检（`build/es-verify/screenshots/`）：正面出鞘可见右手持刀、左腰空鞘；正面入鞘可见主手空、左腰整把带鞘；第一人称入鞘画面无手部武器。

## 4. 仍需人工 / 后续

- **ES 资产与 Montage**：`/es editor` 里制作 Player prefab 的 AnimBlueprint、拔刀/收刀/攻击 Montage 属资产工作，脚本不生成 ES 资产；验证通过后可按 `docs/67` 的 DBE 软兼容位置替换为 `EsAnimBridge`（Java 调 `AnimationBlueprintComponent.montages().play(...)` + 自定义 Java Update 写入打刀/出鞘状态）。
- **多人同步**：脚本只启动一个客户端，跨客户端 Montage/挂载同步需另开第二个客户端验证。
- **视觉微调**：截图仅用于目检，模型比例/挂点位置/贴图效果仍需在实机确认。
- 本次未修改`weapon_types/uchigatana.json`等正式玩法数据；`EsVerifyRunner` 已被 `jar` 排除，发布包只多一个 `WeaponRenderProbe`（默认关闭）。
