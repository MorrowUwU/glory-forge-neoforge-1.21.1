package com.morrow.glorymod.refine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.part.GemInlay;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class RefineSupportTest {

    @Test
    void gemCatalogParsesValidLinesAndIgnoresMalformedOnes() {
        Map<ResourceLocation, GemCatalog.GemDef> map = GemCatalog.parseDefinitions(List.of(
                "minecraft:diamond=attack:2.5,durability:30",
                "bad line without equals",
                "minecraft:emerald=durability:abc",
                "not a namespace id=attack:1",
                "minecraft:lapis_lazuli=durability:25,weight:-0.3",
                "minecraft:amethyst_shard=attack:999999")); // 数值超范围过滤
        assertTrue(map.containsKey(ResourceLocation.withDefaultNamespace("diamond")));
        assertEquals(2.5, map.get(ResourceLocation.withDefaultNamespace("diamond")).attributes().get("attack"), 1e-9);
        assertTrue(map.containsKey(ResourceLocation.withDefaultNamespace("lapis_lazuli")));
        assertFalse(map.containsKey(ResourceLocation.withDefaultNamespace("emerald")));
        assertTrue(GemCatalog.defaultDefinitionLines().size() >= 4);
        assertFalse(GemCatalog.parseDefinitions(GemCatalog.defaultDefinitionLines()).isEmpty());
    }

    @Test
    void partStateCodecRoundTripsGemsAndDecodesLegacyWithoutGems() {
        PartState original = new PartState("blade", "blade",
                ResourceLocation.fromNamespaceAndPath("glory_forge", "blade_tpl"), "cube", 1000,
                List.of(), List.of(), TransformData.IDENTITY, false, null, List.of(),
                List.of(new GemInlay(ResourceLocation.withDefaultNamespace("diamond"), "钻石", Map.of("attack", 2.5))));

        JsonObject encoded = PartState.CODEC.encodeStart(JsonOps.INSTANCE, original).result().orElseThrow().getAsJsonObject();
        PartState decoded = PartState.CODEC.parse(JsonOps.INSTANCE, encoded).result().orElseThrow();
        assertEquals(1, decoded.gems().size());
        assertEquals("钻石", decoded.gems().get(0).label());
        assertEquals(2.5, decoded.gems().get(0).attributes().get("attack"), 1e-9);

        // 旧存档/旧蓝图 JSON 不含 gems 字段 → 解码为空列表且不抛错
        encoded.remove("gems");
        PartState legacy = PartState.CODEC.parse(JsonOps.INSTANCE, encoded).result().orElseThrow();
        assertEquals(List.of(), legacy.gems());
        assertEquals("blade", legacy.partId());
    }

    @Test
    void gemAttributeSumMergesSameAttributeKeys() {
        List<GemInlay> gems = List.of(
                new GemInlay(ResourceLocation.withDefaultNamespace("diamond"), "钻石", Map.of("attack", 2.5, "durability", 30.0)),
                new GemInlay(ResourceLocation.withDefaultNamespace("diamond"), "钻石", Map.of("attack", 1.5)));
        Map<String, Double> sum = GemInlay.sumAttributes(gems);
        assertEquals(4.0, sum.get("attack"), 1e-9);
        assertEquals(30.0, sum.get("durability"), 1e-9);
    }

    @Test
    void cleanInscriptionStripsControlFormattingAndTruncatesLength() {
        String raw = "  §c神§l锋\n之刃\r\t测试1234567890  ";
        String cleaned = WeaponRefineService.cleanInscription(raw, 8);
        assertEquals("神锋之刃测试", cleaned);
        assertEquals("神锋之刃测试12", WeaponRefineService.cleanInscription(raw, 10));

        assertEquals("", WeaponRefineService.cleanInscription("§c\n\r", 24));
        assertEquals("abc", WeaponRefineService.cleanInscription("abc", 10));
        assertEquals("", WeaponRefineService.cleanInscription("", 24));
    }
}
