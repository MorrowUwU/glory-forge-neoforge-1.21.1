package com.morrow.glorymod.polish;

import com.morrow.glorymod.craft.Rules;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 武器级「打磨度」（docs/54-A2-v3）：0..1，满 100% 时可为已抛光部件进行一次「打磨提升」。
 * 积累方式：用这把武器造成伤害（每次近战命中）或消耗耐久（按损失占当前最大耐久的比例）。
 */
public final class PolishCharge {

    private PolishCharge() {
    }

    public static float get(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0f;
        }
        Float v = stack.get(ModDataComponents.POLISH_CHARGE.get());
        return v == null ? 0f : Math.max(0f, Math.min(1f, v));
    }

    public static void set(ItemStack stack, float value) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ModularWeaponItem)) {
            return;
        }
        stack.set(ModDataComponents.POLISH_CHARGE.get(), Math.max(0f, Math.min(1f, value)));
    }

    public static float add(ItemStack stack, float delta) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ModularWeaponItem) || !(delta > 0f)) {
            return get(stack);
        }
        float next = Math.max(0f, Math.min(1f, get(stack) + delta));
        set(stack, next);
        return next;
    }

    /** 耐久损失时调用：lost 点损失 / 当前最大耐久 × polishChargePerDurability。 */
    public static void onDurabilityLost(ItemStack stack, int lost, Entity holder) {
        if (lost <= 0 || stack == null || stack.isEmpty() || !(stack.getItem() instanceof ModularWeaponItem)) {
            return;
        }
        int max = Math.max(1, stack.getMaxDamage());
        float per = Rules.get().polishChargePerDurability;
        if (per > 0f) {
            add(stack, (float) Math.min(1.0, (double) lost / max) * per);
        }
    }

    /** 近战命中时调用：每次命中 +polishChargePerHit。 */
    public static void onAttack(ItemStack stack, LivingEntity attacker) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ModularWeaponItem)) {
            return;
        }
        float per = Rules.get().polishChargePerHit;
        if (per > 0f) {
            add(stack, per);
        }
    }

    /** 是否已满（容差 1e-3）。 */
    public static boolean full(ItemStack stack) {
        return get(stack) >= 0.999f;
    }
}
