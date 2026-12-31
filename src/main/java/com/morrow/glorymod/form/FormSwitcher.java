package com.morrow.glorymod.form;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.material.StatFormulas;
import com.morrow.glorymod.weapon.WeaponStats;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * 形态切换五步固定顺序（M6，纯函数）：
 * <ol>
 *   <li>剥离旧 weaponType 的属性加成（旧加成不进入结果；基础值取自成型时按部件存下的基础属性）；</li>
 *   <li>按目标形态是否主形态继承基础属性：
 *       <ul>
 *         <li><b>主形态</b>（下标 0）：完整继承主形态基础（材料含核心槽位倍率 + 部件模板增益 + 宝石 + 重量），比例 100%；</li>
 *         <li><b>非主形态</b>（下标 ≥1）：只继承<b>原始基础</b>（材料/宝石/重量，<b>不含</b>原有核心槽位倍率与部件模板属性加成），
 *             且所有生效加成按制作完美度决定的 65%~85% 比例计入；</li>
 *       </ul>
 *   </li>
 *   <li>写入新形态属性：</li>
 *   <li>施加新 weaponType 的属性加成：
 *       <ul>
 *         <li>主形态：全额计入；</li>
 *         <li>非主形态：乘以 65%~85% 比例，再乘 0.75 类型加成系数（{@code bonus × ratio × 0.75}）；</li>
 *       </ul>
 *       非主形态的重量攻速惩罚按制作完美度降低 20%~40%（倍率 0.60~0.80）；耐久最后乘 durabilityMultiplier 后 floor；
 *       最终属性再受专精基准 90% 上限约束（见 {@link FormBalance}）；</li>
 *   <li>整包替换 ItemAbility 集合（新类型 abilities，旧能力不残留）。</li>
 * </ol>
 */
public final class FormSwitcher {

    public record Result(boolean ok, WeaponStats stats, List<String> trace) {
    }

    private FormSwitcher() {
    }

    /**
     * @param primaryBase       主形态逐部件基础（含核心槽位倍率、部件模板增益、宝石、重量）
     * @param rawBase           原始逐部件基础（材料/宝石/重量；不含核心槽位倍率与部件模板属性加成），非主形态继承用
     * @param targetIsPrimary   目标形态是否为主形态（形态下标 0）
     * @param basisModel        是否标准正态体积体系（新材料）：true 时叠加基础攻击、重量扣攻速与攻速下限
     */
    public static Result switchForm(WeaponStats oldStats,
                                    Map<String, Map<String, Double>> primaryBase,
                                    Map<String, Map<String, Double>> rawBase,
                                    ResourceLocation targetWeaponType,
                                    boolean targetIsPrimary,
                                    float quality,
                                    boolean basisModel) {
        return switchForm(oldStats, primaryBase, rawBase, targetWeaponType, targetIsPrimary,
                quality, basisModel, FormRules.params());
    }

    public static Result switchForm(WeaponStats oldStats,
                                    Map<String, Map<String, Double>> primaryBase,
                                    Map<String, Map<String, Double>> rawBase,
                                    ResourceLocation targetWeaponType,
                                    boolean targetIsPrimary,
                                    float quality,
                                    boolean basisModel,
                                    FormRules.Params formParams) {
        return switchForm(oldStats, primaryBase, rawBase, targetWeaponType, targetIsPrimary,
                quality, basisModel, formParams, null);
    }

