package com.morrow.glorymod.form;

import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.material.AttributeResolver;
import com.morrow.glorymod.part.Finish;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.weapon.WeaponStats;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * 变形（非主形态）强度上限基准：以目标类型<b>完整槽位</b>的专精主形态为基准，非主形态的攻击 / 耐久 / 面板攻速
 * 不得超过其 {@link FormRules#NON_PRIMARY_MAX_DEDICATED_RATIO}（默认 90%），从而确保变形武器与专精武器至少保持
 * 10% 的属性差距。
 *
 * <p>基准取部件规则：</p>
 * <ul>
 *   <li>按目标类型 {@link WeaponTypeDef#effectiveSlots()} 的每个槽位构造基准部件：</li>
 *   <li>源武器在目标槽位上有部件 → 直接使用该部件（保留其模板/材料/打磨/宝石/铭文）；</li>
 *   <li>主核心槽位缺失 → 将原主形态主核心部件（原类型 {@link WeaponTypeDef#effectiveCoreSlot()}）映射到该槽位，
 *       并把模板替换为目标该槽位的标准模板（例如剑的 blade → 斧的 axe_head 用 standard_axe_head，避免把剑刃模板加成带进斧基准）；</li>
 *   <li>其余缺失槽位（例如三叉戟变形为四部件剑时的 guard / pommel）→ 用源武器的主导材料与平均填充体积补一个标准部件，
 *       保证专精基准是完整槽位武器的正常强度，不会因为源武器槽位少而低估基准（导致变形形态反而比专精更快/更高）；</li>
 *   <li>基准按目标类型的正常主形态结算（槽位方向系数、部件模板加成、类型加成、正常重量攻速惩罚），
 *       因此对同一组材料，完整槽位的专精武器始终比变形形态强至少 10%。</li>
 * </ul>
 */
public final class FormBalance {

    private FormBalance() {
    }

    /**
     * 构造目标类型专精基准的完整部件列表（按目标类型 effectiveSlots 顺序，槽位齐全）。
     */
    public static List<PartState> relevantParts(List<PartState> sourceParts, ResourceLocation sourceTypeId,
                                                ResourceLocation targetTypeId) {
        if (sourceParts == null || sourceParts.isEmpty()) {
            return List.of();
        }
        WeaponTypeDef target = targetTypeId == null ? null : GloryData.weaponType(targetTypeId);
        if (target == null) {
            return List.of();
        }
        WeaponTypeDef source = sourceTypeId == null ? null : GloryData.weaponType(sourceTypeId);
        String targetCoreSlot = target.effectiveCoreSlot();
        String sourceCoreSlot = source != null ? source.effectiveCoreSlot() : null;

        Map<String, PartState> bySlot = new LinkedHashMap<>();
        PartState sourceCorePart = null;
        for (PartState part : sourceParts) {
            if (part == null) {
                continue;
            }
            if (sourceCorePart == null && sourceCoreSlot != null && sourceCoreSlot.equals(part.slot())) {
                sourceCorePart = part;
            }
            if (part.slot() != null) {
                bySlot.putIfAbsent(part.slot(), part);
            }
        }

        // 合成缺失槽位用的代表部件：主导材料 + 平均填充体积；打磨/完整度沿用原主核心部件
        MaterialFill representative = representativeFill(sourceParts);
        Finish baseFinish = cleanFinish(sourceCorePart);
        var basePolish = sourceCorePart != null ? sourceCorePart.polish() : null;

        List<PartState> out = new ArrayList<>();
        int syntheticSeq = 0;
        for (String slot : target.effectiveSlots()) {
            PartState direct = bySlot.get(slot);
            if (direct != null) {
                out.add(direct);
                continue;
            }
            ResourceLocation tpl = BlueprintEdits.findTemplateForSlot(slot);
            if (slot.equals(targetCoreSlot) && sourceCorePart != null) {
                // 原主核心部件映射到目标主核心槽，并换用目标槽位标准模板
                out.add(new PartState(sourceCorePart.partId(), slot, tpl, sourceCorePart.meshId(),
                        sourceCorePart.budgetMb(), sourceCorePart.fills(), sourceCorePart.links(),
                        sourceCorePart.transform(), sourceCorePart.allowFloating(), sourceCorePart.polish(),
                        sourceCorePart.meshSize(), sourceCorePart.gems(), sourceCorePart.config(),
                        sourceCorePart.finish()));
                continue;
            }
            PartTemplateDef tplDef = tpl != null ? GloryData.partTemplate(tpl) : null;
            int synthBudget = tplDef != null && !tplDef.budgetOptionsMb().isEmpty()
                    ? Math.max(1, tplDef.budgetOptionsMb().get(0)) : 1000;
            MaterialFill synthFill = representative;
            // 固定材料槽位（如重锤核心只允许沉重核心）：基准必须用该材料与模板预算，而不是源武器的主导材料
            if (tplDef != null && tplDef.allowedMaterials().size() == 1) {
                ResourceLocation fixedMat = tplDef.allowedMaterials().get(0);
                if (GloryData.material(fixedMat) != null) {
                    synthFill = new MaterialFill(fixedMat, synthBudget, null, null);
                }
            }
            if (synthFill == null) {
                continue;
            }
            // 缺失槽位：标准模板 + 代表性材料/模板预算的合成部件（不计宝石/铭文）
            out.add(new PartState("__ref_" + slot + "_" + (syntheticSeq++), slot, tpl, "cube",
                    synthBudget, List.of(synthFill), List.of(), sourceCorePart != null
                    ? sourceCorePart.transform() : com.morrow.glorymod.part.TransformData.IDENTITY,
                    false, basePolish, List.of(), List.of(),
                    com.morrow.glorymod.part.PartConfig.DEFAULT, baseFinish));
        }
        return List.copyOf(out);
    }

    /**
     * 计算目标类型的专精基准属性：取 {@link #relevantParts} 的完整槽位部件并按目标类型主形态正常结算
     * （槽位方向系数、模板加成、类型加成、正常重量攻速惩罚）。无可用部件时返回 {@code null}。
     */
    public static WeaponStats dedicatedReference(List<PartState> sourceParts, ResourceLocation sourceTypeId,
                                                 ResourceLocation targetTypeId, float quality, boolean basisModel) {
        return dedicatedReference(sourceParts, sourceTypeId, targetTypeId, quality, basisModel, 1.0);
    }

    /** docs/60 M2：带剑胚工艺系数的专精基准（与当前形态同系数，保证 90% 上限比较公平）。 */
    public static WeaponStats dedicatedReference(List<PartState> sourceParts, ResourceLocation sourceTypeId,
                                                 ResourceLocation targetTypeId, float quality, boolean basisModel,
                                                 double materialEfficiency) {
        WeaponTypeDef target = targetTypeId == null ? null : GloryData.weaponType(targetTypeId);
        if (target == null) {
            return null;
        }
        List<PartState> relevant = relevantParts(sourceParts, sourceTypeId, targetTypeId);
        if (relevant.isEmpty()) {
            return null;
        }
        Map<String, Map<String, Double>> base =
                AttributeResolver.resolvePartBase(relevant, targetTypeId, quality, materialEfficiency);
        if (base.isEmpty()) {
            return null;
        }
        WeaponStats placeholder = new WeaponStats(Map.of(), List.of(), targetTypeId, quality);
        FormSwitcher.Result result = FormSwitcher.switchForm(placeholder, base, base, targetTypeId,
                true, quality, basisModel, FormRules.params(), null);
        return result.ok() ? result.stats() : null;
    }

    /** 主导材料 + 各有效部件平均填充体积；无可用材料返回 null。 */
    private static MaterialFill representativeFill(List<PartState> parts) {
        Map<ResourceLocation, Long> volByMat = new LinkedHashMap<>();
        long totalVol = 0L;
        int partsWithFill = 0;
        for (PartState p : parts) {
            if (p == null || p.fills() == null || p.fills().isEmpty()) {
                continue;
            }
            // 固定材料槽位（如 mace_core 只允许沉重核心）不代表常规材料的平均用量，不参与平均
            var ptpl = p.templateId() != null ? GloryData.partTemplate(p.templateId()) : null;
            if (ptpl != null && ptpl.allowedMaterials().size() == 1 && ptpl.allowedMaterialTags().isEmpty()) {
                continue;
            }
            int partVol = 0;
            for (MaterialFill f : p.fills()) {
                if (f.materialId() == null || f.volumeMb() <= 0) {
                    continue;
                }
                MaterialDef mat = GloryData.material(f.materialId());
                if (mat == null) {
                    continue;
                }
                volByMat.merge(f.materialId(), (long) f.volumeMb(), Long::sum);
                partVol += f.volumeMb();
            }
            if (partVol > 0) {
                totalVol += partVol;
                partsWithFill++;
            }
        }
        if (volByMat.isEmpty() || partsWithFill == 0) {
            return null;
        }
        Map.Entry<ResourceLocation, Long> best = null;
        for (Map.Entry<ResourceLocation, Long> e : volByMat.entrySet()) {
            if (best == null || e.getValue() > best.getValue()) {
                best = e;
            }
        }
        int avgVol = (int) Math.max(1L, Math.round((double) totalVol / partsWithFill));
        return new MaterialFill(best.getKey(), avgVol, null, null);
    }

    /** 合成基准部件用：与原主核心部件相同的完整度/使用次数，但不带铭文、减重与光效特殊状态。 */
    private static Finish cleanFinish(PartState sourceCorePart) {
        if (sourceCorePart == null) {
            return Finish.NEW;
        }
        float integrity = sourceCorePart.finish() != null ? sourceCorePart.finish().integrity() : 1f;
        return new Finish(integrity, sourceCorePart.uses(), "", "", 0, 0f, 0f, 22, true, true);
    }
}
