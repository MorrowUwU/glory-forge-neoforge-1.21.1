package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.client.ui.ClientWorkbenchUI;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** S2C：迷宫结算结果（成功时含服务端重放得到的品质乘数/碰撞数；失败时为提示 key）。 */
public record S2CMazeResultPayload(boolean ok, float quality, int collisions, String messageKey) implements CustomPacketPayload {

    public static final int MAX_STRING_BYTES = 256;

    public static final Type<S2CMazeResultPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "maze_result"));

    // 必须用带长度前缀的 writeUtf/readUtf；Netty 的 writeCharSequence/readCharSequence 读写不对称。
    public static final StreamCodec<FriendlyByteBuf, S2CMazeResultPayload> STREAM_CODEC = StreamCodec.of(
            (FriendlyByteBuf buf, S2CMazeResultPayload p) -> {
                buf.writeBoolean(p.ok);
                buf.writeFloat(p.quality);
                buf.writeVarInt(p.collisions);
                buf.writeUtf(p.messageKey, MAX_STRING_BYTES);
            },
            (FriendlyByteBuf buf) -> new S2CMazeResultPayload(
                    buf.readBoolean(), buf.readFloat(), buf.readVarInt(),
                    buf.readUtf(MAX_STRING_BYTES)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(S2CMazeResultPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().level().isClientSide()) {
                ClientWorkbenchUI.onMazeResult(payload);
            }
        });
    }
}
