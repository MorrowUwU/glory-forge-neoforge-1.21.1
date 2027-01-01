package com.morrow.glorymod.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.morrow.glorymod.weapon.VanillaWeaponBehavior;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/**
 * 银武客户端手部扩展（通过 RegisterClientExtensionsEvent 注册，避免在服务端加载客户端类）：
 * <ul>
 *   <li>第三人称手臂姿态：弓→BOW_AND_ARROW、弩（装填中）→CROSSBOW_CHARGE、装填弩持握→CROSSBOW_HOLD、三叉戟→THROW_SPEAR；</li>
 *   <li>第一人称手部变换：弓/三叉戟蓄力与弩的持握/装填位姿直接在此复刻并微调（模型柄部锚点在物品原点、杆身沿 +Y 延伸），
 *       不依赖原版只针对精灵模型或 CrossbowItem 类硬编码的变换。</li>
 * </ul>
 */
public final class WeaponClientExtensions implements IClientItemExtensions {

    public static final WeaponClientExtensions INSTANCE = new WeaponClientExtensions();

    private WeaponClientExtensions() {
    }

    @Override
    public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
        // docs/67 修订：打刀入鞘时第三人称不抬手持物（空手自然下垂），出鞘再恢复正常持握姿态
        if (com.morrow.glorymod.weapon.SheathState.requiresSheath(stack)
                && !com.morrow.glorymod.weapon.SheathState.isDrawn(stack)) {
            return HumanoidModel.ArmPose.EMPTY;
        }
        String behavior = VanillaWeaponBehavior.behaviorOf(stack);
        if ("crossbow".equals(behavior)) {
            if (entity.isUsingItem() && entity.getUseItemRemainingTicks() > 0 && entity.getUsedItemHand() == hand) {
                return CrossbowItem.isCharged(stack) ? null : HumanoidModel.ArmPose.CROSSBOW_CHARGE;
            }
            return HumanoidModel.ArmPose.CROSSBOW_HOLD;
        }
        if (!entity.isUsingItem() || entity.getUsedItemHand() != hand) {
            return null;
        }
        return switch (behavior) {
            case "bow" -> HumanoidModel.ArmPose.BOW_AND_ARROW;
            case "trident" -> HumanoidModel.ArmPose.THROW_SPEAR;
            default -> null;
        };
    }

    @Override
    public boolean applyForgeHandTransform(PoseStack poseStack, LocalPlayer player, HumanoidArm hand,
                                           ItemStack stack, float partialTicks, float equipProgress, float swingProgress) {
        String behavior = VanillaWeaponBehavior.behaviorOf(stack);
        // 注意：不使用 getUseItemRemainingTicks() > 0 作为蓄力前提——三叉戟/弓的剩余使用时长由服务端流式递减，
        // 在联机包顺序差异或蓄满自动停止边界上客户端 rem 可能短暂 <= 0；以 isUsingItem() 与 usedItemHand 为准，
        // elapsed 夹紧到 [0, duration] 即可保证后拉动画平滑且不会反向跳变。
        boolean using = player.isUsingItem()
                && player.getUsedItemHand() == (hand == HumanoidArm.RIGHT ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
        boolean right = hand == HumanoidArm.RIGHT;
        int sign = right ? 1 : -1;
        float duration = Math.max(1, stack.getUseDuration(player));
        float elapsed = Mth.clamp(duration - (player.getUseItemRemainingTicks() - partialTicks + 1.0f), 0.0f, duration);
        switch (behavior) {
            case "bow" -> {
                if (!using) {
                    return false; // 未拉弓时走原版默认持握
                }
                float pull = Mth.clamp(elapsed / 20.0f, 0.0f, 1.0f);
                poseStack.translate(sign * 0.56f, -0.52f + equipProgress * -0.6f, -0.72f);
                poseStack.scale(0.75f, 0.75f, 0.75f);
                poseStack.mulPose(Axis.XP.rotationDegrees(-80.0f));
                poseStack.mulPose(Axis.YP.rotationDegrees(sign * 16.0f));
                poseStack.translate(-0.06f * pull * sign, 0.03f * pull, 0.10f * pull);
                return true;
            }
            case "crossbow" -> {
                float chargeDur = Math.max(1, CrossbowItem.getChargeDuration(stack, player));
                float f = using && !CrossbowItem.isCharged(stack) ? Mth.clamp(elapsed / chargeDur, 0.0f, 1.0f) : 1.0f;
                poseStack.translate(sign * 0.56f, -0.54f + equipProgress * -0.6f, -0.70f);
                poseStack.scale(0.72f, 0.72f, 0.72f);
                poseStack.mulPose(Axis.XP.rotationDegrees(-68.0f));
                poseStack.mulPose(Axis.YP.rotationDegrees(sign * 24.0f));
                if (f > 0.1f && using && !CrossbowItem.isCharged(stack)) {
                    float jitter = Mth.sin((elapsed - 0.1f) * 1.3f) * (f - 0.1f);
                    poseStack.translate(0.0f, jitter * 0.004f, 0.0f);
                }
                poseStack.translate(0.0f, 0.0f, f * 0.04f);
                return true;
            }
            case "trident" -> {
                if (!using) {
                    return false;
                }
                float pull = Mth.clamp(elapsed / 10.0f, 0.0f, 1.0f);
                poseStack.translate(sign * 0.56f, -0.50f + equipProgress * -0.6f, -0.72f);
                poseStack.scale(0.78f, 0.78f, 0.78f);
                poseStack.mulPose(Axis.XP.rotationDegrees(-85.0f));
                poseStack.mulPose(Axis.YP.rotationDegrees(sign * 10.0f));
                poseStack.translate(-0.05f * pull * sign, -0.03f * pull, 0.14f * pull);
                return true;
            }
            default -> {
                return false;
            }
        }
    }
}