    /**
     * @param dedicatedReference 目标类型「同槽位部件专精主形态」基准属性（{@link FormBalance#dedicatedReference}）；
     *                           非主形态最终攻击 / 耐久 / 面板攻速会被限制在基准的
     *                           {@link FormRules#NON_PRIMARY_MAX_DEDICATED_RATIO}（默认 90%）以内，确保专精更强至少 10%。
     *                           主形态或传 {@code null} 时不做上限约束。
     */
    public static Result switchForm(WeaponStats oldStats,
                                    Map<String, Map<String, Double>> primaryBase,
                                    Map<String, Map<String, Double>> rawBase,
                                    ResourceLocation targetWeaponType,
                                    boolean targetIsPrimary,
                                    float quality,
                                    boolean basisModel,
                                    FormRules.Params formParams,
                                    WeaponStats dedicatedReference) {
        List<String> trace = new ArrayList<>();
        WeaponTypeDef target = targetWeaponType == null ? null : GloryData.weaponType(targetWeaponType);
        if (oldStats == null || target == null) {
            return new Result(false, null, List.of("unknown_weapon_type:" + targetWeaponType));
        }
        FormRules.Params fp = formParams == null ? FormRules.Params.DEFAULT : formParams;

        // 1) 剥离旧武器类型加成（旧加成不进入结果；基础来自部件基础属性）
        trace.add("1 strip_bonus old=" + oldStats.weaponType());

        // 2) 继承：主形态用完整基础 100%；非主形态只用原始基础（去掉核心槽位倍率与部件模板加成）× 完美度比例
        double ratio = targetIsPrimary ? 1.0 : FormRules.bonusRatio(quality, fp);
        double typeFactor = targetIsPrimary ? 1.0 : ratio * FormRules.NON_PRIMARY_TYPE_BONUS_SCALE;
        double penaltyMult = targetIsPrimary ? 1.0 : FormRules.speedPenaltyMultiplier(quality, fp);
        Map<String, Map<String, Double>> chosen = targetIsPrimary
                ? (primaryBase != null ? primaryBase : rawBase)
                : (rawBase != null ? rawBase : primaryBase);
        Map<String, Double> base = sumParts(chosen);
        Map<String, Double> weightBase = sumParts(primaryBase != null ? primaryBase : rawBase);
        boolean hasWeight = weightBase.containsKey("weight") || base.containsKey("weight");
        double weight = Math.max(0.0, weightBase.getOrDefault("weight", base.getOrDefault("weight", 0.0)));
        trace.add("2 inherit " + (targetIsPrimary ? "primary" : "non_primary")
                + " ratio=" + ratio
                + " typeFactor=" + Math.round(typeFactor * 10000.0) / 10000.0
                + " penaltyMult=" + Math.round(penaltyMult * 10000.0) / 10000.0
                + " baseSource=" + (targetIsPrimary ? "primaryBase" : "rawBase"));

        // 3) 写入新形态属性 + 4) 施加新类型加成
        Set<String> attrNames = new LinkedHashSet<>(base.keySet());
        attrNames.addAll(target.attributeBonuses().keySet());
        attrNames.remove("attackSpeed");
        attrNames.remove("weight");
        Map<String, Double> finalAttrs = new LinkedHashMap<>();
        if (basisModel) {
            StatFormulas.Params sp = StatFormulas.params();
            attrNames.add("attack");
            for (String attr : attrNames) {
                double v = base.getOrDefault(attr, 0.0) * ratio
                        + target.attributeBonuses().getOrDefault(attr, 0.0) * typeFactor;
                if ("attack".equals(attr)) {
                    v += sp.baseAttack();
                }
                if ("durability".equals(attr)) {
                    v = Math.floor(v * target.durabilityMultiplier());
                }
                finalAttrs.put(attr, v);
            }
            double rawSpeedOffset = base.getOrDefault("attackSpeed", 0.0) * ratio
                    + target.attributeBonuses().getOrDefault("attackSpeed", 0.0) * typeFactor;
            finalAttrs.put("attackSpeed",
                    StatFormulas.finalAttackSpeedOffset(rawSpeedOffset, weight, penaltyMult, sp));
            if (hasWeight) {
                finalAttrs.put("weight", StatFormulas.round3(Math.max(0.0, weight)));
            }
            trace.add("3 write_form mode=basis ratio=" + ratio);
            trace.add("4 apply_bonus type=" + targetWeaponType + " bonuses=" + target.attributeBonuses()
                    + " typeFactor=" + typeFactor + " weightPenaltyMult=" + penaltyMult);
        } else {
            for (String attr : attrNames) {
                double v = base.getOrDefault(attr, 0.0) * ratio
                        + target.attributeBonuses().getOrDefault(attr, 0.0) * typeFactor;
                if ("durability".equals(attr)) {
                    v = Math.floor(v * target.durabilityMultiplier());
                }
                finalAttrs.put(attr, v);
            }
            double rawSpeedOffset = base.getOrDefault("attackSpeed", 0.0) * ratio
                    + target.attributeBonuses().getOrDefault("attackSpeed", 0.0) * typeFactor;
            finalAttrs.put("attackSpeed", rawSpeedOffset);
            if (hasWeight) {
                finalAttrs.put("weight", StatFormulas.round3(Math.max(0.0, weight)));
            }
            trace.add("3 write_form mode=legacy ratio=" + ratio);
            trace.add("4 apply_bonus type=" + targetWeaponType + " bonuses=" + target.attributeBonuses()
                    + " typeFactor=" + typeFactor);
        }

        // 5) 整包替换 ItemAbility
        List<String> abilities = List.copyOf(target.abilities());
        trace.add("5 replace_abilities " + abilities);

        Map<String, Double> rounded = new LinkedHashMap<>();
        finalAttrs.forEach((k, v) -> rounded.put(k, "durability".equals(k) ? v : Math.round(v * 1000.0) / 1000.0));
        WeaponStats stats = new WeaponStats(Map.copyOf(rounded), abilities, targetWeaponType, quality);
        if (!targetIsPrimary && dedicatedReference != null) {
            WeaponStats capped = capToDedicatedReference(stats, dedicatedReference,
                    FormRules.NON_PRIMARY_MAX_DEDICATED_RATIO, basisModel);
            if (capped != stats) {
                trace.add("6 cap_dedicated ratio=" + FormRules.NON_PRIMARY_MAX_DEDICATED_RATIO
                        + " attack=" + stats.attribute("attack", 0) + "->" + capped.attribute("attack", 0)
                        + " durability=" + stats.attribute("durability", 0) + "->" + capped.attribute("durability", 0)
                        + " attackSpeed=" + stats.attribute("attackSpeed", 0) + "->" + capped.attribute("attackSpeed", 0));
            }
            stats = capped;
        }
        return new Result(true, stats, List.copyOf(trace));
    }

