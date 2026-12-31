package com.morrow.glorymod.part;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class GemInlayTest {

    @Test
    void codecPersistsGemTypeModelTextureAndPlacement() {
        ResourceLocation diamond = ResourceLocation.withDefaultNamespace("diamond");
        GemInlay gem = new GemInlay(diamond, "钻石", Map.of("attack", 2.5), -1,
                "octagon8", "minecraft:textures/item/diamond.png", 3, 0.25f, 0.75f, 1.5f);
        JsonObject json = GemInlay.CODEC.encodeStart(JsonOps.INSTANCE, gem).result().orElseThrow().getAsJsonObject();
        assertEquals("minecraft:diamond", json.get("itemId").getAsString());
        assertEquals("octagon8", json.get("model").getAsString());
        assertEquals("minecraft:textures/item/diamond.png", json.get("texture").getAsString());
        assertEquals(3, json.get("face").getAsInt());
        assertEquals(0.25f, json.get("u").getAsFloat(), 1e-6f);
        assertEquals(0.75f, json.get("v").getAsFloat(), 1e-6f);
        assertEquals(1.5f, json.get("size").getAsFloat(), 1e-6f);

        GemInlay back = GemInlay.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow();
        assertEquals(gem, back);
        assertEquals(false, back.legacySticker());
        assertEquals(3, back.faceIndex());
        assertEquals(0.25f, back.placeU(), 1e-6f);
        assertEquals(0.75f, back.placeV(), 1e-6f);
        assertEquals(1.5f, back.size(), 1e-6f, "大小倍率持久化");
        // 大小倍率越界自动钳制到 [0.4, 2.0]
        assertEquals(GemInlay.MAX_SIZE, new GemInlay(diamond, "钻石", Map.of(), -1, "", "", 0, .5f, .5f, 99f).size(), 1e-6f);
        assertEquals(GemInlay.MIN_SIZE, new GemInlay(diamond, "钻石", Map.of(), -1, "", "", 0, .5f, .5f, 0.01f).size(), 1e-6f);
    }

    @Test
    void legacyPointDataDecodesAndMapsBackToFaceGridCenter() {
        // 旧存档只有 itemId/label/attributes/point：缺省 model/texture/face 保持贴纸兼容
        String legacy = "{\"itemId\":\"minecraft:emerald\",\"label\":\"绿宝石\",\"attributes\":{\"durability\":50.0},\"point\":213}";
        GemInlay gem = GemInlay.CODEC.parse(JsonOps.INSTANCE,
                com.google.gson.JsonParser.parseString(legacy)).result().orElseThrow();
        assertTrue(gem.legacySticker());
        assertEquals(2, gem.faceIndex());
        // point%100=13 -> 列 3 / 行 2，取 5×5 格中心
        assertEquals((3 + 0.5f) / 5f, gem.placeU(), 1e-6f);
        assertEquals((2 + 0.5f) / 5f, gem.placeV(), 1e-6f);
        assertEquals("", gem.model());
        assertEquals("", gem.texture());
    }

    @Test
    void threeArgConstructorDefaultsToCenterOfFirstFaceWithStylePreset() {
        GemInlay gem = new GemInlay(ResourceLocation.withDefaultNamespace("diamond"), "钻石", Map.of("attack", 2.5));
        assertEquals(0, gem.face());
        assertEquals(0.5f, gem.u(), 1e-6f);
        assertEquals(0.5f, gem.v(), 1e-6f);
        assertEquals("octagon8", gem.model());
        assertEquals("minecraft:textures/item/diamond.png", gem.texture());
        assertEquals(false, gem.legacySticker());
        assertEquals(1f, gem.size(), 1e-6f, "默认大小倍率 1.0");
    }
}
