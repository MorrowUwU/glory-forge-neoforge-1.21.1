package com.morrow.glorymod.material;

import com.morrow.glorymod.config.data.MaterialDef;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * 按材料标签统一的消耗规则（纯函数，参数来自服务端 TOML {@code [material_cost]}）：
 *
 * <ul>
 *   <li>{@code metal}（金属标签）：统一按锭计价——每 {@code metalIngotMb}（默认 144mb，向上取整）消耗 1 个锭，
 *       不再有 288mb 阈值跳到整块的断崖；1 块 = 9 锭 = 1296mb（金属 block 体积同步 1296），块不再单独作为计价单位。
 *       {@code metalThresholdMb} / {@code metalBlockMb} 仅保留配置占位；</li>
 *   <li>{@code wood}（木材标签，仅橡木原木）：每 {@code woodUnitMb}（默认 1000mb）消耗 1 个原木；</li>
 *   <li>{@code magic}（魔法标签）：独立配置，不归入其他分类，每 {@code magicUnitMb}（默认 1000mb）消耗 1 个对应物品；</li>
 *   <li>其他标签（未标记 metal / wood / magic 的材料，或自定义标签）：每 {@code otherUnitMb}（默认 144mb）消耗 1 个对应物品。</li>
 * </ul>
 *
 * <p>所有规则按部件内同材料累计体积 <b>向上取整</b>（{@code ceil(体积 / 单位体积)}），不同部件独立计算。</p>
 *
 * <p>{@code magic} 可以与其他标签并存（例如同时带 {@code metal}、{@code wood} 或自定义标签），不互斥：
 * 消耗规则优先级为 {@code metal} → {@code wood} → {@code magic} → {@code other}；
 * 纯魔法材料（仅 {@code magic} 或无 metal/wood 标签）才走独立配置的 magic 规则，不归入 other。</p>
 */
public final class MaterialCostRules {

    public static final String TAG_METAL = "metal";
    public static final String TAG_WOOD = "wood";
    public static final String TAG_MAGIC = "magic";

    public static final int DEFAULT_METAL_THRESHOLD_MB = 288;
    public static final int DEFAULT_METAL_INGOT_MB = 144;
    public static final int DEFAULT_METAL_BLOCK_MB = 1000;
    public static final int DEFAULT_WOOD_UNIT_MB = 1000;
    public static final int DEFAULT_OTHER_UNIT_MB = 144;
    public static final int DEFAULT_MAGIC_UNIT_MB = 1000;

    private MaterialCostRules() {
    }

    /** 按标签配置的消耗规则参数（来自 TOML [material_cost]，测试可直接构造）。 */
    public record Params(int metalThresholdMb, int metalIngotMb, int metalBlockMb,
                         int woodUnitMb, int otherUnitMb, int magicUnitMb) {
        public static final Params DEFAULT = new Params(
                DEFAULT_METAL_THRESHOLD_MB, DEFAULT_METAL_INGOT_MB, DEFAULT_METAL_BLOCK_MB,
                DEFAULT_WOOD_UNIT_MB, DEFAULT_OTHER_UNIT_MB, DEFAULT_MAGIC_UNIT_MB);

        public Params {
            metalThresholdMb = positiveOr(metalThresholdMb, DEFAULT_METAL_THRESHOLD_MB);
            metalIngotMb = positiveOr(metalIngotMb, DEFAULT_METAL_INGOT_MB);
            metalBlockMb = positiveOr(metalBlockMb, DEFAULT_METAL_BLOCK_MB);
            woodUnitMb = positiveOr(woodUnitMb, DEFAULT_WOOD_UNIT_MB);
            otherUnitMb = positiveOr(otherUnitMb, DEFAULT_OTHER_UNIT_MB);
            magicUnitMb = positiveOr(magicUnitMb, DEFAULT_MAGIC_UNIT_MB);
        }

        private static int positiveOr(int value, int fallback) {
            return value > 0 ? value : fallback;
        }
    }

    /** 材料消耗分类：magic 独立，其余依次 metal / wood / other（未分类或自定义标签）。 */
    public enum Kind {
        METAL, WOOD, MAGIC, OTHER
    }

    /** 一次部件体积对应的消耗报价：形态、物品 id、单位体积、向上取整后的数量、计入的部件体积。 */
    public record CostQuote(String form, ResourceLocation itemId, int unitMb, int units, int volumeMb) {
    }

    /** 运行期参数：读取 TOML [material_cost]，配置未加载/单测环境异常时回退默认值。 */
    public static Params params() {
        try {
            return com.morrow.glorymod.config.GloryConfig.materialCostParams();
        } catch (Throwable t) {
            return Params.DEFAULT;
        }
    }

    /**
     * 判断材料所属标签消耗分类：magic 可与其他标签并存，不作互斥覆盖；
     * 优先级 metal → wood → magic → other（无 metal/wood 时 magic 独立生效，不归入 other）。
     */
    public static Kind kindOf(MaterialDef def) {
        if (def == null || def.tags() == null) {
            return Kind.OTHER;
        }
        if (def.tags().contains(TAG_METAL)) {
            return Kind.METAL;
        }
        if (def.tags().contains(TAG_WOOD)) {
            return Kind.WOOD;
        }
        if (def.tags().contains(TAG_MAGIC)) {
            return Kind.MAGIC;
        }
        return Kind.OTHER;
    }

