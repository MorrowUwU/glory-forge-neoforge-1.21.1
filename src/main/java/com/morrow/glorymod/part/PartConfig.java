package com.morrow.glorymod.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * 部件级编辑配置（蓝图纯色预览），存于 PartState 与 BlueprintPart 随蓝图同步，随蓝图 JSON 往返保留。
 * previewColorArgb 为 0 表示未指定；materialFilter* 字段仅为旧蓝图数据兼容保留，不再参与材料白名单判定。
 */
public record PartConfig(int previewColorArgb, String materialFilterMode, List<String> materialFilterIds) {

    public static final PartConfig DEFAULT = new PartConfig(0, "all", List.of());

    public PartConfig {
        if (!"whitelist".equals(materialFilterMode) && !"blacklist".equals(materialFilterMode)) {
            materialFilterMode = "all";
        }
        materialFilterIds = materialFilterIds == null ? List.of()
                : materialFilterIds.stream().filter(s -> s != null && !s.isBlank()).distinct().toList();
    }

    public static final Codec<PartConfig> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("previewColor", 0).forGetter(PartConfig::previewColorArgb),
            Codec.STRING.optionalFieldOf("filterMode", "all").forGetter(PartConfig::materialFilterMode),
            Codec.STRING.listOf().optionalFieldOf("filterMaterials", List.of()).forGetter(PartConfig::materialFilterIds)
    ).apply(instance, PartConfig::new));

    public boolean matchesFilter(ResourceLocation materialId) {
        if (materialId == null) {
            return true;
        }
        boolean contains = materialFilterIds.contains(materialId.toString())
                || materialFilterIds.contains(materialId.getPath());
        if ("whitelist".equals(materialFilterMode)) {
            return contains;
        }
        if ("blacklist".equals(materialFilterMode)) {
            return !contains;
        }
        return true;
    }

    public PartConfig withColor(int argb) {
        return new PartConfig(argb, materialFilterMode, materialFilterIds);
    }

    public PartConfig withFilter(String mode, List<String> ids) {
        return new PartConfig(previewColorArgb, mode, ids);
    }
}
