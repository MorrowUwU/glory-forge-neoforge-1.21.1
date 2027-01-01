package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.client.render.DbeAnimClient;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C：通知追踪该玩家的客户端调用 DBE 播放动作（docs/67 拔刀/收刀/攻击）。
 * 只有服务端配置了 DBE 动作 id 才会发送；客户端未装 DBE 时直接忽略。
 */
public record S2CPlayDbeAnimPayload(int entityId, String actionId, String packId, String slotId)
        implements CustomPacketPayload {

    public static final int MAX_STRING = 128;

    public static final Type<S2CPlayDbeAnimPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "play_dbe_anim"));

    public static final StreamCodec<RegistryFriendlyByteBuf, S2CPlayDbeAnimPayload> STREAM_CODEC = StreamCodec.of(
            (RegistryFriendlyByteBuf buf, S2CPlayDbeAnimPayload p) -> {
                buf.writeVarInt(p.entityId);
                buf.writeUtf(p.actionId == null ? "" : p.actionId, MAX_STRING);
                buf.writeUtf(p.packId == null ? "" : p.packId, MAX_STRING);
                buf.writeUtf(p.slotId == null ? "" : p.slotId, MAX_STRING);
            },
            (RegistryFriendlyByteBuf buf) -> new S2CPlayDbeAnimPayload(
                    buf.readVarInt(), buf.readUtf(MAX_STRING), buf.readUtf(MAX_STRING), buf.readUtf(MAX_STRING)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(S2CPlayDbeAnimPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!context.player().level().isClientSide()) {
                return;
            }
            Entity entity = context.player().level().getEntity(payload.entityId);
            if (entity != null) {
                DbeAnimClient.play(entity, payload.actionId, payload.packId, payload.slotId);
            }
        });
    }
}
