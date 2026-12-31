package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.net.NetGuards;
import com.morrow.glorymod.refine.WeaponRefineService;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S：成品武器精修操作（手持成品银武右键工作台打开的精修界面发送）。
 *
 * <p>action 取值：{@code polish} / {@code socket_gem} / {@code remove_gem} / {@code inscribe}。
 * 服务端必须再次确认当前打开的是工作台容器菜单、主手确实持有成品武器，绝不修改工作台蓝图会话。</p>
 */
public record C2SRefineWeaponPayload(String action, String partId, ResourceLocation itemId, int index, String text)
        implements CustomPacketPayload {

    public static final ResourceLocation NIL_ITEM = ResourceLocation.fromNamespaceAndPath("minecraft", "air");

    public C2SRefineWeaponPayload(String action, String partId, ResourceLocation itemId, int index, String text) {
        this.action = action == null ? "" : action;
        this.partId = partId == null ? "" : partId;
        this.itemId = itemId == null ? NIL_ITEM : itemId;
        this.index = Math.max(-1, Math.min(64, index));
        this.text = text == null ? "" : text;
    }

    public static final Type<C2SRefineWeaponPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "refine_weapon"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SRefineWeaponPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.stringUtf8(32), C2SRefineWeaponPayload::action,
                    ByteBufCodecs.stringUtf8(80), C2SRefineWeaponPayload::partId,
                    ResourceLocation.STREAM_CODEC, C2SRefineWeaponPayload::itemId,
                    ByteBufCodecs.INT, C2SRefineWeaponPayload::index,
                    ByteBufCodecs.stringUtf8(128), C2SRefineWeaponPayload::text,
                    C2SRefineWeaponPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SRefineWeaponPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!NetGuards.refineAllowed(player)) {
                return;
            }
            WeaponRefineService.apply(player, payload.action(), payload.partId(), payload.itemId(),
                    payload.index(), payload.text());
        });
    }
}
