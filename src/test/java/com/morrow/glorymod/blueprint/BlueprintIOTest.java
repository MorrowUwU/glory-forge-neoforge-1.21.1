package com.morrow.glorymod.blueprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class BlueprintIOTest {

    // ------------------------------------------------------------------ fixtures

    private static Map<String, String> validEntries() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("manifest.json", """
                {
                  "formatVersion": 1,
                  "id": "glory_forge:iron_longsword",
                  "name": "Iron Longsword",
                  "primaryWeaponType": "glory_forge:sword",
                  "forms": [
                    { "formId": "glory_forge:sword", "weaponType": "glory_forge:sword", "switchAnimation": "animations/switch.json" }
                  ],
                  "slotTemplates": { "blade": "glory_forge:standard_blade", "grip": "glory_forge:standard_grip" },
                  "requiredSlots": ["blade", "grip"],
                  "parts": ["parts/blade.json", "parts/grip.json"]
                }
                """);
        m.put("parts/blade.json", """
                {
                  "id": "blade", "slot": "blade", "template": "glory_forge:standard_blade",
                  "mesh": "meshes/blade.json", "budgetMb": 1000,
                  "fills": [{ "material": "glory_forge:iron", "volumeMb": 864, "group": "body", "form": "ingot" }],
                  "transform": { "pos": [0, 0.5, 0], "rot": [0, 0, 0, 1], "scale": [1, 1, 1] },
                  "ports": [{ "id": "base", "pos": [0, 0, 0] }, { "id": "tip", "pos": [0, 1.2, 0] }],
                  "links": [{ "port": "base", "to": "grip", "toPort": "top" }]
                }
                """);
        m.put("parts/grip.json", """
                {
                  "id": "grip", "slot": "grip", "template": "glory_forge:standard_grip",
                  "mesh": "meshes/grip.json", "budgetMb": 800,
                  "fills": [{ "material": "glory_forge:iron", "volumeMb": 400 }],
                  "ports": [{ "id": "top", "pos": [0, 0, 0] }],
                  "links": []
                }
                """);
        m.put("meshes/blade.json", """
                {
                  "formatVersion": 1, "meshId": "blade",
                  "mesh": {
                    "vertices": [[0,0,0],[1,0,0],[1,1,0],[0,1,0]],
                    "faces": [{ "vertices": [0,1,2,3], "group": "body", "uvFace": 0 }]
                  },
                  "materials": { "groups": { "body": { "tint": [1,1,1,1], "renderLayer": "solid" } }, "binding": "from_fills" },
                  "uv": { "sets": { "default": { "atlas": "glory_forge:textures/part/blade.png", "faces": [{ "rect": [0,0,0.25,0.25], "rot": 0 }] } }, "activeSet": "default" }
                }
                """);
        m.put("meshes/grip.json", """
                {
                  "formatVersion": 1, "meshId": "grip",
                  "mesh": { "vertices": [[0,0,0],[1,0,0],[1,1,0]], "faces": [{ "vertices": [0,1,2], "group": "body", "uvFace": 0 }] },
                  "materials": { "groups": { "body": {} }, "binding": "from_fills" },
                  "uv": { "sets": { "default": { "atlas": "glory_forge:textures/part/grip.png", "faces": [{ "rect": [0,0,0.25,0.25], "rot": 0 }] } }, "activeSet": "default" }
                }
                """);
        m.put("animations/switch.json", """
                {
                  "formatVersion": 1, "id": "switch", "durationTicks": 14,
                  "tracks": [],
                  "markers": [{ "tick": 7, "type": "commit_form", "formId": "glory_forge:axe" }]
                }
                """);
        return m;
    }

    private static byte[] zip(Map<String, String> entries) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            for (Map.Entry<String, String> e : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    private static Blueprint readValid() throws Exception {
        return BlueprintIO.read(zip(validEntries()));
    }

    private static BlueprintError errorOf(Map<String, String> entries, int maxBytes) throws Exception {
        BlueprintException ex = assertThrows(BlueprintException.class, () -> BlueprintIO.read(zip(entries), maxBytes));
        return ex.error();
    }

    private static BlueprintError errorOf(Map<String, String> entries) throws Exception {
        return errorOf(entries, BlueprintIO.MAX_ZIP_BYTES);
    }

    // ------------------------------------------------------------------ tests

    @Test
    void readsValidBlueprint() throws Exception {
        Blueprint bp = readValid();
        assertEquals(ResourceLocation.fromNamespaceAndPath("glory_forge", "iron_longsword"), bp.manifest().id());
        assertEquals(2, bp.parts().size());
        BlueprintPart blade = bp.partById("blade").orElseThrow();
        assertEquals(864, blade.filledMb());
        assertEquals("body", blade.fills().get(0).group().orElseThrow());
        assertEquals("ingot", blade.fills().get(0).form().orElseThrow());
        assertTrue(bp.meshes().containsKey("meshes/blade.json"));
        assertTrue(bp.animations().containsKey("animations/switch.json"));
        assertTrue(BlueprintValidator.validate(bp).ok());
    }

    @Test
    void writeThenReadRoundTrips() throws Exception {
        Blueprint original = readValid();
        byte[] written = BlueprintIO.write(original);
        Blueprint reread = BlueprintIO.read(written);

        assertEquals(original.manifest(), reread.manifest());
        assertEquals(original.parts(), reread.parts());
        assertEquals(original.meshes().keySet(), reread.meshes().keySet());
        assertEquals(original.animations().keySet(), reread.animations().keySet());
        assertEquals(864, reread.partById("blade").orElseThrow().filledMb());
        assertTrue(reread.meshes().containsKey("meshes/grip.json"));
    }

    @Test
    void iconPngRoundTripsThroughZipAndJson() throws Exception {
        // 1×1 PNG 的 Base64
        String icon = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/lZkAAAAASUVORK5CYII=";
        Map<String, String> entries = validEntries();
        String manifest = entries.get("manifest.json");
        entries.put("manifest.json", manifest.substring(0, manifest.lastIndexOf('}')) + ",\n  \"iconPng\": \"" + icon + "\"\n}");
        Blueprint bp = BlueprintIO.read(zip(entries));
        assertEquals(icon, bp.manifest().iconPng(), "自定义图标随 manifest 保存");
        Blueprint reread = BlueprintIO.read(BlueprintIO.write(bp));
        assertEquals(icon, reread.manifest().iconPng(), "压缩包导出/导入保留图标");
        assertTrue(BlueprintIO.fromJsonString(BlueprintIO.toJsonString(bp)).orElseThrow().manifest().iconPng().equals(icon),
                "蓝图库 JSON 保留图标");
    }

    @Test
    void missingManifestIsRejected() throws Exception {
        Map<String, String> e = validEntries();
        e.remove("manifest.json");
        assertEquals(BlueprintError.MISSING_MANIFEST, errorOf(e));
    }

    @Test
    void pathTraversalIsRejected() throws Exception {
        Map<String, String> e = validEntries();
        e.put("../evil.json", "{}");
        assertEquals(BlueprintError.PATH_TRAVERSAL, errorOf(e));
    }

    @Test
    void unexpectedEntryIsRejected() throws Exception {
        Map<String, String> e = validEntries();
        e.put("readme.txt", "hello");
        assertEquals(BlueprintError.UNEXPECTED_ENTRY, errorOf(e));
    }

    @Test
    void unsupportedFutureVersionIsRejected() throws Exception {
        Map<String, String> e = validEntries();
        e.put("manifest.json", e.get("manifest.json").replace("\"formatVersion\": 1", "\"formatVersion\": 2"));
        assertEquals(BlueprintError.UNSUPPORTED_VERSION, errorOf(e));
    }

    @Test
    void missingRequiredSlotIsRejected() throws Exception {
        Map<String, String> e = validEntries();
        e.put("manifest.json", e.get("manifest.json").replace("\"requiredSlots\": [\"blade\", \"grip\"]",
                "\"requiredSlots\": [\"blade\", \"grip\", \"pommel\"]"));
        assertEquals(BlueprintError.REQUIRED_SLOT_MISSING, errorOf(e));
    }

    @Test
    void fillExceedingBudgetIsRejected() throws Exception {
        Map<String, String> e = validEntries();
        e.put("parts/blade.json", e.get("parts/blade.json").replace("\"volumeMb\": 864", "\"volumeMb\": 1200"));
        assertEquals(BlueprintError.BUDGET_EXCEEDED, errorOf(e));
    }

    @Test
    void brokenLinkIsRejected() throws Exception {
        Map<String, String> e = validEntries();
        e.put("parts/blade.json", e.get("parts/blade.json").replace("\"to\": \"grip\"", "\"to\": \"pommel\""));
        assertEquals(BlueprintError.INVALID_LINK, errorOf(e));
    }

    @Test
    void animationWithoutCommitFormMarkerIsRejected() throws Exception {
        Map<String, String> e = validEntries();
        e.put("animations/switch.json", """
                { "formatVersion": 1, "id": "switch", "durationTicks": 14, "tracks": [], "markers": [] }
                """);
        assertEquals(BlueprintError.INVALID_ANIMATION_MARKER, errorOf(e));
    }

    @Test
    void maxZipSizeIsEnforced() throws Exception {
        assertEquals(BlueprintError.SIZE_LIMIT, errorOf(validEntries(), 8));
    }

    @Test
    void invalidJsonManifestIsRejected() throws Exception {
        Map<String, String> e = validEntries();
        e.put("manifest.json", "{ not json");
        assertEquals(BlueprintError.INVALID_JSON, errorOf(e));
    }

    @Test
    void meshMissingBlocksIsRejected() throws Exception {
        Map<String, String> e = validEntries();
        e.put("meshes/blade.json", """
                { "meshId": "blade", "mesh": { "vertices": [[0,0,0]], "faces": [] } }
                """);
        assertEquals(BlueprintError.INVALID_MESH, errorOf(e));
    }

    @Test
    void validatorReportsWarningsWithoutFailing() throws Exception {
        Blueprint bp = readValid();
        BlueprintValidator.Result r = BlueprintValidator.validate(bp);
        assertTrue(r.ok());
        assertNotNull(r.issues());
        assertFalse(r.issues().stream().anyMatch(i -> i.severity() == BlueprintValidator.Severity.ERROR));
    }

    @Test
    void shippedExampleBlueprintIsValid() throws Exception {
        byte[] zip;
        try (InputStream in = BlueprintIOTest.class.getResourceAsStream(
                "/glory_forge/examples/iron_longsword.gfblueprint")) {
            assertNotNull(in, "example blueprint should be on the test classpath");
            zip = in.readAllBytes();
        }
        Blueprint bp = BlueprintIO.read(zip);
        BlueprintValidator.Result result = BlueprintValidator.validate(bp);
        assertTrue(result.ok(), () -> "issues=" + result.issues());
        assertEquals("Iron Longsword", bp.manifest().name());
        assertEquals(2, bp.parts().size());
        assertEquals("ingot", bp.partById("blade").orElseThrow().fills().get(0).form().orElseThrow());
    }
}
