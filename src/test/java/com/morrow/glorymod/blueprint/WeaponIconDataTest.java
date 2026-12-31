package com.morrow.glorymod.blueprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;
import org.junit.jupiter.api.Test;

/** 自定义 2D 物品图标 PNG 校验与 Base64 编解码测试。 */
class WeaponIconDataTest {

    private static byte[] fakePng(int width, int height, int totalSize) {
        byte[] b = new byte[Math.max(24, totalSize)];
        byte[] sig = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        System.arraycopy(sig, 0, b, 0, 8);
        b[8] = 0; b[9] = 0; b[10] = 0; b[11] = 13; // IHDR length
        b[12] = 'I'; b[13] = 'H'; b[14] = 'D'; b[15] = 'R';
        b[16] = (byte) (width >>> 24); b[17] = (byte) (width >>> 16); b[18] = (byte) (width >>> 8); b[19] = (byte) width;
        b[20] = (byte) (height >>> 24); b[21] = (byte) (height >>> 16); b[22] = (byte) (height >>> 8); b[23] = (byte) height;
        return b;
    }

    @Test
    void acceptsValidPngHeaderWithinLimits() {
        byte[] png = fakePng(64, 64, 128);
        String b64 = WeaponIconData.encodeValidated(png);
        WeaponIconData.Info info = WeaponIconData.decodeAndValidate(b64);
        assertEquals(64, info.width());
        assertEquals(64, info.height());
        assertTrue(info.bytes().length <= WeaponIconData.MAX_BYTES);

        // 非方形也允许（显示时保持比例/居中由渲染处理）
        WeaponIconData.Info wide = WeaponIconData.decodeAndValidate(
                Base64.getEncoder().encodeToString(fakePng(128, 32, 64)));
        assertEquals(128, wide.width());
        assertEquals(32, wide.height());
    }

    @Test
    void rejectsInvalidSignatureDimensionsAndOversize() {
        assertThrows(IllegalArgumentException.class, () -> WeaponIconData.validateBytes(new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> WeaponIconData.validateBytes(new byte[]{1, 2, 3}));

        byte[] notPng = fakePng(32, 32, 64);
        notPng[1] = 'X';
        assertThrows(IllegalArgumentException.class, () -> WeaponIconData.validateBytes(notPng));

        assertThrows(IllegalArgumentException.class, () -> WeaponIconData.validateBytes(fakePng(129, 64, 64)));
        assertThrows(IllegalArgumentException.class, () -> WeaponIconData.validateBytes(fakePng(0, 64, 64)));
        assertThrows(IllegalArgumentException.class,
                () -> WeaponIconData.validateBytes(fakePng(32, 32, WeaponIconData.MAX_BYTES + 1)));

        assertThrows(IllegalArgumentException.class, () -> WeaponIconData.decodeAndValidate("%%%"));
        assertThrows(IllegalArgumentException.class, () -> WeaponIconData.decodeAndValidate(""));
    }

    @Test
    void blueprintIconIconSurvivesEditsAndJsonRoundTrip() throws Exception {
        com.morrow.glorymod.config.data.GloryData.setMaterials(java.util.Map.of());
        com.morrow.glorymod.config.data.GloryData.setPartTemplates(java.util.Map.of());
        com.morrow.glorymod.config.data.GloryData.setWeaponTypes(java.util.Map.of());
        Blueprint bp = BlueprintEdits.createEmpty(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("glory_forge", "icon_bp"),
                "图标测试", net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("glory_forge", "sword"));
        assertEquals("", bp.manifest().iconPng(), "默认无图标");
        String b64 = WeaponIconData.encodeValidated(fakePng(32, 32, 96));
        Blueprint withIcon = BlueprintEdits.withIcon(bp, b64).orElseThrow();
        assertEquals(b64, withIcon.manifest().iconPng());

        // 其它编辑保留图标
        Blueprint renamed = BlueprintEdits.renameBlueprint(withIcon, "新名字").orElseThrow();
        assertEquals(b64, renamed.manifest().iconPng(), "重命名保留图标");
        assertEquals("", BlueprintEdits.withIcon(withIcon, "").orElseThrow().manifest().iconPng(), "空串清除图标");

        // JSON 往返保留图标
        String json = BlueprintIO.toJsonString(withIcon);
        assertTrue(json.contains("iconPng"));
        Blueprint decoded = BlueprintIO.fromJsonString(json).orElseThrow();
        assertNotNull(decoded.manifest().iconPng());
        assertEquals(b64, decoded.manifest().iconPng());
        // 旧 JSON（无 iconPng 字段）兼容为空串
        String legacy = json.contains(",\"iconPng\":\"")
                ? json.replaceFirst(",\"iconPng\":\"[^\"]*\"", "")
                : json.replaceFirst("\"iconPng\":\"[^\"]*\",?", "");
        Blueprint legacyDecoded = BlueprintIO.fromJsonString(legacy).orElseThrow();
        assertEquals("", legacyDecoded.manifest().iconPng());
    }
}
