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
 * C2S：请求对某部件开始打磨九宫格（M4）。
 * 服务端校验：工作台守卫 → 会话阶段 EDITING → 无进行中挑战 → 部件存在 → 该部件尚未打磨（槽位不可恢复）。
 */
public record C2SRequestPolishStartPayload(String partId) implements CustomPacketPayload {

    public static final Type<C2SRequestPolishStartPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "request_polish_start"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SRequestPolishStartPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, C2SRequestPolishStartPayload::partId,
            C2SRequestPolishStartPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SRequestPolishStartPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            WeaponWorkbenchBlockEntity be = NetGuards.workbench(player);
            if (be != null) {
                PolishService.requestStart(player, be, payload.partId());
            }
        });
    }
}
