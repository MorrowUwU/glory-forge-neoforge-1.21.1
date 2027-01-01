package com.morrow.glorymod.blueprint;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.WeaponBaseDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * 剑胚（基底）规则纯函数（docs/60 M2，修订版：剑胚在组装阶段选择，不写入蓝图）。
 *
 * <ul>
 *   <li>工艺系数夹到 [1.0, 1.15]，作为 {@code AttributeResolver} 的材料派生属性乘数；</li>
 *   <li>底料 {@code baseFills} 在锻造结算时追加到目标部件 fills（{@link #withBaseFills}），
 *       并抬高该部件预算（底料总量 + extraBudgetMb，且不低于原预算/已有填充满额）；</li>
 *   <li>底料同样计入材料消耗（{@code config/glory_bases.json} 可改底料/工艺数值，见 {@link WeaponBaseConfig}）。</li>
 * </ul>
 */
public final class WeaponBaseRules {

    public static final double MIN_EFFICIENCY = 1.0;
    public static final double MAX_EFFICIENCY = 1.15;
    public static final int MAX_EXTRA_BUDGET_MB = 100_000;
    public static final int MAX_BASE_FILLS = 16;

    private WeaponBaseRules() {
    }

    public static double clampEfficiency(double raw) {
        if (!Double.isFinite(raw)) {
            return MIN_EFFICIENCY;
        }
        return Math.max(MIN_EFFICIENCY, Math.min(MAX_EFFICIENCY, raw));
    }

    public static double efficiencyOf(BlueprintBase base) {
        return base == null ? 1.0 : clampEfficiency(base.efficiency());
    }

    public static double efficiencyOf(WeaponBaseDef def) {
        return def == null ? 1.0 : clampEfficiency(def.efficiency());
    }

    public static int clampExtraBudget(int raw) {
        return Math.max(0, Math.min(MAX_EXTRA_BUDGET_MB, raw));
    }

    public static boolean matchesType(WeaponBaseDef def, ResourceLocation weaponType) {
        return def != null && weaponType != null && def.weaponType() != null && def.weaponType().equals(weaponType);
    }

    /** 某武器类型可用的剑胚列表（按 tier、id 排序）。 */
    public static List<Map.Entry<ResourceLocation, WeaponBaseDef>> availableFor(ResourceLocation weaponType) {
        List<Map.Entry<ResourceLocation, WeaponBaseDef>> list = new ArrayList<>();
        for (Map.Entry<ResourceLocation, WeaponBaseDef> e : WeaponBaseConfig.merged().entrySet()) {
            if (matchesType(e.getValue(), weaponType)) {
                list.add(e);
            }
        }
        list.sort(Comparator.comparingInt((Map.Entry<ResourceLocation, WeaponBaseDef> e) -> e.getValue().tier())
                .thenComparing(e -> e.getKey().toString()));
        return list;
    }

    /** 由剑胚定义生成写入成品 {@code WEAPON_BASE} 组件的快照。 */
    public static BlueprintBase snapshot(ResourceLocation id, WeaponBaseDef def) {
        if (def == null) {
            return null;
        }
        List<BlueprintFill> fills = new ArrayList<>();
        int n = 0;
        for (WeaponBaseDef.BaseFill f : def.baseFills()) {
            if (n++ >= MAX_BASE_FILLS) {
                break;
            }
            if (f == null || f.material() == null || f.volumeMb() <= 0) {
                continue;
            }
            fills.add(new BlueprintFill(f.material(), f.volumeMb(), Optional.empty(), Optional.empty()));
        }
        return new BlueprintBase(id == null ? "" : id.toString(),
                def.displayName() == null ? "" : def.displayName(),
                clampEfficiency(def.efficiency()), fills);
    }

    /** 由会话中保存的剑胚 id 取定义并校验类型；不可用返回 null。 */
    public static WeaponBaseDef resolveSelected(Optional<ResourceLocation> baseId, ResourceLocation weaponType) {
        if (baseId == null || baseId.isEmpty()) {
            return null;
        }
        WeaponBaseDef def = WeaponBaseConfig.get(baseId.get());
        return matchesType(def, weaponType) ? def : null;
    }

    /**
     * 锻造结算视角的部件列表：把剑胚底料作为额外 fills 追加到目标部件（条目 {@code slot} 指定，缺省主核心槽），
     * 并抬高承底部件预算到至少 {@code max(原预算, 现有 fills + 底料, 底料 + extraBudgetMb)}。
     * 不修改入参；无底料/无剑胚时原样返回。
     */
    public static List<PartState> withBaseFills(List<PartState> parts, WeaponBaseDef def, ResourceLocation weaponType) {
        if (parts == null || parts.isEmpty() || def == null || def.baseFills() == null || def.baseFills().isEmpty()) {
            return parts;
        }
        String defaultSlot = defaultSlot(parts, weaponType);
        if (defaultSlot == null) {
            return parts;
        }
        int extra = clampExtraBudget(def.extraBudgetMb());
        Map<String, List<WeaponBaseDef.BaseFill>> byPart = new LinkedHashMap<>();
        Map<String, Integer> baseSumByPart = new LinkedHashMap<>();
        int n = 0;
        for (WeaponBaseDef.BaseFill f : def.baseFills()) {
            if (n++ >= MAX_BASE_FILLS) {
                break;
            }
            if (f == null || f.material() == null || f.volumeMb() <= 0) {
                continue;
            }
            String slot = f.slot().orElse(defaultSlot);
            String target = null;
            for (PartState p : parts) {
                if (slot != null && slot.equals(p.slot())) {
                    target = p.partId();
                    break;
                }
            }
            if (target == null) {
                target = parts.get(0).partId();
            }
            byPart.computeIfAbsent(target, k -> new ArrayList<>()).add(f);
            baseSumByPart.merge(target, f.volumeMb(), Integer::sum);
        }
        if (byPart.isEmpty()) {
            return parts;
        }
        List<PartState> out = new ArrayList<>(parts.size());
        for (PartState p : parts) {
            List<WeaponBaseDef.BaseFill> add = byPart.get(p.partId());
            if (add == null || add.isEmpty()) {
                out.add(p);
                continue;
            }
            List<MaterialFill> newFills = new ArrayList<>(p.fills());
            int existing = 0;
            for (MaterialFill mf : p.fills()) {
                existing += Math.max(0, mf.volumeMb());
            }
            for (WeaponBaseDef.BaseFill f : add) {
                newFills.add(new MaterialFill(f.material(), f.volumeMb(), null, null));
            }
            int baseMb = baseSumByPart.getOrDefault(p.partId(), 0);
            int total = existing + baseMb;
            int budget = Math.max(p.budgetMb(), Math.max(total, baseMb + extra));
            budget = Math.max(1, Math.min(BlueprintEdits.MAX_BUDGET_MB, budget));
            out.add(p.withFills(List.copyOf(newFills)).withBudgetMb(budget));
        }
        return List.copyOf(out);
    }

    private static String defaultSlot(List<PartState> parts, ResourceLocation weaponType) {
        WeaponTypeDef wt = weaponType == null ? null : GloryData.weaponType(weaponType);
        String core = wt != null ? wt.effectiveCoreSlot() : null;
        if (core != null) {
            for (PartState p : parts) {
                if (core.equals(p.slot())) {
                    return core;
                }
            }
        }
        return parts.get(0).slot();
    }
}
