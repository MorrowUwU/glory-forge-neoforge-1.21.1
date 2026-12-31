package com.morrow.glorymod.blueprint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.morrow.glorymod.part.PartConfig;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * 玩家自定义部件模板（docs/54-C）：「模板复制」快照。
 *
 * <p>模板独立保存几何网格 JSON 与部件属性（槽位、部件模板、变换、端口、材料填充、颜色配置），
 * 不依赖源部件继续存在；存放在蓝图 manifest.partTemplates 中，随蓝图保存、JSON 快照与 .gfblueprint 导出/导入。</p>
 */
public record PartTemplateRef(
        String templateId,
        String name,
        String slot,
        ResourceLocation template,
        String meshJson,
        int budgetMb,
        boolean allowFloating,
        List<BlueprintFill> fills,
        BlueprintTransform transform,
        List<BlueprintPort> ports,
        PartConfig config,
        Optional<String> parent
) {
    public PartTemplateRef {
        templateId = templateId == null ? "" : templateId;
        name = name == null ? "" : name;
        slot = slot == null ? "" : slot;
        fills = fills == null ? List.of() : List.copyOf(fills);
        transform = transform == null ? BlueprintTransform.IDENTITY : transform;
        ports = ports == null ? List.of() : List.copyOf(ports);
        config = config == null ? PartConfig.DEFAULT : config;
        parent = parent == null ? Optional.empty() : parent.filter(p -> p != null && !p.isBlank());
    }

    public static final Codec<PartTemplateRef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("templateId").forGetter(PartTemplateRef::templateId),
            Codec.STRING.optionalFieldOf("name", "").forGetter(PartTemplateRef::name),
            Codec.STRING.fieldOf("slot").forGetter(PartTemplateRef::slot),
            ResourceLocation.CODEC.fieldOf("template").forGetter(PartTemplateRef::template),
            Codec.STRING.fieldOf("meshJson").forGetter(PartTemplateRef::meshJson),
            Codec.INT.optionalFieldOf("budgetMb", 1000).forGetter(PartTemplateRef::budgetMb),
            Codec.BOOL.optionalFieldOf("allowFloating", false).forGetter(PartTemplateRef::allowFloating),
            BlueprintFill.CODEC.listOf().optionalFieldOf("fills", List.of()).forGetter(PartTemplateRef::fills),
            BlueprintTransform.CODEC.optionalFieldOf("transform", BlueprintTransform.IDENTITY).forGetter(PartTemplateRef::transform),
            BlueprintPort.CODEC.listOf().optionalFieldOf("ports", List.of()).forGetter(PartTemplateRef::ports),
            PartConfig.CODEC.optionalFieldOf("config", PartConfig.DEFAULT).forGetter(PartTemplateRef::config),
            Codec.STRING.optionalFieldOf("parent").forGetter(PartTemplateRef::parent)
    ).apply(instance, PartTemplateRef::new));
}
