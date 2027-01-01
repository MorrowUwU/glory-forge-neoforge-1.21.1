package com.morrow.glorymod.weapon;

import com.morrow.glorymod.client.render.WeaponBlueprintRenderer;
import com.morrow.glorymod.material.MaterialMining;
import com.morrow.glorymod.registry.ModDataComponents;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbility;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.client.GeoRenderProvider;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.renderer.GeoItemRenderer;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 银武成品（不继承 SwordItem/AxeItem，通过能力、Tool/AttributeModifiers 组件与行为分派获得原版武器/工具功能）。
 *
 * <p>工具行为通过 NeoForge 1.21.1 的 {@link ItemAbility} 与原版 {@code DataComponents.TOOL} 驱动：
 * abilities 决定剥离树皮/铲草径/锄地/剪毛等操作权限；TOOL 规则与挖掘等级直接决定挖掘速度和掉落等级判定；
 * 弓/弩/三叉戟/重锤原版行为由 {@link VanillaWeaponBehavior} 分派；镐/铲/锄/剪范围连锁由 {@code AreaMiner} 执行；
 * 第一人称/第三人称蓄力手臂与手部变换由客户端注册的 {@code WeaponClientExtensions} 提供。</p>
 */
public class ModularWeaponItem extends Item implements GeoItem {
    @Override public boolean isEnchantable(ItemStack stack){return false;}
    @Override public boolean isBookEnchantable(ItemStack stack,ItemStack book){return false;}
    @Override public boolean isRepairable(ItemStack stack){return false;}
    @Override public <T extends LivingEntity> int damageItem(ItemStack s,int n,T user,java.util.function.Consumer<Item> broken){
        int applied=Math.min(Math.max(0,n),Math.max(0,s.getMaxDamage()-s.getDamageValue()-com.morrow.glorymod.craft.Rules.get().durabilityLock));
        // 打磨度统一在真实耐久损失入口累计：近战/重锤/弓弩三叉戟/挖掘/连锁/砍树等所有 hurtAndBreak 都会经过这里
        if(applied>0&&!(user instanceof Player p&&p.isCreative()))com.morrow.glorymod.polish.PolishCharge.onDurabilityLost(s,applied,user);
        return applied;
    }
    @Override public void setDamage(ItemStack stack,int damage){
        int limit=Math.max(0,stack.getMaxDamage()-com.morrow.glorymod.craft.Rules.get().durabilityLock);
        int safe=Math.clamp(damage,0,limit);
        if(stack.getDamageValue()!=safe){stack.set(DataComponents.DAMAGE,safe);com.morrow.glorymod.craft.Care.refresh(stack);}
    }
    private static boolean broken(ItemStack s){return com.morrow.glorymod.craft.Care.broken(s);}

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    public ModularWeaponItem(Properties properties) {
        super(properties);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "form", 0, state -> PlayState.STOP)
                .triggerableAnim("switch", RawAnimation.begin().thenPlay("switch")));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    @Override
    public void createGeoRenderer(Consumer<GeoRenderProvider> consumer) {
        consumer.accept(new GeoRenderProvider() {
            private GeoItemRenderer<ModularWeaponItem> renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getGeoItemRenderer() {
                if (renderer == null) {
                    renderer = new WeaponBlueprintRenderer();
                }
                return renderer;
            }
        });
    }

    // ------------------------------------------------------------------ 原版武器/工具钩子

    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility itemAbility) {
        WeaponStats stats = stack.get(ModDataComponents.WEAPON_STATS.get());
        return !broken(stack) && stats != null && stats.abilities().contains(itemAbility.name());
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return VanillaWeaponBehavior.getUseAnimation(stack, super.getUseAnimation(stack));
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return VanillaWeaponBehavior.getUseDuration(stack, entity, super.getUseDuration(stack, entity));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if(broken(player.getItemInHand(hand)))return InteractionResultHolder.fail(player.getItemInHand(hand));
        InteractionResultHolder<ItemStack> result = VanillaWeaponBehavior.use(level, player, hand);
        return result != null ? result : super.use(level, player, hand);
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity livingEntity, int timeLeft) {
        String b = VanillaWeaponBehavior.behaviorOf(stack);
        if ("bow".equals(b) || "crossbow".equals(b) || "trident".equals(b)) {
            VanillaWeaponBehavior.releaseUsing(stack, level, livingEntity, timeLeft);
            return;
        }
        super.releaseUsing(stack, level, livingEntity, timeLeft);
    }

    @Override
    public void onUseTick(Level level, LivingEntity livingEntity, ItemStack stack, int remainingTicks) {
        VanillaWeaponBehavior.onUseTick(level, livingEntity, stack, remainingTicks);
        super.onUseTick(level, livingEntity, stack, remainingTicks);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if(broken(context.getItemInHand()))return InteractionResult.PASS;
        InteractionResult result = VanillaWeaponBehavior.useOn(context);
        return result != null ? result : super.useOn(context);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if(broken(stack))return InteractionResult.PASS;
        InteractionResult result = VanillaWeaponBehavior.interactLivingEntity(stack, player, target, hand);
        return result != null ? result : super.interactLivingEntity(stack, player, target, hand);
    }

    @Override
    public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos pos, LivingEntity miningEntity) {
        if (VanillaWeaponBehavior.mineBlock(stack, level, state, pos, miningEntity)) {
            return true;
        }
        return super.mineBlock(stack, level, state, pos, miningEntity);
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        return VanillaWeaponBehavior.hurtEnemy(stack, target, attacker);
    }

    @Override
    public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        com.morrow.glorymod.polish.PolishCharge.onAttack(stack, attacker);
        VanillaWeaponBehavior.postHurtEnemy(stack, target, attacker);
        // docs/60 M5：双持生效时主手命中后追加一次副手打击（同伤害源同攻击者、不触发击退/横扫、不连锁）
        if (!broken(stack)) {
            DualWield.onMainHandHit(stack, target, attacker);
        }
        // docs/67：打刀命中时播攻击动作（入鞘则自动拔刀）
        SheathService.onWeaponHit(attacker, stack);
    }

    @Override
    public float getAttackDamageBonus(Entity target, float damage, DamageSource damageSource) {
        if (damageSource.getEntity() instanceof LivingEntity attacker) {
            ItemStack held = attacker.getMainHandItem();
            if (held.getItem() == this) {
                return VanillaWeaponBehavior.getAttackDamageBonus(held, target, damage, damageSource);
            }
            ItemStack off = attacker.getOffhandItem();
            if (off.getItem() == this) {
                return VanillaWeaponBehavior.getAttackDamageBonus(off, target, damage, damageSource);
            }
        }
        return 0f;
    }

    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        ItemStack held = player.getMainHandItem().getItem() == this ? player.getMainHandItem() : player.getOffhandItem();
        String behavior = held.getItem() == this ? VanillaWeaponBehavior.behaviorOf(held) : "sword";
        return !broken(held) && VanillaWeaponBehavior.canAttackBlock(behavior);
    }

    @Override
    public int getEnchantmentValue() {
        return 0;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        super.inventoryTick(stack, level, entity, slotId, isSelected);
        // docs/60 M5：双持生效态（当前形态 dual + 副手为空）动态刷新攻速加成
        if (!level.isClientSide && isSelected && entity instanceof Player dualPlayer
                && dualPlayer.getMainHandItem() == stack) {
            DualWield.refreshActiveState(dualPlayer, stack);
        }
        // docs/67：打刀离手（切换快捷栏/进背包）自动收刀，避免背包/腰间出现“出鞘”状态
        if (!level.isClientSide && SheathState.requiresSheath(stack) && SheathState.isDrawn(stack)) {
            boolean mainHand = entity instanceof Player holder && holder.getMainHandItem() == stack;
            if (!mainHand) {
                SheathState.setDrawn(stack, false);
            }
        }
        // 兼容旧版成品武器：首次持有时补齐 TOOL / ATTRIBUTE_MODIFIERS / WEAPON_MINING 组件
        if (!level.isClientSide && (stack.get(DataComponents.TOOL) == null
                || stack.get(ModDataComponents.WEAPON_MINING.get()) == null
                || stack.get(DataComponents.ATTRIBUTE_MODIFIERS) == null)) {
            AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
            List<com.morrow.glorymod.part.PartState> parts = progress != null ? progress.parts() : List.of();
            WeaponStats stats = stack.get(ModDataComponents.WEAPON_STATS.get());
            if (stats != null) {
                WeaponToolComponents.applyAll(stack, stats, parts);
            }
        }
    }

    // ------------------------------------------------------------------ 物品栏提示

    private static String attrLabel(String name) {
        return switch (name) {
            case "attack" -> "攻击";
            case "durability" -> "耐久";
            case "attackSpeed" -> "攻速";
            case "weight" -> "重量";
            case "reach" -> "攻击距离";
            default -> name;
        };
    }

    private static String fmt2(double v) {
        String s = String.format(java.util.Locale.ROOT, "%.2f", v);
        while (s.contains(".") && s.endsWith("0")) {
            s = s.substring(0, s.length() - 1);
        }
        if (s.endsWith(".")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        WeaponStats stats = stack.get(ModDataComponents.WEAPON_STATS.get());
        if (stats == null) {
            return;
        }
        tooltipComponents.add(Component.translatable("tooltip.glory_forge.weapon_type", stats.weaponType().toString())
                .withStyle(ChatFormatting.GOLD));
        // docs/67：打刀（刃鞘武器）显示拔刀状态与按键提示
        if (SheathState.requiresSheath(stack)) {
            tooltipComponents.add(Component.literal(SheathState.isDrawn(stack)
                            ? "状态：出鞘（左键攻击 · R 收刀）" : "状态：入鞘（左键攻击自动拔刀 · R 拔刀）")
                    .withStyle(ChatFormatting.GOLD));
        }
        WeaponForms forms = stack.get(ModDataComponents.WEAPON_FORMS.get());
        if (forms != null && forms.currentForm() != null) {
            var formType = forms.currentForm().weaponType();
            String typeKey = "weapon_type." + formType.getNamespace() + "." + formType.getPath();
            boolean dual = forms.currentForm().dual().isPresent();
            tooltipComponents.add(Component.translatable("tooltip.glory_forge.current_form",
                            Component.translatableWithFallback(typeKey, formType.getPath())
                                    .getString() + (dual ? " · 双持（副手空时生效）" : ""))
                    .withStyle(ChatFormatting.AQUA));
        }
        MiningProfile mp = stack.get(ModDataComponents.WEAPON_MINING.get());
        if (mp != null) {
            String behavior = mp.behavior();
            if ("pickaxe".equals(behavior) || "axe".equals(behavior) || "shovel".equals(behavior)
                    || "hoe".equals(behavior) || "shears".equals(behavior)) {
                WeaponForms wf = stack.get(ModDataComponents.WEAPON_FORMS.get());
                boolean nonPrimary = wf != null && !com.morrow.glorymod.form.FormRules.isPrimaryIndex(wf.currentIndex());
                String rangeText = mp.chainMine() && mp.range() > 1
                        ? (mp.range() + "×" + mp.range() + " 连锁（潜行单挖）")
                        : (nonPrimary ? "单格挖掘（非主形态不连锁）" : "单格挖掘");
                tooltipComponents.add(Component.literal("挖掘等级：" + MaterialMining.levelLabel(mp.level())
                                + " ｜ 范围：" + rangeText).withStyle(ChatFormatting.YELLOW));
            }
            String hint = VanillaWeaponBehavior.behaviorHint(behavior);
            if (!hint.isEmpty()) {
                tooltipComponents.add(Component.literal(hint).withStyle(ChatFormatting.DARK_AQUA));
            }
        }
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        if (progress != null && progress.blueprintId().isPresent()) {
            String originName = stack.get(ModDataComponents.WEAPON_BLUEPRINT_NAME.get());
            String origin = originName == null || originName.isBlank()
                    ? progress.blueprintId().get().toString() : originName;
            tooltipComponents.add(Component.translatable("tooltip.glory_forge.blueprint_origin", origin)
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        // docs/60 M2：剑胚（工艺系数）
        var base = stack.get(ModDataComponents.WEAPON_BASE.get());
        if (base != null) {
            double baseEff = com.morrow.glorymod.blueprint.WeaponBaseRules.efficiencyOf(base);
            tooltipComponents.add(Component.literal("剑胚：" + (base.name() == null || base.name().isBlank() ? base.id() : base.name())
                    + "（工艺 +" + Math.round((baseEff - 1.0) * 100) + "%）").withStyle(ChatFormatting.GOLD));
        }
        // 仅按已有数值显示档位，不写回属性，不引入额外随机判定。
        float quality = stats.quality();
        String grade = quality >= 1f ? "perfect" : quality >= .9f ? "excellent" : quality >= .8f ? "fine" : "normal";
        ChatFormatting gradeColor = quality >= 1f ? ChatFormatting.GOLD : quality >= .9f ? ChatFormatting.AQUA
                : quality >= .8f ? ChatFormatting.GREEN : ChatFormatting.GRAY;
        tooltipComponents.add(Component.translatable("tooltip.glory_forge.quality",
                Component.translatable("bench.glory_forge.grade." + grade).withStyle(gradeColor)
                        .append(String.format(java.util.Locale.ROOT, " (%.2f)", quality))).withStyle(ChatFormatting.GRAY));
        {
            float charge = com.morrow.glorymod.polish.PolishCharge.get(stack);
            boolean anyPolished = progress != null && progress.parts().stream().anyMatch(com.morrow.glorymod.part.PartState::polished);
            if (charge > 0f || anyPolished) {
                tooltipComponents.add(Component.literal("打磨度 " + Math.round(charge * 100f)
                        + "%（造成伤害或消耗耐久积累，满 100% 可打磨提升）").withStyle(ChatFormatting.AQUA));
            }
        }
        if (progress != null) {
            java.util.List<String> gems = new java.util.ArrayList<>();
            for (var part : progress.parts()) {
                for (var g : part.gems()) {
                    gems.add(g.label());
                }
            }
            if (!gems.isEmpty()) {
                tooltipComponents.add(Component.translatable("tooltip.glory_forge.gems", String.join("、", gems))
                        .withStyle(ChatFormatting.AQUA));
            }
        }
        String inscription = stack.get(ModDataComponents.WEAPON_INSCRIPTION.get());
        if (inscription != null && !inscription.isBlank()) {
            tooltipComponents.add(Component.translatable("tooltip.glory_forge.inscription", inscription)
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
        }
        com.morrow.glorymod.material.StatFormulas.Params sp = com.morrow.glorymod.material.StatFormulas.params();
        if(broken(stack))tooltipComponents.add(Component.literal("武器已损坏").withStyle(ChatFormatting.RED));
        if(progress!=null){
            int goldExtra=com.morrow.glorymod.part.RuneTuning.extraRuneLevels(progress.parts());
            for(var p:progress.parts()){
                var f=p.finish();
                StringBuilder runeLine=new StringBuilder();
                for(int rs=0;rs<2;rs++){
                    if(!f.hasRune(rs))continue;
                    String rname=f.runeAt(rs);int eff=f.levelAt(rs)+goldExtra;
                    if(runeLine.length()>0)runeLine.append(" / ");
                    runeLine.append(rname.isBlank()?"铭文":rname).append(" ").append(eff).append("级");
                }
                tooltipComponents.add(Component.literal(p.partId()+" · 完整度 "+Math.round(100*f.integrity())+"%"+(runeLine.length()==0?"":" · "+runeLine)).withStyle(ChatFormatting.AQUA));
            }
            if(goldExtra>0)tooltipComponents.add(Component.literal("金纹增幅：铭文额外 +"+goldExtra+" 级（可超过原版附魔上限）").withStyle(ChatFormatting.GOLD));
        }
        com.morrow.glorymod.craft.Care.scaled(stack, DualWield.effectiveStats(stack, stats)).attributes().forEach((name, value) -> {
            if ("attackSpeed".equals(name)) {
                double finalSpeed = com.morrow.glorymod.material.StatFormulas.panelAttackSpeed(value, sp);
                String sign = value >= 0 ? " + " : " − ";
                tooltipComponents.add(Component.literal(attrLabel(name) + ": " + fmt2(finalSpeed)
                        + "（" + fmt2(sp.baseAttackSpeed()) + sign + fmt2(Math.abs(value)) + "）")
                        .withStyle(ChatFormatting.BLUE));
            } else if ("weight".equals(name)) {
                tooltipComponents.add(Component.literal(attrLabel(name) + ": " + fmt2(value) + " kg")
                        .withStyle(ChatFormatting.BLUE));
            } else if ("reach".equals(name)) {
                // 面板攻击距离 = 原版基础 + max(0, 模型长度 − 参考长度)
                tooltipComponents.add(Component.literal(attrLabel(name) + ": "
                                + String.format(java.util.Locale.ROOT, "%.1f", WeaponReach.effectiveReach(value)) + " 格")
                        .withStyle(ChatFormatting.BLUE));
            } else {
                tooltipComponents.add(Component.literal(attrLabel(name) + ": " + value).withStyle(ChatFormatting.BLUE));
            }
        });
        if (!stats.abilities().isEmpty()) {
            tooltipComponents.add(Component.literal("abilities: " + String.join(", ", stats.abilities()))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }
    /**
     * 同一把银武仅在切换快捷栏槽位或换不同物品时播放第一人称重装备下沉动画；
     * 切形态/精修/掉耐久等组件更新返回 false，避免原版 ItemInHandRenderer 把手部压到 0 造成“跳动闪一下”。
     */
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem();
    }
}
