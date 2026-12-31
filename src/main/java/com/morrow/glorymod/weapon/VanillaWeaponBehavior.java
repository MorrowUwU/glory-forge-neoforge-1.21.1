package com.morrow.glorymod.weapon;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.registry.ModDataComponents;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

/**
 * 原版武器/工具行为分派器：把 {@link ModularWeaponItem} 的当前形态武器类型映射到对应原版机制。
 *
 * <p>斧/铲/锄/剪刀/重锤的部分逻辑直接委托给无状态原版 Item 单例方法；已用字节码逐一确认这些原版方法
 * 只读取传入的 {@code ItemStack} 组件与 {@code canPerformAction} 能力（不强转 stack.getItem() 为原类别），
 * 因此可以安全复用剥离树皮/刮铜/除蜡、铲草径、锄耕地、剪毛、重锤下落冲击增伤与 AoE 击退等完整原版行为。</p>
 */
public final class VanillaWeaponBehavior {

    // 注意：1.21.1 注册表冻结后禁止 new Item 实例（Item 构造器会 createIntrusiveHolder 抛 IllegalStateException），
    // 因此直接复用已注册的原版物品单例实例方法；它们只读取传入 stack 的组件与 canPerformAction，不强转 getItem()。
    private static final ShearsItem SHEARS = (ShearsItem) Items.SHEARS;
    private static final HoeItem HOE = (HoeItem) Items.IRON_HOE;
    private static final ShovelItem SHOVEL = (ShovelItem) Items.IRON_SHOVEL;
    private static final AxeItem AXE = (AxeItem) Items.IRON_AXE;
    private static final MaceItem MACE = (MaceItem) Items.MACE;

    public static final int MAX_BOW_DRAW_TICKS = 20;
    private static final int LONG_USE_DURATION = 72000;
    private static final int TRIDENT_THROW_THRESHOLD = 10;

    private VanillaWeaponBehavior() {
    }

    /** 当前形态对应的武器类型 id（优先取 WEAPON_FORMS 当前形态，其次 WEAPON_STATS.weaponType）。 */
    public static ResourceLocation currentTypeId(ItemStack stack) {
        WeaponForms forms = stack.get(ModDataComponents.WEAPON_FORMS.get());
        if (forms != null && forms.currentForm() != null && forms.currentForm().weaponType() != null) {
            return forms.currentForm().weaponType();
        }
        WeaponStats stats = stack.get(ModDataComponents.WEAPON_STATS.get());
        if (stats != null && stats.weaponType() != null) {
            return stats.weaponType();
        }
        return ResourceLocation.withDefaultNamespace("sword");
    }

    private static WeaponTypeDef typeDefOf(ItemStack stack) {
        return GloryData.weaponType(currentTypeId(stack));
    }

    /** 当前形态对应的原版行为键（优先读 WEAPON_MINING 组件，回退类型 mechanics.behavior 或类型文件名）。 */
    public static String behaviorOf(ItemStack stack) {
        MiningProfile mp = stack.get(ModDataComponents.WEAPON_MINING.get());
        if (mp != null && mp.behavior() != null && !mp.behavior().isBlank()) {
            return mp.behavior();
        }
        WeaponTypeDef def = typeDefOf(stack);
        if (def != null && def.mechanics() != null && !def.mechanics().behavior().isBlank()) {
            return def.mechanics().behavior();
        }
        return currentTypeId(stack).getPath();
    }

    private static UseAnim parseUseAnim(String name) {
        return switch (name.trim().toLowerCase(Locale.ROOT)) {
            case "bow" -> UseAnim.BOW;
            case "crossbow" -> UseAnim.CROSSBOW;
            case "spear", "trident" -> UseAnim.SPEAR;
            case "block" -> UseAnim.BLOCK;
            case "eat" -> UseAnim.EAT;
            case "drink" -> UseAnim.DRINK;
            case "spyglass" -> UseAnim.SPYGLASS;
            case "brush" -> UseAnim.BRUSH;
            case "none" -> UseAnim.NONE;
            default -> null;
        };
    }

