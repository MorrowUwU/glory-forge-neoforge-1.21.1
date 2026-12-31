package com.morrow.glorymod.part;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** 自定义铭文纹饰：16×16 网格编码/校验、调色盘与 Finish 编解码兼容。 */
class RunePatternTest {

    @Test
    void encodeDecodeRoundTripAndBlankNormalizesToEmpty() {
        int[] cells = new int[RunePattern.CELLS];
        assertEquals("", RunePattern.encode(cells));
        assertTrue(RunePattern.isBlank(RunePattern.decode("")));
        assertTrue(RunePattern.isBlank(RunePattern.decode(null)));

        cells[0] = 1;
        cells[15] = 15;
        cells[16 * 8 + 7] = 5;
        cells[RunePattern.CELLS - 1] = 2;
        String enc = RunePattern.encode(cells);
        assertEquals(172, enc.length(), "256 格 × 4bit = 128 字节 → Base64 172 字符");
        assertArrayEquals(cells, RunePattern.decode(enc));
        assertEquals(enc, RunePattern.sanitize(enc));
        assertTrue(RunePattern.same(enc, RunePattern.encode(RunePattern.decode(enc))));
    }

    @Test
    void sanitizeRejectsInvalidPayloadsAndAcceptsAllExtendedColors() {
        assertNull(RunePattern.sanitize("not-base64!!"));
        assertNull(RunePattern.sanitize("AAAA"));
        // 扩展色 11..15 合法：4bit nibble 全范围有效
        int[] cells = new int[RunePattern.CELLS];
        for (int i = 1; i <= 15; i++) cells[i] = i;
        String enc = RunePattern.encode(cells);
        assertArrayEquals(cells, RunePattern.decode(enc));
        assertEquals(enc, RunePattern.sanitize(enc));
        // 超过 15 的输入编码时被 clamp 到 15
        int[] over = new int[RunePattern.CELLS];
        over[0] = 99;
        assertArrayEquals(new int[]{15}, new int[]{RunePattern.decode(RunePattern.encode(over))[0]});
    }

    @Test
    void paletteHasFifteenColorsWithOriginalTenAndFiveExtensions() {
        assertEquals(15, RunePattern.PALETTE.length);
        assertEquals(0xFF64B5F6, RunePattern.PALETTE[0]);
        assertEquals(0xFF78909C, RunePattern.PALETTE[9]);
        assertEquals(0xFF5C6BC0, RunePattern.PALETTE[10]);
        assertEquals(0xFFFFFFFF, RunePattern.PALETTE[14]);
        assertEquals(0, RunePattern.colorOf(0));
        assertEquals(RunePattern.PALETTE[0], RunePattern.colorOf(1));
        assertEquals(RunePattern.PALETTE[9], RunePattern.colorOf(10));
        assertEquals(RunePattern.PALETTE[14], RunePattern.colorOf(15));
        assertEquals(0, RunePattern.colorOf(16));
        assertEquals(0, RunePattern.colorOf(-1));
    }

    @Test
    void finishCodecKeepsRuneArtPositionAndBackfillsLegacyDefaults() {
        int[] cells = new int[RunePattern.CELLS];
        cells[5] = 3;
        cells[200] = 8;
        String enc = RunePattern.encode(cells);
        Finish f = new Finish(0.9f, 1, "裂锋", "minecraft:sharpness", 4, 0.12f, 0.93f, 22, true, false,
                enc, 3, 0.42f, 0.61f);
        var json = Finish.CODEC.encodeStart(JsonOps.INSTANCE, f).getOrThrow();
        Finish back = Finish.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(enc, back.runeArt());
        assertEquals(3, back.runeFace());
        assertEquals(0.42f, back.runeU(), 1e-6f);
        assertEquals(0.61f, back.runeV(), 1e-6f);
        assertEquals("裂锋", back.rune());

        // 旧数据缺 runeArt/runeFace/runeU/runeV → 默认空/–1/0.5（兼容旧固定贴纸渲染）
        Finish old = new Finish(0.7f, 0, "恒钢", "minecraft:unbreaking", 2, 0f, 0.8f, 105, true, true);
        var oldJson = Finish.CODEC.encodeStart(JsonOps.INSTANCE, old).getOrThrow().getAsJsonObject();
        oldJson.remove("runeArt"); oldJson.remove("runeFace"); oldJson.remove("runeU"); oldJson.remove("runeV");
        Finish legacy = Finish.CODEC.parse(JsonOps.INSTANCE, oldJson).getOrThrow();
        assertEquals("", legacy.runeArt());
        assertEquals(-1, legacy.runeFace());
        assertEquals(0.5f, legacy.runeU(), 1e-6f);
        assertEquals(0.5f, legacy.runeV(), 1e-6f);
        assertFalse(Arrays.stream(cells).allMatch(v -> v == 0));
    }
}
