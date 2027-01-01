package com.morrow.glorymod.client.render;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.blueprint.BlueprintStowed;
import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.material.SlotRoles;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.weapon.AssemblyProgress;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import com.morrow.glorymod.weapon.WeaponMeshes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/**
 * 入鞘展示渲染（docs/60 M4）：玩家未手持这把带鞘武器时，把它挂在腰间/背后（第三人称，含其他玩家）。
 *
 * <p>几何基准与 {@code LivingEntityRenderer.render} 的模型前缀一致（缩放 → 身体朝向 → Y 翻转 → 下移 1.501），
 * 再取 {@code PlayerModel.body} 部件变换到躯干坐标系；挂点偏移与 {@code stowed.transform} 相对姿态由
 * {@link WeaponBlueprintRenderer#renderStowed} 应用。</p>
 */
@EventBusSubscriber(modid = GloryForge.MODID, value = Dist.CLIENT)
public final class StowedWeaponRenderer {

    private StowedWeaponRenderer() {
    }

    @SubscribeEvent
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        Player player = event.getEntity();
        if (player == null || !GloryConfig.SHEATH_ON_BODY.get()) {
            return;
        }
        ItemStack stowed = findStowedWeapon(player);
        if (stowed.isEmpty()) {
            return;
        }
        BlueprintStowed st = stowed.get(ModDataComponents.WEAPON_STOWED.get());
        if (st == null) {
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
        model.body.translateAndRotate(ps);
        // 身体（body）模型局部空间：+Y 向下，-Z 向前，+X 为玩家左侧；1 单位 = 1 格
        switch (BlueprintStowed.normalizeAnchor(st.anchor())) {
            case BlueprintStowed.WAIST_RIGHT -> ps.translate(-0.30f, 0.62f, 0.04f);
            case BlueprintStowed.BACK -> ps.translate(0.0f, 0.42f, 0.22f);
            default -> ps.translate(0.30f, 0.62f, 0.04f);
        }
        WeaponBlueprintRenderer.renderStowed(ps, buffer, stowed, event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }

    /** 主手正拿着带鞘武器时不挂腰间；否则按副手 → 快捷栏 → 背包顺序取第一把带 stowed 且含 sheath 部件的武器。 */
    private static ItemStack findStowedWeapon(Player player) {
        ItemStack main = player.getMainHandItem();
        if (isStowedCandidate(main)) {
            return ItemStack.EMPTY;
        }
        ItemStack off = player.getOffhandItem();
        if (isStowedCandidate(off)) {
            return off;
        }
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (isStowedCandidate(s)) {
                return s;
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean isStowedCandidate(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ModularWeaponItem)) {
            return false;
        }
        if (stack.get(ModDataComponents.WEAPON_STOWED.get()) == null) {
            return false;
        }
        WeaponMeshes wm = stack.get(ModDataComponents.WEAPON_MESHES.get());
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        if (wm == null || wm.meshes().isEmpty() || progress == null || progress.parts().isEmpty()) {
            return false;
        }
        for (PartState p : progress.parts()) {
            if (SlotRoles.isSheath(p)) {
                return true;
            }
        }
        return false;
    }
}
