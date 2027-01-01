package com.morrow.glorymod.weapon;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.morrow.glorymod.GloryForge;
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
 * 预设武器属性配置文件（docs/62）：{@code config/glory_presets.json}。
 *
 * <p>数据包里的 {@code glory/samples/<id>.json} 只负责"模型/部件/材料/形态"的蓝图原文；本配置在样本基础上
 * <b>覆盖名称、品质、最终属性与能力</b>，供整合包作者给战利品/兑换/脚本生成的预设武器定数值（掉落表由整合包自行实现）。</p>
 *
 * <p>文件按修改时间热重载：改完文件后下一次调用 {@link PresetWeapons} 即生效，无需重启。</p>
 */
public final class PresetConfig {

    /** 配置文件中的一条预设定义（Gson 直接映射；缺省字段为 null 表示沿用样本/武器类型默认）。 */
    public static final class Entry {
        public String id;
        public String sample;
        public String name;
        public Float quality;
        public Map<String, Double> attributes;
        public List<String> abilities;
    }

    private static final class Root {
        List<Entry> presets;
    }

    /** 解析后的不可变预设定义。 */
    public record Preset(
            ResourceLocation id,
            ResourceLocation sample,
            String name,
            float quality,
            Map<String, Double> attributes,
            List<String> abilities
    ) {
        public Preset {
            name = name == null || name.isBlank() ? "" : name.trim();
            attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
            abilities = abilities == null ? null : List.copyOf(abilities);
        }
    }

    public static final String FILE_NAME = "glory_presets.json";
    public static final float DEFAULT_QUALITY = 1.0f;
    public static final int MAX_PRESETS = 256;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Object LOCK = new Object();
    private static volatile Map<ResourceLocation, Preset> cache = Map.of();
    private static volatile long loadedModified = -1L;

    private static final String DEFAULT_JSON = """
            {
              "presets": [
                {
                  "id": "glory_forge:starter_sword",
                  "sample": "glory_forge:starter_sword",
                  "quality": 0.9
                }
              ]
            }
            """;

    private PresetConfig() {
    }

    /** 当前配置（按文件修改时间自动重载）；配置目录不可用时返回空表。 */
    public static Map<ResourceLocation, Preset> all() {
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
                    Map<ResourceLocation, Preset> parsed = parse(raw);
                    if (parsed != null) {
                        cache = parsed;
                        loadedModified = modified;
                        GloryForge.LOGGER.info("Loaded {} preset weapon definition(s) from {}",
                                parsed.size(), path.getFileName());
                    }
                }
            }
        } catch (Throwable t) {
            GloryForge.LOGGER.warn("读取预设武器配置失败（{}）：{}", path, t.toString());
        }
        return cache;
    }

    public static Optional<Preset> get(ResourceLocation id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(all().get(id));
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
     * 解析配置 JSON 为预设表（纯函数，非法条目跳过并告警；整体 JSON 非法返回 null）。
     * 供运行时读取与单元测试共用。
     */
    public static Map<ResourceLocation, Preset> parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        Root root;
        try {
            root = GSON.fromJson(raw, Root.class);
        } catch (RuntimeException e) {
            // 字段类型写错（如 attributes 值为字符串）也会走到这里：保留上一份有效配置
            GloryForge.LOGGER.warn("预设武器配置 JSON 解析失败：{}", e.getMessage());
            return null;
        }
        if (root == null || root.presets == null) {
            return Map.of();
        }
        Map<ResourceLocation, Preset> out = new LinkedHashMap<>();
        for (Entry e : root.presets) {
            if (e == null || e.id == null || e.id.isBlank()) {
                GloryForge.LOGGER.warn("跳过缺少 id 的预设武器条目");
                continue;
            }
            if (out.size() >= MAX_PRESETS) {
                GloryForge.LOGGER.warn("预设武器条目超过上限 {}，其余忽略", MAX_PRESETS);
                break;
            }
            ResourceLocation id = parseId(e.id);
            if (id == null) {
                GloryForge.LOGGER.warn("跳过非法预设武器 id：{}", e.id);
                continue;
            }
            ResourceLocation sample = (e.sample == null || e.sample.isBlank()) ? id : parseId(e.sample);
            if (sample == null) {
                GloryForge.LOGGER.warn("跳过预设武器 {}：非法 sample id '{}'", id, e.sample);
                continue;
            }
            float quality = DEFAULT_QUALITY;
            if (e.quality != null && Float.isFinite(e.quality)) {
                quality = Math.max(0f, Math.min(1f, e.quality));
            }
            String name = e.name == null || e.name.isBlank() ? "" : e.name.trim();
            if (name.length() > 64) {
                name = name.substring(0, 64);
            }
            Map<String, Double> attributes = new LinkedHashMap<>();
            if (e.attributes != null) {
                for (Map.Entry<String, Double> a : e.attributes.entrySet()) {
                    if (a.getKey() == null || a.getKey().isBlank() || a.getKey().length() > 48) {
                        continue;
                    }
                    if (a.getValue() == null || !Double.isFinite(a.getValue())) {
                        continue;
                    }
                    attributes.put(a.getKey().trim(), a.getValue());
                }
            }
            List<String> abilities = null;
            if (e.abilities != null) {
                List<String> list = new ArrayList<>();
                for (String s : e.abilities) {
                    if (s == null || s.isBlank()) {
                        continue;
                    }
                    String clean = s.trim();
                    if (!list.contains(clean)) {
                        list.add(clean);
                    }
                }
                abilities = List.copyOf(list);
            }
            if (out.containsKey(id)) {
                GloryForge.LOGGER.warn("预设武器 id 重复，后者覆盖前者：{}", id);
            }
            out.put(id, new Preset(id, sample, name, quality, Map.copyOf(attributes), abilities));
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

    /** 生成默认配置文件内容（供文档/调试引用）。 */
    public static String defaultJson() {
        return DEFAULT_JSON;
    }
}
