package com.morrow.glorymod.material;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.SpecialBonusDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.craft.Rules;
import com.morrow.glorymod.part.GemInlay;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.RuneTuning;
import com.morrow.glorymod.weapon.WeaponStats;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * 属性结算（纯函数，服务端权威）。
 *
 * <p>两种材料模式（按材料 JSON 是否配置 {@code attributeBasis} 区分）：</p>
 * <ul>
 *   <li><b>标准正态体积体系</b>（配置了 {@code attributeBasis}）：
 *       <ul>
 *         <li>整把武器内同种材料的填充体积合并为 V（跨部件合计），属性总量 = {@code values[a] × gaussian(V) × 打磨系数}，
 *             {@code gaussian(V)} 在 basisMb（默认 288）及以下为正态递减、以上线性 {@code V/basisMb}；
 *             各部件按体积份额（{@code 部件内该材料体积 / V}）分摊，再乘各自槽位方向系数（{@link SlotRoles}）；</li>
 *         <li>槽位方向系数：核心槽位（{@code WeaponTypeDef.effectiveCoreSlots()}）上<b>第一个部件</b>按核心槽方向
 *             （主核心攻击 1.35/耐久 1.05、重锤核心 1.10/1.80、握柄 0.80/0.80 + 固定攻速 +0.20）；
 *             护手/剑首/长柄按各自方向；同核心槽重复部件与未识别槽位按辅助槽 0.70/0.80；
 *             槽位系数只作用于材料属性，不影响模板/宝石/类型加成/重量；grip 仍作为浮空检验基准；</li>
 *         <li>武器重量 = {@code Σ density(g/cm³) × 材料体积(mb) / 1000 × weightScale × 模板自重倍率}（kg），不受品质/打磨影响；</li>
 *         <li>最终攻击 = {@code baseAttack + 材料攻击×品质 + 部件模板攻击增益 + 武器类型攻击增益}；</li>
 *         <li>最终攻速 = {@code baseAttackSpeed + 材料/模板/类型攻速偏移 − 重量惩罚}，结果不低于 {@code minAttackSpeed}（默认 0.5）；
 *             stats.attackSpeed 保存相对 baseAttackSpeed 的偏移；</li>
 *         <li>部件模板的 {@code attributeBonuses} 每部件叠加一次（不随品质/打磨缩放）。</li>
 *       </ul>
 *   </li>
 *   <li><b>旧材料</b>（未配置 {@code attributeBasis}，兼容旧数据/旧单测）：沿用 budgetMb 比例权重公式与原类型加成规则。</li>
 * </ul>
 *
 * <p>所有数值参数来自 {@link StatFormulas}（服务端 TOML [stats]）。</p>
 */
public final class AttributeResolver {

    public record Result(boolean ok, WeaponStats stats, List<String> errors) {
    }

    /** 锻造属性范围预览：worst=最差情况，best=完美锻造情况。 */
    public record RangePreview(WeaponStats worst, WeaponStats best) {
    }

    private AttributeResolver() {
    }

    /** 是否任意部件填充了启用 attributeBasis（标准正态体积体系）的材料。 */
    public static boolean usesBasis(List<PartState> parts) {
        if (parts == null) {
            return false;
        }
        for (PartState p : parts) {
            if (p == null || p.fills() == null) {
                continue;
            }
            for (MaterialFill f : p.fills()) {
                MaterialDef m = GloryData.material(f.materialId());
                if (m != null && m.attributeBasis() != null && m.attributeBasis().enabled()) {
                    return true;
                }
            }
        }
        return false;
    }

    public static Result resolve(List<PartState> parts, ResourceLocation weaponTypeId, float quality) {
        return resolve(parts, weaponTypeId, quality, 1.0);
    }

    /**
     * docs/60 M2：带剑胚「工艺系数」的属性结算。{@code materialEfficiency} 只乘材料派生项（含其品质/打磨倍率），
     * 不乘槽位固定攻速、部件模板加成、宝石、武器类型加成与重量；1.0 = 无剑胚。
     */
    public static Result resolve(List<PartState> parts, ResourceLocation weaponTypeId, float quality,
                                 double materialEfficiency) {
        return compute(parts, weaponTypeId, quality, null, false, sanitizeEfficiency(materialEfficiency));
    }

    private static double sanitizeEfficiency(double raw) {
        if (!Double.isFinite(raw)) {
            return 1.0;
        }
        return Math.max(1.0, Math.min(1.15, raw));
    }

