package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.assembly.MazeGenerator;
import com.morrow.glorymod.client.ui.ClientWorkbenchUI;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C：组装校验通过 → 下发迷宫种子与生成参数（客户端用同一套 MazeGenerator 本地生成并游玩）。
 * 数字参数由服务端 TOML 决定，防止客户端改难度。
 */
public record S2CMazeStartPayload(
        int attemptId, long seed, int faces,
        int baseCols, int baseRows, int facesPerLevel, int maxCols, int maxRows, int maxSteps,
        float collisionPenalty, float qualityFloor
) implements CustomPacketPayload {

    public static final Type<S2CMazeStartPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "maze_start"));

    public static final StreamCodec<FriendlyByteBuf, S2CMazeStartPayload> STREAM_CODEC = StreamCodec.of(
            (FriendlyByteBuf buf, S2CMazeStartPayload p) -> {
                buf.writeVarInt(p.attemptId);
                buf.writeLong(p.seed);
                buf.writeVarInt(p.faces);
                buf.writeVarInt(p.baseCols);
                buf.writeVarInt(p.baseRows);
                buf.writeVarInt(p.facesPerLevel);
                buf.writeVarInt(p.maxCols);
                buf.writeVarInt(p.maxRows);
                buf.writeVarInt(p.maxSteps);
                buf.writeFloat(p.collisionPenalty);
                buf.writeFloat(p.qualityFloor);
            },
            (FriendlyByteBuf buf) -> new S2CMazeStartPayload(
                    buf.readVarInt(), buf.readLong(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readFloat(), buf.readFloat()));

    public MazeGenerator.Params mazeParams() {
        return new MazeGenerator.Params(baseCols, baseRows, facesPerLevel, maxCols, maxRows, maxSteps);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(S2CMazeStartPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().level().isClientSide()) {
                ClientWorkbenchUI.onMazeStart(payload);
            }
        });
    }
}
