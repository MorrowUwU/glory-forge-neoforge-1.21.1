package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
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
 * C2S：取消当前工作台界面里未完成的迷宫/替换迷宫/打磨挑战。
 * attemptId &gt; 0 时只取消匹配的尝试；&lt;= 0 取消当前全部暂存挑战（仍受菜单、距离、限速守卫约束）。
 */
public record C2SCancelChallengePayload(int attemptId) implements CustomPacketPayload {

    public static final Type<C2SCancelChallengePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "cancel_challenge"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SCancelChallengePayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, C2SCancelChallengePayload::attemptId,
                    C2SCancelChallengePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SCancelChallengePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            WeaponWorkbenchBlockEntity be = NetGuards.workbench(player);
            if (be != null) {
                be.cancelPendingChallenges(payload.attemptId(), true);
            }
        });
    }
}
