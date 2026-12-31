package com.morrow.glorymod.material;

import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;

/**
 * 部件材料规则纯函数：
 * 默认（非魔法）部件只能使用模板白名单（allowedMaterials / allowedMaterialTags）内的材料；
 * 魔法部件（allowFloating=true）只能使用带 magic 标签的材料。
 * 材料消耗形态/单位数量按材料 tags 由 {@link MaterialCostRules}（TOML [material_cost]）统一计算。
 */
public final class PartMaterialRules {

    public static final String MAGIC_TAG = "magic";

    private PartMaterialRules() {
    }

    public static boolean isMagicMaterial(MaterialDef def) {
        return def != null && def.tags() != null && def.tags().contains(MAGIC_TAG);
    }

    public static boolean isMagicPart(PartState part) {
        return part != null && part.allowFloating();
    }

    /** 该材料是否允许用于当前部件：魔法部件仅限 magic 标签材料；默认部件仅限模板白名单，未声明时默认排除魔法材料。 */
    public static boolean allowsMaterial(PartState part, PartTemplateDef tpl, ResourceLocation materialId, MaterialDef def) {
        if (materialId == null || def == null) {
            return false;
        }
        if (isMagicPart(part)) {
            return isMagicMaterial(def);
        }
        if (tpl != null && !(tpl.allowedMaterials().isEmpty() && tpl.allowedMaterialTags().isEmpty())) {
            return tpl.allowsMaterial(materialId, def);
        }
        return !isMagicMaterial(def);
    }

    /** 组装前对整批部件计划材料做硬校验：材料白名单/魔法标签、标签消耗规则可解析到对应物品。返回错误信息列表（空=通过）。 */
    public static List<String> validatePartsForAssembly(List<PartState> parts, Function<ResourceLocation, MaterialDef> lookup) {
        List<String> errors = new java.util.ArrayList<>();
        if (parts == null) {
            return errors;
        }
        for (PartState part : parts) {
            Map<ResourceLocation, Integer> perMatMb = new LinkedHashMap<>();
            Map<ResourceLocation, String> lastForm = new LinkedHashMap<>();
            for (MaterialFill f : part.fills()) {
                MaterialDef def = lookup.apply(f.materialId());
                if (def == null) {
                    errors.add(part.partId() + "：未知材料 " + f.materialId());
                    continue;
                }
                PartTemplateDef tpl = com.morrow.glorymod.config.data.GloryData.partTemplate(part.templateId());
                if (!allowsMaterial(part, tpl, f.materialId(), def)) {
                    errors.add(part.partId() + "：材料 " + materialShortName(def, f.materialId()) + " 不在部件允许范围内（材料白名单/魔法标签不匹配）");
                }
                perMatMb.merge(f.materialId(), f.volumeMb(), Integer::sum);
                if (f.form() != null && !f.form().isBlank()) {
                    lastForm.put(f.materialId(), f.form());
                }
            }
            for (Map.Entry<ResourceLocation, Integer> e : perMatMb.entrySet()) {
                MaterialDef def = lookup.apply(e.getKey());
                if (def == null) {
                    continue;
                }
                // 按标签消耗规则校验：部件内该材料累计体积必须能解析到可用形态/对应物品
                if (MaterialCostRules.quoteForVolume(def, lastForm.get(e.getKey()), e.getValue()).isEmpty()) {
                    errors.add(part.partId() + "：材料 " + materialShortName(def, e.getKey())
                            + " 缺少可用的对应物品/形态（标签 " + def.tags() + "）");
                }
            }
        }
        return errors;
    }

    public static String materialShortName(MaterialDef def, ResourceLocation id) {
        if (def != null && def.displayName() != null && !def.displayName().isEmpty()) {
            return def.displayName();
        }
        return id != null ? id.getPath() : "材料";
    }
}
