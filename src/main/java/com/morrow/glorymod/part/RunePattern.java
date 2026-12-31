package com.morrow.glorymod.part;

import java.util.Arrays;
import java.util.Base64;

/**
 * 铭文自定义纹饰：16×16 像素网格，每格 4 bit 调色盘索引（0=透明，1..15=调色盘颜色，前 10 色同建模页外观颜色，11..15 为扩展色）。
 * 256 格 → 128 字节 → Base64（172 字符）存入 {@link Finish#runeArt()}；全透明归一化为空串。
 */
public final class RunePattern {

    public static final int GRID = 16;
    public static final int CELLS = GRID * GRID;
    /** 15 色调色盘（索引 1..15）：前 10 色与建模页「外观颜色」一致，11..15 为扩展色（靛蓝/青/黄绿/棕/白）。 */
    public static final int[] PALETTE = {
            0xFF64B5F6, 0xFFFFB74D, 0xFF81C784, 0xFFE57373, 0xFFBA68C8,
            0xFF4DB6AC, 0xFFFFF176, 0xFFF06292, 0xFFCFD8DC, 0xFF78909C,
            0xFF5C6BC0, 0xFF4DD0E1, 0xFFD4E157, 0xFFA1887F, 0xFFFFFFFF};
    private static final int BYTES = CELLS / 2;
    private static final int ENCODED_LEN = 172;

    private RunePattern() {
    }

    /** 索引 → ARGB；0 或非法返回 0（透明）。 */
    public static int colorOf(int cell) {
        return cell >= 1 && cell <= PALETTE.length ? PALETTE[cell - 1] : 0;
    }

    public static boolean isBlank(int[] cells) {
        if (cells == null) return true;
        for (int i = 0; i < CELLS; i++) {
            if (i < cells.length && cells[i] != 0) return false;
        }
        return true;
    }

    public static int[] decode(String encoded) {
        int[] out = new int[CELLS];
        if (encoded == null || encoded.isEmpty()) return out;
        try {
            byte[] raw = Base64.getDecoder().decode(encoded);
            if (raw.length != BYTES) return out;
            for (int i = 0; i < CELLS; i++) {
                int b = raw[i >> 1] & 0xFF;
                int v = (i & 1) == 0 ? (b >> 4) : (b & 0x0F);
                out[i] = v <= PALETTE.length ? v : 0;
            }
        } catch (IllegalArgumentException ignored) {
            return new int[CELLS];
        }
        return out;
    }

    private static String encodeRaw(int[] cells) {
        byte[] raw = new byte[BYTES];
        for (int i = 0; i < CELLS; i++) {
            int v = cells != null && i < cells.length ? Math.max(0, Math.min(PALETTE.length, cells[i])) : 0;
            if ((i & 1) == 0) raw[i >> 1] = (byte) (v << 4);
            else raw[i >> 1] = (byte) (raw[i >> 1] | v);
        }
        return Base64.getEncoder().encodeToString(raw);
    }

    /** 编码；全透明返回空串。 */
    public static String encode(int[] cells) {
        return isBlank(cells) ? "" : encodeRaw(cells);
    }

    /**
     * 校验并规范化客户端上传的纹饰串：空/null → ""；非法（长度/Base64/格值越界）返回 null。
     */
    public static String sanitize(String encoded) {
        if (encoded == null || encoded.isEmpty()) return "";
        if (encoded.length() > ENCODED_LEN) return null;
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
        if (raw.length != BYTES) return null;
        int[] cells = new int[CELLS];
        for (int i = 0; i < CELLS; i++) {
            int b = raw[i >> 1] & 0xFF;
            int v = (i & 1) == 0 ? (b >> 4) : (b & 0x0F);
            if (v > PALETTE.length) return null;
            cells[i] = v;
        }
        return encodeRaw(cells);
    }

    public static boolean same(String a, String b) {
        if (a == null) a = "";
        if (b == null) b = "";
        return a.equals(b) || Arrays.equals(decode(a), decode(b));
    }
}
