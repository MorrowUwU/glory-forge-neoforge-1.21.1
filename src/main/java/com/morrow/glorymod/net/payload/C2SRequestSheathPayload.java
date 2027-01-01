package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.weapon.SheathService;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S：请求把主手打刀设置为出鞘（true）或入鞘（false）（docs/67）。
 * 手动拔/收刀按键（默认 R 切换）与攻击自动拔刀共用；服务端校验主手确为刃鞘武器。
 */
public record C2SRequestSheathPayload(boolean drawn) implements CustomPacketPayload {

    public static final Type<C2SRequestSheathPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "request_sheath"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SRequestSheathPayload> STREAM_CODEC = StreamCodec.of(
            (RegistryFriendlyByteBuf buf, C2SRequestSheathPayload p) -> buf.writeBoolean(p.drawn),
            (RegistryFriendlyByteBuf buf) -> new C2SRequestSheathPayload(buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SRequestSheathPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                SheathService.requestDrawn(player, payload.drawn());
            }
        });
    }
}
