# 灵纹迷宫 / 嵌灵解纹：完成后停留确认（docs/80）

> 反馈：成功后界面立刻关闭、跳回工作台/精修页太突兀。本次让两个试炼在完成时先停留在完成界面，展示结果与「完成」按钮，点击后才真正扣材料并写入成品。

## 行为变化

### 之前
- 最后一步被服务端确认后，`CraftServer.key` 立即 `store(null)` + `rune(t)` / `gem(t)` + `apply(...)`；`apply` 通过 `result(msg)` 发空 View，客户端 `CraftScreen.receive` 直接弹掉界面，玩家甚至来不及看清棋盘/最后一次反馈。

### 现在
- 最后一步后：
  - 服务端 `key` 识别 `kind=rune|gem && t.done`：**不结算**，保留 `Save`（`store(s)`），仅回发一个带完成态 `Trial` 的 `View`。
  - 客户端 `Trial.accept` 本地也已 `done=true`，立刻进入完成界面；服务端 `View` 到达后按同一状态重建一次，不会跳走。
  - 玩家点击「完成」后客户端发新 `Request(op="finish", seed=t.seed, kind, part, item)`；`CraftServer.finish` 校验存档/完成态/部件版本后，才执行 `rune(t)`/`gem(t)` 记费、`enough()`、`store(null)`、`apply(t, t.quality(R))`，再由原有结果消息关闭叠层回到精修/工作台并显示结果。
- 完成界面：
  - **灵纹迷宫**：保留最终棋盘（最终灵纹、已点亮符眼、传送阵/封印/冰面轨迹），右栏改为「收笔完成 / 符眼全部点亮 / 铭纹步数与标准 par / 品质 %」；底部换成整宽按钮「完成 · 收笔」。
  - **嵌灵解纹**：左侧显示「解纹成功」、本次 4 枚灵纹大图 + 金色全对点、「全对 4 · 已猜 N 次」「使用提示 H 次」；右侧显示「镶嵌结果 / 契合度 XX% / 宝石属性 ×0.XX / 0 提示 100% · 每提示 -3%」；底部按钮「完成 · 镶嵌宝石」。
- 中途关闭（× / Esc）不会丢结果：`show` 的恢复条件放宽为「`rune`/`gem` 即使 `done` 也可恢复」，再次打开会回到同一完成界面；`finish` 完成结算前存档一直在，掉线重进同样可继续。
- 失败/材料不足：`finish` 内 `rune(t)`/`gem(t)`/`enough()`/`apply` 校验失败时保留 `Save` 并把错误提示发回工作台；补齐材料后可重新打开完成界面再点完成（提示已消耗/未消耗逻辑保持原样）。
- 旧版 `gem failed` 分支仍保留兼容：`store(null)`、不扣宝石、回编辑页。

## 协议

- 新 op：`finish`（`CraftPacket.Request`）。客户端 `CraftScreen.finishTrial()` 带 `finishSent` 防双击；校验 `t.done`、`rune|gem`、非 failed、`ready()`、`revision`。
- `CraftServer.handle` 增加 `case "finish" -> c.finish(q);`。
- 其他试炼（锤击/打磨）暂未改：锤击仍在最后一锤后直接结算；打磨原本就会重开打磨编辑页显示结果。

## 验证

- 全量 67 个测试类、407 项通过（规则层 Trial 测试无需改动，本次为流程/界面层改动）。
- 编译通过；JAR 同步到 dist、PCL 部署包、zip 与本机 PCL。

## 已知边界

- 完成界面不提供「放弃已完成的试炼」按钮；如需放弃只能继续完成结算。
- 若 `finish` 因材料不足失败，客户端叠层会先关闭并在工作台底部提示，补料后需重新打开试炼页（完成态存档保留）。