    /** 按部件内该材料累计体积确定消耗形态（金属超阈值用块否则用锭；其它标签按材料可用形态/偏好形态）。 */
    public static String effectiveForm(MaterialDef def, String preferredForm, int partMaterialMb) {
        Choice c = choose(def, preferredForm, partMaterialMb, params());
        return c == null ? null : c.form();
    }

    /** 按部件内该材料累计体积确定单位体积（mb / 1 个物品）；无法确定时返回 0。 */
    public static int unitMb(MaterialDef def, int partMaterialMb) {
        return unitMb(def, partMaterialMb, params());
    }

    public static int unitMb(MaterialDef def, int partMaterialMb, Params p) {
        Choice c = choose(def, null, partMaterialMb, p == null ? Params.DEFAULT : p);
        return c == null ? 0 : c.unitMb();
    }

    public static String effectiveForm(MaterialDef def, String preferredForm, int partMaterialMb, Params p) {
        Choice c = choose(def, preferredForm, partMaterialMb, p == null ? Params.DEFAULT : p);
        return c == null ? null : c.form();
    }

    /** 按（整把武器同材料累计）体积计算消耗（向上取整）。 */
    public static Optional<CostQuote> quoteForVolume(MaterialDef def, String preferredForm, int partMaterialMb) {
        return quoteForVolume(def, preferredForm, partMaterialMb, params());
    }

    public static Optional<CostQuote> quoteForVolume(MaterialDef def, String preferredForm, int partMaterialMb,
                                                      Params p) {
        if (def == null || partMaterialMb <= 0) {
            return Optional.empty();
        }
        Choice c = choose(def, preferredForm, partMaterialMb, p == null ? Params.DEFAULT : p);
        if (c == null || c.itemId() == null || c.unitMb() <= 0) {
            return Optional.empty();
        }
        long units = ((long) partMaterialMb + c.unitMb() - 1L) / c.unitMb();
        units = Math.max(1L, units);
        int safeUnits = (int) Math.min(Integer.MAX_VALUE, units);
        return Optional.of(new CostQuote(c.form(), c.itemId(), c.unitMb(), safeUnits, partMaterialMb));
    }

    /**
     * 填充报价（用于分组/分次填充）：
     * maxUnits <= 0：填满剩余体积，按标签规则向上取整消耗单位（与组装扣料一致，如 289mb 铁消耗 3 个铁锭）；
     * maxUnits > 0：最多填充 maxUnits 个单位（完整单位优先，剩余不足一个单位时按实际剩余体积向上取整 1 个单位）。
     */
    public static Optional<MaterialForms.Quote> fillQuote(MaterialDef def, String preferredForm,
                                                          int partBudgetMb, int remainingMb, int maxUnits) {
        if (def == null || remainingMb <= 0) {
            return Optional.empty();
        }
        Choice c = choose(def, preferredForm, partBudgetMb, params());
        if (c == null || c.itemId() == null || c.unitMb() <= 0) {
            return Optional.empty();
        }
        long needed = ((long) remainingMb + c.unitMb() - 1L) / c.unitMb();
        needed = Math.max(1L, needed);
        if (maxUnits <= 0) {
            int units = (int) Math.min(Integer.MAX_VALUE, needed);
            return Optional.of(new MaterialForms.Quote(c.itemId(), c.form(), units, remainingMb, c.unitMb()));
        }
        int units = (int) Math.min(maxUnits, needed);
        int volume = (int) Math.min((long) remainingMb, (long) units * c.unitMb());
        return Optional.of(new MaterialForms.Quote(c.itemId(), c.form(), units, volume, c.unitMb()));
    }

    private record Choice(String form, ResourceLocation itemId, int unitMb) {
    }

    private static Choice choose(MaterialDef def, String preferredForm, int partMaterialMb, Params p) {
        if (def == null) {
            return null;
        }
        Kind kind = kindOf(def);
        if (kind == Kind.METAL) {
            // 金属统一按锭计价（每锭 metalIngotMb，默认 144mb，向上取整）：无 288mb 跳块断崖。
            // 1 块 = 9 锭 = 9×144 = 1296mb（金属材料 JSON 的 block 体积同步为 1296），块本身不再作为单独计价单位。
            if (hasForm(def, MaterialForms.INGOT)) {
                return new Choice(MaterialForms.INGOT, def.items().get(MaterialForms.INGOT), p.metalIngotMb());
            }
            String form = MaterialCostCalculator.resolveForm(def, preferredForm);
            if (form == null) {
                return null;
            }
            int unit = MaterialForms.BLOCK.equals(form) ? p.metalBlockMb() : p.metalIngotMb();
            return new Choice(form, def.items().get(form), unit);
        }
        String form = MaterialCostCalculator.resolveForm(def, preferredForm);
        if (form == null) {
            return null;
        }
        int unit = switch (kind) {
            case WOOD -> p.woodUnitMb();
            case MAGIC -> p.magicUnitMb();
            default -> p.otherUnitMb();
        };
        return new Choice(form, def.items().get(form), unit);
    }

    private static boolean hasForm(MaterialDef def, String form) {
        Integer unit = def.volumes().get(form);
        return unit != null && unit > 0 && def.items().get(form) != null;
    }
}
