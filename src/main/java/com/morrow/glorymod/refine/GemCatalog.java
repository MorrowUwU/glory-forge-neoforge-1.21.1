package com.morrow.glorymod.refine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * 可镶嵌宝石目录（内置默认 + TOML [refine] gemDefinitions 覆盖）。
 *
 * <p>配置行格式：<code>命名空间:物品=属性1:数值1,属性2:数值2</code>，例如
 * <code>minecraft:diamond=attack:2.5,durability:30</code>。属性键沿用银武属性名（attack/durability/attackSpeed/weight 等）。</p>
 */
public final class GemCatalog {

    public record GemDef(ResourceLocation itemId, Map<String, Double> attributes) {
        public GemDef {
            attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
        }
    }

    private GemCatalog() {
    }

    /** 默认配置行（也可作为 TOML 默认值展示给整合包作者参考）。 */
    public static List<String> defaultDefinitionLines() {
        List<String> lines = new ArrayList<>();
        lines.add("minecraft:diamond=attack:2.5,durability:30");
        lines.add("minecraft:emerald=durability:50,attackSpeed:0.3");
        lines.add("minecraft:amethyst_shard=attack:1.0,attackSpeed:0.8");
        lines.add("minecraft:quartz=attack:1.5,attackSpeed:0.3");
        lines.add("minecraft:lapis_lazuli=durability:25,weight:-0.3");
        lines.add("minecraft:echo_shard=attack:3.5,durability:-15");
        return List.copyOf(lines);
    }

    /** 解析配置行列表；非法行跳过，重复 itemId 后者覆盖前者。 */
    public static Map<ResourceLocation, GemDef> parseDefinitions(List<? extends String> lines) {
        Map<ResourceLocation, GemDef> out = new LinkedHashMap<>();
        if (lines == null) {
            return out;
        }
        for (String raw : lines) {
            if (raw == null) {
                continue;
            }
            String line = raw.trim();
            int eq = line.indexOf('=');
            if (eq <= 0 || eq >= line.length() - 1) {
                continue;
            }
            ResourceLocation itemId = ResourceLocation.tryParse(line.substring(0, eq).trim());
            if (itemId == null) {
                continue;
            }
            Map<String, Double> attrs = new LinkedHashMap<>();
            for (String pair : line.substring(eq + 1).split(",")) {
                String p = pair.trim();
                int colon = p.lastIndexOf(':');
                if (colon <= 0 || colon >= p.length() - 1) {
                    continue;
                }
                String key = p.substring(0, colon).trim();
                if (!key.matches("[A-Za-z_][A-Za-z0-9_]{0,31}")) {
                    continue;
                }
                try {
                    double val = Double.parseDouble(p.substring(colon + 1).trim());
                    if (Double.isFinite(val) && Math.abs(val) <= 10000.0) {
                        attrs.put(key, val);
                    }
                } catch (NumberFormatException ignored) {
                    // 忽略非法数值段
                }
            }
            if (!attrs.isEmpty()) {
                out.put(itemId, new GemDef(itemId, attrs));
            }
        }
        return out;
    }

    /** 服务端有效宝石目录：解析配置的条目 + 若配置全被清空则回落到内置默认（保证宝石系统始终可用）。 */
    public static Map<ResourceLocation, GemDef> activeDefinitions(List<? extends String> configuredLines) {
        Map<ResourceLocation, GemDef> parsed = parseDefinitions(configuredLines);
        if (parsed.isEmpty()) {
            parsed = parseDefinitions(defaultDefinitionLines());
        }
        // 过滤掉未注册的物品 id，避免配置写错物品名时服务端给玩家不存在的物品扣费
        Map<ResourceLocation, GemDef> valid = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, GemDef> e : parsed.entrySet()) {
            Item item = BuiltInRegistries.ITEM.get(e.getKey());
            if (item != null && item != Items.AIR) {
                valid.put(e.getKey(), e.getValue());
            }
        }
        return valid;
    }
}
