package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.net.NetGuards;
import com.morrow.glorymod.replace.ReplaceService;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S：替换部件材料（M5 改版：替换的是材料而不是模板，例如铁制剑刃 → 金制剑刃）。
 * 只调整计划，实际消耗在组装时统一结算。
 */
public record C2SRequestReplacePayload(String partId, ResourceLocation materialId, String form) implements CustomPacketPayload {

    public static final Type<C2SRequestReplacePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "request_replace"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SRequestReplacePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, C2SRequestReplacePayload::partId,
            ResourceLocation.STREAM_CODEC, C2SRequestReplacePayload::materialId,
            ByteBufCodecs.STRING_UTF8, C2SRequestReplacePayload::form,
            C2SRequestReplacePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SRequestReplacePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            WeaponWorkbenchBlockEntity be = NetGuards.workbench(player);
            if (be != null) {
                ReplaceService.requestStart(player, be, payload.partId(), payload.materialId(), payload.form());
            }
        });
    }
}