    /**
     * 预览最差与完美锻造属性区间（蓝图绘制阶段按参考材料估算）。
     * 未填材料的部件按参考材料 {@code refMatId} 以部件预算体积估算（方便蓝图绘制阶段未选材料也能预览）。
     * 最差：低品质 0.6、差打磨 0.4；完美：满品质 1.0、优打磨 1.0。
     */
    public static RangePreview previewRange(List<PartState> parts, ResourceLocation weaponTypeId, ResourceLocation refMatId) {
        return previewRange(parts, weaponTypeId, refMatId, 1.0);
    }

    /** docs/60 M2：带剑胚工艺系数的预览区间。 */
    public static RangePreview previewRange(List<PartState> parts, ResourceLocation weaponTypeId, ResourceLocation refMatId,
                                            double materialEfficiency) {
        return previewRangeWithFallback(parts, weaponTypeId, null, refMatId, materialEfficiency);
    }

    /**
     * 按部件各自指定的预览材料估算最差/完美属性区间（未填材料的部件使用 {@code partMaterials} 中对应部件的材料，
     * 缺失时回退 {@code fallbackMatId}）。已填材料的部件沿用其真实 fills。
     */
    public static RangePreview previewRange(List<PartState> parts, ResourceLocation weaponTypeId,
                                            Map<String, ResourceLocation> partMaterials) {
        return previewRange(parts, weaponTypeId, partMaterials, 1.0);
    }

    /** docs/60 M2：带剑胚工艺系数的预览区间（按部件指定预览材料）。 */
    public static RangePreview previewRange(List<PartState> parts, ResourceLocation weaponTypeId,
                                            Map<String, ResourceLocation> partMaterials, double materialEfficiency) {
        return previewRangeWithFallback(parts, weaponTypeId, partMaterials, null, materialEfficiency);
    }

    private static RangePreview previewRangeWithFallback(List<PartState> parts, ResourceLocation weaponTypeId,
                                                         Map<String, ResourceLocation> partMaterials,
                                                         ResourceLocation fallbackMatId, double materialEfficiency) {
        List<PartState> effective = new ArrayList<>();
        if (parts != null) {
            for (PartState p : parts) {
                ResourceLocation matId = partMaterials != null ? partMaterials.get(p.partId()) : null;
                if (matId == null) {
                    matId = fallbackMatId;
                }
                if (p.fills().isEmpty() && matId != null && GloryData.material(matId) != null) {
                    int vol = Math.max(1, p.budgetMb());
                    effective.add(p.withFills(List.of(new MaterialFill(matId, vol, null, null))));
                } else {
                    effective.add(p);
                }
            }
        }
        double eff = sanitizeEfficiency(materialEfficiency);
        // 蓝图预览不含打磨加成（打磨为玩家后续选择的方向加成）：最差=低品质0.6，完美=满品质1.0
        Result w = compute(effective, weaponTypeId, 0.6f, 1.0f, false, eff);
        Result b = compute(effective, weaponTypeId, 1.0f, 1.0f, true, eff);
        return new RangePreview(w.stats(), b.stats());
    }

    private static Result compute(List<PartState> parts, ResourceLocation weaponTypeId, float quality,
                                  Float polishOverride, boolean skipAttackTypeBonusOverride,
                                  double materialEfficiency) {
        WeaponTypeDef type = GloryData.weaponType(weaponTypeId);
        if (type == null) {
            return new Result(false, new WeaponStats(Map.of(), List.of(), weaponTypeId, quality), List.of("unknown_weapon_type"));
        }
        double eff = sanitizeEfficiency(materialEfficiency);
        if (usesBasis(parts)) {
            return computeBasis(parts, weaponTypeId, type, quality, polishOverride, eff);
        }
        return computeLegacy(parts, weaponTypeId, type, quality, polishOverride, skipAttackTypeBonusOverride, eff);
    }

    // ------------------------------------------------------------------ 标准正态体积体系（新）

