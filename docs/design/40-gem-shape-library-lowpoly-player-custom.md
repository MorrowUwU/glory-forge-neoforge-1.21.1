# 40 宝石常见切工形状库（低面数）、玩家自定义形状、自制贴图与铭文发光观感


> **修订（docs/41）**：宝石入口改名「宝石 · 嵌灵位」；紫水晶/石英/回响碎片贴图改为 16×16 像素风（沿用原版调色板，风格对齐钻石/绿宝石）。
日期：2026-12-28

## 背景

1. 铭文仍被反馈「与原图层重叠/间隙明显」，需要做成**发光贴图**观感并把贴图位置略微下调（减小悬浮距离）；
2. 需要一套常见宝石切工的 3D 模型库（圆形、椭圆形、祖母绿形、阿斯切形、公主方形、垫形、梨形/水滴形、
   马眼形、心形、雷迪恩形、三角形/盾形、长方形/梯方形），方便后续新增宝石镶嵌材料时按类型配置形状；
3. 玩家要求**在游戏里直接自定义宝石形状**（而不是开发时固定死每种宝石的造型）；
4. 为紫水晶、石英、回响碎片各自选定一种常见形状并**绘制专属贴图**；
5. 模型**面数/边数不要太多**（低多边形控制）。

## 1. 宝石形状库（`geometry/GemModels.java`、`part/GemStyleCatalog.java`）

### 1.1 形状与面数

所有模型底面为 `z=0` 的平整封口（贴合部件表面），轮廓居中且最大外接半径 = 1；折面切工每片用面法线保留晶体切面感，
平滑蛋面用逐顶点法线；UV 为俯视平面投影并按模型包围盒铺满 `0..1`（配合安全 UV 窗口采样贴图）。

| 形状 key | 中文名 | 轮廓/切工 | 边数 | 四边形数（低面数） |
|---|---|---|---|---|
| `round` | 圆形 | 正十二边形明亮式单冠 + 平顶台面 | 12 | 48 |
| `oval` | 椭圆形 | 12 段椭球蛋面（0.74×1.00×0.86，平滑法线） | 12 | 48 |
| `emerald` | 祖母绿形 | 切角长方形 + 两圈阶梯式刻面冠部 | 8 | 40 |
| `asscher` | 阿斯切形 | 切角正方形 + 两圈阶梯式同心刻面 | 8 | 40 |
| `princess` | 公主方形 | 正方形四个尖角 + 明亮式单冠 | 4 | 16 |
| `cushion` | 垫形 | 圆角方形（每角 2 段圆弧采样）+ 明亮式单冠 | 12 | 48 |
| `pear` | 梨形／水滴形 | 圆弧底 + 上端单尖点的水滴轮廓 + 明亮式单冠 | 12 | 48 |
| `marquise` | 马眼形 | 上下双尖点的橄榄/透镜轮廓 + 明亮式单冠 | 10 | 40 |
| `heart` | 心形 | 左右对称、顶部凹缺口清晰的心形轮廓 + 明亮式单冠 | 16 | 64 |
| `radiant` | 雷迪恩形 | 切角长方形 + 明亮式单冠 | 8 | 32 |
| `trillion` | 三角形／盾形 | 圆角等边三角形 | 9 | 36 |
| `baguette` | 长方形／梯方形 | 细长矩形（长宽比 2.5:1）+ 两圈阶梯式刻面 | 4 | 20 |
| `octagon8` | 八边切面宝石（钻石默认） | 四条直边 + 四条斜边（上方两条短斜边、下方两条长斜边） | 8 | 32 |
| `prism6` | 六边棱柱（绿宝石默认/兼容） | 六边形直腰 + 收顶 + 平顶 | 6 | 24 |
| `sphere12` | 十二边球冠（青金石默认） | 12 段低面数球冠（3 环带 + 顶点 + 底封） | 12 | 48 |
| `hemisphere12` | 十二边半球体（通用回退/兼容） | 12 段半球 | 12 | 60 |

- `GemStyleCatalog.SHAPES` 给出玩家可切换顺序（12 种常见切工 + `octagon8`/`prism6`/`sphere12`）；
- `modelLabel` 提供中文名；`normalizeModel` 支持常见别名（`circle`/`triangle`/`rectangular`/`teardrop`/
  `navette`/`pillow` 等）与旧模型名迁移（`octahedron`→`oval`、`pebble`→`cushion`、`drop`/`shard`→`pear`）；
- 配置示例（新增宝石材料时直接指定形状）：
  `mod:ruby=model:marquise,scale:0.18,texture:mod:textures/item/ruby.png`。

## 2. 默认分配与自制贴图

- **紫水晶**（`minecraft:amethyst_shard`）：`oval` 椭圆形 + `glory_forge:textures/item/gem_amethyst.png`；
- **石英**（`minecraft:quartz`）：`cushion` 垫形 + `glory_forge:textures/item/gem_quartz.png`；
- **回响碎片**（`minecraft:echo_shard`）：`round` 圆形 + `glory_forge:textures/item/gem_echo_shard.png`；
- 三者贴图均为 32×32 完全不透明切面宝石图（径向渐变 + 16 楔形刻面明暗 + 中央亮台面 + 高光/星点），
  UV 窗口 `0:0:1:1`，染色 `0xFFFFFFFF`（贴图本身带色），尺寸系数 0.20；
