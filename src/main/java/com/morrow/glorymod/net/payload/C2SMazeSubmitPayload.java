package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import net.neoforged.neoforge.network.PacketDistributor;
import com.morrow.glorymod.net.NetGuards;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S：提交迷宫结果。moves 为方向序列（0=N,1=E,2=S,3=W），服务端会用同一种子重放校验，
 * 不信任 collisionCount（只做一致性比对）。
 */
public record C2SMazeSubmitPayload(int attemptId, byte[] moves, int collisionCount) implements CustomPacketPayload {

    /** 方向序列上限（与 MazeReplay 的 maxSteps 校验叠加）。 */
    public static final int MAX_MOVES_BYTES = 4096;

    public static final Type<C2SMazeSubmitPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "maze_submit"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SMazeSubmitPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, C2SMazeSubmitPayload::attemptId,
            ByteBufCodecs.byteArray(MAX_MOVES_BYTES), C2SMazeSubmitPayload::moves,
            ByteBufCodecs.VAR_INT, C2SMazeSubmitPayload::collisionCount,
            C2SMazeSubmitPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SMazeSubmitPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            WeaponWorkbenchBlockEntity be = NetGuards.workbench(player);
            if (be != null) {
                // 协议和迷宫生成、回放逻辑保留给铭文。旧提交不能触发组装、换料或改动会话。
                PacketDistributor.sendToPlayer(player, new S2CMazeResultPayload(
                        false, 0f, 0, "glory_forge.msg.maze_expired"));
            }
        });
    }
}
