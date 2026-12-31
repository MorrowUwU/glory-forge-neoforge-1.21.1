package com.morrow.glorymod.material;

import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;

/**
 * 组装成武器时的背包材料一次性消耗清单计算（纯函数）。
 *
 * <p>蓝图阶段的“填充”只是写入部件的材料配方计划，不消耗任何物品；点击组装成武器时才按本类计算
 * 所有部件 fills 折算出的物品总数，服务端先整体验算背包是否足够，再一次性扣除。</p>
 *
 * <p>消耗规则由 {@link MaterialCostRules} 按材料标签统一决定（TOML {@code [material_cost]}）：
 * 金属标签统一按锭（每 144mb 一锭，无阈值跳块）；木材标签每 1000mb 消耗 1 个原木；
 * 其它标签每 144mb 消耗 1 个对应物品；魔法标签独立配置。</p>
 *
 * <p><b>整把武器按同一种材料累计计算</b>：所有部件内同材料的填充体积合并为总量，按总量套用标签规则，
 * 再按 {@code ceil(总量 / 单位体积)} 向上取整折算物品数量（避免拆成小部件套利）。
 * 例：一把剑各部件合计 576mb 铁（锭 144mb）→ ceil(576/144)=4 个铁锭（无论拆成几个部件）；
 * 288mb 橡木原木 → ceil(288/1000)=1 个原木。</p>
 */
public final class MaterialCostCalculator {

    private MaterialCostCalculator() {
    }

    /** 单个 MaterialFill 折算物品数量与物品 id（向上取整保证绝不少扣材料）。 */
    public static Map.Entry<ResourceLocation, Integer> entryForFill(MaterialFill fill,
                                                                  Function<ResourceLocation, MaterialDef> lookup) {
        if (fill == null || fill.materialId() == null || fill.volumeMb() <= 0) {
            return null;
        }
        MaterialDef def = lookup.apply(fill.materialId());
        if (def == null) {
            return null;
        }
        MaterialCostRules.CostQuote quote = MaterialCostRules.quoteForVolume(def, fill.form(), fill.volumeMb()).orElse(null);
        if (quote == null) {
            return null;
        }
        return Map.entry(quote.itemId(), quote.units());
    }

    public static String resolveForm(MaterialDef def, String preferred) {
        if (def == null || def.volumes().isEmpty()) {
            return null;
        }
        if (preferred != null && !preferred.isBlank() && def.volumes().containsKey(preferred)
                && def.volumes().get(preferred) != null && def.volumes().get(preferred) > 0
                && def.items().get(preferred) != null) {
            return preferred;
        }
        if (def.volumes().containsKey(MaterialForms.BLOCK) && def.items().get(MaterialForms.BLOCK) != null) {
            return MaterialForms.BLOCK;
        }
        if (def.volumes().containsKey(MaterialForms.INGOT) && def.items().get(MaterialForms.INGOT) != null) {
            return MaterialForms.INGOT;
        }
        for (Map.Entry<String, Integer> e : def.volumes().entrySet()) {
            if (e.getValue() != null && e.getValue() > 0 && def.items().get(e.getKey()) != null) {
                return e.getKey();
            }
        }
        return null;
    }

    /** 汇总所有部件计划材料 → itemId 对应总单位数（每个部件独立向上取整后跨部件累加，保持首次出现顺序）。 */
    public static Map<ResourceLocation, Integer> compute(List<PartState> parts,
                                                        Function<ResourceLocation, MaterialDef> lookup) {
        return computeStrict(parts, lookup).orElseGet(LinkedHashMap::new);
    }

    /** 无法给任一材料计价时整张清单无效，避免漏扣材料。 */
    public static Optional<Map<ResourceLocation, Integer>> computeStrict(List<PartState> parts,
                                                                        Function<ResourceLocation, MaterialDef> lookup) {
        Map<ResourceLocation, Integer> total = new LinkedHashMap<>();
        if (parts == null) return Optional.empty();
        // 整把武器同一材料累计体积后再按标签规则统一取整：同材料跨部件合并计价，不再逐部件独立向上取整
        Map<ResourceLocation, Long> volumeByMat = new LinkedHashMap<>();
        Map<ResourceLocation, MaterialDef> defByMat = new LinkedHashMap<>();
        Map<ResourceLocation, String> preferredFormByMat = new LinkedHashMap<>();
        for (PartState part : parts) {
            if (part == null || part.fills() == null) {
                return Optional.empty();
            }
            for (MaterialFill fill : part.fills()) {
                if (fill == null || fill.materialId() == null || fill.volumeMb() <= 0) {
                    return Optional.empty();
                }
                MaterialDef def = lookup.apply(fill.materialId());
                if (def == null) {
                    return Optional.empty();
                }
                volumeByMat.merge(fill.materialId(), (long) fill.volumeMb(), Long::sum);
                defByMat.putIfAbsent(fill.materialId(), def);
                if (fill.form() != null && !fill.form().isBlank()) {
                    preferredFormByMat.put(fill.materialId(), fill.form());
                }
            }
        }
        for (Map.Entry<ResourceLocation, Long> me : volumeByMat.entrySet()) {
            MaterialDef def = defByMat.get(me.getKey());
            long matVolume = me.getValue();
            if (def == null || matVolume <= 0) {
                return Optional.empty();
            }
            int effectiveVolume = (int) Math.min(Integer.MAX_VALUE, matVolume);
            MaterialCostRules.CostQuote quote = MaterialCostRules.quoteForVolume(
                    def, preferredFormByMat.get(me.getKey()), effectiveVolume).orElse(null);
            if (quote == null || quote.units() <= 0 || quote.itemId() == null
                    || total.getOrDefault(quote.itemId(), 0) > Integer.MAX_VALUE - quote.units()) {
                return Optional.empty();
            }
            total.merge(quote.itemId(), quote.units(), Integer::sum);
        }
        return Optional.of(total);
    }
}
