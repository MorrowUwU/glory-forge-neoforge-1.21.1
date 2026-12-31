package com.morrow.glorymod.blueprint;

import java.util.Base64;

/**
 * 蓝图自定义 2D 物品图标（PNG）的纯函数校验工具（服务端与客户端共用）：
 * 限制解码后 ≤ {@value #MAX_BYTES} 字节、PNG 签名 + IHDR 尺寸 1~{@value #MAX_DIMENSION} 像素，
 * 防止超大图片撑爆蓝图/NBT 或动态纹理。
 */
public final class WeaponIconData {

    /** PNG 原始字节上限（Base64 约 43.7KB，仍在蓝图 JSON/网络包限制内）。 */
    public static final int MAX_BYTES = 32 * 1024;
    /** 图标长/宽上限（显示为 16×16 图标，建议 64×64 以内）。 */
    public static final int MAX_DIMENSION = 128;
    private static final int MAX_BASE64_CHARS = (MAX_BYTES * 4 / 3) + 16;
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    private WeaponIconData() {
    }

    public record Info(int width, int height, byte[] bytes) {
    }

    /** 校验原始 PNG 字节并返回尺寸信息；不合法时抛 {@link IllegalArgumentException}。 */
    public static Info validateBytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("图标文件为空");
        }
        if (bytes.length > MAX_BYTES) {
            throw new IllegalArgumentException("图标文件过大（最大 " + (MAX_BYTES / 1024) + "KB）");
        }
        if (bytes.length < 24) {
            throw new IllegalArgumentException("不是有效的 PNG 图片");
        }
        for (int i = 0; i < PNG_SIGNATURE.length; i++) {
            if (bytes[i] != PNG_SIGNATURE[i]) {
                throw new IllegalArgumentException("图标必须是 PNG 图片");
            }
        }
        // 签名后第一个块必须是 IHDR（长度 13，类型 "IHDR"，随后 4 字节宽 + 4 字节高）
        if (readIntBE(bytes, 8) != 13
                || bytes[12] != 'I' || bytes[13] != 'H' || bytes[14] != 'D' || bytes[15] != 'R') {
            throw new IllegalArgumentException("PNG 缺少 IHDR 头");
        }
        int width = readIntBE(bytes, 16);
        int height = readIntBE(bytes, 20);
        if (width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
            throw new IllegalArgumentException("图标尺寸需在 1~" + MAX_DIMENSION + " 像素之间（当前 "
                    + Math.max(0, width) + "×" + Math.max(0, height) + "）");
        }
        return new Info(width, height, bytes);
    }

    /** 校验并返回规范化 Base64 字符串。 */
    public static String encodeValidated(byte[] bytes) {
        Info info = validateBytes(bytes);
        return Base64.getEncoder().encodeToString(info.bytes());
    }

    /** 解码并校验 Base64 PNG；不合法时抛 {@link IllegalArgumentException}。 */
    public static Info decodeAndValidate(String base64) {
        if (base64 == null || base64.isEmpty()) {
            throw new IllegalArgumentException("图标数据为空");
        }
        if (base64.length() > MAX_BASE64_CHARS) {
            throw new IllegalArgumentException("图标数据过大");
        }
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("图标数据不是有效的 Base64");
        }
        return validateBytes(raw);
    }

    private static int readIntBE(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
    }
}
