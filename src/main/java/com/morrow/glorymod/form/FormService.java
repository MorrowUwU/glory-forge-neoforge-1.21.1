package com.morrow.glorymod.form;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.net.RateLimiter;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.weapon.AssemblyProgress;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import com.morrow.glorymod.weapon.WeaponForm;
import com.morrow.glorymod.weapon.WeaponForms;
import com.morrow.glorymod.weapon.WeaponStats;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import software.bernie.geckolib.animatable.GeoItem;

/**
 * 形态切换服务端用例（M6）。
 *
 * <p>按键（默认 V）触发 {@link #requestSwitch}：校验手持银武与形态表 → 端点浮空校验（仅动画前后端点，魔法部件豁免）→
 * 计算移动部件与继承、按五步固定顺序生成新形态属性（{@link FormSwitcher}）→ 记录 {@link PendingSwitch}
 * 并在 {@code commit_form} 标记 tick 才真正写入物品（动画期间锁定）；同时通过 GeckoLib 触发 {@link ModularWeaponItem}
 * 的 triggerableAnim。动画期间再次切换会被拒绝（[form] lockDuringAnimation）。</p>
 */
@EventBusSubscriber(modid = GloryForge.MODID)
public final class FormService {

    private static final Map<UUID, PendingSwitch> PENDING = new ConcurrentHashMap<>();

    private FormService() {
    }

