package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.client.ui.ClientWorkbenchUI;
import com.morrow.glorymod.replace.AttrDiff;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C：替换结果（M5）。成功时带替换前/后属性 diff；失败时 ok=false（原因随后由 notice 给出）。
 */
public record S2CReplaceResultPayload(boolean ok, String partId, float quality, boolean polishReset,
                                      List<AttrDiff> diffs) implements CustomPacketPayload {

    public static final int MAX_ID_BYTES = 64;
    public static final int MAX_ATTR_BYTES = 64;
    public static final int MAX_DIFFS = 32;

    public static final Type<S2CReplaceResultPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "replace_result"));

    public static final StreamCodec<FriendlyByteBuf, S2CReplaceResultPayload> STREAM_CODEC = StreamCodec.of(
            (FriendlyByteBuf buf, S2CReplaceResultPayload p) -> {
                buf.writeBoolean(p.ok);
                buf.writeUtf(p.partId, MAX_ID_BYTES);
                buf.writeFloat(p.quality);
                buf.writeBoolean(p.polishReset);
                List<AttrDiff> list = p.diffs == null ? List.of() : p.diffs;
                int n = Math.min(list.size(), MAX_DIFFS);
                buf.writeVarInt(n);
                for (int i = 0; i < n; i++) {
                    AttrDiff d = list.get(i);
                    buf.writeUtf(d.attribute(), MAX_ATTR_BYTES);
                    buf.writeDouble(d.before());
                    buf.writeDouble(d.after());
                    buf.writeDouble(d.delta());
                }
            },
            (FriendlyByteBuf buf) -> {
                boolean ok = buf.readBoolean();
                String partId = buf.readUtf(MAX_ID_BYTES);
                float quality = buf.readFloat();
                boolean polishReset = buf.readBoolean();
                int raw = buf.readVarInt();
                int n = Math.max(0, Math.min(raw, MAX_DIFFS));
                List<AttrDiff> diffs = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    diffs.add(new AttrDiff(buf.readUtf(MAX_ATTR_BYTES), buf.readDouble(), buf.readDouble(), buf.readDouble()));
                }
                return new S2CReplaceResultPayload(ok, partId, quality, polishReset, List.copyOf(diffs));
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(S2CReplaceResultPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().level().isClientSide()) {
                ClientWorkbenchUI.onReplaceResult(payload);
            }
        });
    }
}
