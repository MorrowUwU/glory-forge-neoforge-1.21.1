package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.client.ui.ClientWorkbenchUI;
import com.morrow.glorymod.polish.PolishGrid;
import com.morrow.glorymod.polish.PolishQuality;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C：开始打磨九宫格（M4）。numbers[0..8] 是九宫格从左到右、从上到下每个格子显示的数字（1..9 的排列）；
 * 阈值参数仅供界面提示，判定始终由服务端完成。
 */
public record S2CPolishStartPayload(
        int attemptId, long seed, int[] numbers,
        float qualityFull, float qualityGood, float qualityPoor,
        int fullThresholdMs, int goodThresholdMs
) implements CustomPacketPayload {

    public static final Type<S2CPolishStartPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "polish_start"));

    public static final StreamCodec<FriendlyByteBuf, S2CPolishStartPayload> STREAM_CODEC = StreamCodec.of(
            (FriendlyByteBuf buf, S2CPolishStartPayload p) -> {
                buf.writeVarInt(p.attemptId);
                buf.writeLong(p.seed);
                buf.writeVarInt(p.numbers.length);
                for (int n : p.numbers) {
                    buf.writeVarInt(n);
                }
                buf.writeFloat(p.qualityFull);
                buf.writeFloat(p.qualityGood);
                buf.writeFloat(p.qualityPoor);
                buf.writeVarInt(p.fullThresholdMs);
                buf.writeVarInt(p.goodThresholdMs);
            },
            (FriendlyByteBuf buf) -> {
                int attemptId = buf.readVarInt();
                long seed = buf.readLong();
                int len = buf.readVarInt();
                if (len < 0 || len > 64) {
                    len = 0;
                }
                int[] numbers = new int[len];
                for (int i = 0; i < len; i++) {
                    numbers[i] = buf.readVarInt();
                }
                return new S2CPolishStartPayload(
                        attemptId, seed, numbers,
                        buf.readFloat(), buf.readFloat(), buf.readFloat(),
                        buf.readVarInt(), buf.readVarInt());
            });

    public PolishQuality.Params qualityParams() {
        return new PolishQuality.Params(qualityFull, qualityGood, qualityPoor, fullThresholdMs, goodThresholdMs);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(S2CPolishStartPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().level().isClientSide() && payload.numbers().length == PolishGrid.CELLS) {
                ClientWorkbenchUI.onPolishStart(payload);
            }
        });
    }
}