    private static Result computeBasis(List<PartState> parts, ResourceLocation weaponTypeId, WeaponTypeDef type,
                                       float quality, Float polishOverride, double materialEfficiency) {
        StatFormulas.Params sp = StatFormulas.params();
        int extraRuneLevels = RuneTuning.extraRuneLevels(parts);
        // 材料体积曲线按“整把武器 × 同一种材料”的累计体积只算一次：各部件按体积占比 × 槽位方向系数分摊
        Map<ResourceLocation, Long> weaponVolByMat = weaponVolumeByMaterial(parts);
        Map<String, SlotRoles.Role> slotRoles = SlotRoles.resolve(parts, new LinkedHashSet<>(type.effectiveCoreSlots()));
        Map<String, Double> materialTotals = new LinkedHashMap<>();
        Map<String, Double> templateTotals = new LinkedHashMap<>();
        Set<String> errors = new LinkedHashSet<>();
        double totalWeight = 0.0;
        boolean hasWeight = false;

        for (PartState part : parts) {
            if (part.fills().isEmpty() || part.filledMb() <= 0) {
                errors.add("missing_material:" + part.partId());
                continue;
            }
            double integrity = part.integrityPower();
            SlotRoles.Role role = slotRoles.getOrDefault(part.partId(), SlotRoles.AUX);
            boolean sheath = SlotRoles.isSheath(part);
            PartTemplateDef tpl = part.templateId() != null ? GloryData.partTemplate(part.templateId()) : null;
            double weightMult = tpl != null ? tpl.weightMultiplier() : 1.0;

            Map<ResourceLocation, Long> volByMat = new LinkedHashMap<>();
            Map<ResourceLocation, MaterialDef> defByMat = new LinkedHashMap<>();
            for (MaterialFill fill : part.fills()) {
                MaterialDef mat = GloryData.material(fill.materialId());
                if (mat == null) {
                    errors.add("unknown_material:" + fill.materialId());
                    continue;
                }
                if (fill.volumeMb() <= 0) {
                    continue;
                }
                volByMat.merge(fill.materialId(), (long) fill.volumeMb(), Long::sum);
                defByMat.put(fill.materialId(), mat);
            }

            double partWeight = 0.0;
            for (Map.Entry<ResourceLocation, Long> me : volByMat.entrySet()) {
                MaterialDef mat = defByMat.get(me.getKey());
                int vol = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, me.getValue()));
                Map<String, Double> bonusMult = quality>=1f ? fullBonusMultipliers(mat) : Map.of();
                MaterialDef.AttributeBasis basis = mat.attributeBasis();
                if (basis != null && basis.enabled()) {
                    double share = volumeShare(weaponVolByMat, me.getKey(), vol);
                    double g = StatFormulas.gaussianFactor(weaponVolume(weaponVolByMat, me.getKey(), vol),
                            basis.basisMb(), basis.sigmaMb(), sp.gaussianSigmaRatio());
                    double baseFactor = g * share;
                    for (Map.Entry<String, Double> e : basis.values().entrySet()) {
                        String attr = e.getKey();
                        if (attr == null || e.getValue() == null || "weight".equals(attr)) {
                            continue;
                        }
                        if (sheath) {
                            continue;
                        }
                        double pm = polishOverride != null ? polishOverride : part.power(attr);
                        materialTotals.merge(attr, e.getValue() * baseFactor * pm * role.multiplier(attr)
                                * bonusMult.getOrDefault(attr, 1.0) * materialEfficiency, Double::sum);
                    }
                    if (mat.density() > 0.0) {
                        partWeight += StatFormulas.weightFor(mat.density(), vol, sp.weightScale());
                        hasWeight = true;
                    } else {
                        Double legacyWeight = basis.values().get("weight");
                        if (legacyWeight != null && legacyWeight > 0.0) {
                            partWeight += legacyWeight * (double) vol / Math.max(1, basis.basisMb());
                            hasWeight = true;
                        }
                    }
                } else {
                    double weight = (double) vol / Math.max(1, part.budgetMb());
                    for (Map.Entry<String, Double> e : mat.attributes().entrySet()) {
                        if (e.getKey() == null || e.getValue() == null) {
                            continue;
                        }
                        if (sheath) {
                            continue;
                        }
                        double pm = polishOverride != null ? polishOverride : part.power(e.getKey());
                        double effMult = "weight".equals(e.getKey()) ? 1.0 : materialEfficiency;
                        materialTotals.merge(e.getKey(),
                                e.getValue() * weight * pm * role.multiplier(e.getKey())
                                        * bonusMult.getOrDefault(e.getKey(), 1.0) * effMult,
                                Double::sum);
                    }
                    if (mat.density() > 0.0) {
                        partWeight += StatFormulas.weightFor(mat.density(), vol, sp.weightScale());
                        hasWeight = true;
                    }
                }
            }
            // 槽位方向固定攻速（握柄/护手/剑首/长柄），不随品质/打磨缩放
            if (role.flatAttackSpeed() != 0.0) {
                templateTotals.merge("attackSpeed", role.flatAttackSpeed(), Double::sum);
            }
            totalWeight += Math.max(0.0, partWeight) * Math.max(0.0, weightMult)
                    * (sheath ? sheathWeightFactor() : 1.0)
                    * (1-RuneTuning.totalLightness(part.finish(), extraRuneLevels)) * part.weightPolishFactor();

