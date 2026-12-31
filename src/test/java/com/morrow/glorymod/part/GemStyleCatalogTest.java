package com.morrow.glorymod.part;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class GemStyleCatalogTest {

    private static final ResourceLocation DIAMOND = ResourceLocation.withDefaultNamespace("diamond");
    private static final ResourceLocation AMETHYST = ResourceLocation.withDefaultNamespace("amethyst_shard");
    private static final ResourceLocation QUARTZ = ResourceLocation.withDefaultNamespace("quartz");
    private static final ResourceLocation ECHO = ResourceLocation.withDefaultNamespace("echo_shard");

    @Test
    void diamondDefaultsToBlueOctagonCutWithDiamondTexture() {
        GemStyle style = GemStyleCatalog.resolve(DIAMOND, List.of());
        assertEquals("octagon8", style.model());
        assertEquals(ResourceLocation.withDefaultNamespace("textures/item/diamond.png"), style.texture());
        assertEquals(0xFF64B5F6, style.tintArgb());
        assertEquals(0.20f, style.scale(), 1e-5f);
        assertEquals(0.25f, style.uMin(), 1e-5f);
        assertEquals(0.25f, style.vMin(), 1e-5f);
        assertEquals(0.75f, style.uMax(), 1e-5f);
        assertEquals(0.875f, style.vMax(), 1e-5f);
    }

    @Test
    void amethystQuartzEchoUseChosenShapesAndDedicatedTextures() {
        GemStyle amethyst = GemStyleCatalog.resolve(AMETHYST, List.of());
        assertEquals("oval", amethyst.model(), "紫水晶=椭圆形");
        assertEquals(ResourceLocation.fromNamespaceAndPath("glory_forge", "textures/item/gem_amethyst.png"), amethyst.texture());
        assertEquals(0f, amethyst.uMin(), 1e-5f);
        assertEquals(1f, amethyst.uMax(), 1e-5f);

        GemStyle quartz = GemStyleCatalog.resolve(QUARTZ, List.of());
        assertEquals("cushion", quartz.model(), "石英=垫形");
        assertEquals(ResourceLocation.fromNamespaceAndPath("glory_forge", "textures/item/gem_quartz.png"), quartz.texture());

        GemStyle echo = GemStyleCatalog.resolve(ECHO, List.of());
        assertEquals("round", echo.model(), "回响碎片=圆形");
        assertEquals(ResourceLocation.fromNamespaceAndPath("glory_forge", "textures/item/gem_echo_shard.png"), echo.texture());
        assertEquals(0f, echo.vMin(), 1e-5f);
        assertEquals(1f, echo.vMax(), 1e-5f);

        assertEquals("prism6", GemStyleCatalog.resolve(ResourceLocation.withDefaultNamespace("emerald"), List.of()).model());
        assertEquals("sphere12", GemStyleCatalog.resolve(ResourceLocation.withDefaultNamespace("lapis_lazuli"), List.of()).model());
    }

    @Test
    void allCommonShapesAreSelectableAndLabeled() {
        for (String shape : List.of("round", "oval", "emerald", "asscher", "princess", "cushion",
                "pear", "marquise", "heart", "radiant", "trillion", "baguette")) {
            assertTrue(GemStyleCatalog.SHAPES.contains(shape), "形状库应包含 " + shape);
            assertEquals(shape, GemStyleCatalog.normalizeModel(shape), "形状名应可原样配置");
            String label = GemStyleCatalog.modelLabel(shape);
            assertNotNull(label);
            assertTrue(!label.equals(shape) && !label.isBlank(), "形状应有中文名: " + shape);
            assertTrue(!GemStyleCatalog.isLegacyDefaultModelName(shape), "常见形状不应被当成旧模型迁走");
        }
        // 别名归一
        assertEquals("round", GemStyleCatalog.normalizeModel("circle"));
        assertEquals("trillion", GemStyleCatalog.normalizeModel("triangle"));
        assertEquals("baguette", GemStyleCatalog.normalizeModel("rectangular"));
        assertEquals("pear", GemStyleCatalog.normalizeModel("teardrop"));
        assertEquals("marquise", GemStyleCatalog.normalizeModel("navette"));
        assertEquals("cushion", GemStyleCatalog.normalizeModel("pillow"));
    }

    @Test
    void configCanPickAnyShapeAndVisualsForNewGemItems() {
        String line = "minecraft:diamond=model:emerald,tint:0x00FF00,scale:0.33,texture:glory_forge:textures/item/custom_gem.png,uv:0.2:0.3:0.7:0.8";
        GemStyle style = GemStyleCatalog.resolve(DIAMOND, List.of(line));
        assertEquals("emerald", style.model());
        assertEquals(ResourceLocation.fromNamespaceAndPath("glory_forge", "textures/item/custom_gem.png"), style.texture());
        assertEquals(0xFF00FF00, style.tintArgb(), "6 位颜色应补全不透明 alpha");
        assertEquals(0.33f, style.scale(), 1e-5f);
        assertEquals(0.2f, style.uMin(), 1e-5f);
        assertEquals(0.3f, style.vMin(), 1e-5f);
        assertEquals(0.7f, style.uMax(), 1e-5f);
        assertEquals(0.8f, style.vMax(), 1e-5f);
        // 未来新增的宝石材料可直接配置任意形状
        GemStyle ruby = GemStyleCatalog.resolve(ResourceLocation.fromNamespaceAndPath("mod", "ruby"),
                List.of("mod:ruby=model:marquise,scale:0.18,texture:mod:textures/item/ruby.png"));
        assertEquals("marquise", ruby.model());
        assertEquals(0.18f, ruby.scale(), 1e-5f);
    }

    @Test
    void legacySharpModelNamesAndRecordsMigrateToRoundedDefaults() {
        assertEquals("oval", GemStyleCatalog.normalizeModel("octahedron"));
        assertEquals("oval", GemStyleCatalog.normalizeModel("glory_forge:octa"));
        assertEquals("pear", GemStyleCatalog.normalizeModel("shard"));
        assertEquals("cushion", GemStyleCatalog.normalizeModel("pebble"));
        assertEquals("pear", GemStyleCatalog.normalizeModel("drop"));
        // 旧存档保存的旧默认形状迁移为对应类型当前默认
        GemStyle diamond = GemStyleCatalog.resolve(DIAMOND, List.of());
        assertEquals("octagon8", GemStyleCatalog.resolveGemModel(DIAMOND, "hemisphere12", diamond));
        assertEquals("octagon8", GemStyleCatalog.resolveGemModel(DIAMOND, "", diamond));
        assertEquals("cushion", GemStyleCatalog.resolveGemModel(QUARTZ, "pebble", null));
        assertEquals("round", GemStyleCatalog.resolveGemModel(ECHO, "drop", null));
        assertEquals("oval", GemStyleCatalog.resolveGemModel(AMETHYST, "octahedron", null));
        // 玩家新选的形状不会被迁移
        assertEquals("heart", GemStyleCatalog.resolveGemModel(DIAMOND, "heart", diamond));
        assertEquals("baguette", GemStyleCatalog.resolveGemModel(ECHO, "baguette", null));
    }

    @Test
    void legacyConfigLinesMigrateWholeLineToNewDefaults() {
        String legacy = String.join("\n",
                "minecraft:diamond=model:hemisphere12,tint:0xFF64B5F6,scale:0.20,texture:minecraft:textures/item/diamond.png",
                "minecraft:amethyst_shard=model:octahedron,tint:0xFFBA68C8,scale:0.18,texture:minecraft:textures/item/amethyst_shard.png",
                "minecraft:quartz=model:octahedron,tint:0xFFECEFF1,scale:0.18,texture:minecraft:textures/item/quartz.png",
                "minecraft:echo_shard=model:shard,tint:0xFF4DB6AC,scale:0.18,texture:minecraft:textures/item/echo_shard.png",
                "minecraft:emerald=model:prism6,tint:0xFF66BB6A,scale:0.19,texture:minecraft:textures/item/emerald.png");
        Map<ResourceLocation, GemStyle> parsed = GemStyleCatalog.parse(List.of(legacy.split("\n")));
        assertEquals("octagon8", parsed.get(DIAMOND).model());
        assertEquals("oval", parsed.get(AMETHYST).model());
        assertEquals(ResourceLocation.fromNamespaceAndPath("glory_forge", "textures/item/gem_amethyst.png"),
                parsed.get(AMETHYST).texture(), "旧配置行应整体迁移到新贴图");
        assertEquals("cushion", parsed.get(QUARTZ).model());
        assertEquals("round", parsed.get(ECHO).model());
        assertEquals("prism6", parsed.get(ResourceLocation.withDefaultNamespace("emerald")).model());
    }

    @Test
    void invalidLinesAndUnknownGemsFallBackToGenericStyle() {
        List<String> lines = List.of("bad-line", "minecraft:emerald=model:unknown_model,tint:zzz,scale:notanumber");
        GemStyle emerald = GemStyleCatalog.resolve(ResourceLocation.withDefaultNamespace("emerald"), lines);
        assertEquals("oval", emerald.model());
        assertEquals(0.19f, emerald.scale(), 1e-5f);
        GemStyle unknown = GemStyleCatalog.resolve(ResourceLocation.fromNamespaceAndPath("custom", "ruby"), lines);
        assertEquals("oval", unknown.model());
        assertEquals(ResourceLocation.fromNamespaceAndPath("custom", "textures/item/ruby.png"), unknown.texture());
        assertEquals(0xFF64B5F6, GemStyleCatalog.resolve(DIAMOND, null).tintArgb());
    }

    @Test
    void defaultStyleLinesRoundTrip() {
        var styles = GemStyleCatalog.parse(GemStyleCatalog.defaultStyleLines());
        assertTrue(styles.containsKey(DIAMOND));
        assertTrue(styles.containsKey(ResourceLocation.withDefaultNamespace("emerald")));
        for (String model : List.of("octagon8", "prism6", "oval", "cushion", "round", "sphere12")) {
            assertTrue(styles.values().stream().anyMatch(s -> s.model().equals(model)), "默认配置应覆盖模型 " + model);
        }
        for (String shape : GemStyleCatalog.SHAPES) {
            assertNotNull(GemStyleCatalog.modelLabel(shape));
        }
    }
}
