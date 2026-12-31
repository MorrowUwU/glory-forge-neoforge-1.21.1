package com.morrow.glorymod.material;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 重锤核心槽：mace 强制要求 mace_core 核心槽，且重锤核心模板只允许沉重核心材料（1 个 = 144mb）。 */
class MaceCoreRequirementTest {

    private static final ResourceLocation MACE = ResourceLocation.parse("glory_forge:mace");
    private static final ResourceLocation HEAVY_CORE = ResourceLocation.parse("glory_forge:heavy_core");
    private static final ResourceLocation IRON = ResourceLocation.parse("glory_forge:iron");
    private static final ResourceLocation CORE_TPL = ResourceLocation.parse("glory_forge:standard_mace_core");

    private static <T> T parse(Codec<T> codec, String path) throws Exception {
        String json;
        try (var in = MaceCoreRequirementTest.class.getResourceAsStream(path)) {
            assertTrue(in != null, path + " missing");
            json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).result().orElseThrow();
    }

    @BeforeEach
    void setUp() throws Exception {
        MaterialDef heavy = parse(MaterialDef.CODEC, "/data/glory_forge/glory/materials/heavy_core.json");
        MaterialDef iron = parse(MaterialDef.CODEC, "/data/glory_forge/glory/materials/iron.json");
        PartTemplateDef coreTpl = parse(PartTemplateDef.CODEC, "/data/glory_forge/glory/part_templates/standard_mace_core.json");
        WeaponTypeDef mace = parse(WeaponTypeDef.CODEC, "/data/glory_forge/glory/weapon_types/mace.json");
        GloryData.setMaterials(Map.of(HEAVY_CORE, heavy, IRON, iron));
        GloryData.setPartTemplates(Map.of(CORE_TPL, coreTpl));
        GloryData.setWeaponTypes(Map.of(MACE, mace));
    }

    @AfterEach
    void tearDown() {
        GloryData.setMaterials(Map.of());
        GloryData.setPartTemplates(Map.of());
        GloryData.setWeaponTypes(Map.of());
    }

    private static PartState corePart(ResourceLocation mat, int vol) {
        return new PartState("mace_core", "mace_core", CORE_TPL, "cube", 144,
                java.util.List.of(new MaterialFill(mat, vol, null, "item")),
                java.util.List.of(), TransformData.IDENTITY, false);
    }

    @Test
    void maceRequiresMaceCoreAsCoreSlot() throws Exception {
        WeaponTypeDef mace = parse(WeaponTypeDef.CODEC, "/data/glory_forge/glory/weapon_types/mace.json");
        assertTrue(mace.slots().contains("mace_core"), "mace 槽位包含 mace_core");
        assertTrue(mace.effectiveCoreSlots().contains("mace_core"), "mace_core 是核心槽位（唯一、1.2 倍材料属性）");
        assertEquals(java.util.List.of("mace_head", "mace_core", "grip"), mace.effectiveCoreSlots());

        Blueprint starter = BlueprintEdits.createStarter(ResourceLocation.parse("glory_forge:mace_core_test"), "Mace", MACE);
        assertTrue(starter.manifest().requiredSlots().contains("mace_core"), "初始重锤蓝图必需槽位包含 mace_core");
        assertTrue(starter.parts().stream().anyMatch(e -> "mace_core".equals(e.part().slot())), "初始重锤蓝图包含重锤核心部件");
    }

    @Test
    void maceCoreTemplateOnlyAcceptsHeavyCoreMaterialAndCostsOneItem() throws Exception {
        PartTemplateDef tpl = parse(PartTemplateDef.CODEC, "/data/glory_forge/glory/part_templates/standard_mace_core.json");
        MaterialDef heavy = GloryData.material(HEAVY_CORE);
        MaterialDef iron = GloryData.material(IRON);
        assertEquals(java.util.List.of(HEAVY_CORE), tpl.allowedMaterials(), "重锤核心模板只允许沉重核心");
        PartState ok = corePart(HEAVY_CORE, 144);
        PartState bad = corePart(IRON, 288);
        assertTrue(PartMaterialRules.allowsMaterial(ok, tpl, HEAVY_CORE, heavy), "沉重核心允许");
        assertFalse(PartMaterialRules.allowsMaterial(bad, tpl, IRON, iron), "其他材料不允许");
        var quote = MaterialCostRules.quoteForVolume(heavy, "item", 144).orElseThrow();
        assertEquals(ResourceLocation.parse("minecraft:heavy_core"), quote.itemId(), "消耗原版沉重核心物品");
        assertEquals(1, quote.units(), "144mb 消耗 1 个沉重核心");
    }
}
