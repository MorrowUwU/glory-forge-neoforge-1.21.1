# 62 预设武器配置文件与接口（`config/glory_presets.json`）

> 2027-01-01。战利品掉落表**不在模组内实现**（由整合包自行用数据包 / 战利品脚本处理）；这里只提供两样东西：
> ① 数据包里的"模型/部件/材料/形态"样本（`glory/samples/<id>.json`，见 `docs/61`）；
> ② 一个可热重载的属性配置文件，用来给预设武器定名称、品质、最终属性与能力；外加一组稳定调用接口和命令。

## 1. 配置文件：`config/glory_presets.json`

首次运行（或文件缺失）时自动创建，自带一条示例；改完保存后下一次调用即生效（按文件修改时间热重载，**无需重启**；文件整体 JSON 非法时保留上一份有效配置并写日志）。

```json
{
  "presets": [
    {
      "id": "glory_forge:starter_sword",
      "sample": "glory_forge:starter_sword",
      "name": "",
      "quality": 0.9,
      "attributes": { "attack": 8.0, "durability": 320.0, "weight": 1.6, "reach": 3.6 },
      "abilities": ["sword_dig", "sword_sweep"]
    },
    {
      "id": "pack:orange_blade",
      "sample": "glory_forge:starter_sword",
      "name": "橙武·流光",
      "quality": 1.0,
      "attributes": { "attack": 11.5, "attackSpeed": 0.2, "reach": 4.0 }
    }
  ]
}
```

| 字段 | 必填 | 说明 |
|---|---|---|
| `id` | 是 | 预设唯一 id（`命名空间:路径`）。命令/接口/创造页用它取武器。缺 id 或非法 id 的条目跳过 |
| `sample` | 否 | 引用数据包样本蓝图 id（模型/部件/材料/形态来源）；缺省 = `id` 本身 |
| `name` | 否 | 成品显示名（≤64 字符）；空/缺省 = 自动名 |
| `quality` | 否 | 0..1，越界夹紧，缺省 **1.0**；影响属性结算与自动名档位 |
| `attributes` | 否 | 最终属性覆盖表（键同 `WeaponStats.attributes()`），见下 |
| `abilities` | 否 | 能力列表覆盖；缺省/null = 沿用武器类型能力；空数组 `[]` = 清空能力 |

**属性键**（合并进结算后的 `WeaponStats.attributes()`，未写的键保持按样本材料/品质结算的值）：

- `attack`：攻击力（面板值）
- `durability`：最大耐久（面板值，同时写入物品最大耐久）
- `attackSpeed`：攻速偏移（面板攻速 = 基础攻速 + 该偏移，见 `StatFormulas`）
- `weight`：重量 kg（面板值）
- `reach`：**面板攻击距离（格）**。低于原版基础距离（默认 3.0）会被钳到基础值；内部按模型长度存储换算（`PresetWeapons.storedReachForPanel`）
- 其它数值键会原样写入 attributes（例如 `miningSpeed` 等扩展键，按各自读取方决定是否生效）；非数字/非有限值/空键忽略

同一 `id` 重复定义时后者覆盖前者并写日志；最多 256 条。

## 2. 调用接口（`com.morrow.glorymod.weapon.PresetWeapons`）

| 方法 | 说明 |
|---|---|
| `ids()` | 全部可用 id = 配置预设 ∪ 数据包样本（去重、排序）。创造页与命令自动使用 |
| `blueprint(id)` | 解析该预设对应的样本蓝图（配置条目按其 `sample` 映射，否则直接把 id 当样本 id） |
| `build(id)` | 按配置默认值生成（品质取配置/缺省 1.0，应用名称/属性/能力覆盖） |
| `build(id, quality)` | 指定品质生成（覆盖配置品质，其余覆盖照常生效） |
| `create(sampleId, quality, nameOverride, attributeOverrides, abilityOverrides)` | 底层接口：直接按样本 + 任意覆盖生成；适合整合包脚本/自定义掉落逻辑 |
| `PresetConfig.all()` / `get(id)` / `invalidate()` | 读取当前预设表 / 单条 / 强制下次重新读文件 |
| 纯函数 `applyStatOverrides(stats, attrs, abilities)` / `storedReachForPanel(panel)` | 属性合并与 reach 换算（供脚本/单测复用） |

- 命令：`/gloryforge sample <id> [quality]`（权限 2）：不带 `quality` 走配置默认（`build(id)`），带 `quality` 覆盖品质（`build(id, quality)`）；生成后放进背包/掉落脚下。
- 战利品表：整合包可自行在数据包/脚本里调用上述接口（如 KubeJS `Java.loadClass` 或执行 `/gloryforge sample` 命令）把预设武器塞进箱子/掉落；模组不再提供掉落函数。
- 预设/样本的几何、部件、材料 fills、形态来自 `data/<ns>/glory/samples/<id>.json`（蓝图内嵌 JSON，格式见 `docs/61`）；同一份样本可被多条 `presets` 复用，各自配不同名称与数值（如上面的 `pack:orange_blade`）。
- 创造页 `glory` 标签末尾会列出全部 `ids()` 的武器（按各自配置生成）。

## 3. 涉及文件

- 新增：`weapon/PresetConfig.java`、`docs/design/62-preset-weapon-config-and-api.md`、`src/test/.../weapon/PresetConfigTest.java`。
- 修改：`weapon/PresetWeapons.java`（配置合并、`build(id)`/`build(id,quality)`/`create(...)`、`applyStatOverrides`/`storedReachForPanel`）、`workbench/GloryCommands.java`（无 quality 参数时用配置默认）、`registry/ModCreativeTabs.java`（按配置生成）、`docs/61`。

## 4. 测试

- `PresetConfigTest` 4 项：配置解析（默认值/夹紧/清理/重复覆盖/非法条目跳过）；非法 JSON 与类型错误返回 null、空表安全；`applyStatOverrides`（属性合并、reach 不在此覆盖、abilities 缺省沿用/显式清空/覆盖、非法值忽略）；`storedReachForPanel` 与 `WeaponReach.effectiveReach` 往返。
- 全量单测通过（见构建记录）。