- 钻石/绿宝石/青金石沿用原版物品贴图与安全 UV 窗口；`GemStyleCatalog.defaultStyleLines()` 与 `GloryConfig` 说明同步。

## 3. 玩家自定义形状

- **宝石镶嵌编辑页**（`CraftScreen.gemEditor`）右栏新增 `形状 <中文名>` 与 `上一个` / `下一个` 按钮，
  可循环切换全部 `GemStyleCatalog.SHAPES` 形状；切换宝石类型时形状重置为该类型默认；选中槽已有宝石时载入其形状。
- `CraftScreen.previewGem()` 使用玩家所选形状实时渲染预览。
- 持久化链路：`CraftPacket.Request` 末尾新增 `String model`（保留旧构造重载）→ `CraftServer.start` 校验并写入
  `Trial.model`（`Public` 字段随试炼存档/恢复 JSON 持久化）→ `CraftServer.apply` 把 `shape` 写入 `GemInlay.model`
  与 `GemInlay.texture`；重新打开编辑页或试炼恢复时沿用该形状。
- 旧存档迁移：`GemStyleCatalog.isLegacyDefaultModelName` + `resolveGemModel` 把旧默认模型名迁移为该类型当前默认；
  `parse` 遇到整行旧默认配置（旧模型名 / 钻石旧半球）时整行重置为新默认（含新贴图、UV、染色）；旧宝石渲染时同时切换类型当前贴图。

## 4. 铭文发光贴图与位置回调

- **贴图下移**：`RuneWrap.DEPTH` 由 `0.0045` 回调到 `0.0020`（仍略高于表面避免深度冲突，但明显减小悬浮间隙）。
- **发光贴图观感**：
  - `RuneWrap.Layout` 新增 `List<Poly> glow`：半分辨率光晕格（每格 2×2 纹饰格，覆盖图案外扩 ±2 格），
    按光晕格中心到最近已绘制纹素的距离做二次衰减（半径 2.6 格、最大不透明度 0.42），颜色取最近纹素颜色并提高白度 55%，
    alpha 打包在 ARGB 高字节；与核心一样裁剪到根面内并沿法线外偏同样深度。
  - `PartMeshRenderer.runeLayer` 分三遍绘制：
    1. `RenderType.eyes(WHITE_TEXTURE)` 加色混合绘制柔光光晕（`ONE,ONE`，预乘颜色；着色器不含光照贴图，自发光）；
    2. `RenderType.entityTranslucent(WHITE_TEXTURE)` 绘制提亮 42% 的核心（保持颜色与形状）；
    3. 再以 `eyes` 叠加一层不受法线/光照方向影响的加色自发光核心（`glow ? 0.82 : 0.34` 倍率），
       消除 `entityTranslucent` 顶点着色器中 `minecraft_mix_light` 对背光法线的压暗，呈现真正「发光贴图」观感。
  - 脉动透明度区间调整为 `0.86~1.00`（`defaultPulse`，约 3.9 秒周期），核心更实、更像自发光。
- `PartSceneObject`、`WeaponBlueprintRenderer`、`CraftScreen` 预览共用同一入口，全部自动生效。

## 5. 测试与验证

- 单元测试 **297/297** 通过（`./gradlew build --no-build-cache`）：
  - `GemModelsTest`：12 种常见形状 + 专属/兼容模型几何有效（单位法线、平底、台面、UV 0..1、面数 ≤64）；
    八边钻石的直边/斜边（两条长斜边两条短斜边）；母绿/阿斯切/梯方形阶梯冠部；垫形圆角方形；
    梨形单尖点圆底；马眼双尖点；心形对称与凹缺口；三角形圆角凸；椭圆平滑蛋面；
  - `GemStyleCatalogTest`：三种宝石默认形状与自制贴图；12 形状可配置/有中文名；任意模型别名；旧配置整行迁移；
    旧存档模型迁移；非法输入回退；
  - `RuneWrapTest`：新增 `glowHaloSurroundsPatternAndFadesWithDistance`（光晕裁剪在面内、alpha 衰减范围、面积大于核心）。
- 实机冒烟（「新的世界」副本，低面数调整前运行）**12/12 PASS**：精修/铭文/宝石编辑页、钻石八边切面、绿宝石六棱柱、
  紫水晶椭圆（新贴图）、石英垫形（新贴图）、回响碎片圆形（新贴图）、青金石球冠、铭文 240% 放大发光观感；
  玩家切换形状（`上一个`/`下一个` 命中 prism6/octagon8）并选择心形保底镶嵌，保存 `GemInlay.model=heart` 且精修页正确显示；
  合计 12 项全过。
- 低面数调整后重新运行相关单测与全量构建（297/297）并产出 `build/libs/glory_forge-0.2.0-1.21.1.jar`（含 3 张新贴图）。
- 冒烟脚手架（`SmokeRunner`、`build.gradle` quickPlay/`glory.smoke`、`GloryForgeClient` 钩子、`run/saves/smoke_world`、
  `build/smoke-*`、`run/config/glory_craft.json`）已清理还原，`prepareClientRun` 参数无 quickPlay。
