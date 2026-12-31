package com.morrow.glorymod.net;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.morrow.glorymod.net.payload.S2CMazeResultPayload;
import com.morrow.glorymod.net.payload.S2CNoticePayload;
import com.morrow.glorymod.net.payload.S2CReplaceResultPayload;
import com.morrow.glorymod.replace.AttrDiff;
import java.util.List;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

/**
 * S2C 包编解码往返测试：防止“写读不对称”导致客户端解码失败断线
 * （例如 Netty 原语 writeCharSequence/readCharSequence 不带长度前缀，不能用）。
 */
class PayloadCodecTest {

    private static ByteBuf encodeNotice(S2CNoticePayload payload) {
        ByteBuf raw = Unpooled.buffer();
        FriendlyByteBuf buf = new FriendlyByteBuf(raw);
        S2CNoticePayload.STREAM_CODEC.encode(buf, payload);
        return raw;
    }

    @Test
    void noticeRoundTripsAsciiAndEmptyDetail() {
        S2CNoticePayload original = new S2CNoticePayload("glory_forge.msg.polish_used", "", true);
        ByteBuf raw = encodeNotice(original);
        S2CNoticePayload decoded = S2CNoticePayload.STREAM_CODEC.decode(new FriendlyByteBuf(raw));
        assertEquals(original, decoded);
        assertEquals(0, raw.readableBytes());
    }

    @Test
    void noticeRoundTripsLongUtf8DetailAndChineseMessages() {
        String detail = "quality=1.00 tier=3 elapsed=950ms 中文细节 " + "x".repeat(100);
        S2CNoticePayload original = new S2CNoticePayload("glory_forge.msg.polish_done", detail, false);
        ByteBuf raw = encodeNotice(original);
        // 接收端独立重建缓冲区（模拟网络切分），只保留编码后的可读字节
        byte[] bytes = new byte[raw.readableBytes()];
        raw.readBytes(bytes);
        ByteBuf copy = Unpooled.wrappedBuffer(bytes);
        S2CNoticePayload decoded = S2CNoticePayload.STREAM_CODEC.decode(new FriendlyByteBuf(copy));
        assertEquals(original, decoded);
        assertEquals(0, copy.readableBytes());
    }

    @Test
    void oversizedNoticeIsTruncatedSafelyOnConstruction() {
        // M7 加固：超长 detail 不再让 writeUtf 抛异常，而是在构造时按 UTF-8 字节安全截断
        S2CNoticePayload tooLong = new S2CNoticePayload("k".repeat(300), "y".repeat(400), true);
        assertEquals(S2CNoticePayload.MAX_STRING_BYTES, tooLong.messageKey().length());
        assertEquals(S2CNoticePayload.MAX_STRING_BYTES, tooLong.detail().length());
        ByteBuf raw = encodeNotice(tooLong);
        S2CNoticePayload decoded = S2CNoticePayload.STREAM_CODEC.decode(new FriendlyByteBuf(raw));
        assertEquals(tooLong, decoded);
        assertEquals(0, raw.readableBytes());

        // 多字节中文：不切断字符、按字节 ≤ 256 截断
        S2CNoticePayload chinese = new S2CNoticePayload("glory_forge.msg.busy", "中".repeat(200), true);
        byte[] utf8 = chinese.detail().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(true, utf8.length <= S2CNoticePayload.MAX_STRING_BYTES);
        assertEquals(0, chinese.detail().length() % 1);
        assertEquals('中', chinese.detail().charAt(chinese.detail().length() - 1));
        ByteBuf raw2 = encodeNotice(chinese);
        assertEquals(chinese, S2CNoticePayload.STREAM_CODEC.decode(new FriendlyByteBuf(raw2)));
        assertEquals(0, raw2.readableBytes());
    }

    @Test
    void mazeResultRoundTrips() {
        S2CMazeResultPayload original = new S2CMazeResultPayload(true, 0.85f, 3, "glory_forge.msg.assembled");
        ByteBuf raw = Unpooled.buffer();
        FriendlyByteBuf buf = new FriendlyByteBuf(raw);
        S2CMazeResultPayload.STREAM_CODEC.encode(buf, original);
        S2CMazeResultPayload decoded = S2CMazeResultPayload.STREAM_CODEC.decode(new FriendlyByteBuf(raw));
        assertEquals(original, decoded);
        assertEquals(0, raw.readableBytes());
    }

