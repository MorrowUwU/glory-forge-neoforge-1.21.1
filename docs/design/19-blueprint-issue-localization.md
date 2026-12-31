# 蓝图检查错误信息汉化

- 原「蓝图检查」弹窗直接显示 `issue.code() + issue.location() + issue.message()`，导致出现 `REQUIRED_SLOT_MISSING manifest.requiredSlots required slot ...` 这类英文枚举与内部路径。
- 新增 `BlueprintIssueText`（`com.morrow.glorymod.blueprint`）：
  - `codeName(BlueprintError)`：全部 21 个错误码的中文名称（如 `REQUIRED_SLOT_MISSING` → 必需槽位缺失、`BUDGET_EXCEEDED` → 体积超出预算、`INVALID_LINK` → 端口连接无效）。
  - `location(String)`：内部路径转中文（`manifest.requiredSlots` → 必需槽位配置、`parts/x.json` → 部件 x、`manifest.forms[id]` → 形态「id」等）。
  - `message(String)`：将 `BlueprintValidator` 全部英文消息模式翻译为中文（必需槽位、重复 ID、网格/动画引用、填充体积、预算超出、变换、端口连接、commit_form 标记等），未识别消息保留原文兜底。
  - `format(Issue)`：输出 `错误码中文  位置：原因`。
- 「蓝图检查 / 组装检查」弹窗改为显示 `错误/警告 + 中文行`，宽度 340→390 避免长句截断。
- `showNotice` 的错误详情若为 `BlueprintError` 枚举名或 `size_limit`/`too_many_parts`/`unknown_weapon_type:` 等内部码，也会转成中文显示。
- 测试：新增 `BlueprintIssueTextTest`（全部错误码有中文名、REQUIRED_SLOT_MISSING 完整中文行、路径与消息模式翻译、未知消息兜底）；全量单测 212/212 通过；实机冒烟 4/4 截图确认检查弹窗显示中文且无原始英文/枚举。
