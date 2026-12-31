# 快速进入失败修复、逐部件属性预览、当前页面金色标题与银色武器名

## 1. runClient 启动即“无法快速进入游戏 / 无法找到具有指定标识符的世界”
- 根因：之前临时冒烟测试把 `--quickPlaySingleplayer smoke_world_ui2` 写进 `build.gradle`，还原后
  `build/moddev/clientRunProgramArgs.txt` 与 `.gradle` 执行历史/配置缓存仍保留了旧参数，`runClient` 复用了
  已删除的测试世界。
- 处理：删除 `build/moddev/clientRunProgramArgs.txt`、`.gradle/configuration-cache`、`.gradle/8.14.3/executionHistory`，
  运行 `prepareClientRun` 重新生成；确认 `clientRunProgramArgs.txt` 的 User Supplied Program Arguments 为空。

## 2. 属性预览：逐部件单独设定预览材料
- `AttributeResolver` 新增 `previewRange(parts, weaponType, Map<String, ResourceLocation> partMaterials)`
  （旧 3 参重载委托 fallback 实现）：未填材料的部件使用 `partMaterials.get(partId)`，已填真实 `fills` 的部件仍用真实填充。
- `ClientWorkbenchUI` 用 `Map<String, ResourceLocation> previewPartMaterials` 替代单一 `previewRefMaterial`：
  - “属性预览”页按部件列出 `partId + 材料按钮`，每个部件独立打开图标材料选择窗，只修改该部件的预览材料；
  - `syncPreviewMaterials` 在部件增删/魔法开关变化时校正：不在允许范围则回退铁（若允许）或该部件首个允许材料；
  - 属性区间（最差/完美）按各部件自己的预览材料汇总计算。

## 3. 当前页面金色标识
- 右栏信息卡下方新增金色标签 `当前页面  <页签名>`，并在页签切换时更新；选中的页签文字同样变为金色，未选中恢复普通色。

## 4. 武器名称银色并移到部件页面上方
- 顶栏移除 `bpTitleLabel`；改放在左栏“部件”标题上方，颜色改为银色 `0xFFD4DCE8`。
- 顶栏响应式宽度（`applyResponsiveLayout`）不再为武器名预留宽度。

## 5. 验证
- 单元测试：`NewMaterialRulesTest.previewRangeUsesPerPartPreviewMaterialsAndKeepsRealFills` 等，全量 **209/209** 通过。
- 实机临时冒烟 **12/12 PASS**：确认武器名银色且位于左栏（不在顶栏）、页面标题与选中页签金色并随页签更新、
  属性预览页两个部件独立材料按钮、握把改为下界合金后剑刃仍为铁且完美攻击 9.00→14.00；截图目检绘制台与锻造台。
- 测后已删冒烟脚手架/测试世界/新生成蓝图，sha256 还原 `build.gradle`、`GloryForgeClient.java`、`run/options.txt`，
  并确认 `build/moddev/clientRunProgramArgs.txt` 无 quickPlay 残留。
