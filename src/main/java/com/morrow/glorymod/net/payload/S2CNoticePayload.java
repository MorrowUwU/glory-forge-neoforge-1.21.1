package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.client.ui.ClientWorkbenchUI;
import java.nio.charset.StandardCharsets;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** S2C：通用提示（服务端校验失败原因 / 填充/替换/形态/打磨反馈）。messageKey 为翻译 key，detail 为附带文本（可为空）。 */
public record S2CNoticePayload(String messageKey, String detail, boolean error) implements CustomPacketPayload {

    /** 单字段 UTF-8 上限（字节）：messageKey 与 detail 各自 ≤ 256。 */
    public static final int MAX_STRING_BYTES = 256;

    // M7 加固：在构造阶段按 UTF-8 字节安全截断，保证 writeUtf(..., 256) 永不因超长字符串抛异常（避免服务端发包崩溃）。
    public S2CNoticePayload {
        messageKey = truncateUtf8(messageKey, MAX_STRING_BYTES);
        detail = truncateUtf8(detail, MAX_STRING_BYTES);
    }

    static String truncateUtf8(String value, int maxBytes) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= maxBytes) {
            return value;
        }
        int used = 0;
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); ) {
            int cp = value.codePointAt(i);
            int chars = Character.charCount(cp);
            int cpBytes = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
            if (used + cpBytes > maxBytes) {
                break;
            }
            used += cpBytes;
            out.appendCodePoint(cp);
            i += chars;
        }
        return out.toString();
    }

    public static final Type<S2CNoticePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "notice"));

    // 注意：必须使用 writeUtf/readUtf（带 VarInt 长度前缀），不要用 Netty 原语 writeCharSequence/readCharSequence
    // （后者不带长度前缀、按字节数读，读写不对称，会在接收端解码失败并断开连接）。
    public static final StreamCodec<FriendlyByteBuf, S2CNoticePayload> STREAM_CODEC = StreamCodec.of(
            (FriendlyByteBuf buf, S2CNoticePayload p) -> {
                buf.writeUtf(p.messageKey, MAX_STRING_BYTES);
                buf.writeUtf(p.detail, MAX_STRING_BYTES);
                buf.writeBoolean(p.error);
            },
            (FriendlyByteBuf buf) -> new S2CNoticePayload(
                    buf.readUtf(MAX_STRING_BYTES),
                    buf.readUtf(MAX_STRING_BYTES),
                    buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(S2CNoticePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().level().isClientSide()) {
                ClientWorkbenchUI.onNotice(payload);
            }
        });
    }
}
