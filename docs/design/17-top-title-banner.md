# 页面最上部居中大标题（参考图书法贴图：乳白字底 + 暖金橙描边）

- 按参考图书法字形竖读三列：
  - 右列「圖繪機巧」→ 蓝图绘制台
  - 中列「爐鋌鑄兵」→ 武器锻造台
  - 左列「淬鋒礪器」→ 铁砧精修
- 素材：从参考图裁出 12 个字形，去白底取 alpha、滤除孤立墨点（连通域面积 <80px，已删除「圖」周围墨点），统一字高 218px、字间距 109px（半个字高）排版；烘焙乳白渐变字底（#FFF8E8→#FFE6BA）+ 暖橙金描边（#E89332，向外扩 9px）+ 深色暖阴影，输出三张透明 PNG：
  `src/main/resources/assets/glory_forge/textures/gui/title_blueprint.png`(1035×273)、`title_forge.png`(1055×273)、`title_anvil.png`(925×273)。
- `BannerTitle extends UIElement`：在 `drawBackgroundOverlay` 用 `GuiGraphics.blit` 按 32 逻辑像素高、等比居中绘制贴图；根布局最顶部插 33px 全宽标题条；精修原顶栏小号「精修」标签已移除。
- 关键坑：直接 `GuiGraphics.blit` 会绕过 LDLib2 已排队但未 flush 的根面板半透明底，导致标题先画后被根背景覆盖而整体极暗（约 5% 亮度）。必须在 blit 前 `guiContext.graphics.flush()`，并临时 `RenderSystem.setShaderColor(1,1,1,1)`、`enableBlend()`，画完恢复原 shaderColor。
- 验证：实机临时冒烟 7/7 PASS（三界面 BannerTitle 文本与截图目检：居中、字形清晰、暖色乳白+金橙描边）；全量单测 209/209；测后清理脚手架/测试世界并 sha256 还原受保护文件，`prepareClientRun` 确认运行参数无 quickPlay 残留。
