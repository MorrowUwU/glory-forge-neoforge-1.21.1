# 35 铭文纹饰等距展开环绕投影（RuneWrap）


> **修订（docs/37）**：等距展开环绕投影已被取消，现改为**只在选中的单个面上显示**（短边封顶 + 中心钳制 + 单面裁剪）；本文档仅保留作历史方案参考。
日期：2026-12-28

## 背景

docs/34 的纹饰是「单面参数域贴图」：把 16×16 图案铺在选中的那个面上，按该面 4 个顶点的双线性参数化定位，并用 `RUNE_SPAN=0.55` 的固定比例覆盖。这带来两个问题：

1. **比例畸变**：窄长剑刃（宽 ≪ 长）上，覆盖比例按长边取，图案在宽度方向被压缩，单格不再是正方形；
2. **不能环绕**：图案超出当前面就被裁掉，无法自然延伸到相邻的侧面/背面。

本次改为**等距展开（unfold）投影**：把纹饰放在根面切平面上，保持部件真实空间中的 1:1 正方形比例；超出根面的部分沿共享边把相邻面逐个翻到同一平面后继续裁剪绘制，贴花回投到各面的真实 3D 位置。跨面环绕时不拉伸、不压缩、不错位。

## 新增 `geometry/RuneWrap.java`

> 后续修订见 docs/36：`DEPTH` 调为 `0.0045f`（铭文图层整体抬升、不与原材质/旧贴纸重叠），默认脉动改为 `defaultPulse`（0.70~0.94）；`CraftScreen` 预览新增滚轮缩放与右键旋转。

- 常量：`SPAN = 0.55f`（根面切平面内正方形边长 = 根面 2D 包围盒长边 × SPAN）、`DEPTH = 0.0045f`（沿面法线外偏，独立图层防 z-fighting；docs/36 起由 0.0015 上调）、`MAX_DEPTH = 6`、`MAX_INSTANCES = 96`、`GIRTH_FIT = 0.95f`。
- 数据结构：
  - `Poly(xyz, nx, ny, nz, argb)`：裁剪后的凸多边形贴片（xyz 已外偏，argb 为调色盘颜色）；
  - `Layout(side, anchorX, anchorY, polys)`：边长、根面切平面内的锚点、贴片列表。
- 流程 `build(mesh, face, u, v, cells, depth)`：
  1. 每个面建立局部正交标架（`ex` 沿首条边投影到面内、`ey = n × ex`），顶点转成面内 2D（`FaceGeo`）；
  2. 根面锚点仍用前 4 顶点双线性 `(u,v)`（兼容 docs/34 存档的 `runeU/runeV`）；
  3. 按 3D 坐标量化（1e-4）匹配共享边，从根面开始 BFS，沿共享边把邻面翻到当前切平面（`Inst`：两侧镜像、深度、chart 坐标），并按锚点包围盒距离 `reach` 剪枝；同一展开位置用 chart 原点/基向量量化去重；
  4. **环绕周长限制**：若某展开副本与根面重合且只在 X 或 Y 方向平移 `o`，说明绕部件一周回到自身，则 `side = min(side, 0.95·|o|)`，避免纹饰绕一圈后与自身重叠（窄剑刃因此封顶在 `0.95 × 2×(宽+厚)`）；
  5. 把每个非透明格（`cells[row*16+col]`）在切平面内按 `side/16` 的格子生成正方形，与展开后的面三角做 Sutherland–Hodgman 凸裁剪；裁剪出的顶点经 `Inst` 逆变换回到该面本地 2D，再回到 3D 并沿面法线外偏 `depth`，输出 `Poly`；
  6. 空白图案返回带 `side/anchor` 的空 `polys`；参数非法返回 `Layout.EMPTY`。

## 渲染接入

- `client/render/PartMeshRenderer`：
  - `RUNE_SPAN = RuneWrap.SPAN`；`runeLayout(mesh, face, u, v, art)` 解码纹饰并带 LRU 缓存（16 项，key = mesh 身份 + 顶点/面数 + 面 + u/v 位模式 + art 哈希）；
  - `runeLayer(pose, buffer, mesh, face, u, v, art, light, glow, alpha)`：独立批次 + 位姿栈，`entityTranslucent(WHITE_TEXTURE)`，逐 `Poly` 扇形三角化、顶点色取调色盘色，alpha 默认走 `defaultPulse(t)`：`0.70 + 0.24·(0.5+0.5·sin(t/620ms))` 缓慢脉动（0.70~0.94，docs/36 起由 0.55~0.82 上调），`glow` 时满亮；
  - `runeLayer(pose, buffer, mesh, part, light)` 为部件版本；`stickers()` 只保留旧版固定贴纸与宝石贴花，不再承担自定义纹饰。
- 三处调用统一走新图层：`PartSceneObject`（组装/精修三维预览）、`WeaponBlueprintRenderer`（成品/蓝图武器）、`CraftScreen.runeEditor` 的 150×150 预览。
- 更换纹饰后随 `Finish.runeArt/runeFace/runeU/runeV` 原样透传，无需改服务端与存档结构。

## 效果

- 方块类部件（正方形面）：边长 0.55×边，完全落在根面内，单格严格正方形。
- 标准剑刃（0.16×0.90×0.06）：基础边长 0.495，受绕 X 方向周长 0.44 限制为 0.418；贴片分布在正面、两侧面与背面，总面积仍等于 `0.418²`（等距映射，无自我重叠）。
- 只画最左一列时，超出正面的部分连续绕到左侧面与背面，列宽保持一个格宽 `side/16`，不被压缩。

## 验证

- 单元测试：新增 `geometry/RuneWrapTest`（4 项：方块面不变形且总面积守恒、单格严格正方形、窄剑刃跨面环绕且周长封顶、最左列绕到背面不压缩），全量 **274/274** 通过。
- 实机冒烟 **17/17 PASS**：铭文编辑页（空白提示、绘制 24 格、三维拖动定位、切面恢复）→ 试炼携带纹饰 → 成品写入台面并在精修页多角度（默认/yaw 135°/45°/−45°）截图可见纹饰沿窄剑刃连续环绕到侧面。
- 冒烟临时文件（`SmokeRunner`、`build.gradle` 的 quickPlay、`GloryForgeClient` 钩子、测试世界 `smoke_world`、`smoke-*` 输出、`glory_craft.json`、崩溃报告）已清理还原，`prepareClientRun` 生成的参数无 quickPlay。
- 构建产物：`build/libs/glory_forge-0.2.0-1.21.1.jar`。
