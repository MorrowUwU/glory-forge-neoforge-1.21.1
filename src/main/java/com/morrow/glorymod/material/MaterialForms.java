package com.morrow.glorymod.material;

import com.morrow.glorymod.config.data.MaterialDef;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * 材料形态（block / ingot）→ 单位体积（mb）与对应物品的换算（纯函数，便于单测）。
 *
 * <p>规则（直接消耗，工作台不再存材料）：</p>
 * <ul>
 *   <li>一次填充只使用一种形态的完整单位：{@code units = floor(剩余预算 / 单位体积)}（精确填充时必须整除）；</li>
 *   <li>消耗物品由 {@code MaterialDef.items[form]} 指定（如 iron：block→minecraft:iron_block，ingot→minecraft:iron_ingot）；</li>
 *   <li>“部件是方块就消耗方块，是锭就消耗锭”即：按部件/填充选择的 form 取对应物品与单位体积。</li>
 * </ul>
 */
public final class MaterialForms {

    public static final String BLOCK = "block";
    public static final String INGOT = "ingot";

    /** 一次填充报价：需要消耗 units 个 itemId，写入部件 volumeMb = units × unitMb。 */
    public record Quote(ResourceLocation itemId, String form, int units, int volumeMb, int unitMb) {
    }

    private MaterialForms() {
    }

    /**
     * 按剩余预算尽量填满（至少 1 个单位）：units = floor(remainingMb / unitMb)。
     * 形态不存在、未配置对应物品、剩余预算不足 1 单位 → empty。
     */
    public static Optional<Quote> fillQuote(MaterialDef def, String form, int remainingMb) {
        return fillQuote(def, form, remainingMb, 0);
    }

    /**
     * M8：带数量上限的填充报价。maxUnits <= 0 表示尽量填满剩余预算（旧行为）；maxUnits > 0 时最多填充 maxUnits 个单位，
     * 使多材质组场景下用户能分次给 body/edge 等不同 group 分配材料而不被第一次填充吃光预算。
     */
    public static Optional<Quote> fillQuote(MaterialDef def, String form, int remainingMb, int maxUnits) {
        if (def == null || remainingMb <= 0) {
            return Optional.empty();
        }
        Optional<Integer> unit = unitMb(def, form);
        if (unit.isEmpty()) {
            return Optional.empty();
        }
        int units = remainingMb / unit.get();
        if (maxUnits > 0) {
            units = Math.min(units, maxUnits);
        }
        if (units <= 0) {
            return Optional.empty();
        }
        Optional<ResourceLocation> item = itemId(def, form);
        if (item.isEmpty()) {
            return Optional.empty();
        }
        // units * unitMb <= remainingMb（int 范围内不会溢出）
        return Optional.of(new Quote(item.get(), form, units, units * unit.get(), unit.get()));
    }

    /**
     * 精确体积（用于蓝图部件的 fills 声明）：volumeMb 必须为正且是单位体积的整数倍。
     * 例：block 1000mb → 1 个方块；ingot 864mb → 6 个锭；ingot 900mb → 拒绝。
     */
    public static Optional<Quote> exactQuote(MaterialDef def, String form, int volumeMb) {
        if (def == null || volumeMb <= 0) {
            return Optional.empty();
        }
        Optional<Integer> unit = unitMb(def, form);
        if (unit.isEmpty() || volumeMb % unit.get() != 0) {
            return Optional.empty();
        }
        Optional<ResourceLocation> item = itemId(def, form);
        if (item.isEmpty()) {
            return Optional.empty();
        }
        int units = volumeMb / unit.get();
        if (units <= 0) {
            return Optional.empty();
        }
        return Optional.of(new Quote(item.get(), form, units, volumeMb, unit.get()));
    }

    private static Optional<Integer> unitMb(MaterialDef def, String form) {
        if (form == null || form.isBlank()) {
            return Optional.empty();
        }
        Integer v = def.volumes().get(form);
        return v != null && v > 0 ? Optional.of(v) : Optional.empty();
    }

    private static Optional<ResourceLocation> itemId(MaterialDef def, String form) {
        if (form == null || form.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(def.items().get(form));
    }
}
