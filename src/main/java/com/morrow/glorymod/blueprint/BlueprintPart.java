package com.morrow.glorymod.blueprint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.morrow.glorymod.part.PartConfig;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/** parts/<partId>.json。M8 增加可选 parent；后续增加部件级纯色/材料过滤 config。 */
public record BlueprintPart(
        String id,
        String slot,
        ResourceLocation template,
        String mesh,
        int budgetMb,
        boolean allowFloating,
        List<BlueprintFill> fills,
        BlueprintTransform transform,
        List<BlueprintPort> ports,
        List<BlueprintLink> links,
        java.util.Optional<String> parent,
        PartConfig config
) {

    public BlueprintPart(String id, String slot, ResourceLocation template, String mesh, int budgetMb,
                         boolean allowFloating, List<BlueprintFill> fills, BlueprintTransform transform,
                         List<BlueprintPort> ports, List<BlueprintLink> links) {
        this(id, slot, template, mesh, budgetMb, allowFloating, fills, transform, ports, links, java.util.Optional.empty(), PartConfig.DEFAULT);
    }

    public BlueprintPart(String id, String slot, ResourceLocation template, String mesh, int budgetMb,
                         boolean allowFloating, List<BlueprintFill> fills, BlueprintTransform transform,
                         List<BlueprintPort> ports, List<BlueprintLink> links, java.util.Optional<String> parent) {
        this(id, slot, template, mesh, budgetMb, allowFloating, fills, transform, ports, links, parent, PartConfig.DEFAULT);
    }

    public BlueprintPart {
        parent = parent == null ? java.util.Optional.empty() : parent.filter(p -> p != null && !p.equals(id));
        config = config == null ? PartConfig.DEFAULT : config;
    }

    public static final Codec<BlueprintPart> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(BlueprintPart::id),
            Codec.STRING.fieldOf("slot").forGetter(BlueprintPart::slot),
            ResourceLocation.CODEC.fieldOf("template").forGetter(BlueprintPart::template),
            Codec.STRING.fieldOf("mesh").forGetter(BlueprintPart::mesh),
            Codec.INT.optionalFieldOf("budgetMb", 1000).forGetter(BlueprintPart::budgetMb),
            Codec.BOOL.optionalFieldOf("allowFloating", false).forGetter(BlueprintPart::allowFloating),
            BlueprintFill.CODEC.listOf().optionalFieldOf("fills", List.of()).forGetter(BlueprintPart::fills),
            BlueprintTransform.CODEC.optionalFieldOf("transform", BlueprintTransform.IDENTITY).forGetter(BlueprintPart::transform),
            BlueprintPort.CODEC.listOf().optionalFieldOf("ports", List.of()).forGetter(BlueprintPart::ports),
            BlueprintLink.CODEC.listOf().optionalFieldOf("links", List.of()).forGetter(BlueprintPart::links),
            Codec.STRING.optionalFieldOf("parent").forGetter(BlueprintPart::parent),
            PartConfig.CODEC.optionalFieldOf("config", PartConfig.DEFAULT).forGetter(BlueprintPart::config)
    ).apply(instance, BlueprintPart::new));

    public BlueprintPart withId(String newId) {
        return new BlueprintPart(newId, slot, template, mesh, budgetMb, allowFloating, fills, transform, ports, links, parent, config);
    }

    public BlueprintPart withBudgetMb(int newBudget) {
        return new BlueprintPart(id, slot, template, mesh, newBudget, allowFloating, fills, transform, ports, links, parent, config);
    }

    public BlueprintPart withAllowFloating(boolean value) {
        return new BlueprintPart(id, slot, template, mesh, budgetMb, value, fills, transform, ports, links, parent, config);
    }

    public BlueprintPart withSlot(String newSlot) {
        return new BlueprintPart(id, newSlot, template, mesh, budgetMb, allowFloating, fills, transform, ports, links, parent, config);
    }

    public BlueprintPart withTemplate(ResourceLocation newTemplate) {
        return new BlueprintPart(id, slot, newTemplate, mesh, budgetMb, allowFloating, fills, transform, ports, links, parent, config);
    }

    public BlueprintPart withParent(java.util.Optional<String> newParent) {
        return new BlueprintPart(id, slot, template, mesh, budgetMb, allowFloating, fills, transform, ports, links, newParent, config);
    }

    public BlueprintPart withTransform(BlueprintTransform t) {
        return new BlueprintPart(id, slot, template, mesh, budgetMb, allowFloating, fills, t, ports, links, parent, config);
    }

    public BlueprintPart withPorts(List<BlueprintPort> newPorts) {
        return new BlueprintPart(id, slot, template, mesh, budgetMb, allowFloating, fills, transform, newPorts, links, parent, config);
    }

    public BlueprintPart withLinks(List<BlueprintLink> newLinks) {
        return new BlueprintPart(id, slot, template, mesh, budgetMb, allowFloating, fills, transform, ports, newLinks, parent, config);
    }

    public BlueprintPart withFills(List<BlueprintFill> newFills) {
        return new BlueprintPart(id, slot, template, mesh, budgetMb, allowFloating, newFills, transform, ports, links, parent, config);
    }

    public BlueprintPart withConfig(PartConfig newConfig) {
        return new BlueprintPart(id, slot, template, mesh, budgetMb, allowFloating, fills, transform, ports, links, parent, newConfig);
    }

    public int filledMb() {
        int sum = 0;
        for (BlueprintFill fill : fills) {
            sum += fill.volumeMb();
        }
        return sum;
    }
}
