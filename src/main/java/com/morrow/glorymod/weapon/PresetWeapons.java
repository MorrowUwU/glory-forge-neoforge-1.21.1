package com.morrow.glorymod.weapon;

import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.blueprint.BlueprintIO;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.material.AttributeResolver;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.workbench.WorkbenchSession;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * 预设武器（docs/60 M1 / docs/62）：由数据包内置样本蓝图（{@code data/&lt;ns&gt;/glory/samples/&lt;id&gt;.json}）
 * + 配置文件（{@code config/glory_presets.json}）生成成品武器物品。
 *
 * <p>战利品掉落表由整合包自行编写；本类提供稳定接口供命令/脚本/数据包调用：</p>
 * <ul>
 *   <li>{@link #ids()} 全部可用预设 id（配置预设 ∪ 内置样本）；</li>
 *   <li>{@link #build(ResourceLocation)} 按预设/样本默认值（含配置覆盖）生成；</li>
 *   <li>{@link #build(ResourceLocation, float)} 指定品质生成（仍应用配置的名称/属性/能力覆盖）；</li>
 *   <li>{@link #create(ResourceLocation, float, String, Map, List)} 底层接口：样本 + 任意品质/名称/属性/能力覆盖。</li>
 * </ul>
 */
public final class PresetWeapons {

    private PresetWeapons() {
    }

    /** 全部可用预设 id：配置预设 ∪ 内置样本（去重、按字符串排序）。 */
    public static List<ResourceLocation> ids() {
        Set<ResourceLocation> set = new LinkedHashSet<>();
        set.addAll(PresetConfig.all().keySet());
        set.addAll(GloryData.samples().keySet());
        List<ResourceLocation> list = new ArrayList<>(set);
        list.sort(java.util.Comparator.comparing(ResourceLocation::toString));
        return List.copyOf(list);
    }

    /** 解析预设对应的样本蓝图：配置条目优先用其 {@code sample} 字段，否则把 id 当样本 id 查。 */
    public static Optional<Blueprint> blueprint(ResourceLocation id) {
        if (id == null) {
            return Optional.empty();
        }
        ResourceLocation sampleId = PresetConfig.get(id).map(PresetConfig.Preset::sample).orElse(id);
        return sampleBlueprint(sampleId);
    }

    /** 直接按样本 id 解析样本蓝图（跳过配置映射）。 */
    public static Optional<Blueprint> sampleBlueprint(ResourceLocation sampleId) {
        if (sampleId == null) {
            return Optional.empty();
        }
        String raw = GloryData.sample(sampleId);
        if (raw == null || raw.isEmpty()) {
            return Optional.empty();
        }
        return BlueprintIO.fromJsonString(raw);
    }

    /** 按配置默认值生成（配置条目未提供 quality 时默认 1.0）。 */
    public static Optional<ItemStack> build(ResourceLocation id) {
        return buildInternal(id, null);
    }

    /** 指定品质生成（覆盖配置中的 quality；配置的名称/属性/能力覆盖仍然生效）。 */
    public static Optional<ItemStack> build(ResourceLocation id, float quality) {
        return buildInternal(id, quality);
    }

    private static Optional<ItemStack> buildInternal(ResourceLocation id, Float qualityOverride) {
        if (id == null) {
            return Optional.empty();
        }
        PresetConfig.Preset cfg = PresetConfig.get(id).orElse(null);
        ResourceLocation sampleId = cfg != null ? cfg.sample() : id;
        Blueprint bp = sampleBlueprint(sampleId).orElse(null);
        if (bp == null || bp.parts().isEmpty()) {
            return Optional.empty();
        }
        if (GloryData.weaponType(bp.manifest().primaryWeaponType()) == null) {
            return Optional.empty();
        }
        float quality = qualityOverride != null ? qualityOverride
                : (cfg != null ? cfg.quality() : PresetConfig.DEFAULT_QUALITY);
        String name = cfg != null && !cfg.name().isBlank() ? cfg.name() : null;
        Map<String, Double> attributes = cfg != null ? cfg.attributes() : null;
        List<String> abilities = cfg != null ? cfg.abilities() : null;
        return buildFromBlueprint(bp, quality, name, attributes, abilities);
    }

    /**
     * 底层接口：按样本蓝图 + 覆盖项生成预设武器（供整合包脚本/战利品自定义使用）。
     *
     * @param sampleId          数据包样本 id（{@code glory_forge:starter_sword} 等）
     * @param quality           品质 0..1（越界夹紧；非有限值回退 1.0）
     * @param nameOverride      自定义显示名（null/空 = 自动名）
     * @param attributeOverrides 最终属性覆盖（键同 WeaponStats.attributes()；{@code reach} 按面板攻击距离"格"填写）
     * @param abilityOverrides  能力列表覆盖（null = 沿用武器类型；空列表 = 清空）
     */
    public static Optional<ItemStack> create(ResourceLocation sampleId, float quality, String nameOverride,
                                             Map<String, Double> attributeOverrides, List<String> abilityOverrides) {
        Blueprint bp = sampleBlueprint(sampleId).orElse(null);
        if (bp == null || bp.parts().isEmpty()) {
            return Optional.empty();
        }
        if (GloryData.weaponType(bp.manifest().primaryWeaponType()) == null) {
            return Optional.empty();
        }
        return buildFromBlueprint(bp, quality, nameOverride, attributeOverrides, abilityOverrides);
    }

    private static Optional<ItemStack> buildFromBlueprint(Blueprint bp, float quality, String nameOverride,
                                                          Map<String, Double> attributeOverrides,
                                                          List<String> abilityOverrides) {
        List<PartState> parts = BlueprintEdits.toPartStates(bp, List.of());
        if (parts.isEmpty()) {
            return Optional.empty();
        }
        float q = Float.isFinite(quality) ? Math.max(0f, Math.min(1f, quality)) : PresetConfig.DEFAULT_QUALITY;
        AttributeResolver.Result resolved = AttributeResolver.resolve(parts, bp.manifest().primaryWeaponType(), q);
        if (!resolved.ok()) {
            return Optional.empty();
        }
        WeaponStats stats = applyStatOverrides(resolved.stats(), attributeOverrides, abilityOverrides);
        String anchor = WorkbenchSession.defaultHandAnchorId(parts);
        ItemStack stack = WeaponFactory.create(stats, parts, Optional.of(bp.manifest().id()), 0,
                Optional.of(bp), anchor, TransformData.IDENTITY);
        if (stack.isEmpty()) {
            return Optional.empty();
        }
        // reach：配置写"面板攻击距离（格）"，成品生成后折算回内部模型长度存储值并刷新组件
        Double reachOverride = attributeOverrides == null ? null : attributeOverrides.get("reach");
        if (reachOverride != null && Double.isFinite(reachOverride)) {
            WeaponStats patched = WeaponReach.withReach(stats, storedReachForPanel(reachOverride));
            stack.set(ModDataComponents.WEAPON_STATS.get(), patched);
            WeaponToolComponents.applyAll(stack, patched, parts);
        }
        if (nameOverride != null && !nameOverride.isBlank()) {
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(nameOverride.trim()));
        }
        return Optional.of(stack);
    }

    /**
     * 纯函数：把属性/能力覆盖合并进已结算属性。{@code reach} 不在此合并（由成品生成后换算成模型长度）；
     * 非有限数值与空键忽略。
     */
    public static WeaponStats applyStatOverrides(WeaponStats stats, Map<String, Double> attributeOverrides,
                                                 List<String> abilityOverrides) {
        if (stats == null) {
            return null;
        }
        Map<String, Double> attrs = new LinkedHashMap<>(stats.attributes());
        if (attributeOverrides != null) {
            for (Map.Entry<String, Double> e : attributeOverrides.entrySet()) {
                String key = e.getKey();
                Double value = e.getValue();
                if (key == null || key.isBlank() || value == null || !Double.isFinite(value)) {
                    continue;
                }
                if ("reach".equals(key.trim())) {
                    continue;
                }
                attrs.put(key.trim(), value);
            }
        }
        List<String> abilities = abilityOverrides != null ? List.copyOf(abilityOverrides) : stats.abilities();
        return new WeaponStats(Map.copyOf(attrs), abilities, stats.weaponType(), stats.quality());
    }

    /** 面板攻击距离（格）→ 内部 {@code reach} 属性保存的模型长度值（见 {@link WeaponReach#effectiveReach}）。 */
    public static double storedReachForPanel(double panelReach) {
        if (!Double.isFinite(panelReach)) {
            return WeaponReach.referenceLength();
        }
        double base = WeaponReach.entityRangeBase();
        double ref = WeaponReach.referenceLength();
        return ref + Math.max(0.0, panelReach - base);
    }
}
