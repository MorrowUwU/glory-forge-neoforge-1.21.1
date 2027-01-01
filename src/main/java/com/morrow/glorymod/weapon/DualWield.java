package com.morrow.glorymod.weapon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.registry.ModDataComponents;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 双持形态（docs/60 M5）：把主形态的部件拆成「右手组 / 左手组」两把外观不同的武器。
 *
 * <ul>
 *   <li>{@code offhandParts}：左手组部件 id（必须非空且是真子集，其余部件归右手组）；</li>
 *   <li>{@code offhandAnchorPartId}：左手握持锚点部件，必须属于左手组；</li>
 *   <li>{@code offhandPoseOffset}：左手握点相对锚点的局部姿态偏移（语义同 {@code handPoseOffset}）。</li>
 * </ul>
 *
 * <p>不做镜像/复制：左右手各自按自己的部件分组与锚点绘制。不占副手物品；副手为空且主手持有本武器时生效。</p>
 */
public record DualWield(
        List<String> offhandParts,
        String offhandAnchorPartId,
        TransformData offhandPoseOffset
) {

    public DualWield {
        List<String> clean = new ArrayList<>();
        if (offhandParts != null) {
            for (String s : offhandParts) {
                if (s != null && !s.isBlank() && !clean.contains(s)) {
                    clean.add(s);
                }
            }
        }
        offhandParts = List.copyOf(clean);
        offhandAnchorPartId = offhandAnchorPartId == null ? "" : offhandAnchorPartId;
        offhandPoseOffset = TransformData.isValid(offhandPoseOffset) ? offhandPoseOffset : TransformData.IDENTITY;
    }

    public static final Codec<DualWield> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.listOf().optionalFieldOf("offhandParts", List.of()).forGetter(DualWield::offhandParts),
            Codec.STRING.optionalFieldOf("offhandAnchorPartId", "").forGetter(DualWield::offhandAnchorPartId),
            TransformData.CODEC.optionalFieldOf("offhandPoseOffset", TransformData.IDENTITY)
                    .forGetter(DualWield::offhandPoseOffset)
    ).apply(instance, DualWield::new));

    /** 交付时就合法的双持配置；非法返回 null。 */
    public static DualWield of(List<String> offhandParts, String anchor, TransformData pose) {
        DualWield d = new DualWield(offhandParts, anchor, pose);
        return d.isValidShape() && d.offhandParts().contains(d.offhandAnchorPartId()) ? d : null;
    }

    /** 仅检查内部自洽（左手组非空、锚点在左手组内、姿态合法）；是否覆盖全部部件需结合部件表由 {@link #validate} 检查。 */
    public boolean isValidShape() {
        return !offhandParts.isEmpty() && !offhandAnchorPartId.isBlank()
                && offhandParts.contains(offhandAnchorPartId) && TransformData.isValid(offhandPoseOffset);
    }

    /**
     * 对照当前全部部件 id 校验：左手组必须非空、全部部件存在、是真子集（右手组非空）、锚点属于左手组、姿态合法。
     */
    public String validate(List<String> allPartIds) {
        if (allPartIds == null || allPartIds.isEmpty()) {
            return "no_parts";
        }
        if (offhandParts.isEmpty()) {
            return "empty_offhand";
        }
        Set<String> all = new LinkedHashSet<>(allPartIds);
        for (String id : offhandParts) {
            if (!all.contains(id)) {
                return "unknown_part:" + id;
            }
        }
        if (offhandParts.size() >= all.size()) {
            return "no_main_hand"; // 全部部件都归左手，右手组为空
        }
        if (!offhandParts.contains(offhandAnchorPartId)) {
            return "anchor_not_in_offhand";
        }
        if (!TransformData.isValid(offhandPoseOffset)) {
            return "invalid_pose";
        }
        return null;
    }

    public Set<String> offhandSet() {
        return Set.copyOf(offhandParts);
    }

    /** 右手组（全部部件中不在左手组的）。 */
    public List<PartState> rightParts(List<PartState> parts) {
        List<PartState> out = new ArrayList<>();
        if (parts != null) {
            Set<String> left = offhandSet();
            for (PartState p : parts) {
                if (!left.contains(p.partId())) {
                    out.add(p);
                }
            }
        }
        return List.copyOf(out);
    }

    /** 左手组（按部件表顺序）。 */
    public List<PartState> leftParts(List<PartState> parts) {
        List<PartState> out = new ArrayList<>();
        if (parts != null) {
            Set<String> left = offhandSet();
            for (PartState p : parts) {
                if (left.contains(p.partId())) {
                    out.add(p);
                }
            }
        }
        return List.copyOf(out);
    }

    // ------------------------------------------------------------------ 物品/玩家态判定

    /** 成品当前形态的双持配置（未配置/旧数据返回 null）。 */
    public static DualWield current(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        WeaponForms forms = stack.get(ModDataComponents.WEAPON_FORMS.get());
        if (forms == null || forms.currentForm() == null) {
            return null;
        }
        return forms.currentForm().dual().orElse(null);
    }

    /** 玩家主手持有此武器、当前形态为双持且副手为空：双持生效。 */
    public static boolean isActive(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.isEmpty()) {
            return false;
        }
        if (!(stack.getItem() instanceof ModularWeaponItem) || current(stack) == null) {
            return false;
        }
        if (!player.getOffhandItem().isEmpty()) {
            return false;
        }
        ItemStack main = player.getMainHandItem();
        return main == stack || ItemStack.isSameItemSameComponents(main, stack);
    }

    public static boolean isActive(Player player) {
        return player != null && isActive(player, player.getMainHandItem());
    }

    /** 当前生效双持的左手组部件 id（未生效返回空集）。 */
    public static Set<String> activeOffhandIds(Player player, ItemStack stack) {
        if (!isActive(player, stack)) {
            return Set.of();
        }
        DualWield dual = current(stack);
        return dual == null ? Set.of() : dual.offhandSet();
    }

    /** 手中这把武器的主手渲染是否只画右手组（双持生效且当前上下文为主手）。 */
    public static DualWield dualForRender(ItemStack stack) {
        return current(stack);
    }

    public static boolean isMainHandStack(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.isEmpty()) {
            return false;
        }
        ItemStack main = player.getMainHandItem();
        return main == stack || ItemStack.isSameItemSameComponents(main, stack);
    }

    /** 主手攻击命中后追加一次副手打击（行为入口见 {@code ModularWeaponItem.postHurtEnemy}）。 */
    public static void onMainHandHit(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (!(attacker instanceof Player player) || target == null || !target.isAlive() || target.level().isClientSide) {
            return;
        }
        if (!isActive(player, stack)) {
            return;
        }
        long now = player.level().getGameTime();
        long last = player.getPersistentData().getLong("GloryDualSecondStrike");
        if (now - last < 4) {
            return;
        }
        if (player.getAttackStrengthScale(0.5f) < 0.5f) {
            return;
        }
        WeaponStats stats = stack.get(ModDataComponents.WEAPON_STATS.get());
        if (stats == null) {
            return;
        }
        double ratio = Math.max(0.0, Math.min(2.0, com.morrow.glorymod.form.FormRules.params().dualSecondStrike()));
        double amount = Math.max(0.0, stats.attribute("attack", 0.0)) * ratio;
        if (amount <= 0.0) {
            return;
        }
        // 同伤害源同攻击者：玩家攻击源；不触发击退/横扫，也不经由 Item 钩子，因此不会连锁追加
        int savedInvuln = target.invulnerableTime;
        target.invulnerableTime = 0;
        boolean hurt;
        try {
            hurt = target.hurt(player.damageSources().playerAttack(player), (float) amount);
        } finally {
            target.invulnerableTime = savedInvuln;
        }
        if (hurt) {
            player.getPersistentData().putLong("GloryDualSecondStrike", now);
            player.swing(InteractionHand.MAIN_HAND, false);
            int cost = 1;
            if (!player.isCreative()) {
                stack.hurtAndBreak(cost, player,
                        player.getOffhandItem() == stack
                                ? net.minecraft.world.entity.EquipmentSlot.OFFHAND
                                : net.minecraft.world.entity.EquipmentSlot.MAINHAND);
            }
        }
    }

    // ------------------------------------------------------------------ 生效态与攻速加成

    /** 当前是否标记为双持生效（由 {@link #refreshActiveState} 维护，供属性组件与提示读取）。 */
    public static boolean activeFlag(ItemStack stack) {
        return stack != null && !stack.isEmpty() && Boolean.TRUE.equals(stack.get(ModDataComponents.WEAPON_DUAL_ACTIVE.get()));
    }

    /** 展示/应用属性：双持生效标记为 true 时，攻速偏移额外加上 {@code dualSpeedBonus}。 */
    public static WeaponStats effectiveStats(ItemStack stack, WeaponStats stats) {
        if (stats == null || !activeFlag(stack)) {
            return stats;
        }
        double bonus = Math.max(0.0, Math.min(4.0, com.morrow.glorymod.form.FormRules.params().dualSpeedBonus()));
        if (bonus <= 0.0) {
            return stats;
        }
        java.util.LinkedHashMap<String, Double> attrs = new java.util.LinkedHashMap<>(stats.attributes());
        attrs.put("attackSpeed", attrs.getOrDefault("attackSpeed", 0.0) + bonus);
        return new WeaponStats(Map.copyOf(attrs), stats.abilities(), stats.weaponType(), stats.quality());
    }

    /**
     * 服务端每 tick 对主手成品调用：按「当前形态 dual + 副手为空 + 未损坏」刷新 {@code WEAPON_DUAL_ACTIVE}；
     * 状态变化时用带上/去掉攻速加成的属性重刷属性修饰符组件（不修改 {@code WEAPON_STATS} 本体）。
     */
    public static void refreshActiveState(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.isEmpty() || !(stack.getItem() instanceof ModularWeaponItem)
                || player.level().isClientSide) {
            return;
        }
        boolean active = isActive(player, stack) && !com.morrow.glorymod.craft.Care.broken(stack);
        boolean old = activeFlag(stack);
        if (active == old) {
            return;
        }
        if (active) {
            stack.set(ModDataComponents.WEAPON_DUAL_ACTIVE.get(), Boolean.TRUE);
        } else {
            stack.remove(ModDataComponents.WEAPON_DUAL_ACTIVE.get());
        }
        WeaponStats stats = stack.get(ModDataComponents.WEAPON_STATS.get());
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        if (stats != null && progress != null) {
            // applyAll 内部按 WEAPON_DUAL_ACTIVE 自动加/去攻速加成，这里传入原始 stats
            com.morrow.glorymod.weapon.WeaponToolComponents.applyAll(stack, stats, progress.parts());
            player.getInventory().setChanged();
            player.inventoryMenu.sendAllDataToRemote();
        }
    }
}
