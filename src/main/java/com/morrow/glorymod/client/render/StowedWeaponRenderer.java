package com.morrow.glorymod.client.render;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.blueprint.BlueprintStowed;
import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.material.SlotRoles;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.weapon.AssemblyProgress;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import com.morrow.glorymod.weapon.SheathState;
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
 * 入鞘展示渲染（docs/60 M4 / docs/67 打刀）：
 *
 * <ul>
 *   <li>普通带鞘武器：未手持时挂腰/背（第三人称，含其他玩家）；</li>
 *   <li>打刀（刃鞘武器）：入鞘时整把带鞘武器挂腰且主手隐藏；出鞘时主手画刀身、腰间只挂空鞘；</li>
 *   <li>切换快捷栏/进背包自动收刀，背包中按整把带鞘武器挂腰。</li>
 * </ul>
 *
 * <p>几何基准与 {@code LivingEntityRenderer.render} 的模型前缀一致（缩放 → 身体朝向 → Y 翻转 → 下移 1.501），
 * 再取 {@code PlayerModel.body} 部件变换到躯干坐标系；挂点偏移与 {@code stowed.transform} 相对姿态由
 * {@link WeaponBlueprintRenderer#renderStowed} 应用。</p>
 */
@EventBusSubscriber(modid = GloryForge.MODID, value = Dist.CLIENT)
public final class StowedWeaponRenderer {

    private static Boolean esLoadedCache;
    private static boolean esAttachErrorLogged;

    private StowedWeaponRenderer() {
    }

    /** EntityStudio 是否已加载（仅在加载时才会触碰 {@link EsStowedAttachment} 的 ES 类型）。 */
    private static boolean esLoaded() {
        if (esLoadedCache == null) {
            try {
                esLoadedCache = net.neoforged.fml.ModList.get() != null
                        && net.neoforged.fml.ModList.get().isLoaded("es");
            } catch (Throwable ignored) {
                esLoadedCache = false;
            }
        }
        return esLoadedCache;
    }

    private record StowedView(ItemStack stack, boolean sheathOnly) {
    }

    @SubscribeEvent
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        Player player = event.getEntity();
        if (player == null || !GloryConfig.SHEATH_ON_BODY.get()) {
            return;
        }
        StowedView view = findStowedView(player);
        if (view == null) {
            return;
        }
        ItemStack stowed = view.stack();
        BlueprintStowed st = SheathState.stowedOrDefault(stowed);
        if (st == null) {
            return;
        }
        PoseStack ps = event.getPoseStack();
        MultiBufferSource buffer = event.getMultiBufferSource();
        float partial = event.getPartialTick();
        float scale = player.getScale();
        float bodyYaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
        ps.pushPose();
        // docs/71：若玩家由 EntityStudio（es:player 等 body 挂载）驱动，原版 PlayerModel.body 不再随动画运动；
        // 改把挂点绑定到 ES 骨架的 hips/chest 骨骼（含侧移/行走的骨盆位移与扭转），避免侧着走时刀鞘偏离身体。
        boolean esFrame = false;
        if (esLoaded()) {
            try {
                esFrame = EsStowedAttachment.applyBodyFrame(player, ps, st.anchor(), partial);
            } catch (Throwable failure) {
                if (!esAttachErrorLogged) {
                    esAttachErrorLogged = true;
                    GloryForge.LOGGER.warn("[glory_forge] ES stowed attachment failed, fallback to vanilla body: {}",
                            failure.toString());
                }
            }
        }
        if (!esFrame) {
            ps.scale(scale, scale, scale);
            ps.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            ps.scale(-1.0F, -1.0F, 1.0F);
            // 与 PlayerRenderer.scale 一致（玩家模型 0.9375 缩放），避免挂点整体偏移
            ps.scale(0.9375F, 0.9375F, 0.9375F);
            ps.translate(0.0F, -1.501F, 0.0F);
            PlayerModel<?> model = event.getRenderer().getModel();
            model.body.translateAndRotate(ps);
        }
        // 身体（body）模型局部空间：+Y 向下，-Z 向前，+X 为玩家左侧；1 单位 = 1 格（与 SheathSocket 共用常量）
        float[] anchorOffset = com.morrow.glorymod.weapon.SheathSocket.anchorOffset(st.anchor());
        ps.translate(anchorOffset[0], anchorOffset[1], anchorOffset[2]);
        WeaponBlueprintRenderer.renderStowed(ps, buffer, stowed, event.getPackedLight(), OverlayTexture.NO_OVERLAY,
                view.sheathOnly());
        ps.popPose();
    }

    /**
     * 找到应挂在腰间的武器视图：
     * <ul>
     *   <li>主手为打刀：入鞘 → 整把带鞘（FULL）；出鞘 → 仅空鞘（SHEATH_ONLY）；</li>
     *   <li>主手为普通带鞘武器（旧 M4 可选鞘）→ 不挂腰（鞘随手持隐藏）；</li>
     *   <li>副手/快捷栏/背包 → 按整把带鞘武器挂腰。</li>
     * </ul>
     */
    private static StowedView findStowedView(Player player) {
        ItemStack main = player.getMainHandItem();
        if (isStowedCandidate(main)) {
            boolean sheathWeapon = SheathState.requiresSheath(main);
            if (!sheathWeapon) {
                return null;
            }
            SheathState.StowedMode mode = SheathState.stowedMode(true, SheathState.isDrawn(main), true);
            if (mode == SheathState.StowedMode.NONE) {
                return null;
            }
            return new StowedView(main, mode == SheathState.StowedMode.SHEATH_ONLY);
        }
        ItemStack off = player.getOffhandItem();
        if (isStowedCandidate(off)) {
            return new StowedView(off, false);
        }
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (isStowedCandidate(s)) {
                return new StowedView(s, false);
            }
        }
        return null;
    }

    private static boolean isStowedCandidate(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ModularWeaponItem)) {
            return false;
        }
        if (SheathState.stowedOrDefault(stack) == null) {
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
