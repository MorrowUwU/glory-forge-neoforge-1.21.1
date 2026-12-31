package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.client.ui.ClientWorkbenchUI;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** S2C：打磨结算（M4）。成功时 quality/tier 为服务端按 tick 用时算出的品质与档位。 */
public record S2CPolishResultPayload(boolean ok, float quality, int tier) implements CustomPacketPayload {

    public static final Type<S2CPolishResultPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "polish_result"));

    public static final StreamCodec<FriendlyByteBuf, S2CPolishResultPayload> STREAM_CODEC = StreamCodec.of(
            (FriendlyByteBuf buf, S2CPolishResultPayload p) -> {
                buf.writeBoolean(p.ok);
                buf.writeFloat(p.quality);
                buf.writeVarInt(p.tier);
            },
            (FriendlyByteBuf buf) -> new S2CPolishResultPayload(buf.readBoolean(), buf.readFloat(), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(S2CPolishResultPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().level().isClientSide()) {
                ClientWorkbenchUI.onPolishResult(payload);
            }
        });
    }
}