    /**
     * 将非主形态属性限制在专精基准的 {@code maxRatio}（默认 90%）以内：攻击 / 耐久及其他正向属性按比例封顶，
     * 面板攻速按 {@code baseAttackSpeed + offset} 比较后封顶（下限仍为 minAttackSpeed，不把攻速压到负值）。
     * 已经低于上限的属性保持不变。
     */
    public static WeaponStats capToDedicatedReference(WeaponStats stats, WeaponStats reference,
                                                      double maxRatio, boolean basisModel) {
        if (stats == null || reference == null) {
            return stats;
        }
        double ratio = Math.max(0.0, Math.min(1.0, maxRatio));
        Map<String, Double> attrs = new LinkedHashMap<>(stats.attributes());
        boolean changed = false;
        Set<String> keys = new LinkedHashSet<>(attrs.keySet());
        keys.addAll(reference.attributes().keySet());
        for (String attr : keys) {
            if ("weight".equals(attr) || "attackSpeed".equals(attr)) {
                continue;
            }
            Double cur = attrs.get(attr);
            Double ref = reference.attributes().get(attr);
            if (cur == null || ref == null || !Double.isFinite(cur) || !Double.isFinite(ref) || ref <= 0.0) {
                continue;
            }
            double cap = "durability".equals(attr)
                    ? Math.floor(ref * ratio)
                    : Math.floor(ref * ratio * 1000.0) / 1000.0;
            if (cur > cap) {
                attrs.put(attr, cap);
                changed = true;
            }
        }
        Double curOff = attrs.get("attackSpeed");
        Double refOff = reference.attributes().get("attackSpeed");
        if (curOff != null && refOff != null && Double.isFinite(curOff) && Double.isFinite(refOff)) {
            if (basisModel) {
                StatFormulas.Params sp = StatFormulas.params();
                double base = sp.baseAttackSpeed();
                double min = sp.minAttackSpeed();
                double curPanel = base + curOff;
                double refPanel = base + refOff;
                double capPanel = Math.max(min, refPanel * ratio);
                if (curPanel > capPanel) {
                    attrs.put("attackSpeed", Math.floor((capPanel - base) * 1000.0) / 1000.0);
                    changed = true;
                }
            } else if (refOff > 0.0 && curOff > refOff * ratio) {
                attrs.put("attackSpeed", refOff * ratio);
                changed = true;
            }
        }
        if (!changed) {
            return stats;
        }
        return new WeaponStats(Map.copyOf(attrs), stats.abilities(), stats.weaponType(), stats.quality());
    }

    private static Map<String, Double> sumParts(Map<String, Map<String, Double>> parts) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (parts == null) {
            return out;
        }
        for (Map.Entry<String, Map<String, Double>> entry : parts.entrySet()) {
            Map<String, Double> m = entry.getValue();
            if (m == null) {
                continue;
            }
            for (Map.Entry<String, Double> attr : m.entrySet()) {
                if (attr.getKey() == null || attr.getValue() == null || !Double.isFinite(attr.getValue())) {
                    continue;
                }
                out.merge(attr.getKey(), attr.getValue(), Double::sum);
            }
        }
        return out;
    }
}