    public static UseAnim getUseAnimation(ItemStack stack, UseAnim fallback) {
        WeaponTypeDef def = typeDefOf(stack);
        if (def != null && def.mechanics() != null) {
            UseAnim custom = parseUseAnim(def.mechanics().useAnim());
            if (custom != null) {
                return custom;
            }
        }
        return switch (behaviorOf(stack)) {
            case "bow" -> UseAnim.BOW;
            case "crossbow" -> CrossbowItem.isCharged(stack) ? UseAnim.NONE : UseAnim.CROSSBOW;
            case "trident" -> UseAnim.SPEAR;
            default -> fallback;
        };
    }

    public static int getUseDuration(ItemStack stack, LivingEntity entity, int fallback) {
        return switch (behaviorOf(stack)) {
            case "bow", "trident" -> LONG_USE_DURATION;
            case "crossbow" -> CrossbowItem.getChargeDuration(stack, entity) + 3;
            default -> fallback;
        };
    }

    public static InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        return switch (behaviorOf(stack)) {
            case "bow" -> useBow(level, player, hand, stack);
            case "crossbow" -> useCrossbow(level, player, hand, stack);
            case "trident" -> useTrident(level, player, hand, stack);
            default -> null;
        };
    }

    private static InteractionResultHolder<ItemStack> useBow(Level level, Player player, InteractionHand hand, ItemStack stack) {
        if (isTooDamagedToUse(stack)) {
            return InteractionResultHolder.fail(stack);
        }
        ItemStack ammo = findArrow(player);
        boolean hasAmmo = !ammo.isEmpty() || player.hasInfiniteMaterials();
        if (!hasAmmo) {
            showHint(player, "缺少箭矢（在背包或副手放入箭矢后可拉弓射箭）");
            return InteractionResultHolder.fail(stack);
        }
        InteractionResultHolder<ItemStack> hook = EventHooks.onArrowNock(stack, level, player, hand, !ammo.isEmpty());
        if (hook != null) {
            return hook;
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    private static InteractionResultHolder<ItemStack> useCrossbow(Level level, Player player, InteractionHand hand, ItemStack stack) {
        if (isTooDamagedToUse(stack)) {
            return InteractionResultHolder.fail(stack);
        }
        if (CrossbowItem.isCharged(stack)) {
            if (level instanceof ServerLevel serverLevel) {
                shootCrossbow(serverLevel, player, hand, stack);
            }
            return InteractionResultHolder.consume(stack);
        }
        ItemStack ammo = findCrossbowAmmo(player);
        if (ammo.isEmpty() && !player.hasInfiniteMaterials()) {
            showHint(player, "缺少弹药（需要箭矢或烟花火箭装填弩）");
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    private static InteractionResultHolder<ItemStack> useTrident(Level level, Player player, InteractionHand hand, ItemStack stack) {
        if (isTooDamagedToUse(stack)) {
            return InteractionResultHolder.fail(stack);
        }
        float riptide = EnchantmentHelper.getTridentSpinAttackStrength(stack, player);
        if (riptide > 0f && !player.isInWaterOrRain()) {
            showHint(player, "附魔激流需要在水中或雨中才能释放");
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    public static void releaseUsing(ItemStack stack, Level level, LivingEntity living, int timeLeft) {
        switch (behaviorOf(stack)) {
            case "bow" -> releaseBow(stack, level, living, timeLeft);
            case "crossbow" -> releaseCrossbow(stack, level, living, timeLeft);
            case "trident" -> releaseTrident(stack, level, living, timeLeft);
            default -> {
            }
        }
    }

    private static void releaseBow(ItemStack stack, Level level, LivingEntity living, int timeLeft) {
        if (!(living instanceof Player player)) {
            return;
        }
        ItemStack ammo = findArrow(player);
        boolean hasAmmo = !ammo.isEmpty() || player.hasInfiniteMaterials();
        int charge = getUseDuration(stack, living, LONG_USE_DURATION) - timeLeft;
        charge = EventHooks.onArrowLoose(stack, level, player, charge, hasAmmo);
        if (charge < 0) {
            return;
        }
        float power = BowItem.getPowerForTime(charge);
        if (power < 0.1f || !hasAmmo) {
            return;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }

        ItemStack arrowStack = ammo.isEmpty() ? new ItemStack(Items.ARROW) : ammo.copyWithCount(1);
        boolean infinite = player.hasInfiniteMaterials()
                || (ammo.getItem() instanceof ArrowItem ai && ai.isInfinite(ammo, stack, player));
        AbstractArrow arrow;
        if (ammo.getItem() instanceof ArrowItem arrowItem) {
            arrow = arrowItem.createArrow(level, arrowStack, player, stack);
        } else {
            arrow = new Arrow(level, player, arrowStack, stack);
        }
        // 保留原版箭矢基础伤害下限，武器面板攻击高时按比例增强箭矢伤害
        WeaponStats stats = stack.get(ModDataComponents.WEAPON_STATS.get());
        double attack = stats != null ? stats.attribute("attack", 3.0) : 3.0;
        arrow.setBaseDamage(Math.max(arrow.getBaseDamage(), attack * 0.8));
        fireArrowEntity(serverLevel, player, arrow, infinite, power);
        if (!player.hasInfiniteMaterials() && !infinite) {
            ammo.shrink(1);
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS,
                1.0f, 1.0f / (player.getRandom().nextFloat() * 0.4f + 1.2f) + power * 0.5f);
        EquipmentSlot slot = handSlot(player.getUsedItemHand());
        com.morrow.glorymod.polish.PolishCharge.onDurabilityLost(stack, 1, player);
        stack.hurtAndBreak(1, player, slot);
        player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
    }

    private static void fireArrowEntity(ServerLevel level, Player player, AbstractArrow arrow,
                                        boolean infinite, float power) {
        arrow.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0f, power * 3.0f, 1.0f);
        if (power == 1.0f) {
            arrow.setCritArrow(true);
        }
        if (infinite || player.hasInfiniteMaterials()) {
            arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        } else {
            arrow.pickup = AbstractArrow.Pickup.ALLOWED;
        }
        level.addFreshEntity(arrow);
    }

    private static void releaseCrossbow(ItemStack stack, Level level, LivingEntity living, int timeLeft) {
        if (!(living instanceof Player player)) {
            return;
        }
        if (!CrossbowItem.isCharged(stack)) {
            int elapsed = getUseDuration(stack, living, 28) - timeLeft;
            int chargeDur = CrossbowItem.getChargeDuration(stack, living);
            // 提前松手或满蓄松手：达到装填进度即可装填（装填与发射分两次右键，与原版一致）
            if (elapsed >= chargeDur) {
                tryLoadCrossbow(stack, level, player);
            }
        }
        // 使用状态由 LivingEntity.releaseUsingItem 在本回调返回后统一 stopUsingItem
    }

    public static void onUseTick(Level level, LivingEntity living, ItemStack stack, int remainingTicks) {
        if (!"crossbow".equals(behaviorOf(stack)) || CrossbowItem.isCharged(stack)) {
            return;
        }
        int chargeDur = CrossbowItem.getChargeDuration(stack, living);
        int elapsed = getUseDuration(stack, living, chargeDur + 3) - remainingTicks;
        if (level.isClientSide) {
            return;
        }
        float progress = chargeDur > 0 ? (float) elapsed / (float) chargeDur : 1.0f;
        if (progress >= 0.2f && progress < 0.25f) {
            playSound(level, living, SoundEvents.CROSSBOW_LOADING_START.value(), 0.6f, 1.0f);
        } else if (progress >= 0.5f && progress < 0.55f) {
            playSound(level, living, SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), 0.6f, 1.0f);
        }
        if (elapsed >= chargeDur) {
            // 蓄满自动完成装填并结束本次蓄力，玩家再次右键即可发射（装填完成音由 tryLoadCrossbow 播放）
            if (tryLoadCrossbow(stack, level, living)) {
                living.stopUsingItem();
            } else {
                living.stopUsingItem();
            }
        }
    }

    private static boolean tryLoadCrossbow(ItemStack stack, Level level, LivingEntity living) {
        if (CrossbowItem.isCharged(stack)) {
            return true;
        }
        if (!(living instanceof Player player)) {
            return false;
        }
        ItemStack loaded;
        if (player.hasInfiniteMaterials()) {
            loaded = new ItemStack(Items.ARROW);
        } else {
            ItemStack realAmmo = findCrossbowAmmo(player);
            if (realAmmo.isEmpty()) {
                showHint(player, "装填失败：缺少箭矢或烟花火箭");
                return false;
            }
            loaded = realAmmo.copyWithCount(1);
            realAmmo.shrink(1);
        }
        stack.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(List.of(loaded)));
        playSound(level, living, SoundEvents.CROSSBOW_LOADING_END.value(), 1.0f, 1.05f);
        return true;
    }

    private static void playSound(Level level, LivingEntity living, SoundEvent sound, float vol, float pitch) {
        level.playSound(null, living.getX(), living.getY(), living.getZ(), sound, SoundSource.PLAYERS, vol, pitch);
    }

    private static void shootCrossbow(ServerLevel level, Player player, InteractionHand hand, ItemStack stack) {
        ChargedProjectiles charged = stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
        List<ItemStack> items = charged.getItems();
        if (items.isEmpty()) {
            return;
        }
        EquipmentSlot slot = hand == InteractionHand.OFF_HAND ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
        boolean firework = false;
        for (ItemStack proj : items) {
            if (proj.getItem() == Items.FIREWORK_ROCKET || proj.getItem() instanceof FireworkRocketItem) {
                firework = true;
                FireworkRocketEntity rocket = new FireworkRocketEntity(level, proj.copyWithCount(1), player);
                rocket.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0f, 1.6f, 1.0f);
                level.addFreshEntity(rocket);
            } else {
                ItemStack arrowCopy = proj.isEmpty() ? new ItemStack(Items.ARROW) : proj.copyWithCount(1);
                AbstractArrow arrow = arrowCopy.getItem() instanceof ArrowItem arrowItem
                        ? arrowItem.createArrow(level, arrowCopy, player, stack)
                        : new Arrow(level, player, arrowCopy, stack);
                WeaponStats stats = stack.get(ModDataComponents.WEAPON_STATS.get());
                double attack = stats != null ? stats.attribute("attack", 3.0) : 3.0;
                arrow.setBaseDamage(Math.max(arrow.getBaseDamage(), attack * 0.85));
                arrow.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0f, 3.15f, 1.0f);
                arrow.pickup = player.hasInfiniteMaterials() ? AbstractArrow.Pickup.CREATIVE_ONLY : AbstractArrow.Pickup.ALLOWED;
                level.addFreshEntity(arrow);
            }
        }
        stack.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
        com.morrow.glorymod.polish.PolishCharge.onDurabilityLost(stack, 1, player);
        stack.hurtAndBreak(1, player, slot);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_SHOOT,
                SoundSource.PLAYERS, 1.0f, 1.0f / (player.getRandom().nextFloat() * 0.5f + 1.5f)
                        * (firework ? 0.8f : 1.0f));
        player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
        player.swing(hand, true);
    }

    private static void releaseTrident(ItemStack stack, Level level, LivingEntity living, int timeLeft) {
        if (!(living instanceof Player player)) {
            return;
        }
        int elapsed = getUseDuration(stack, living, LONG_USE_DURATION) - timeLeft;
        if (elapsed < TRIDENT_THROW_THRESHOLD || isTooDamagedToUse(stack)) {
            return;
        }
        float riptide = EnchantmentHelper.getTridentSpinAttackStrength(stack, player);
        if (riptide > 0f && !player.isInWaterOrRain()) {
            return;
        }
        EquipmentSlot slot = handSlot(player.getUsedItemHand());

        if (riptide > 0f) {
            if (level instanceof ServerLevel serverLevel) {
                Vec3 look = player.getLookAngle();
                double len = look.length();
                if (len > 1e-4) {
                    double f = riptide * 1.1 / len;
                    player.push(look.x * f, look.y * f * 0.7 + 0.25, look.z * f);
                }
                WeaponStats stats = stack.get(ModDataComponents.WEAPON_STATS.get());
                float attack = (float) (stats != null ? stats.attribute("attack", 8.0) : 8.0);
                player.startAutoSpinAttack(20, attack, stack);
                com.morrow.glorymod.polish.PolishCharge.onDurabilityLost(stack, 1, player);
        stack.hurtAndBreak(1, player, slot);
                serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.TRIDENT_RIPTIDE_1.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
            }
            player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
            return;
        }

        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        // 先在原物品扣 1 耐久，再把副本交给投掷实体：捡回时保留打磨/宝石/铭文/耐久损耗/附魔等全部组件
        com.morrow.glorymod.polish.PolishCharge.onDurabilityLost(stack, 1, player);
        stack.hurtAndBreak(1, player, slot);
        ItemStack forEntity = stack.copyWithCount(1);
        ThrownTrident trident = new ThrownTrident(level, player, forEntity);
        trident.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0f, 2.5f, 1.0f);
        trident.pickup = player.hasInfiniteMaterials() ? AbstractArrow.Pickup.CREATIVE_ONLY : AbstractArrow.Pickup.ALLOWED;
        serverLevel.addFreshEntity(trident);
        serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_THROW.value(),
                SoundSource.PLAYERS, 1.0f, 1.0f);

        if (!player.hasInfiniteMaterials()) {
            player.setItemInHand(player.getUsedItemHand(), ItemStack.EMPTY);
        }
        player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
    }

    // ------------------------------------------------------------------ 工具与战斗行为

    public static InteractionResult useOn(UseOnContext ctx) {
        return switch (behaviorOf(ctx.getItemInHand())) {
            case "axe" -> AXE.useOn(ctx);
            case "shovel" -> SHOVEL.useOn(ctx);
            case "hoe" -> HOE.useOn(ctx);
            case "shears" -> SHEARS.useOn(ctx);
            default -> null;
        };
    }

    public static InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if ("shears".equals(behaviorOf(stack))) {
            return SHEARS.interactLivingEntity(stack, player, target, hand);
        }
        return null;
    }

    public static boolean mineBlock(ItemStack stack, Level level, BlockState state,
                                    net.minecraft.core.BlockPos pos, LivingEntity entity) {
        if ("shears".equals(behaviorOf(stack))) {
            // ShearsItem.mineBlock 自处理扣 1 耐久与树叶/蜘蛛网判定（fire 除外）
            SHEARS.mineBlock(stack, level, state, pos, entity);
            return true;
        }
        return false; // 其余走 super.mineBlock：自动按 TOOL.damagePerBlock 扣耐久
    }

    public static boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if ("mace".equals(behaviorOf(stack))) {
            // MaceItem.hurtEnemy 恒返回 true，内部负责重锤冲击 AoE 击退与重击音效/免摔伤标记
            return MACE.hurtEnemy(stack, target, attacker);
        }
        return true; // 非重锤返回 true 以允许 Player.attack 继续调用 postHurtEnemy 扣耐久
    }

    public static void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if ("mace".equals(behaviorOf(stack))) {
            MACE.postHurtEnemy(stack, target, attacker); // 扣 1 耐久 + 重击成功重置 fallDistance
            return;
        }
        String b = behaviorOf(stack);
        int cost = switch (b) {
            case "pickaxe", "shovel", "hoe" -> 2; // 原版 DiggerItem 攻击扣 2 耐久
            default -> 1;
        };
        EquipmentSlot slot = attacker instanceof Player p && p.getOffhandItem() == stack
                ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
        com.morrow.glorymod.polish.PolishCharge.onDurabilityLost(stack, cost, attacker);
        stack.hurtAndBreak(cost, attacker, slot);
    }

    public static float getAttackDamageBonus(ItemStack stack, net.minecraft.world.entity.Entity target,
                                             float baseDamage, DamageSource source) {
        if ("mace".equals(behaviorOf(stack))) {
            return MACE.getAttackDamageBonus(target, baseDamage, source); // 原版重锤下落高度增伤曲线
        }
        return 0f;
    }

    public static boolean canAttackBlock(String behavior) {
        // 原版重锤与三叉戟左键不会误伤方块
        return !("mace".equals(behavior) || "trident".equals(behavior));
    }

    /** 挖掘等级/范围工具提示与武器说明（tooltip 用）。 */
    public static String behaviorHint(String behavior) {
        return switch (behavior) {
            case "bow" -> "按住右键拉弓蓄力，松开发射箭矢（支持药水箭/光灵箭）";
            case "crossbow" -> "右键蓄力装填箭矢/烟花火箭，装填后再次右键发射";
            case "trident" -> "右键蓄力投掷三叉戟（可捡回保留打磨/宝石/铭文）；激流附魔需在水中或雨中";
            case "mace" -> "下落过程中攻击触发重锤重击增伤与范围击退（左键不误挖方块）";
            case "pickaxe" -> "挖掘镐类方块；范围随主导材质变化（铁 3×3，钻石/下界合金 5×5）";
            case "shovel" -> "右键铲草径/灭营火；挖掘铲类方块并支持材质范围连锁";
            case "hoe" -> "右键锄地/采集叶类；挖掘锄类方块并支持材质范围连锁";
            case "shears" -> "右键剪羊毛/修剪方块；剪叶/羊毛等并支持材质范围连锁";
            case "axe" -> "砍伐原木连锁砍树，右键剥离树皮/刮铜/除蜡";
            default -> "";
        };
    }

    // ------------------------------------------------------------------ 工具方法

    private static EquipmentSlot handSlot(InteractionHand hand) {
        return hand == InteractionHand.OFF_HAND ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
    }

    private static boolean isTooDamagedToUse(ItemStack stack) {
        return stack.isDamageableItem() && stack.getMaxDamage() > 0
                && stack.getDamageValue() >= stack.getMaxDamage() - 1;
    }

    private static void showHint(Player player, String msg) {
        if (!player.level().isClientSide) {
            player.displayClientMessage(Component.literal(msg), true);
        }
    }

    /** 查找箭矢（副手优先，再主背包全部槽位），支持所有 ArrowItem（普通/药水/光灵箭）。 */
    private static ItemStack findArrow(Player player) {
        ItemStack off = player.getOffhandItem();
        if (isAmmo(off, false)) {
            return off;
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (isAmmo(s, false)) {
                return s;
            }
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack findCrossbowAmmo(Player player) {
        ItemStack off = player.getOffhandItem();
        if (isAmmo(off, true)) {
            return off;
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (isAmmo(s, true)) {
                return s;
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean isAmmo(ItemStack s, boolean includeFirework) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        if (s.getItem() instanceof ArrowItem) {
            return true;
        }
        return includeFirework && (s.getItem() == Items.FIREWORK_ROCKET || s.getItem() instanceof FireworkRocketItem);
    }
}
