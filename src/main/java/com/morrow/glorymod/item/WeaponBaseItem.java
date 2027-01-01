package com.morrow.glorymod.item;

import com.morrow.glorymod.blueprint.WeaponBaseConfig;
import com.morrow.glorymod.blueprint.WeaponBaseRules;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.WeaponBaseDef;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * 剑胚物品占位（docs/60 M2 修订二 / docs/63）：同一物品 + {@code WEAPON_BASE_ID} 组件区分剑胚种类，
 * 数值取自数据包 {@code glory/weapon_bases} 与 {@code config/glory_bases.json} 的合并结果。
 *
 * <p>目前仅作占位：锻造时在锻造台选择剑胚并消耗 1 个同名剑胚物品（生存模式）；后续「材料锻造系统」接入产出途径。</p>
 */
public class WeaponBaseItem extends Item {

    public WeaponBaseItem(Properties properties) {
        super(properties);
    }

    /** 组件中的剑胚 id（无组件/非法返回 null）。 */
    public static ResourceLocation baseIdOf(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof WeaponBaseItem)) {
            return null;
        }
        String raw = stack.get(ModDataComponents.WEAPON_BASE_ID.get());
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return ResourceLocation.parse(raw);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static WeaponBaseDef defOf(ItemStack stack) {
        ResourceLocation id = baseIdOf(stack);
        return id == null ? null : WeaponBaseConfig.get(id);
    }

    /** 构造某个剑胚对应的占位物品（带组件；定义不存在时仍可构造，仅显示原始 id）。 */
    public static ItemStack stackFor(ResourceLocation baseId) {
        ItemStack stack = new ItemStack(ModItems.WEAPON_BASE.get());
        if (baseId != null) {
            stack.set(ModDataComponents.WEAPON_BASE_ID.get(), baseId.toString());
        }
        return stack;
    }

    /** 玩家背包（主背包 + 副手）中指定剑胚的数量。 */
    public static int count(Player player, ResourceLocation baseId) {
        if (player == null || baseId == null) {
            return 0;
        }
        int total = 0;
        for (ItemStack st : player.getInventory().items) {
            if (baseId.equals(baseIdOf(st))) {
                total += st.getCount();
            }
        }
        for (ItemStack st : player.getInventory().offhand) {
            if (baseId.equals(baseIdOf(st))) {
                total += st.getCount();
            }
        }
        return total;
    }

    /** 消耗 1 个指定剑胚（主背包优先，其次副手）；数量不足返回 false。创造模式不扣。 */
    public static boolean consumeOne(Player player, ResourceLocation baseId) {
        if (player == null || baseId == null) {
            return false;
        }
        if (player.isCreative()) {
            return true;
        }
        for (List<ItemStack> list : List.of(player.getInventory().items, player.getInventory().offhand)) {
            for (int i = 0; i < list.size(); i++) {
                ItemStack st = list.get(i);
                if (baseId.equals(baseIdOf(st)) && st.getCount() > 0) {
                    st.shrink(1);
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public Component getName(ItemStack stack) {
        WeaponBaseDef def = defOf(stack);
        if (def != null && !def.displayName().isBlank()) {
            return Component.literal(def.displayName());
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        WeaponBaseDef def = defOf(stack);
        if (def == null) {
            tooltip.add(Component.literal("未指定剑胚（需在数据包或 config/glory_bases.json 中定义）")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        double eff = WeaponBaseRules.efficiencyOf(def);
        tooltip.add(Component.translatable("tooltip.glory_forge.base_item_effect",
                "+" + Math.round((eff - 1.0) * 100.0) + "%").withStyle(ChatFormatting.GOLD));
        List<String> fills = new ArrayList<>();
        int baseMb = 0;
        for (WeaponBaseDef.BaseFill f : def.baseFills()) {
            if (f == null || f.material() == null || f.volumeMb() <= 0) {
                continue;
            }
            MaterialDef mat = GloryData.material(f.material());
            String nm = mat != null && mat.displayName() != null ? mat.displayName() : f.material().getPath();
            fills.add(nm + " " + f.volumeMb() + "mb");
            baseMb += f.volumeMb();
        }
        tooltip.add(Component.translatable("tooltip.glory_forge.base_item_fills",
                fills.isEmpty() ? "无" : String.join("、", fills)).withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.translatable("tooltip.glory_forge.base_item_budget",
                baseMb, WeaponBaseRules.clampExtraBudget(def.extraBudgetMb())).withStyle(ChatFormatting.GRAY));
        if (def.description() != null && !def.description().isBlank()) {
            tooltip.add(Component.literal(def.description()).withStyle(ChatFormatting.DARK_GRAY));
        }
        tooltip.add(Component.translatable("tooltip.glory_forge.base_item_use").withStyle(ChatFormatting.DARK_GRAY));
    }
}
