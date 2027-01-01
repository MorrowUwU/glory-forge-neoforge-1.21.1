package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.blueprint.BlueprintService;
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
 * C2S：蓝图编辑器结构化操作包（op 白名单 + JSON 参数，统一走 NetGuards 限速与 BlueprintService 校验）。
 * op 长度 ≤ 32，json 长度 ≤ 600,000 字符（restore_snapshot 内部再限 500,000）。
 */
public record C2SBlueprintOpPayload(String op, String json) implements CustomPacketPayload {

    public static final Type<C2SBlueprintOpPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "blueprint_op"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SBlueprintOpPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.stringUtf8(32), C2SBlueprintOpPayload::op,
                    ByteBufCodecs.stringUtf8(1_000_000), C2SBlueprintOpPayload::json,
                    C2SBlueprintOpPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SBlueprintOpPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            WeaponWorkbenchBlockEntity be = NetGuards.workbench(player);
            if (be != null) {
                BlueprintService.applyOp(player, be, payload.op(), payload.json());
            }
        });
    }
}
