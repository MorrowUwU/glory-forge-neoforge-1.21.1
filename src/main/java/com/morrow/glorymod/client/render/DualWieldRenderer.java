package com.morrow.glorymod.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.weapon.DualWield;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/**
 * 双持左手组渲染（docs/60 M5，第三人称）：主手持有双持形态武器且副手为空时，
 * 在玩家左臂握持位置绘制当前形态的左手组部件（各自锚点与左手握姿偏移，不做镜像/复制，不占用副手物品）。
 *
 * <p>坐标系：先按 {@code LivingEntityRenderer.render} 的模型前缀（缩放 → 身体朝向 → Y 翻转 → 下移 1.501）
 * 回到模型空间，再与 {@code ItemInHandLayer} 一样经 {@code translateToHand(LEFT)} → 绕 X -90° → 绕 Y 180° →
 * 左手偏移，落到与原版左手持物相同的握持空间。</p>
 */
@EventBusSubscriber(modid = GloryForge.MODID, value = Dist.CLIENT)
public final class DualWieldRenderer {

    private DualWieldRenderer() {
    }

    @SubscribeEvent
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        Player player = event.getEntity();
        if (player == null) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (!DualWield.isActive(player, stack)) {
            return;
        }
        PoseStack ps = event.getPoseStack();
        MultiBufferSource buffer = event.getMultiBufferSource();
        float partial = event.getPartialTick();
        float scale = player.getScale();
        float bodyYaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
        ps.pushPose();
        ps.scale(scale, scale, scale);
        ps.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
        ps.scale(-1.0F, -1.0F, 1.0F);
        ps.translate(0.0F, -1.501F, 0.0F);
        PlayerModel<?> model = event.getRenderer().getModel();
        model.translateToHand(HumanoidArm.LEFT, ps);
        ps.mulPose(Axis.XP.rotationDegrees(-90.0F));
        ps.mulPose(Axis.YP.rotationDegrees(180.0F));
        ps.translate(-1.0F / 16.0F, 0.125F, -0.625F);
        WeaponBlueprintRenderer.renderDualLeftHand(ps, buffer, stack, event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }
}
