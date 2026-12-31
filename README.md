[简体中文](#简体中文) | [English](#english)

# 荣耀锻造 · Glory Forge

> 面向 Minecraft 1.21.1（NeoForge）的 3D 自制武器模组：从手绘蓝图、锻造组装到打磨、铭文、宝石镶嵌与形态变形，造出一把只属于你的“银武”。

## 简体中文

### 简介

Glory Forge（荣耀锻造）把“亲手做一把武器”拆成一条完整的工艺链：先在蓝图绘制台设计部件，再在武器锻造台填装材料、敲击成型，最后在铁砧上慢慢精修。每把银武的外形、材料、重量、攻速、铭文、宝石与形态都由玩家的选择决定，而不是套用固定配方。

模组运行环境：

| 项目 | 版本 |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1.268（需 ≥ 21.1.216） |
| Java | 21 |
| LDLib2 | 2.2.52 |
| GeckoLib | 4.9.6 |

### 核心玩法

#### 1. 蓝图绘制 · Blueprint Table

- 在**蓝图绘制台**逐件绘制武器部件：选择槽位与基础形状，编辑顶点、面、连接与锚点，并设置手持姿态。
- 支持部件树（子部件按连接关系继承父部件方向）、标准/重型部件模板与 10 种武器类型（剑、重锤、斧、镐、锹、锄、弓、弩、三叉戟、剪刀）。
- 蓝图可存入蓝图库、导出为 `.gfblueprint` 文件，也可用纸打印成纸本图纸重新导入；蓝图可保存自定义 2D 武器图标。
- 蓝图校验会给出错误、警告与部件描边提示，缺料、未连接、重叠等问题在绘制阶段就能看到。

#### 2. 武器组装 · Weapon Forge

- 在**武器锻造台**载入蓝图，为每个部件填充材料。材料按体积（mb）计量，金属统一按锭取整计价；同种材料在整把武器上的体积合并计算收益曲线。
- 部件复杂度（顶点数、面数、填充组数）决定锻造所需的锤数与摆锤节奏；摆锤经过绿色区时点击（或按空格）完成敲击。
- 可追加锤数换取**超过 1.00 的品质**（上限 1.50），代价是额外材料；默认追加道具为烈焰棒，可在配置中修改。
- 缺料时不会开始锤击，会弹窗列出缺口清单；创造模式不消耗材料。
- 成品银武由**整把武器的部件连接图**生成，外形部件独立预览、旋转与缩放。

#### 3. 精修加工

在铁砧或武器锻造台上手持银武按住 Shift 右键，进入精修页面：

- **打磨 · 去疵**：新武器表面会生成现实锻造中常见的瑕疵（氧化斑、锤印、划痕、砂眼、夹渣、毛刺），仅显示在打磨页面。首次清理需要用粗砂纸、平锤、细油石依次点击瑕疵光点，然后用抛光油拖拽涂抹、用抹布拖拽擦净泡沫并露出高光。已抛光后再打磨为**提升打磨**：用这把武器造成伤害或消耗耐久积累打磨度，满 100% 可打磨一次，在锋锐（攻击）、致密（耐久）、迅捷（攻速）、轻化（重量）四个方向中选择一个提升，单方向上限 +25%，无次数上限，加成收益递减。
- **铭文 · 灵纹槽**：在部件表面绘制 16×16 自定义纹饰（15 种颜色），可拖动定位、切换面与调整大小。书写消耗 1 个**篆铭笔**耐久与 1 个对应等级的**玄砂墨**（下品 / 凡品 / 玄品 / 灵品 / 神品），铭文等级越高消耗越大、成功率越低；失败会损失部件完整度。含金部件提供第二个铭文槽，并根据金部件体积提高铭文可达到的附魔等级上限。
- **宝石 · 嵌灵位**：从多种切工与低多边形形状中选择宝石，在 3D 模型表面直接点选位置，调整大小与形状；宝石仅贴合表面，不改变部件几何。
- **更换材料**：先预览新材料、消耗与属性变化，确认后才扣料；换材会恢复完整度并清空该部件的打磨、宝石与铭文。
- **修复**：修复材料按各材料对武器耐久的贡献占比分摊，完整度按本次修复的耐久比例下降，最大耐久保持不变。
- **光效**：可分别开关铭文与宝石的发光效果。

#### 4. 变形武器

- 一张蓝图可以声明多个形态，每个形态拥有独立的属性；非主形态按 75% 的形态差异系数结算，并以同名专精武器为基准封顶 90%，防止多形态武器全面超模。
- 攻击距离在面板上基于原版实体交互距离（3.0 格）修正：模型超过参考长度（默认 1.0 格）的部分才转化为额外攻击距离。

### 构建与运行

需要 JDK 21。首次构建会从本地仓库与网络拉取依赖。

```bash
# 构建模组 jar（输出到 build/libs/）
./gradlew build --no-build-cache --no-configuration-cache

# 启动带模组的开发客户端
./gradlew runClient --no-build-cache --no-configuration-cache
```

在 Windows 下使用 `gradlew.bat`。构建产物为 `build/libs/glory_forge-0.2.0-1.21.1.jar`，可放入整合包的 `mods/` 目录（需要同时安装 NeoForge、LDLib2 与 GeckoLib）。

### 配置与数据

- `config/glory_forge-server.toml`：服务端规则开关、属性与形态相关参数。
- `config/glory_craft.json`：锻造与打磨规则（锤数、复杂度、加锤超品质、打磨度与打磨加成、工具消耗、品质上限等），首次进入世界自动生成。
- 数据包路径 `data/glory_forge/glory/materials|weapon_types|part_templates`：材料定义、武器类型与部件模板，可用数据包扩展或覆盖。
- 部分物品（篆铭笔、玄砂墨、打磨工具、符文模板等）目前为占位贴图，暂无合成配方，可在创造模式标签页获取。

### 目录结构

```
src/main/java/com/morrow/glorymod/
  blueprint/   蓝图、绘制编辑、校验与蓝图库
  weapon/      武器类型、形态、攻击距离与成品物品
  assembly/    武器组装与锻造结算
  craft/       锻造试炼、打磨/铭文/宝石/修复/换材流程与规则
  polish/      打磨状态、瑕疵生成与部件渲染辅助
  part/        部件状态、部件模板、铭文与宝石数据
  material/    材料解析、属性结算、体积曲线与槽位角色
  form/        形态切换与专精基准平衡
  client/      界面、3D 预览与渲染
src/main/resources/data/glory_forge/glory/   数据驱动材料、模板与武器类型
docs/design/                                 各阶段设计与数值记录
```

### 许可

本模组代码采用 **All Rights Reserved**（见 `gradle.properties`）。项目基于 NeoForge MDK 模板，模板许可信息见 `TEMPLATE_LICENSE.txt`。

---

## English

> Glory Forge is a 3D weapon-crafting mod for Minecraft 1.21.1 (NeoForge): design your own weapon from a hand-drawn blueprint, forge it, then refine it with polishing, runes, gems and transformation forms.

### Overview

Glory Forge turns "making a weapon yourself" into a complete crafting chain: draw individual parts on the Blueprint Table, load a blueprint onto the Weapon Forge to fill materials and hammer the weapon into shape, then refine it at an anvil. Every Silver Weapon's shape, materials, weight, attack speed, runes, gems and forms come from your choices instead of a fixed recipe.

Requirements:

| Component | Version |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1.268 (requires ≥ 21.1.216) |
| Java | 21 |
| LDLib2 | 2.2.52 |
| GeckoLib | 4.9.6 |

### Core Features

#### 1. Blueprint Table

- Draw weapon parts on the **Blueprint Table**: pick a slot and base shape, edit vertices, faces, links and anchors, and set the hand pose.
- Supports a part tree (sub-parts inherit direction roles from their parent part), standard/heavy part templates and 10 weapon types (sword, mace, axe, pickaxe, shovel, hoe, bow, crossbow, trident and shears).
- Blueprints can be stored in the blueprint library, exported as `.gfblueprint` files, or printed onto paper and imported again; custom 2D weapon icons are saved with the blueprint.
- Validation reports errors, warnings and highlights problem parts (missing materials, disconnected parts, overlaps) while drawing.

#### 2. Weapon Forge

- Load a blueprint onto the **Weapon Forge** and fill each part with materials. Materials are measured by volume (mb); metals are charged per ingot and volumes of the same material across the whole weapon are pooled for the benefit curve.
- Part complexity (vertices, faces, fill groups) determines the number of hammer blows and swing rhythm. Click (or press Space) when the swinging indicator crosses the green zone.
- Additional hammer blows can push **quality above 1.00** (up to 1.50) at the cost of extra materials; the default extra item is a Blaze Rod and can be changed in the config.
- Forging stops with a shortage dialog listing what is missing; Creative Mode consumes no materials.
- The finished Silver Weapon is built from the whole part connection graph, with independent preview, rotation and zoom.

#### 3. Refinement

Hold a Silver Weapon and Shift-right-click an anvil or the Weapon Forge to open the refinement screen:

- **Polish · Blemish Removal**: freshly forged weapons carry realistic forging blemishes (oxidation, hammer marks, scratches, pits, slag, burrs), shown only in the polish screen. First-time cleaning uses Coarse Abrasive Paper, a Planishing Hammer and a Fine Whetstone to click blemish highlights in order, then a Polishing Oil drag to spread foam and a Rubbing Cloth drag to wipe it clean. Once polished, further polishing requires **Polishing Charge**, built up by dealing damage or losing durability with the weapon. At 100% you may polish again and pick one of four directions: Edge (attack), Dense (durability), Swift (attack speed) or Lightness (weight). Each direction caps at +25% with diminishing returns and no use limit.
- **Runes · Spirit Slots**: paint a custom 16×16 rune pattern (15 colors) on a part face, drag to position it, switch faces and adjust its size. Each inscription consumes 1 durability of a Rune Pen and 1 Xuan Sand Ink of the matching grade (Low / Common / Refined / Spirit / Divine). Higher rune levels cost more and reduce success chance; failure damages part integrity. Gold-containing parts unlock a second rune slot and raise the enchantment level cap based on their gold volume.
- **Gems · Inlay Slots**: choose from several cuts and low-poly shapes, place a gem directly on the 3D surface, and adjust its size and shape; gems sit on the surface without altering part geometry.
- **Replace Material**: preview the new material, cost and stat changes before confirming. Replacing resets that part's polish, gems and runes while restoring integrity.
- **Repair**: repair materials are apportioned by each material's durability contribution; integrity loss scales with the repaired durability fraction, and max durability stays unchanged.
- **Glow Toggles**: toggle rune glow and gem sparkle separately.

#### 4. Transformation Weapons

- One blueprint can declare multiple forms, each with independent stats. Non-primary forms use a 75% form coefficient and are capped at 90% of a dedicated single-form weapon, preventing multi-form weapons from dominating every situation.
- Panel attack reach is based on the vanilla entity interaction range (3.0 blocks): only model length beyond the reference length (default 1.0) becomes bonus reach.

### Building and Running

Requires JDK 21. The first build resolves dependencies from the local repository and network.

```bash
# Build the mod jar (output in build/libs/)
./gradlew build --no-build-cache --no-configuration-cache

# Launch the development client with the mod
./gradlew runClient --no-build-cache --no-configuration-cache
```

Use `gradlew.bat` on Windows. The artifact is `build/libs/glory_forge-0.2.0-1.21.1.jar`; place it in your modpack's `mods/` folder together with NeoForge, LDLib2 and GeckoLib.

### Configuration and Data

- `config/glory_forge-server.toml`: server rules, stat and form settings.
- `config/glory_craft.json`: forging and polishing rules (hammer blows, complexity, overcharge, polish charge and bonuses, tool costs, quality cap, etc.), generated on first world load.
- Datapack path `data/glory_forge/glory/materials|weapon_types|part_templates`: material definitions, weapon types and part templates, extensible or overridable by datapacks.
- Some items (Rune Pens, Xuan Sand Ink, polishing tools, rune templates, etc.) currently use placeholder textures, have no recipes yet and are available from the Creative Mode tab.

### Project Layout

```
src/main/java/com/morrow/glorymod/
  blueprint/   blueprints, drawing editor, validation and library
  weapon/      weapon types, forms, reach and finished items
  assembly/    weapon assembly and forging settlement
  craft/       forging trial and polish/rune/gem/repair/replace flows
  polish/      polish state, blemish generation and part render helpers
  part/        part state, templates, rune and gem data
  material/    material parsing, stat resolution, volume curve and slot roles
  form/        form switching and dedicated-weapon balancing
  client/      screens, 3D preview and rendering
src/main/resources/data/glory_forge/glory/   data-driven materials, templates and weapon types
docs/design/                                 design and numeric notes
```

### License

Mod code is licensed under **All Rights Reserved** (see `gradle.properties`). The project is based on the NeoForge MDK template; see `TEMPLATE_LICENSE.txt` for the template license.