    @Test
    void replaceResultRoundTripsWithDiffs() {
        S2CReplaceResultPayload original = new S2CReplaceResultPayload(true, "blade", 0.85f, true, List.of(
                new AttrDiff("attack", 2.4, 2.572, 0.172),
                new AttrDiff("durability", 100.0, 95.25, -4.75),
                new AttrDiff("attackSpeed", -2.4, -2.4, 0.0)));
        ByteBuf raw = Unpooled.buffer();
        FriendlyByteBuf buf = new FriendlyByteBuf(raw);
        S2CReplaceResultPayload.STREAM_CODEC.encode(buf, original);
        S2CReplaceResultPayload decoded = S2CReplaceResultPayload.STREAM_CODEC.decode(new FriendlyByteBuf(raw));
        assertEquals(original, decoded);
        assertEquals(0, raw.readableBytes());
        assertEquals(3, decoded.diffs().size());

        // 失败结果（无 diff）也要能往返
        S2CReplaceResultPayload fail = new S2CReplaceResultPayload(false, "", 0f, false, List.of());
        ByteBuf raw2 = Unpooled.buffer();
        S2CReplaceResultPayload.STREAM_CODEC.encode(new FriendlyByteBuf(raw2), fail);
        assertEquals(fail, S2CReplaceResultPayload.STREAM_CODEC.decode(new FriendlyByteBuf(raw2)));
        assertEquals(0, raw2.readableBytes());
    }

    @Test
    void cancelChallengeRoundTripsForAllSentinelIds() {
        int[] ids = {0, 1, 42, -1, Integer.MAX_VALUE, Integer.MIN_VALUE};
        for (int id : ids) {
            com.morrow.glorymod.net.payload.C2SCancelChallengePayload original =
                    new com.morrow.glorymod.net.payload.C2SCancelChallengePayload(id);
            ByteBuf raw = Unpooled.buffer();
            net.minecraft.network.RegistryFriendlyByteBuf enc =
                    new net.minecraft.network.RegistryFriendlyByteBuf(raw,
                            net.minecraft.core.RegistryAccess.EMPTY);
            com.morrow.glorymod.net.payload.C2SCancelChallengePayload.STREAM_CODEC.encode(enc, original);
            net.minecraft.network.RegistryFriendlyByteBuf dec =
                    new net.minecraft.network.RegistryFriendlyByteBuf(raw,
                            net.minecraft.core.RegistryAccess.EMPTY);
            com.morrow.glorymod.net.payload.C2SCancelChallengePayload decoded =
                    com.morrow.glorymod.net.payload.C2SCancelChallengePayload.STREAM_CODEC.decode(dec);
            assertEquals(original, decoded);
            assertEquals(0, raw.readableBytes());
        }
    }

    @Test
    void refineWeaponPayloadRoundTripsUtf8AndClampsIndex() {
        var original = new com.morrow.glorymod.net.payload.C2SRefineWeaponPayload(
                "socket_gem", "blade", net.minecraft.resources.ResourceLocation.withDefaultNamespace("diamond"),
                0, "神锋§c铭刻");
        ByteBuf raw = Unpooled.buffer();
        new net.minecraft.network.RegistryFriendlyByteBuf(raw, net.minecraft.core.RegistryAccess.EMPTY);
        com.morrow.glorymod.net.payload.C2SRefineWeaponPayload.STREAM_CODEC.encode(
                new net.minecraft.network.RegistryFriendlyByteBuf(raw, net.minecraft.core.RegistryAccess.EMPTY), original);
        var decoded = com.morrow.glorymod.net.payload.C2SRefineWeaponPayload.STREAM_CODEC.decode(
                new net.minecraft.network.RegistryFriendlyByteBuf(raw, net.minecraft.core.RegistryAccess.EMPTY));
        assertEquals(original, decoded);
        assertEquals(0, raw.readableBytes());

        // index 上下限与 null 字段保护
        var clamped = new com.morrow.glorymod.net.payload.C2SRefineWeaponPayload(null, null, null, 999, null);
        org.junit.jupiter.api.Assertions.assertEquals(-1, new com.morrow.glorymod.net.payload.C2SRefineWeaponPayload(
                "", "", null, -99, "").index());
        org.junit.jupiter.api.Assertions.assertEquals(64, clamped.index());
        ByteBuf raw2 = Unpooled.buffer();
        com.morrow.glorymod.net.payload.C2SRefineWeaponPayload.STREAM_CODEC.encode(
                new net.minecraft.network.RegistryFriendlyByteBuf(raw2, net.minecraft.core.RegistryAccess.EMPTY), clamped);
        assertEquals(clamped, com.morrow.glorymod.net.payload.C2SRefineWeaponPayload.STREAM_CODEC.decode(
                new net.minecraft.network.RegistryFriendlyByteBuf(raw2, net.minecraft.core.RegistryAccess.EMPTY)));
        assertEquals(0, raw2.readableBytes());
    }
}
