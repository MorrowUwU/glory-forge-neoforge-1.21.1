package com.morrow.glorymod.net.payload;

import com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.net.RateLimiter;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S：编辑器 Gizmo 拖拽后更新某部件的 transform。
 *
 * <p>服务端校验链：当前打开的必须是 LDLib2 容器菜单 → uiHolder 必须是工作台 BlockUIHolder →
 * BlockEntity 存在且 isStillValid → 令牌桶限速 → transform 数值合法 → 部件存在。全部通过才落盘并回同步。</p>
 */
public record C2SUpdatePartTransformPayload(String partId, TransformData transform) implements CustomPacketPayload {

    public static final Type<C2SUpdatePartTransformPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "update_part_transform"));

    public static final StreamCodec<FriendlyByteBuf, C2SUpdatePartTransformPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, C2SUpdatePartTransformPayload::partId,
            TransformData.STREAM_CODEC, C2SUpdatePartTransformPayload::transform,
            C2SUpdatePartTransformPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SUpdatePartTransformPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!(player.containerMenu instanceof ModularUIContainerMenu menu)) {
                return;
            }
            if (!(menu.uiHolder instanceof BlockUIMenuType.BlockUIHolder holder)) {
                return;
            }
            if (!(holder.player.level().getBlockEntity(holder.pos) instanceof WeaponWorkbenchBlockEntity workbench)) {
                return;
            }
            if (!workbench.isStillValid(player)) {
                return;
            }
            if (!RateLimiter.tryAcquire(player)) {
                return;
            }
            if (player.getMainHandItem().getItem() instanceof com.morrow.glorymod.weapon.ModularWeaponItem) {
                return; // 成品精修模式锁定武器外形
            }
            if (!(workbench.getBlockState().getBlock() instanceof com.morrow.glorymod.workbench.BlueprintTableBlock)) {
                return; // 组装（武器锻造台）界面只允许预览，不允许修改部件形状/变换
            }
            if (!TransformData.isValid(payload.transform())) {
                return;
            }
            workbench.updatePartTransform(payload.partId(), payload.transform());
        });
    }
}
