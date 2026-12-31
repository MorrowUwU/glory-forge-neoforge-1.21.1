package com.morrow.glorymod.weapon;

import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/**
 * docs/54-F：成品银武自动名（与蓝图名并存）。
 * 组成：品质词 · 主导材料 · 武器类型（· 额外形态数）；蓝图名写入来源组件供 tooltip 展示。
 */
public final class WeaponNaming {

    private WeaponNaming() {
    }

    /** 品质档词键：perfect≥1.0 / fine≥0.9 / good≥0.8 / normal。 */
    public static String gradeKey(float quality) {
        if (quality >= 1.0f) {
            return "perfect";
        }
        if (quality >= 0.9f) {
            return "fine";
        }
        if (quality >= 0.8f) {
            return "good";
        }
        return "normal";
    }

    /** 主导材料：所有部件填充材料中体积累计最大的材料；无填充返回 null。 */
    public static ResourceLocation dominantMaterial(List<PartState> parts) {
        Map<ResourceLocation, Long> sum = new LinkedHashMap<>();
        if (parts != null) {
            for (PartState p : parts) {
                if (p == null || p.fills() == null) {
                    continue;
                }
                for (MaterialFill f : p.fills()) {
                    if (f == null || f.materialId() == null || f.volumeMb() <= 0) {
                        continue;
                    }
                    sum.merge(f.materialId(), (long) f.volumeMb(), Long::sum);
                }
            }
        }
        ResourceLocation best = null;
        long bestVol = 0;
        for (Map.Entry<ResourceLocation, Long> e : sum.entrySet()) {
            if (e.getValue() > bestVol) {
                bestVol = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    /** 自动名：品质词·主材类型（·额外形态数）。返回可翻译组件（材料/类型用数据包显示名作 fallback）。 */
    public static MutableComponent autoName(WeaponStats stats, List<PartState> parts, Optional<Blueprint> blueprint) {
        float q = stats == null ? 1f : stats.quality();
        MutableComponent name = Component.translatable("weapon_name.grade." + gradeKey(q));
        name.append("·");
        ResourceLocation mat = dominantMaterial(parts);
        if (mat != null) {
            MaterialDef def = GloryData.material(mat);
            String fallback = def != null && def.displayName() != null && !def.displayName().isBlank()
                    ? def.displayName() : mat.getPath();
            name.append(Component.translatableWithFallback("material." + mat.getNamespace() + "." + mat.getPath(), fallback));
        }
        ResourceLocation type = stats == null ? null : stats.weaponType();
        if (type != null) {
            WeaponTypeDef td = GloryData.weaponType(type);
            String fallback = td != null && td.displayName() != null && !td.displayName().isBlank()
                    ? td.displayName() : type.getPath();
            name.append(Component.translatableWithFallback("weapon_type." + type.getNamespace() + "." + type.getPath(), fallback));
        }
        int forms = blueprint.map(b -> Math.max(1, b.manifest().forms().size())).orElse(1);
        if (forms > 1) {
            name.append(Component.translatable("weapon_name.form_suffix", forms));
        }
        return name;
    }
}
