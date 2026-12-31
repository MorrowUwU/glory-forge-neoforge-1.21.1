package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.net.NetGuards;
import com.morrow.glorymod.polish.PolishService;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S：提交九宫格点击序列（M4）。
 *
 * @param attemptId 服务端下发的打磨挑战 id
 * @param order     被点击的格子下标序列（应为 9 项；服务端按 seed 严格校验 1→9 的顺序）
 * @param elapsedMs 客户端自测用时（只写日志，服务端以 tick 计算为准）
 */
public record C2SSubmitPolishPayload(int attemptId, byte[] order, int elapsedMs) implements CustomPacketPayload {

    /** 点击序列上限：正确长度恰为 9，放宽到 16 以便服务端能拒绝而非解码崩溃。 */
    public static final int MAX_ORDER_BYTES = 16;

    public static final Type<C2SSubmitPolishPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "submit_polish"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SSubmitPolishPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, C2SSubmitPolishPayload::attemptId,
            ByteBufCodecs.byteArray(MAX_ORDER_BYTES), C2SSubmitPolishPayload::order,
            ByteBufCodecs.VAR_INT, C2SSubmitPolishPayload::elapsedMs,
            C2SSubmitPolishPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SSubmitPolishPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            WeaponWorkbenchBlockEntity be = NetGuards.workbench(player);
            if (be != null) {
                PolishService.submit(player, be, payload.attemptId(), payload.order(), payload.elapsedMs());
            }
        });
    }
}