            // 部件模板数值增益：每部件一次，不随品质/打磨缩放（鞘不参与属性统计）
            if (tpl != null && !sheath) {
                for (Map.Entry<String, Double> e : tpl.attributeBonuses().entrySet()) {
                    String attr = e.getKey();
                    Double val = e.getValue();
                    if (attr == null || val == null) {
                        continue;
                    }
                    if ("weight".equals(attr)) {
                        totalWeight += Math.max(0.0, val);
                        hasWeight = true;
                    } else {
                        templateTotals.merge(attr, val, Double::sum);
                    }
                }
            }
            // 宝石固定加成（与旧行为一致：随品质系数缩放）；鞘不参与属性统计
            for (GemInlay gem : sheath ? java.util.List.<GemInlay>of() : part.gems()) {
                for (Map.Entry<String, Double> ge : gem.attributes().entrySet()) {
                    if (ge.getKey() != null && ge.getValue() != null && Double.isFinite(ge.getValue())) {
                        if("weight".equals(ge.getKey()))totalWeight+=ge.getValue()*quality;
                        else materialTotals.merge(ge.getKey(), ge.getValue(), Double::sum);
                    }
                }
            }
        }

        if (!errors.isEmpty()) {
            return new Result(false, new WeaponStats(Map.of(), List.of(), weaponTypeId, quality), List.copyOf(errors));
        }

        double weight = StatFormulas.round3(Math.max(0.0, totalWeight));
        Set<String> attrNames = new LinkedHashSet<>(materialTotals.keySet());
        attrNames.addAll(templateTotals.keySet());
        attrNames.addAll(type.attributeBonuses().keySet());
        attrNames.add("attack");
        attrNames.remove("attackSpeed");
        if (hasWeight) {
            attrNames.add("weight");
        }

        Map<String, Double> finalAttrs = new LinkedHashMap<>();
        for (String attr : attrNames) {
            if ("weight".equals(attr)) {
                finalAttrs.put("weight", weight);
                continue;
            }
            double v = materialTotals.getOrDefault(attr, 0.0) * quality
                    + templateTotals.getOrDefault(attr, 0.0)
                    + type.attributeBonuses().getOrDefault(attr, 0.0);
            if ("attack".equals(attr)) {
                v += sp.baseAttack();
            }
            if ("durability".equals(attr)) {
                v = Math.floor(v * type.durabilityMultiplier());
            }
            finalAttrs.put(attr, v);
        }

        double rawSpeedOffset = materialTotals.getOrDefault("attackSpeed", 0.0) * quality
                + templateTotals.getOrDefault("attackSpeed", 0.0)
                + type.attributeBonuses().getOrDefault("attackSpeed", 0.0);
        finalAttrs.put("attackSpeed", StatFormulas.finalAttackSpeedOffset(rawSpeedOffset, weight, sp));

        Map<String, Double> rounded = new LinkedHashMap<>();
        finalAttrs.forEach((k, v) -> rounded.put(k, "durability".equals(k) ? v : StatFormulas.round3(v)));
        WeaponStats stats = new WeaponStats(Map.copyOf(rounded), List.copyOf(type.abilities()), weaponTypeId, quality);
        return new Result(true, stats, List.of());
    }

    /** 刀鞘/剑鞘部件重量倍率（Rules.sheathWeightFactor，缺省 0.35；docs/60 M4）。 */
    private static double sheathWeightFactor() {
        try {
            float f = com.morrow.glorymod.craft.Rules.get().sheathWeightFactor;
            if (Float.isFinite(f) && f >= 0.05f && f <= 2f) {
                return f;
            }
        } catch (Throwable ignored) {
        }
        return 0.35;
    }

    // ------------------------------------------------------------------ 旧体积线性体系（兼容）

    private static Result computeLegacy(List<PartState> parts, ResourceLocation weaponTypeId, WeaponTypeDef type,
                                        float quality, Float polishOverride, boolean skipAttackTypeBonus,
                                        double materialEfficiency) {
        Map<String, Double> totals = new LinkedHashMap<>();
        Set<String> errors = new LinkedHashSet<>();

        for (PartState part : parts) {
            if (part.fills().isEmpty() || part.filledMb() <= 0) {
                errors.add("missing_material:" + part.partId());
                continue;
            }
            double ratioDenominator = Math.max(1, part.budgetMb());
            double integrity = part.integrityPower();

            Map<String, Double> partValues = new LinkedHashMap<>();
            Map<String, Double> bonusMult = new LinkedHashMap<>();
            for (MaterialFill fill : part.fills()) {
                MaterialDef mat = GloryData.material(fill.materialId());
                if (mat == null) {
                    errors.add("unknown_material:" + fill.materialId());
                    continue;
                }
                double weight = (double) Math.max(0, fill.volumeMb()) / ratioDenominator;
                for (Map.Entry<String, Double> e : mat.attributes().entrySet()) {
                    partValues.merge(e.getKey(), weight * e.getValue(), Double::sum);
                }
                if (quality>=1f && fill.volumeMb() >= part.budgetMb()) {
                    for (SpecialBonusDef bonus : mat.specialBonuses()) {
                        if ("full".equals(bonus.appliesFrom())) {
                            bonusMult.merge(bonus.attribute(), 1.0 + bonus.value(), (x, y) -> x * y);
                        }
                    }
                }
            }
            for (Map.Entry<String, Double> e : partValues.entrySet()) {
                double mult = bonusMult.getOrDefault(e.getKey(), 1.0);
                double pm = polishOverride != null ? polishOverride : part.power(e.getKey());
                double effMult = "weight".equals(e.getKey()) ? 1.0 : materialEfficiency;
                totals.merge(e.getKey(), e.getValue() * mult * pm * effMult, Double::sum);
            }
            for (GemInlay gem : part.gems()) {
                for (Map.Entry<String, Double> ge : gem.attributes().entrySet()) {
                    if (ge.getKey() != null && ge.getValue() != null && Double.isFinite(ge.getValue())) {
                        totals.merge(ge.getKey(), ge.getValue(), Double::sum);
                    }
                }
            }
        }

        if (!errors.isEmpty()) {
            return new Result(false, new WeaponStats(Map.of(), List.of(), weaponTypeId, quality), List.copyOf(errors));
        }

        Set<String> attrNames = new LinkedHashSet<>(totals.keySet());
        for (String k : type.attributeBonuses().keySet()) {
            if (!(skipAttackTypeBonus && "attack".equals(k))) {
                attrNames.add(k);
            }
        }

        Map<String, Double> finalAttrs = new LinkedHashMap<>();
        for (String attr : attrNames) {
            double base = totals.getOrDefault(attr, 0.0) * quality;
            double typeAdd = (skipAttackTypeBonus && "attack".equals(attr))
                    ? 0.0 : type.attributeBonuses().getOrDefault(attr, 0.0);
            finalAttrs.put(attr, base + typeAdd);
        }
        if (finalAttrs.containsKey("durability")) {
            finalAttrs.put("durability", Math.floor(finalAttrs.get("durability") * type.durabilityMultiplier()));
        }

        Map<String, Double> rounded = new LinkedHashMap<>();
        finalAttrs.forEach((k, v) -> rounded.put(k, Math.round(v * 1000.0) / 1000.0));
        WeaponStats stats = new WeaponStats(Map.copyOf(rounded), List.copyOf(type.abilities()), weaponTypeId, quality);
        return new Result(true, stats, List.of());
    }

    // ------------------------------------------------------------------ 成型期逐部件基础属性（形态继承用）

    public static Map<String, Map<String, Double>> resolvePartBase(List<PartState> parts, float quality) {
        return resolvePartBase(parts, null, quality);
    }

    /**
     * 主形态逐部件基础属性（不含武器类型加成、不含 baseAttack 与重量攻速惩罚；重量单独记入 weight 供形态切换后重算惩罚）。
     * 新体系含材料正态体积贡献、核心槽位倍率、打磨/迷宫品质、部件模板增益、宝石加成与重量。
     */
    public static Map<String, Map<String, Double>> resolvePartBase(List<PartState> parts, ResourceLocation weaponTypeId,
                                                                    float quality) {
        return resolvePartBase(parts, weaponTypeId, quality, 1.0);
    }

    /** docs/60 M2：带剑胚工艺系数的逐部件基础属性（工艺系数只乘材料派生项，不含宝石/模板/槽位固定攻速）。 */
    public static Map<String, Map<String, Double>> resolvePartBase(List<PartState> parts, ResourceLocation weaponTypeId,
                                                                    float quality, double materialEfficiency) {
        return resolvePartBaseInternal(parts, weaponTypeId, quality, true, sanitizeEfficiency(materialEfficiency));
    }

    /**
     * 非主形态继承用原始基础属性：与 {@link #resolvePartBase} 相同的材料/宝石/重量，但
     * <b>不含核心槽位材料倍率（槽位加成）</b> 且 <b>不含部件模板 attributeBonuses（模板属性加成）</b>；
     * 用于非主形态按完美度比例继承，避免与原有槽位/模板加成叠加。
     */
    public static Map<String, Map<String, Double>> resolvePartBaseRaw(List<PartState> parts, ResourceLocation weaponTypeId,
                                                                       float quality) {
        return resolvePartBaseRaw(parts, weaponTypeId, quality, 1.0);
    }

    /** docs/60 M2：带剑胚工艺系数的原始基础属性。 */
    public static Map<String, Map<String, Double>> resolvePartBaseRaw(List<PartState> parts, ResourceLocation weaponTypeId,
                                                                       float quality, double materialEfficiency) {
        return resolvePartBaseInternal(parts, weaponTypeId, quality, false, sanitizeEfficiency(materialEfficiency));
    }

    private static Map<String, Map<String, Double>> resolvePartBaseInternal(List<PartState> parts, ResourceLocation weaponTypeId,
                                                                            float quality,
                                                                            boolean includeCoreSlotAndTemplateBonuses,
                                                                            double materialEfficiency) {
        Map<String, Map<String, Double>> result = new LinkedHashMap<>();
        if (parts == null) {
            return result;
        }
        if (!usesBasis(parts)) {
            return resolvePartBaseLegacy(parts, quality, materialEfficiency);
        }
        StatFormulas.Params sp = StatFormulas.params();
        int extraRuneLevels = RuneTuning.extraRuneLevels(parts);
        WeaponTypeDef type = weaponTypeId == null ? null : GloryData.weaponType(weaponTypeId);
        Map<ResourceLocation, Long> weaponVolByMat = weaponVolumeByMaterial(parts);
        Map<String, SlotRoles.Role> slotRoles = includeCoreSlotAndTemplateBonuses
                ? SlotRoles.resolve(parts, type != null ? new LinkedHashSet<>(type.effectiveCoreSlots()) : Set.of())
                : Map.of();
        for (PartState part : parts) {
            if (part.fills().isEmpty() || part.filledMb() <= 0) {
                continue;
            }
            double integrity = part.integrityPower();
            SlotRoles.Role role = includeCoreSlotAndTemplateBonuses
                    ? slotRoles.getOrDefault(part.partId(), SlotRoles.AUX) : SlotRoles.Role.NEUTRAL;
            boolean sheath = SlotRoles.isSheath(part);
            PartTemplateDef tpl = part.templateId() != null ? GloryData.partTemplate(part.templateId()) : null;
            double weightMult = tpl != null ? tpl.weightMultiplier() : 1.0;

            Map<ResourceLocation, Long> volByMat = new LinkedHashMap<>();
            Map<ResourceLocation, MaterialDef> defByMat = new LinkedHashMap<>();
            for (MaterialFill fill : part.fills()) {
                MaterialDef mat = GloryData.material(fill.materialId());
                if (mat == null || fill.volumeMb() <= 0) {
                    continue;
                }
                volByMat.merge(fill.materialId(), (long) fill.volumeMb(), Long::sum);
                defByMat.put(fill.materialId(), mat);
            }

            Map<String, Double> contribution = new LinkedHashMap<>();
            double partWeight = 0.0;
            boolean hasWeight = false;
            for (Map.Entry<ResourceLocation, Long> me : volByMat.entrySet()) {
                MaterialDef mat = defByMat.get(me.getKey());
                int vol = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, me.getValue()));
                Map<String, Double> bonusMult = quality>=1f ? fullBonusMultipliers(mat) : Map.of();
                MaterialDef.AttributeBasis basis = mat.attributeBasis();
                if (basis != null && basis.enabled()) {
                    double share = volumeShare(weaponVolByMat, me.getKey(), vol);
                    double g = StatFormulas.gaussianFactor(weaponVolume(weaponVolByMat, me.getKey(), vol),
                            basis.basisMb(), basis.sigmaMb(), sp.gaussianSigmaRatio());
                    double baseFactor = g * share * (double) quality;
                    for (Map.Entry<String, Double> e : basis.values().entrySet()) {
                        if (e.getKey() == null || e.getValue() == null || "weight".equals(e.getKey())) {
                            continue;
                        }
                        if (sheath) {
                            continue;
                        }
                        contribution.merge(e.getKey(), e.getValue() * baseFactor * part.power(e.getKey()) * role.multiplier(e.getKey())
                                * bonusMult.getOrDefault(e.getKey(), 1.0) * materialEfficiency, Double::sum);
                    }
                    if (mat.density() > 0.0) {
                        partWeight += StatFormulas.weightFor(mat.density(), vol, sp.weightScale());
                        hasWeight = true;
                    } else {
                        Double legacyWeight = basis.values().get("weight");
                        if (legacyWeight != null && legacyWeight > 0.0) {
                            partWeight += legacyWeight * (double) vol / Math.max(1, basis.basisMb());
                            hasWeight = true;
                        }
                    }
                } else {
                    double weight = (double) vol / Math.max(1, part.budgetMb());
                    for (Map.Entry<String, Double> e : mat.attributes().entrySet()) {
                        if (e.getKey() == null || e.getValue() == null) {
                            continue;
                        }
                        if (sheath) {
                            continue;
                        }
                        double effMult = "weight".equals(e.getKey()) ? 1.0 : materialEfficiency;
                        double value = e.getValue() * weight * part.power(e.getKey()) * (double) quality
                                * role.multiplier(e.getKey()) * bonusMult.getOrDefault(e.getKey(), 1.0) * effMult;
                        contribution.merge(e.getKey(), value, Double::sum);
                    }
                    if (mat.density() > 0.0) {
                        partWeight += StatFormulas.weightFor(mat.density(), vol, sp.weightScale());
                        hasWeight = true;
                    }
                }
            }
            partWeight = Math.max(0.0, partWeight) * Math.max(0.0, weightMult)
                    * (sheath ? sheathWeightFactor() : 1.0)
                    * (1-RuneTuning.totalLightness(part.finish(), extraRuneLevels)) * part.weightPolishFactor();
            if (includeCoreSlotAndTemplateBonuses && role.flatAttackSpeed() != 0.0) {
                contribution.merge("attackSpeed", role.flatAttackSpeed(), Double::sum);
            }
            if (includeCoreSlotAndTemplateBonuses && tpl != null && !sheath) {
                for (Map.Entry<String, Double> e : tpl.attributeBonuses().entrySet()) {
                    if (e.getKey() == null || e.getValue() == null) {
                        continue;
                    }
                    if ("weight".equals(e.getKey())) {
                        partWeight += Math.max(0.0, e.getValue());
                        hasWeight = true;
                    } else {
                        contribution.merge(e.getKey(), e.getValue(), Double::sum);
                    }
                }
            }
            if (hasWeight) {
                contribution.put("weight", partWeight);
            }
            for (GemInlay gem : sheath ? java.util.List.<GemInlay>of() : part.gems()) {
                for (Map.Entry<String, Double> ge : gem.attributes().entrySet()) {
                    if (ge.getKey() != null && ge.getValue() != null && Double.isFinite(ge.getValue())) {
                        double merged = contribution.getOrDefault(ge.getKey(), 0.0) + ge.getValue() * (double) quality;
                        contribution.put(ge.getKey(), merged);
                    }
                }
            }
            Map<String, Double> rounded = new LinkedHashMap<>();
            contribution.forEach((k, v) -> rounded.put(k, StatFormulas.round3(v)));
            result.put(part.partId(), Map.copyOf(rounded));
        }
        return result;
    }

    private static Map<String, Map<String, Double>> resolvePartBaseLegacy(List<PartState> parts, float quality,
                                                                         double materialEfficiency) {
        Map<String, Map<String, Double>> result = new LinkedHashMap<>();
        for (PartState part : parts) {
            if (part.fills().isEmpty() || part.filledMb() <= 0) {
                continue;
            }
            double ratioDenominator = Math.max(1, part.budgetMb());
            double integrity = part.integrityPower();
            Map<String, Double> partValues = new LinkedHashMap<>();
            Map<String, Double> bonusMult = new LinkedHashMap<>();
            for (MaterialFill fill : part.fills()) {
                MaterialDef mat = GloryData.material(fill.materialId());
                if (mat == null) {
                    continue;
                }
                double weight = (double) Math.max(0, fill.volumeMb()) / ratioDenominator;
                for (Map.Entry<String, Double> e : mat.attributes().entrySet()) {
                    partValues.merge(e.getKey(), weight * e.getValue(), Double::sum);
                }
                if (quality>=1f && fill.volumeMb() >= part.budgetMb()) {
                    for (SpecialBonusDef bonus : mat.specialBonuses()) {
                        if ("full".equals(bonus.appliesFrom())) {
                            bonusMult.merge(bonus.attribute(), 1.0 + bonus.value(), (x, y) -> x * y);
                        }
                    }
                }
            }
            Map<String, Double> contribution = new LinkedHashMap<>();
            for (Map.Entry<String, Double> e : partValues.entrySet()) {
                double mult = bonusMult.getOrDefault(e.getKey(), 1.0);
                double effMult = "weight".equals(e.getKey()) ? 1.0 : materialEfficiency;
                double value = e.getValue() * mult * part.power(e.getKey()) * (double) quality * effMult;
                contribution.put(e.getKey(), Math.round(value * 1000.0) / 1000.0);
            }
            for (GemInlay gem : part.gems()) {
                for (Map.Entry<String, Double> ge : gem.attributes().entrySet()) {
                    if (ge.getKey() != null && ge.getValue() != null && Double.isFinite(ge.getValue())) {
                        double merged = contribution.getOrDefault(ge.getKey(), 0.0) + ge.getValue() * (double) quality;
                        contribution.put(ge.getKey(), Math.round(merged * 1000.0) / 1000.0);
                    }
                }
            }
            result.put(part.partId(), Map.copyOf(contribution));
        }
        return result;
    }

    /** 整把武器各材料累计体积（同材料跨部件合并）。 */
    private static Map<ResourceLocation, Long> weaponVolumeByMaterial(List<PartState> parts) {
        // docs/60 M4：刀鞘/剑鞘不参与属性统计，其材料体积不计入整把武器的材料体积曲线（避免拖累主体材料份额）
        List<PartState> statParts = new ArrayList<>();
        if (parts != null) {
            for (PartState p : parts) {
                if (p != null && !SlotRoles.isSheath(p)) {
                    statParts.add(p);
                }
            }
        }
        parts = statParts;
        Map<ResourceLocation, Long> totals = new LinkedHashMap<>();
        if (parts == null) {
            return totals;
        }
        for (PartState part : parts) {
            if (part == null || part.fills() == null) {
                continue;
            }
            for (MaterialFill fill : part.fills()) {
                if (fill == null || fill.materialId() == null || fill.volumeMb() <= 0) {
                    continue;
                }
                totals.merge(fill.materialId(), (long) fill.volumeMb(), Long::sum);
            }
        }
        return totals;
    }

    private static int weaponVolume(Map<ResourceLocation, Long> totals, ResourceLocation mat, int fallback) {
        Long v = totals.get(mat);
        return v == null ? fallback : (int) Math.min(Integer.MAX_VALUE, Math.max(0L, v));
    }

    private static double volumeShare(Map<ResourceLocation, Long> totals, ResourceLocation mat, int partVolume) {
        int total = weaponVolume(totals, mat, partVolume);
        return total <= 0 ? 0.0 : (double) partVolume / (double) total;
    }

    /** 打磨方向乘数：weight 走轻化方向，其余走各自属性方向。 */
    private static double polishMult(PartState part, String attr) {
        return "weight".equals(attr) ? part.weightPolishFactor() : part.polishFactor(attr);
    }

    private static Map<String, Double> fullBonusMultipliers(MaterialDef mat) {
        Map<String, Double> bonusMult = new LinkedHashMap<>();
        if (mat == null) {
            return bonusMult;
        }
        for (SpecialBonusDef bonus : mat.specialBonuses()) {
            if ("full".equals(bonus.appliesFrom())) {
                bonusMult.merge(bonus.attribute(), 1.0 + bonus.value(), (x, y) -> x * y);
            }
        }
        return bonusMult;
    }
}
