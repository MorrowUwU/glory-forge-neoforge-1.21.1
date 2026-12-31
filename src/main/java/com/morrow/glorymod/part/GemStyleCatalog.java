package com.morrow.glorymod.part;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * 宝石外观目录（内置默认 + TOML [refine] gemStyles 覆盖）。
 *
 * <p>配置行格式：<code>命名空间:物品=model:模型名,tint:0xRRGGBB,scale:0.20,texture:命名空间:路径,uv:x0:y0:x1:y1</code>，
 * 例：<code>minecraft:diamond=model:octagon8,tint:0x64B5F6,scale:0.20,texture:minecraft:textures/item/diamond.png</code>。
 * 未写 texture 时回落到物品同路径贴图；未写 model/tint/scale 时保留该类型默认值。
 * 新增宝石镶嵌材料（{@code [refine] gemDefinitions}）时，可在这里用 {@code model:} 指定该宝石的形状。</p>
 *
 * <p>{@link #SHAPES} 列出全部可配置/可玩家切换的内置切工模型（见 {@code geometry.GemModels}）：
 * 圆形、椭圆形、祖母绿形、阿斯切形、公主方形、垫形、梨形/水滴形、马眼形、心形、雷迪恩形、
 * 三角形/盾形、长方形/梯方形，以及钻石专用八边切面、六边棱柱与十二边球冠。
 * 旧模型名 {@code octahedron}/{@code pebble}/{@code drop}/{@code shard} 等自动迁移为对应类型的当前默认形状。</p>
 */
public final class GemStyleCatalog {

    public static final String DEFAULT_MODEL = "oval";
    public static final float DEFAULT_SCALE = 0.20f;

    /** 玩家在宝石编辑页可切换的形状顺序（12 种常见切工 + 专属/兼容模型）。 */
    public static final List<String> SHAPES = List.of(
            "round", "oval", "emerald", "asscher", "princess", "cushion",
            "pear", "marquise", "heart", "radiant", "trillion", "baguette",
            "octagon8", "prism6", "sphere12");

    /** 旧版默认模型名（旧配置/旧存档保存的模型名会被迁移为该类型当前默认形状）。 */
    private static final List<String> LEGACY_DEFAULT_NAMES = List.of(
            "octahedron", "octa", "bipyramid", "shard", "crystal", "spike",
            "pebble", "egg", "nugget", "drop", "droplet", "teardrop");

    private GemStyleCatalog() {
    }

    /** 各模型中文名（用于界面显示）。 */
    public static String modelLabel(String model) {
        return switch (normalizeModel(model)) {
            case "round" -> "圆形";
            case "oval" -> "椭圆形";
            case "emerald" -> "祖母绿形";
            case "asscher" -> "阿斯切形";
            case "princess" -> "公主方形";
            case "cushion" -> "垫形";
            case "pear" -> "梨形／水滴形";
            case "marquise" -> "马眼形";
            case "heart" -> "心形";
            case "radiant" -> "雷迪恩形";
            case "trillion" -> "三角形／盾形";
            case "baguette" -> "长方形／梯方形";
            case "octagon8" -> "八边切面宝石";
            case "prism6" -> "六边棱柱";
            case "sphere12" -> "十二边球冠";
            case "hemisphere12" -> "十二边半球体";
            default -> normalizeModel(model);
        };
    }

    /** 把模型 id（可带 glory_forge: 前缀）归一为内置模型名；未知回落默认椭圆蛋面。 */
    public static String normalizeModel(String raw) {
        if (raw == null) {
            return DEFAULT_MODEL;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        int colon = s.indexOf(':');
        if (colon >= 0) {
            s = s.substring(colon + 1);
        }
        return switch (s) {
            case "round", "circle", "brilliant" -> "round";
            case "oval", "ellipse", "cabochon" -> "oval";
            case "emerald", "emerald_cut", "step" -> "emerald";
            case "asscher" -> "asscher";
            case "princess" -> "princess";
            case "cushion", "pillow", "pebble", "egg", "nugget" -> "cushion";
            case "pear", "teardrop", "drop", "droplet" -> "pear";
            case "marquise", "marquis", "navette" -> "marquise";
            case "heart" -> "heart";
            case "radiant" -> "radiant";
            case "trillion", "triangle", "trilliant", "shield" -> "trillion";
            case "baguette", "rectangular", "rectangle" -> "baguette";
            case "octagon8", "octagon", "diamond_cut" -> "octagon8";
            case "prism6", "prism", "hex_prism" -> "prism6";
            case "sphere12", "sphere", "ball" -> "sphere12";
            case "hemisphere12", "hemisphere", "dome12", "dome" -> "hemisphere12";
            // 旧版带锐角模型迁移为圆润模型
            case "octahedron", "octa", "bipyramid" -> "oval";
            case "shard", "crystal", "spike" -> "pear";
            default -> DEFAULT_MODEL;
        };
    }

    /** 是否为旧版默认模型名（旧配置行/旧存档宝石记录整体迁移到当前默认外观）。 */
    public static boolean isLegacyDefaultModelName(String raw) {
        if (raw == null) {
            return false;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        int colon = s.indexOf(':');
        if (colon >= 0) {
            s = s.substring(colon + 1);
        }
        return LEGACY_DEFAULT_NAMES.contains(s);
    }

    /**
     * 渲染时解析宝石应使用的模型：优先使用玩家选择/镶嵌时保存的模型（兼容别名），
     * 空或旧版默认名则取类型当前默认样式；钻石旧存档保存的十二边半球体（旧默认）迁移为八边切面宝石。
     */
    public static String resolveGemModel(ResourceLocation itemId, String storedModel, GemStyle style) {
        String raw = storedModel == null ? "" : storedModel.trim();
        if (raw.isEmpty() || isLegacyDefaultModelName(raw)) {
            return style != null ? normalizeModel(style.model()) : defaultModel(itemId);
        }
        String m = normalizeModel(raw);
        if ("hemisphere12".equals(m) && itemId != null && "diamond".equals(itemId.getPath())) {
            return "octagon8";
        }
        return m;
    }

    /** 物品默认贴图路径：同命名空间下的 textures/item/&lt;path&gt;.png。 */
    public static ResourceLocation defaultTexture(ResourceLocation itemId) {
        if (itemId == null) {
            return ResourceLocation.withDefaultNamespace("textures/item/diamond.png");
        }
        return itemId.withPath(p -> "textures/item/" + p + ".png");
    }

    public static String defaultModel(ResourceLocation itemId) {
        return defaults().getOrDefault(itemId, generic(null)).model();
    }

    private static GemStyle generic(ResourceLocation itemId) {
        return new GemStyle(DEFAULT_MODEL, defaultTexture(itemId), 0xFFFFFFFF, DEFAULT_SCALE);
    }

    /** 内置默认外观：紫水晶=椭圆形、石英=垫形、回响碎片=圆形（均使用自制切面贴图）；钻石/绿宝石/青金石沿用原贴图与默认形状。 */
    public static Map<ResourceLocation, GemStyle> defaults() {
        Map<ResourceLocation, GemStyle> map = new LinkedHashMap<>();
        map.put(rl("diamond"), new GemStyle("octagon8", rlTex("diamond"), 0xFF64B5F6, 0.20f,
                0.25f, 0.25f, 0.75f, 0.875f));
        map.put(rl("emerald"), new GemStyle("prism6", rlTex("emerald"), 0xFF66BB6A, 0.19f,
                0.25f, 0.25f, 0.75f, 0.75f));
        map.put(rl("amethyst_shard"), new GemStyle("oval", gloryTex("gem_amethyst"), 0xFFFFFFFF, 0.20f,
                0f, 0f, 1f, 1f));
        map.put(rl("quartz"), new GemStyle("cushion", gloryTex("gem_quartz"), 0xFFFFFFFF, 0.20f,
                0f, 0f, 1f, 1f));
        map.put(rl("lapis_lazuli"), new GemStyle("sphere12", rlTex("lapis_lazuli"), 0xFF5C6BC0, 0.19f,
                0.375f, 0.1875f, 0.8125f, 0.625f));
        map.put(rl("echo_shard"), new GemStyle("round", gloryTex("gem_echo_shard"), 0xFFFFFFFF, 0.20f,
                0f, 0f, 1f, 1f));
        return map;
    }

    private static ResourceLocation rl(String path) {
        return ResourceLocation.withDefaultNamespace(path);
    }

    private static ResourceLocation rlTex(String path) {
        return ResourceLocation.withDefaultNamespace("textures/item/" + path + ".png");
    }

    private static ResourceLocation gloryTex(String path) {
        return ResourceLocation.fromNamespaceAndPath("glory_forge", "textures/item/" + path + ".png");
    }

    /** 默认配置行（也作为 TOML 默认值展示）。 */
    public static List<String> defaultStyleLines() {
        List<String> lines = new ArrayList<>();
        lines.add("minecraft:diamond=model:octagon8,tint:0xFF64B5F6,scale:0.20,texture:minecraft:textures/item/diamond.png,uv:0.25:0.25:0.75:0.875");
        lines.add("minecraft:emerald=model:prism6,tint:0xFF66BB6A,scale:0.19,texture:minecraft:textures/item/emerald.png,uv:0.25:0.25:0.75:0.75");
        lines.add("minecraft:amethyst_shard=model:oval,tint:0xFFFFFFFF,scale:0.20,texture:glory_forge:textures/item/gem_amethyst.png,uv:0:0:1:1");
        lines.add("minecraft:quartz=model:cushion,tint:0xFFFFFFFF,scale:0.20,texture:glory_forge:textures/item/gem_quartz.png,uv:0:0:1:1");
        lines.add("minecraft:lapis_lazuli=model:sphere12,tint:0xFF5C6BC0,scale:0.19,texture:minecraft:textures/item/lapis_lazuli.png,uv:0.375:0.1875:0.8125:0.625");
        lines.add("minecraft:echo_shard=model:round,tint:0xFFFFFFFF,scale:0.20,texture:glory_forge:textures/item/gem_echo_shard.png,uv:0:0:1:1");
        return List.copyOf(lines);
    }

    /** 解析配置行（未出现的类型回落内置；非法段忽略；texture 支持含冒号的完整资源路径）。 */
    public static Map<ResourceLocation, GemStyle> parse(List<? extends String> lines) {
        Map<ResourceLocation, GemStyle> out = new LinkedHashMap<>();
        if (lines == null) {
            return out;
        }
        Map<ResourceLocation, GemStyle> defaults = defaults();
        for (String raw : lines) {
            if (raw == null) {
                continue;
            }
            String line = raw.trim();
            int eq = line.indexOf('=');
            if (eq <= 0 || eq >= line.length() - 1) {
                continue;
            }
            ResourceLocation id = ResourceLocation.tryParse(line.substring(0, eq).trim());
            if (id == null) {
                continue;
            }
            GemStyle base = defaults.getOrDefault(id, generic(id));
            String body = line.substring(eq + 1);
            // 旧版自动生成的配置行（旧默认模型）整行迁移为当前默认外观，避免旧贴图/旧形状覆盖新默认
            String rawModel = pairValue(body, "model");
            if (rawModel != null && (isLegacyDefaultModelName(rawModel)
                    || ("hemisphere12".equals(normalizeModel(rawModel)) && "diamond".equals(id.getPath())))) {
                out.put(id, base);
                continue;
            }
            String model = base.model();
            ResourceLocation texture = base.texture();
            int tint = base.tintArgb();
            float scale = base.scale();
            float uMin = base.uMin(), vMin = base.vMin(), uMax = base.uMax(), vMax = base.vMax();
            for (String pair : body.split(",")) {
                String p = pair.trim();
                int colon = p.indexOf(':');
                if (colon <= 0 || colon >= p.length() - 1) {
                    continue;
                }
                String key = p.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                String val = p.substring(colon + 1).trim();
                try {
                    switch (key) {
                        case "model" -> model = normalizeModel(val);
                        case "texture" -> {
                            ResourceLocation t = ResourceLocation.tryParse(val);
                            if (t != null) {
                                texture = t;
                            }
                        }
                        case "tint", "color" -> {
                            int parsed = parseColor(val);
                            if (parsed != 0) {
                                tint = parsed | 0xFF000000;
                            }
                        }
                        case "scale", "size" -> {
                            float f = Float.parseFloat(val);
                            if (Float.isFinite(f) && f > 0f) {
                                scale = f;
                            }
                        }
                        case "uv", "uvrect" -> {
                            String[] parts = val.split(":");
                            if (parts.length == 4) {
                                float a = Float.parseFloat(parts[0].trim());
                                float b = Float.parseFloat(parts[1].trim());
                                float c = Float.parseFloat(parts[2].trim());
                                float d = Float.parseFloat(parts[3].trim());
                                if (Float.isFinite(a) && Float.isFinite(b) && Float.isFinite(c) && Float.isFinite(d)) {
                                    uMin = a; vMin = b; uMax = c; vMax = d;
                                }
                            }
                        }
                        default -> {
                        }
                    }
                } catch (NumberFormatException ignored) {
                    // 忽略非法数值
                }
            }
            out.put(id, new GemStyle(model, texture, tint, scale, uMin, vMin, uMax, vMax));
        }
        return out;
    }

    private static String pairValue(String body, String targetKey) {
        for (String pair : body.split(",")) {
            String p = pair.trim();
            int colon = p.indexOf(':');
            if (colon <= 0 || colon >= p.length() - 1) {
                continue;
            }
            if (p.substring(0, colon).trim().equalsIgnoreCase(targetKey)) {
                return p.substring(colon + 1).trim();
            }
        }
        return null;
    }

    /** 解析 0xAARRGGBB / 0xRRGGBB / #RRGGBB；非法返回 0（调用方保留原色）。 */
    public static int parseColor(String raw) {
        if (raw == null) {
            return 0;
        }
        String s = raw.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        } else if (s.startsWith("0x") || s.startsWith("0X")) {
            s = s.substring(2);
        }
        try {
            if (s.length() == 6) {
                return Integer.parseUnsignedInt(s, 16) | 0xFF000000;
            }
            if (s.length() == 8) {
                return Integer.parseUnsignedInt(s, 16);
            }
        } catch (NumberFormatException ignored) {
        }
        return 0;
    }

    /** 服务端/客户端有效外观表：解析配置，空则回落内置默认。 */
    public static Map<ResourceLocation, GemStyle> activeStyles(List<? extends String> configuredLines) {
        Map<ResourceLocation, GemStyle> parsed = parse(configuredLines);
        if (parsed.isEmpty()) {
            parsed = defaults();
        }
        Map<ResourceLocation, GemStyle> out = new LinkedHashMap<>(defaults());
        out.putAll(parsed);
        return out;
    }

    public static Map<ResourceLocation, GemStyle> activeStyles() {
        try {
            return activeStyles(com.morrow.glorymod.config.GloryConfig.GEM_STYLES.get());
        } catch (Throwable ignored) {
            return defaults();
        }
    }

    public static GemStyle resolve(ResourceLocation itemId, List<? extends String> configuredLines) {
        if (itemId == null) {
            return generic(null);
        }
        Map<ResourceLocation, GemStyle> styles = activeStyles(configuredLines);
        GemStyle style = styles.get(itemId);
        return style != null ? style : generic(itemId);
    }

    public static GemStyle resolve(ResourceLocation itemId) {
        if (itemId == null) {
            return generic(null);
        }
        Map<ResourceLocation, GemStyle> styles = activeStyles();
        GemStyle style = styles.get(itemId);
        return style != null ? style : generic(itemId);
    }
}