    private static void actionBar(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable(key), true);
    }

    private static final class PendingSwitch {
        final UUID playerId;
        final int slot;
        final ItemStack stack;
        final int revision;
        final ResourceLocation targetType;
        final WeaponStats stats;
        final List<PartState> parts;
        final WeaponForms forms;
        final long commitTick;
        final long lockUntilTick;
        final List<String> trace;
        boolean applied;

        PendingSwitch(UUID playerId, int slot, ItemStack stack, int revision, ResourceLocation targetType,
                      WeaponStats stats, List<PartState> parts, WeaponForms forms, long commitTick,
                      long lockUntilTick, List<String> trace) {
            this.playerId = playerId;
            this.slot = slot;
            this.stack = stack;
            this.revision = revision;
            this.targetType = targetType;
            this.stats = stats;
            this.parts = parts;
            this.forms = forms;
            this.commitTick = commitTick;
            this.lockUntilTick = lockUntilTick;
            this.trace = trace;
        }
    }

    public static AttrInheritance.Params inheritParams() {
        return new AttrInheritance.Params(
                GloryConfig.FORM_STATIC_INHERIT.get(),
                GloryConfig.FORM_MOVED_INHERIT.get(),
                GloryConfig.FORM_MOVED_EPSILON.get());
    }

    /** 动画锁是否生效（供测试/状态查询）：玩家在 lockUntilTick 之前拒绝再次切换。 */
    public static boolean isLocked(UUID playerId, long nowTick) {
        PendingSwitch pending = PENDING.get(playerId);
        return pending != null && nowTick < pending.lockUntilTick;
    }

    // ------------------------------------------------------------------ request

    public static void requestSwitch(ServerPlayer player) {
        if (!RateLimiter.tryAcquire(player)) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if(com.morrow.glorymod.craft.Care.broken(stack)){player.displayClientMessage(net.minecraft.network.chat.Component.literal("武器已损坏"),true);return;}
        if (!(stack.getItem() instanceof ModularWeaponItem item)) {
            actionBar(player, "glory_forge.msg.form_no_weapon");
            return;
        }
        WeaponStats stats = stack.get(ModDataComponents.WEAPON_STATS.get());
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        WeaponForms forms = stack.get(ModDataComponents.WEAPON_FORMS.get());
        if (stats == null || progress == null || forms == null || forms.forms().size() < 2) {
            actionBar(player, "glory_forge.msg.form_no_forms");
            return;
        }
        long now = player.level().getGameTime();
        if (GloryConfig.FORM_LOCK_DURING_ANIMATION.get() && isLocked(player.getUUID(), now)) {
            actionBar(player, "glory_forge.msg.form_locked");
            return;
        }
        int currentIndex = Math.max(0, Math.min(forms.forms().size() - 1, forms.currentIndex()));
        int targetIndex = (currentIndex + 1) % forms.forms().size();
        WeaponForm targetForm = forms.forms().get(targetIndex);
        WeaponTypeDef targetType = targetForm.weaponType() == null ? null : GloryData.weaponType(targetForm.weaponType());
        if (targetType == null) {
            actionBar(player, "glory_forge.msg.form_failed");
            return;
        }

        // 目标形态的部件变换
        List<PartState> currentParts = progress.parts();
        List<PartState> targetParts = new ArrayList<>(currentParts.size());
        Map<String, TransformData> targetTransforms = new LinkedHashMap<>();
        for (PartState part : currentParts) {
            TransformData curTf = part.transform();
            TransformData targetTf = targetForm.partTransforms().getOrDefault(part.partId(), curTf);
            targetTransforms.put(part.partId(), targetTf);
            targetParts.add(part.withTransform(targetTf));
        }
        List<PartState> immutableTarget = List.copyOf(targetParts);

        // 只校验动画前后静态端点（过程不判定；魔法部件豁免）
        double tolerance = GloryConfig.FORM_FLOATING_TOLERANCE.get();
        if (!FloatingCheck.isEndpointValid(currentParts, tolerance)
                || !FloatingCheck.isEndpointValid(immutableTarget, tolerance)) {
            actionBar(player, "glory_forge.msg.form_floating");
            return;
        }

        boolean basisModel = com.morrow.glorymod.material.AttributeResolver.usesBasis(currentParts);
        // 主形态武器类型（形态 0）：主形态基础（含核心槽位倍率/部件模板增益）与原始基础（不含）均按主形态类型结算
        ResourceLocation primaryTypeId = stats.weaponType();
        if (!forms.forms().isEmpty() && forms.forms().get(0).weaponType() != null
                && GloryData.weaponType(forms.forms().get(0).weaponType()) != null) {
            primaryTypeId = forms.forms().get(0).weaponType();
        }
        boolean targetIsPrimary = com.morrow.glorymod.form.FormRules.isPrimaryIndex(targetIndex);
        // docs/60 M2：形态切换的部件基础属性继承成品携带的剑胚工艺系数
        double baseEfficiency = com.morrow.glorymod.blueprint.WeaponBaseRules.efficiencyOf(
                stack.get(com.morrow.glorymod.registry.ModDataComponents.WEAPON_BASE.get()));
        Map<String, Map<String, Double>> primaryBase = com.morrow.glorymod.material.AttributeResolver.resolvePartBase(
                currentParts, primaryTypeId, stats.quality(), baseEfficiency);
        Map<String, Map<String, Double>> rawBase = com.morrow.glorymod.material.AttributeResolver.resolvePartBaseRaw(
                currentParts, primaryTypeId, stats.quality(), baseEfficiency);
        // 专精基准：同部件（仅目标类型槽位 + 主核心映射）按目标类型正常主形态结算；非主形态最终属性至少比它低 10%
        WeaponStats dedicatedReference = targetIsPrimary ? null
                : FormBalance.dedicatedReference(currentParts, primaryTypeId, targetForm.weaponType(),
                        stats.quality(), basisModel, baseEfficiency);
        FormSwitcher.Result switched = FormSwitcher.switchForm(
                stats, primaryBase, rawBase, targetForm.weaponType(), targetIsPrimary,
                stats.quality(), basisModel, FormRules.params(), dedicatedReference);
        if (!switched.ok()) {
            actionBar(player, "glory_forge.msg.form_failed");
            return;
        }
        // 攻击距离：按目标形态（实际模型姿势）从握持锚点中部量到最远顶点，保留一位小数
        double reach = com.morrow.glorymod.weapon.WeaponReach.computeForStack(stack, immutableTarget, targetTransforms,
                targetForm.dual().orElse(null));
        WeaponStats nextStats = com.morrow.glorymod.weapon.WeaponReach.withReach(switched.stats(), reach);

        FormTimeline timeline = FormTimeline.demoSwitch();
        int durationTicks = Math.max(1, timeline.durationTicks());
        int commitTicks = timeline.commitTick(durationTicks / 2);
        long commitTick = now + commitTicks;
        long lockUntil = now + durationTicks;
        WeaponForms newForms = forms.withPartBase(primaryBase).withIndex(targetIndex);

        PENDING.put(player.getUUID(), new PendingSwitch(player.getUUID(),
                player.getInventory().selected, stack, progress.revision(), targetForm.weaponType(),
                nextStats, immutableTarget, newForms, commitTick, lockUntil, switched.trace()));
        GloryForge.LOGGER.info("Form switch scheduled player={} {} -> {} primary={} reach={} commitIn={}t lock={}t trace={}",
                player.getGameProfile().getName(), stats.weaponType(), targetForm.weaponType(), targetIsPrimary,
                reach, commitTicks, durationTicks, switched.trace());

        // GeckoLib triggerableAnim：分配/同步动画实例 id，然后触发动画（动画期间锁定）
        if (player.level() instanceof ServerLevel serverLevel) {
            long animId = GeoItem.getOrAssignId(stack, serverLevel);
            player.getInventory().setChanged();
            player.inventoryMenu.sendAllDataToRemote();
            item.triggerAnim(player, animId, "form", WeaponFactoryAnim.KEY);
        }
        actionBar(player, "glory_forge.msg.form_switching");
    }

    /** 触发动画键常量（与 ModularWeaponItem#registerControllers 的 triggerableAnim key 一致）。 */
    private static final class WeaponFactoryAnim {
        static final String KEY = "switch";
    }

    // ------------------------------------------------------------------ commit tick

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (PENDING.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        Iterator<Map.Entry<UUID, PendingSwitch>> it = PENDING.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, PendingSwitch> entry = it.next();
            PendingSwitch pending = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                it.remove();
                continue;
            }
            if (!pending.applied && now >= pending.commitTick) {
                pending.applied = true;
                apply(player, pending);
            }
            if (now >= pending.lockUntilTick) {
                it.remove();
            }
        }
    }

    private static void apply(ServerPlayer player, PendingSwitch pending) {
        // 形态切换结果只允许写回发起时手持的那一把武器：切槽位/换物品/部件被编辑过都作废此次提交，
        // 避免把 A 的完整 build 复制或串写到 B 上。
        if (player.getInventory().selected != pending.slot) {
            actionBar(player, "glory_forge.msg.form_failed");
            return;
        }
        ItemStack stack = player.getInventory().getItem(pending.slot);
        if (stack != pending.stack || !(stack.getItem() instanceof ModularWeaponItem)) {
            actionBar(player, "glory_forge.msg.form_failed");
            return;
        }
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        if (progress == null || progress.revision() != pending.revision) {
            actionBar(player, "glory_forge.msg.form_failed");
            return;
        }
        if (com.morrow.glorymod.craft.Care.broken(stack)) {
            return;
        }
        int priorDamage = stack.getDamageValue();
        int oldMax = Math.max(1, stack.getMaxDamage());
        stack.set(ModDataComponents.WEAPON_STATS.get(), pending.stats);
        stack.set(ModDataComponents.WEAPON_FORMS.get(), pending.forms);
        stack.set(ModDataComponents.ASSEMBLY_PROGRESS.get(),
                new AssemblyProgress(progress.blueprintId(), pending.targetType, pending.parts,
                        progress.revision() + 1, progress.partTreeHash()));
        int maxDamage = (int) Math.max(1.0, Math.floor(pending.stats.attribute("durability", 1.0)));
        stack.set(DataComponents.MAX_DAMAGE, maxDamage);
        // 损伤按比例继承到新形态的耐久上限并叠加切换消耗；不会把未损坏的武器因上限变化直接判成损坏
        int carriedDamage = com.morrow.glorymod.craft.Care.switchDamage(priorDamage, oldMax, maxDamage, 0);
        int switchCost = com.morrow.glorymod.craft.Rules.get().switchCost;
        int nextDamage = com.morrow.glorymod.craft.Care.switchDamage(priorDamage, oldMax, maxDamage, switchCost);
        stack.setDamageValue(nextDamage);
        int switchLoss = Math.max(0, nextDamage - carriedDamage);
        if (switchLoss > 0) {
            com.morrow.glorymod.polish.PolishCharge.onDurabilityLost(stack, switchLoss, player);
        }
        stack.remove(DataComponents.CHARGED_PROJECTILES);
        com.morrow.glorymod.weapon.WeaponToolComponents.applyAll(stack, pending.stats, pending.parts);
        player.getInventory().setChanged();
        player.inventoryMenu.sendAllDataToRemote();

        GloryForge.LOGGER.info("Form switched player={} form={} attributes={} abilities={} trace={}",
                player.getGameProfile().getName(), pending.targetType, pending.stats.attributes(),
                pending.stats.abilities(), pending.trace);
        actionBar(player, "glory_forge.msg.form_switched");
    }
}
