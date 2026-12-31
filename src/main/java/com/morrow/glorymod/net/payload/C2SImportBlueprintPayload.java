package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.blueprint.BlueprintIO;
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

/** C2S：上传客户端本地 .gfblueprint ZIP 字节到当前打开的工作台会话（上限 2MB，服务端 BlueprintIO 严格校验）。 */
public record C2SImportBlueprintPayload(byte[] zip) implements CustomPacketPayload {

    public static final Type<C2SImportBlueprintPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "import_blueprint"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SImportBlueprintPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.byteArray(BlueprintIO.MAX_ZIP_BYTES), C2SImportBlueprintPayload::zip,
                    C2SImportBlueprintPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SImportBlueprintPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            WeaponWorkbenchBlockEntity be = NetGuards.workbench(player);
            if (be != null) {
                BlueprintService.importZip(player, be, payload.zip());
            }
        });
    }
}
