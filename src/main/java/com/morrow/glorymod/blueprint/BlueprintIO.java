package com.morrow.glorymod.blueprint;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * .gfblueprint（ZIP 容器）读写。
 *
 * <p>容器结构：manifest.json + parts/&lt;id&gt;.json + meshes/&lt;id&gt;.json + animations/&lt;id&gt;.json。</p>
 * <ul>
 *   <li>路径穿越/反斜杠/盘符一律拒绝（{@link BlueprintError#PATH_TRAVERSAL}）；</li>
 *   <li>只允许白名单内的条目（{@link BlueprintError#UNEXPECTED_ENTRY}）；</li>
 *   <li>压缩包 ≤ maxZipBytes；解压总量 ≤ 4 × maxZipBytes；条目数 ≤ {@value #MAX_ENTRIES}；</li>
 *   <li>formatVersion &gt; 当前支持版本 → {@link BlueprintError#UNSUPPORTED_VERSION}；</li>
 *   <li>读取完成后跑 {@link BlueprintValidator}，有任何 ERROR 即抛出第一个错误。</li>
 * </ul>
 */
public final class BlueprintIO {

    public static final int MAX_ZIP_BYTES = 2_000_000;
    public static final int MAX_ENTRIES = 256;

    private static final Gson GSON = new Gson();
    private static final Pattern PART_PATH = Pattern.compile("parts/[^/]+\\.json");
    private static final Pattern MESH_PATH = Pattern.compile("meshes/[^/]+\\.json");
    private static final Pattern ANIM_PATH = Pattern.compile("animations/[^/]+\\.json");

    private BlueprintIO() {
    }

    public static Blueprint read(byte[] zipBytes) throws BlueprintException {
        return read(zipBytes, MAX_ZIP_BYTES);
    }

    public static Blueprint read(byte[] zipBytes, int maxZipBytes) throws BlueprintException {
        if (zipBytes == null || zipBytes.length == 0) {
            throw new BlueprintException(BlueprintError.INVALID_ZIP, "empty blueprint data");
        }
        if (zipBytes.length > maxZipBytes) {
            throw new BlueprintException(BlueprintError.SIZE_LIMIT,
                    "zip size " + zipBytes.length + " exceeds limit " + maxZipBytes);
        }
        Map<String, byte[]> entries = unzip(zipBytes, Math.max(1024, maxZipBytes) * 4);

        byte[] manifestBytes = entries.get("manifest.json");
        if (manifestBytes == null) {
            throw new BlueprintException(BlueprintError.MISSING_MANIFEST, "manifest.json is missing");
        }
        JsonObject manifestJson = parseObject(manifestBytes, "manifest.json");
        int formatVersion = readInt(manifestJson, "formatVersion", BlueprintError.INVALID_MANIFEST);
        manifestJson = BlueprintMigrations.migrate(manifestJson, formatVersion);
        BlueprintManifest manifest = decode(BlueprintManifest.CODEC, manifestJson, BlueprintError.INVALID_MANIFEST, "manifest.json");

        // parts
        List<PartEntry> parts = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        for (String path : manifest.parts()) {
            if (!isSafePath(path)) {
                throw new BlueprintException(BlueprintError.PATH_TRAVERSAL, "unsafe part path: " + path);
            }
            if (!PART_PATH.matcher(path).matches()) {
                throw new BlueprintException(BlueprintError.INVALID_MANIFEST, "part path must match parts/<id>.json: " + path);
            }
            byte[] bytes = entries.get(path);
            if (bytes == null) {
                throw new BlueprintException(BlueprintError.MISSING_REF, "part file not found: " + path);
            }
            JsonObject obj = parseObject(bytes, path);
            BlueprintPart part = decode(BlueprintPart.CODEC, obj, BlueprintError.INVALID_PART, path);
            if (!seenIds.add(part.id())) {
                throw new BlueprintException(BlueprintError.DUPLICATE_PART_ID, "duplicate part id '" + part.id() + "' in " + path);
            }
            if (!path.equals("parts/" + part.id() + ".json")) {
                throw new BlueprintException(BlueprintError.INVALID_PART,
                        path + " does not match declared part id '" + part.id() + "'");
            }
            parts.add(new PartEntry(path, part));
        }

        // meshes（按 part.mesh 引用收集）
        Map<String, JsonObject> meshes = new LinkedHashMap<>();
        for (PartEntry e : parts) {
            String meshPath = e.part().mesh();
            if (meshes.containsKey(meshPath)) {
                continue;
            }
            if (!isSafePath(meshPath) || !MESH_PATH.matcher(meshPath).matches()) {
                throw new BlueprintException(BlueprintError.INVALID_MESH, "mesh path must match meshes/<id>.json: " + meshPath);
            }
            byte[] bytes = entries.get(meshPath);
            if (bytes == null) {
                throw new BlueprintException(BlueprintError.MISSING_REF, "mesh file not found: " + meshPath);
            }
            JsonObject obj = parseObject(bytes, meshPath);
            validateMeshJson(obj, meshPath);
            meshes.put(meshPath, obj);
        }

        // animations（按 forms[].switchAnimation 引用收集）
        Map<String, JsonObject> animations = new LinkedHashMap<>();
        for (BlueprintFormRef form : manifest.forms()) {
            if (form.switchAnimation().isEmpty()) {
                continue;
            }
            String animPath = form.switchAnimation().get();
            if (animations.containsKey(animPath)) {
                continue;
            }
            if (!isSafePath(animPath) || !ANIM_PATH.matcher(animPath).matches()) {
                throw new BlueprintException(BlueprintError.INVALID_ANIMATION, "animation path must match animations/<id>.json: " + animPath);
            }
            byte[] bytes = entries.get(animPath);
            if (bytes == null) {
                throw new BlueprintException(BlueprintError.MISSING_REF, "animation file not found: " + animPath);
            }
            JsonObject obj = parseObject(bytes, animPath);
            validateAnimationJson(obj, animPath);
            animations.put(animPath, obj);
        }

        Blueprint blueprint = new Blueprint(manifest, parts, meshes, animations);
        BlueprintValidator.Result result = BlueprintValidator.validate(blueprint);
        for (BlueprintValidator.Issue issue : result.issues()) {
            if (issue.severity() == BlueprintValidator.Severity.ERROR) {
                throw new BlueprintException(issue.code(), issue.location() + ": " + issue.message());
            }
        }
        return blueprint;
    }

    /** 写回 .gfblueprint ZIP 字节。 */
    public static byte[] write(Blueprint blueprint) throws BlueprintException {
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream();
             ZipOutputStream zos = new ZipOutputStream(bos)) {
            putEntry(zos, "manifest.json",
                    GSON.toJson(encode(BlueprintManifest.CODEC, blueprint.manifest(), BlueprintError.INVALID_MANIFEST, "manifest.json")));
            for (PartEntry e : blueprint.parts()) {
                putEntry(zos, e.path(), GSON.toJson(encode(BlueprintPart.CODEC, e.part(), BlueprintError.INVALID_PART, e.path())));
            }
            for (Map.Entry<String, JsonObject> e : new TreeMap<>(blueprint.meshes()).entrySet()) {
                putEntry(zos, e.getKey(), GSON.toJson(e.getValue()));
            }
            for (Map.Entry<String, JsonObject> e : new TreeMap<>(blueprint.animations()).entrySet()) {
                putEntry(zos, e.getKey(), GSON.toJson(e.getValue()));
            }
            zos.finish();
            return bos.toByteArray();
        } catch (IOException e) {
            throw new BlueprintException(BlueprintError.INVALID_ZIP, "failed to write zip: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ 会话内嵌 JSON（非 ZIP，用于 BE NBT 与撤销快照）

    /** 把蓝图写成单个 JSON 字符串（manifest/parts/meshes/animations），便于放进 NBT 字符串字段同步。 */
    public static String toJsonString(Blueprint blueprint) throws BlueprintException {
        JsonObject root = new JsonObject();
        root.add("manifest", encode(BlueprintManifest.CODEC, blueprint.manifest(),
                BlueprintError.INVALID_MANIFEST, "manifest.json"));
        com.google.gson.JsonArray partsArr = new com.google.gson.JsonArray();
        for (PartEntry e : blueprint.parts()) {
            partsArr.add(encode(BlueprintPart.CODEC, e.part(), BlueprintError.INVALID_PART, e.path()));
        }
        root.add("parts", partsArr);
        JsonObject meshesObj = new JsonObject();
        for (Map.Entry<String, JsonObject> e : new TreeMap<>(blueprint.meshes()).entrySet()) {
            meshesObj.add(e.getKey(), e.getValue());
        }
        root.add("meshes", meshesObj);
        JsonObject animsObj = new JsonObject();
        for (Map.Entry<String, JsonObject> e : new TreeMap<>(blueprint.animations()).entrySet()) {
            animsObj.add(e.getKey(), e.getValue());
        }
        root.add("animations", animsObj);
        return GSON.toJson(root);
    }

    /**
     * 从会话内嵌 JSON 恢复草稿蓝图（宽松校验：允许 requiredSlots 暂时缺失等编辑中间态，
     * 但拒绝路径穿越、重复 partId、缺失 mesh 引用、非正预算与超大网格）。
     */
    public static Optional<Blueprint> fromJsonString(String json) {
        if (json == null || json.isEmpty() || json.length() > 2_000_000) {
            return Optional.empty();
        }
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) {
                return Optional.empty();
            }
            JsonObject root = parsed.getAsJsonObject();
            if (root.get("manifest") == null || !root.get("manifest").isJsonObject()
                    || root.get("parts") == null || !root.get("parts").isJsonArray()
                    || root.get("meshes") == null || !root.get("meshes").isJsonObject()
                    || root.get("animations") == null || !root.get("animations").isJsonObject()) {
                return Optional.empty();
            }
            JsonObject manifestObj = root.getAsJsonObject("manifest");
            int fv = readInt(manifestObj, "formatVersion", BlueprintError.INVALID_MANIFEST);
            manifestObj = BlueprintMigrations.migrate(manifestObj, fv);
            BlueprintManifest manifest = decode(BlueprintManifest.CODEC, manifestObj,
                    BlueprintError.INVALID_MANIFEST, "manifest.json");

            List<PartEntry> parts = new ArrayList<>();
            Set<String> ids = new HashSet<>();
            Map<String, JsonObject> meshes = new LinkedHashMap<>();
            JsonObject meshesIn = root.getAsJsonObject("meshes");
            for (JsonElement pe : root.getAsJsonArray("parts")) {
                if (!pe.isJsonObject()) {
                    return Optional.empty();
                }
                BlueprintPart part = decode(BlueprintPart.CODEC, pe.getAsJsonObject(), BlueprintError.INVALID_PART, "part");
                if (!isValidDraftPartId(part.id()) || !ids.add(part.id()) || part.budgetMb() <= 0) {
                    return Optional.empty();
                }
                String expectedPath = "parts/" + part.id() + ".json";
                if (!isSafePath(part.mesh()) || !MESH_PATH.matcher(part.mesh()).matches()) {
                    return Optional.empty();
                }
                JsonElement meshEl = meshesIn.get(part.mesh());
                if (meshEl == null || !meshEl.isJsonObject()) {
                    return Optional.empty();
                }
                JsonObject meshJson = meshEl.getAsJsonObject();
                if (!meshes.containsKey(part.mesh())) {
                    com.morrow.glorymod.geometry.PartMeshData parsedMesh =
                            com.morrow.glorymod.geometry.MeshJson.fromJson(meshJson).orElse(null);
                    if (parsedMesh == null) {
                        return Optional.empty();
                    }
                    meshes.put(part.mesh(), com.morrow.glorymod.geometry.MeshJson.toJson(meshKey(part.mesh()), parsedMesh));
                }
                parts.add(new PartEntry(expectedPath, part));
            }
            Map<String, JsonObject> animations = new LinkedHashMap<>();
            JsonObject animsIn = root.getAsJsonObject("animations");
            for (Map.Entry<String, JsonElement> e : animsIn.entrySet()) {
                if (!isSafePath(e.getKey()) || !ANIM_PATH.matcher(e.getKey()).matches() || !e.getValue().isJsonObject()) {
                    return Optional.empty();
                }
                JsonObject ao = e.getValue().getAsJsonObject();
                validateAnimationJson(ao, e.getKey());
                animations.put(e.getKey(), ao.deepCopy());
            }
            Blueprint bp = new Blueprint(manifest, parts, meshes, animations);
            // 端口/连接引用必须有效（编辑中的中间态允许缺必需槽位，但不允许指向不存在的部件）
            BlueprintValidator.Result check = BlueprintValidator.validate(bp);
            for (BlueprintValidator.Issue issue : check.issues()) {
                if (issue.severity() == BlueprintValidator.Severity.ERROR
                        && issue.code() != BlueprintError.REQUIRED_SLOT_MISSING) {
                    return Optional.empty();
                }
            }
            return Optional.of(bp);
        } catch (RuntimeException | BlueprintException e) {
            return Optional.empty();
        }
    }

    private static boolean isValidDraftPartId(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{1,64}");
    }

    private static String meshKey(String meshPath) {
        String name = meshPath.substring("meshes/".length(), meshPath.length() - ".json".length());
        return name.isEmpty() ? "mesh" : name;
    }

    // ------------------------------------------------------------------ helpers

    private static Map<String, byte[]> unzip(byte[] zipBytes, int maxTotalBytes) throws BlueprintException {
        Map<String, byte[]> out = new LinkedHashMap<>();
        long total = 0;
        int count = 0;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            byte[] buf = new byte[8192];
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory()) {
                    continue;
                }
                if (++count > MAX_ENTRIES) {
                    throw new BlueprintException(BlueprintError.TOO_MANY_ENTRIES, "more than " + MAX_ENTRIES + " entries");
                }
                if (!isSafePath(name)) {
                    throw new BlueprintException(BlueprintError.PATH_TRAVERSAL, "unsafe entry name: " + name);
                }
                if (!isAllowedEntry(name)) {
                    throw new BlueprintException(BlueprintError.UNEXPECTED_ENTRY, "unexpected entry: " + name);
                }
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                int n;
                while ((n = zis.read(buf)) > 0) {
                    total += n;
                    if (total > maxTotalBytes) {
                        throw new BlueprintException(BlueprintError.SIZE_LIMIT, "uncompressed size exceeds " + maxTotalBytes);
                    }
                    bos.write(buf, 0, n);
                }
                if (out.put(name, bos.toByteArray()) != null) {
                    throw new BlueprintException(BlueprintError.INVALID_ZIP, "duplicate entry: " + name);
                }
            }
        } catch (IOException e) {
            throw new BlueprintException(BlueprintError.INVALID_ZIP, "cannot read zip: " + e.getMessage());
        }
        return out;
    }

    static boolean isSafePath(String name) {
        if (name == null || name.isEmpty() || name.startsWith("/") || name.indexOf('\\') >= 0 || name.indexOf(':') >= 0) {
            return false;
        }
        for (String seg : name.split("/", -1)) {
            if (seg.isEmpty() || seg.equals(".") || seg.equals("..")) {
                return false;
            }
        }
        return true;
    }

    static boolean isAllowedEntry(String name) {
        return name.equals("manifest.json")
                || PART_PATH.matcher(name).matches()
                || MESH_PATH.matcher(name).matches()
                || ANIM_PATH.matcher(name).matches();
    }

    private static void validateMeshJson(JsonObject obj, String what) throws BlueprintException {
        JsonElement mesh = obj.get("mesh");
        JsonElement materials = obj.get("materials");
        JsonElement uv = obj.get("uv");
        if (mesh == null || !mesh.isJsonObject()
                || materials == null || !materials.isJsonObject()
                || uv == null || !uv.isJsonObject()) {
            throw new BlueprintException(BlueprintError.INVALID_MESH, what + " must contain objects: mesh, materials, uv");
        }
        JsonObject meshObj = mesh.getAsJsonObject();
        JsonElement vertices = meshObj.get("vertices");
        JsonElement faces = meshObj.get("faces");
        if (vertices == null || !vertices.isJsonArray() || vertices.getAsJsonArray().isEmpty()
                || faces == null || !faces.isJsonArray()) {
            throw new BlueprintException(BlueprintError.INVALID_MESH, what + ".mesh must contain non-empty vertices and faces");
        }
    }

    private static void validateAnimationJson(JsonObject obj, String what) throws BlueprintException {
        JsonElement duration = obj.get("durationTicks");
        if (duration == null || !duration.isJsonPrimitive() || !duration.getAsJsonPrimitive().isNumber()
                || duration.getAsInt() <= 0) {
            throw new BlueprintException(BlueprintError.INVALID_ANIMATION, what + ".durationTicks must be a positive number");
        }
        JsonElement tracks = obj.get("tracks");
        if (tracks == null || !tracks.isJsonArray()) {
            throw new BlueprintException(BlueprintError.INVALID_ANIMATION, what + ".tracks must be an array");
        }
        JsonElement markers = obj.get("markers");
        if (markers != null && !markers.isJsonArray()) {
            throw new BlueprintException(BlueprintError.INVALID_ANIMATION, what + ".markers must be an array");
        }
    }

    private static JsonObject parseObject(byte[] bytes, String what) throws BlueprintException {
        try {
            JsonElement el = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            if (!el.isJsonObject()) {
                throw new BlueprintException(BlueprintError.INVALID_JSON, what + " is not a JSON object");
            }
            return el.getAsJsonObject();
        } catch (JsonParseException e) {
            throw new BlueprintException(BlueprintError.INVALID_JSON, what + ": " + e.getMessage());
        }
    }

    private static int readInt(JsonObject obj, String key, BlueprintError err) throws BlueprintException {
        JsonElement el = obj.get(key);
        if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            throw new BlueprintException(err, "missing numeric field '" + key + "'");
        }
        return el.getAsInt();
    }

    private static <T> T decode(Codec<T> codec, JsonElement json, BlueprintError err, String what) throws BlueprintException {
        StringBuilder msg = new StringBuilder();
        Optional<T> result = codec.parse(JsonOps.INSTANCE, json).resultOrPartial(msg::append);
        if (result.isEmpty()) {
            throw new BlueprintException(err, what + ": " + msg);
        }
        return result.get();
    }

    private static <T> JsonElement encode(Codec<T> codec, T value, BlueprintError err, String what) throws BlueprintException {
        StringBuilder msg = new StringBuilder();
        Optional<JsonElement> result = codec.encodeStart(JsonOps.INSTANCE, value).resultOrPartial(msg::append);
        if (result.isEmpty()) {
            throw new BlueprintException(err, what + ": " + msg);
        }
        return result.get();
    }

    private static void putEntry(ZipOutputStream zos, String name, String json) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(json.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }
}
