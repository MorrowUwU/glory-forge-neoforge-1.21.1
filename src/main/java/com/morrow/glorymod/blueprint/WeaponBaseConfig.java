package com.morrow.glorymod.blueprint;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.WeaponBaseDef;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;

/**
 * 剑胚（基底）配置文件（docs/60 M2 修订二）：{@code config/glory_bases.json}。
 *
 * <p>数据包里的 {@code data/<ns>/glory/weapon_bases/<id>.json} 提供内置剑胚定义；本配置按 {@code id}
 * <b>覆盖</b>同名剑胚（底料材料/体积、工艺系数、额外预算等），也可以写入全新的剑胚 id 追加进列表。
 * 未在配置里出现的 id 继续沿用数据包定义。</p>
 *
 * <p>文件按修改时间热重载：改完保存后下一次读取即生效，无需重启。</p>
 */
public final class WeaponBaseConfig {

    /** 配置条目（Gson 直接映射）。 */
    public static final class Entry {
        public String id;
        public String name;
        public String weaponType;
        public Integer tier;
        public Double efficiency;
        public Integer extraBudgetMb;
        public List<FillEntry> baseFills;
        public String starterSample;
        public String description;
    }

    /** 底料条目。 */
    public static final class FillEntry {
        public String material;
        public Integer volumeMb;
        public String slot;
    }

    private static final class Root {
        List<Entry> bases;
    }

    public static final String FILE_NAME = "glory_bases.json";
    public static final int MAX_BASES = 64;
    public static final int MAX_FILLS = WeaponBaseRules.MAX_BASE_FILLS;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Object LOCK = new Object();
    private static volatile Map<ResourceLocation, WeaponBaseDef> cache = Map.of();
    private static volatile long loadedModified = -1L;

    private static final String DEFAULT_JSON = """
            {
              "bases": [
                {
                  "id": "glory_forge:rough_sword",
                  "name": "粗胚",
                  "weaponType": "glory_forge:sword",
                  "tier": 0,
                  "efficiency": 1.00,
                  "extraBudgetMb": 0,
                  "baseFills": [],
                  "description": "无底料，材料与工艺全靠自己。"
                },
                {
                  "id": "glory_forge:fine_sword",
                  "name": "良胚",
                  "weaponType": "glory_forge:sword",
                  "tier": 1,
                  "efficiency": 1.04,
                  "extraBudgetMb": 200,
                  "baseFills": [
                    { "material": "glory_forge:iron", "volumeMb": 400 }
                  ],
                  "description": "底料 400mb 铁，工艺 +4%，可额外填充 200mb。"
                },
                {
                  "id": "glory_forge:refined_sword",
                  "name": "精胚",
                  "weaponType": "glory_forge:sword",
                  "tier": 2,
                  "efficiency": 1.08,
                  "extraBudgetMb": 300,
                  "baseFills": [
                    { "material": "glory_forge:iron", "volumeMb": 600 }
                  ],
                  "description": "底料 600mb 铁，工艺 +8%，可额外填充 300mb。"
                },
                {
                  "id": "glory_forge:superb_sword",
                  "name": "宝胚",
                  "weaponType": "glory_forge:sword",
                  "tier": 3,
                  "efficiency": 1.12,
                  "extraBudgetMb": 400,
                  "baseFills": [
                    { "material": "glory_forge:iron", "volumeMb": 800 }
                  ],
                  "description": "底料 800mb 铁，工艺 +12%，可额外填充 400mb。"
                }
              ]
            }
            """;

    private WeaponBaseConfig() {
    }

    /** 配置中定义的剑胚（按文件修改时间自动重载）；配置目录不可用时返回空表。 */
    public static Map<ResourceLocation, WeaponBaseDef> all() {
        Path path = configPath();
        if (path == null) {
            return cache;
        }
        try {
            synchronized (LOCK) {
                if (!Files.exists(path)) {
                    Path parent = path.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    Files.writeString(path, DEFAULT_JSON, StandardCharsets.UTF_8);
                    loadedModified = -1L;
                }
                long modified = Files.getLastModifiedTime(path).toMillis();
                if (modified != loadedModified) {
                    String raw = Files.readString(path, StandardCharsets.UTF_8);
                    Map<ResourceLocation, WeaponBaseDef> parsed = parse(raw);
                    if (parsed != null) {
                        cache = parsed;
                        loadedModified = modified;
                        GloryForge.LOGGER.info("Loaded {} weapon base override(s) from {}",
                                parsed.size(), path.getFileName());
                    }
                }
            }
        } catch (Throwable t) {
            GloryForge.LOGGER.warn("读取剑胚配置失败（{}）：{}", path, t.toString());
        }
        return cache;
    }

    /** 数据包内置剑胚 + 配置覆盖/追加后的总表（配置优先）。 */
    public static Map<ResourceLocation, WeaponBaseDef> merged() {
        return merge(GloryData.weaponBases(), all());
    }

