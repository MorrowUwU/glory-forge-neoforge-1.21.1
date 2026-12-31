package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.assembly.AssemblyService;
import com.morrow.glorymod.net.NetGuards;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** C2S：主动组装一次（服务端校验、扣料并发放成品）。 */
public record C2SRequestAssemblyPayload() implements CustomPacketPayload {

    public static final C2SRequestAssemblyPayload INSTANCE = new C2SRequestAssemblyPayload();

    public static final Type<C2SRequestAssemblyPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "request_assembly"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SRequestAssemblyPayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SRequestAssemblyPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            WeaponWorkbenchBlockEntity be = NetGuards.workbench(player);
            if (be != null) {
                AssemblyService.requestAssembly(player, be);
            }
        });
    }
}