    /** 纯函数：内置定义 + 配置覆盖/追加（配置优先）。 */
    public static Map<ResourceLocation, WeaponBaseDef> merge(Map<ResourceLocation, WeaponBaseDef> builtin,
                                                             Map<ResourceLocation, WeaponBaseDef> overrides) {
        if (overrides == null || overrides.isEmpty()) {
            return builtin == null ? Map.of() : builtin;
        }
        Map<ResourceLocation, WeaponBaseDef> out = new LinkedHashMap<>();
        if (builtin != null) {
            out.putAll(builtin);
        }
        out.putAll(overrides);
        return Map.copyOf(out);
    }

    /** 读取一个剑胚定义（配置覆盖优先，回退数据包）。 */
    public static WeaponBaseDef get(ResourceLocation id) {
        if (id == null) {
            return null;
        }
        WeaponBaseDef fromConfig = all().get(id);
        if (fromConfig != null) {
            return fromConfig;
        }
        return GloryData.weaponBase(id);
    }

    /** 强制下一次访问重新读取文件（测试/调试用）。 */
    public static void invalidate() {
        synchronized (LOCK) {
            loadedModified = -1L;
        }
    }

    private static Path configPath() {
        try {
            return FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 解析配置 JSON 为剑胚表（纯函数；非法条目跳过并告警，整体 JSON 非法返回 null）。
     */
    public static Map<ResourceLocation, WeaponBaseDef> parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        Root root;
        try {
            root = GSON.fromJson(raw, Root.class);
        } catch (RuntimeException e) {
            GloryForge.LOGGER.warn("剑胚配置 JSON 解析失败：{}", e.getMessage());
            return null;
        }
        if (root == null || root.bases == null) {
            return Map.of();
        }
        Map<ResourceLocation, WeaponBaseDef> out = new LinkedHashMap<>();
        for (Entry e : root.bases) {
            if (e == null || e.id == null || e.id.isBlank()) {
                GloryForge.LOGGER.warn("跳过缺少 id 的剑胚条目");
                continue;
            }
            if (out.size() >= MAX_BASES) {
                GloryForge.LOGGER.warn("剑胚条目超过上限 {}，其余忽略", MAX_BASES);
                break;
            }
            ResourceLocation id = parseId(e.id);
            if (id == null) {
                GloryForge.LOGGER.warn("跳过非法剑胚 id：{}", e.id);
                continue;
            }
            ResourceLocation type = parseId(e.weaponType);
            if (type == null) {
                GloryForge.LOGGER.warn("跳过剑胚 {}：缺少或非法 weaponType '{}'", id, e.weaponType);
                continue;
            }
            List<WeaponBaseDef.BaseFill> fills = new ArrayList<>();
            if (e.baseFills != null) {
                for (FillEntry f : e.baseFills) {
                    if (fills.size() >= MAX_FILLS) {
                        break;
                    }
                    if (f == null || f.material == null || f.material.isBlank()) {
                        continue;
                    }
                    ResourceLocation mat = parseId(f.material);
                    if (mat == null) {
                        GloryForge.LOGGER.warn("剑胚 {} 跳过非法底料材料 '{}'", id, f.material);
                        continue;
                    }
                    if (f.volumeMb == null || f.volumeMb <= 0) {
                        GloryForge.LOGGER.warn("剑胚 {} 跳过非法底料体积 '{}'（需为正整数 mb）", id, f.volumeMb);
                        continue;
                    }
                    int vol = Math.min(f.volumeMb, BlueprintEdits.MAX_BUDGET_MB);
                    Optional<String> slot = Optional.ofNullable(f.slot).map(String::trim).filter(s -> !s.isBlank());
                    fills.add(new WeaponBaseDef.BaseFill(mat, vol, slot));
                }
            }
            double efficiency = e.efficiency == null || !Double.isFinite(e.efficiency)
                    ? 1.0 : e.efficiency;
            int extra = e.extraBudgetMb == null ? 0 : e.extraBudgetMb;
            int tier = e.tier == null ? 0 : e.tier;
            String name = e.name == null ? "" : e.name.trim();
            if (name.length() > 32) {
                name = name.substring(0, 32);
            }
            String desc = e.description == null ? "" : e.description.trim();
            if (desc.length() > 200) {
                desc = desc.substring(0, 200);
            }
            String starter = e.starterSample == null ? "" : e.starterSample.trim();
            if (out.containsKey(id)) {
                GloryForge.LOGGER.warn("剑胚 id 重复，后者覆盖前者：{}", id);
            }
            out.put(id, new WeaponBaseDef(name, tier, type, efficiency, extra, List.copyOf(fills), starter, desc));
        }
        return Map.copyOf(out);
    }

    private static ResourceLocation parseId(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty() || s.length() > 128) {
            return null;
        }
        try {
            return ResourceLocation.parse(s);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** 默认配置文件内容（供文档/调试引用）。 */
    public static String defaultJson() {
        return DEFAULT_JSON;
    }
}
