package com.morrow.glorymod.geometry;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@link PartMeshData} ↔ meshes/&lt;id&gt;.json（JsonObject）互转与几何合法性校验。
 * 支持 {@code mesh.kind = "standard_cube"}（size:[w,h,d]）简写展开为标准方块网格。
 */
public final class MeshJson {

    private MeshJson() {
    }

    public static PartMeshData cubeData(float w, float h, float d, String atlas) {
        return PartMeshData.cube(w, h, d, atlas);
    }

    public static JsonObject cubeJson(String meshId, float w, float h, float d, String atlas) {
        return toJson(meshId, cubeData(w, h, d, atlas));
    }

    /** 解析并严格校验；结构非法或超限时返回 Optional.empty()。 */
    public static Optional<PartMeshData> fromJson(JsonObject root) {
        if (root == null) {
            return Optional.empty();
        }
        try {
            JsonObject meshObj = obj(root, "mesh");
            if (meshObj == null) {
                return Optional.empty();
            }
            String kind = str(meshObj, "kind", "");
            if ("standard_cube".equals(kind)) {
                float[] size = floats(meshObj.get("size"), 3);
                if (size == null) {
                    return Optional.empty();
                }
                String atlas = atlasOf(root);
                return Optional.of(PartMeshData.cube(
                        clampSize(size[0]), clampSize(size[1]), clampSize(size[2]), atlas));
            }

            JsonArray vertsArr = arr(meshObj, "vertices");
            JsonArray facesArr = arr(meshObj, "faces");
            if (vertsArr == null || facesArr == null) {
                return Optional.empty();
            }
            if (vertsArr.isEmpty() || vertsArr.size() > PartMeshData.MAX_VERTICES
                    || facesArr.size() > PartMeshData.MAX_FACES) {
                return Optional.empty();
            }
            List<float[]> vertices = new ArrayList<>(vertsArr.size());
            for (JsonElement el : vertsArr) {
                float[] v = floats(el, 3);
                if (v == null || !finiteCoord(v)) {
                    return Optional.empty();
                }
                vertices.add(v);
            }
            List<PartMeshData.MeshFace> faces = new ArrayList<>(facesArr.size());
            for (JsonElement el : facesArr) {
                if (!el.isJsonObject()) {
                    return Optional.empty();
                }
                JsonObject fo = el.getAsJsonObject();
                JsonArray idxArr = arr(fo, "vertices");
                if (idxArr == null || idxArr.size() < 3 || idxArr.size() > 8) {
                    return Optional.empty();
                }
                List<Integer> idx = new ArrayList<>(idxArr.size());
                for (JsonElement ie : idxArr) {
                    if (!ie.isJsonPrimitive() || !ie.getAsJsonPrimitive().isNumber()) {
                        return Optional.empty();
                    }
                    int index = ie.getAsInt();
                    if (index < 0 || index >= vertices.size()) {
                        return Optional.empty();
                    }
                    idx.add(index);
                }
                String group = str(fo, "group", "body");
                int uvFace = num(fo, "uvFace", faces.size());
                faces.add(new PartMeshData.MeshFace(idx, group, Math.max(0, uvFace)));
            }

            Map<String, PartMeshData.MeshGroup> groups = new LinkedHashMap<>();
            JsonObject materials = obj(root, "materials");
            String binding = "from_fills";
            if (materials != null) {
                binding = str(materials, "binding", "from_fills");
                JsonObject groupsObj = obj(materials, "groups");
                if (groupsObj != null) {
                    for (Map.Entry<String, JsonElement> e : groupsObj.entrySet()) {
                        if (!e.getValue().isJsonObject()) {
                            continue;
                        }
                        JsonObject go = e.getValue().getAsJsonObject();
                        List<Float> tint = floatList(go.get("tint"), 4);
                        groups.put(e.getKey(), new PartMeshData.MeshGroup(
                                tint == null ? List.of(1f, 1f, 1f, 1f) : tint,
                                str(go, "renderLayer", "solid")));
                    }
                }
            }
            for (PartMeshData.MeshFace f : faces) {
                groups.putIfAbsent(f.group(), PartMeshData.MeshGroup.DEFAULT);
            }

            Map<String, PartMeshData.UvSet> uvSets = new LinkedHashMap<>();
            String activeSet = "default";
            JsonObject uvObj = obj(root, "uv");
            if (uvObj != null) {
                activeSet = str(uvObj, "activeSet", "default");
                JsonObject setsObj = obj(uvObj, "sets");
                if (setsObj != null) {
                    for (Map.Entry<String, JsonElement> e : setsObj.entrySet()) {
                        if (!e.getValue().isJsonObject()) {
                            continue;
                        }
                        JsonObject so = e.getValue().getAsJsonObject();
                        String atlas = str(so, "atlas", "");
                        List<PartMeshData.UvFace> uvFaces = new ArrayList<>();
                        JsonArray ufArr = arr(so, "faces");
                        if (ufArr != null) {
                            for (JsonElement ue : ufArr) {
                                uvFaces.add(readUvFace(ue));
                            }
                        }
                        uvSets.put(e.getKey(), new PartMeshData.UvSet(atlas, uvFaces));
                    }
                }
            }
            if (uvSets.isEmpty()) {
                uvSets.put("default", new PartMeshData.UvSet("", List.of(PartMeshData.UvFace.FULL)));
            }
            if (!uvSets.containsKey(activeSet)) {
                activeSet = uvSets.keySet().iterator().next();
            }
            PartMeshData data = new PartMeshData(vertices, faces, groups, binding, uvSets, activeSet);
            // 规范化：activeSet 的 UV 数量需覆盖所有 face.uvFace 引用（不足时按默认格补齐）
            data = normalizeActiveUv(data);
            if (!isValid(data)) {
                return Optional.empty();
            }
            return Optional.of(data);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** 若输入为空/非法则回退为给定尺寸的标准方块网格 JSON。 */
    public static JsonObject ensureMeshJson(String meshId, JsonObject raw, float[] fallbackSize, String atlas) {
        Optional<PartMeshData> parsed = fromJson(raw);
        if (parsed.isPresent()) {
            return toJson(meshId, parsed.get());
        }
        float w = fallbackSize != null && fallbackSize.length == 3 ? clampSize(fallbackSize[0]) : 0.2f;
        float h = fallbackSize != null && fallbackSize.length == 3 ? clampSize(fallbackSize[1]) : 0.2f;
        float d = fallbackSize != null && fallbackSize.length == 3 ? clampSize(fallbackSize[2]) : 0.2f;
        return cubeJson(meshId, w, h, d, atlas);
    }

    public static JsonObject toJson(String meshId, PartMeshData data) {
        JsonObject root = new JsonObject();
        root.addProperty("formatVersion", 1);
        if (meshId != null && !meshId.isBlank()) {
            root.addProperty("meshId", meshId);
        }

        JsonObject meshObj = new JsonObject();
        JsonArray verts = new JsonArray();
        for (float[] v : data.vertices()) {
            JsonArray a = new JsonArray();
            a.add(v[0]);
            a.add(v[1]);
            a.add(v[2]);
            verts.add(a);
        }
        meshObj.add("vertices", verts);
        JsonArray faces = new JsonArray();
        for (PartMeshData.MeshFace f : data.faces()) {
            JsonObject fo = new JsonObject();
            JsonArray idx = new JsonArray();
            for (Integer i : f.indices()) {
                idx.add(i);
            }
            fo.add("vertices", idx);
            fo.addProperty("group", f.group());
            fo.addProperty("uvFace", f.uvFace());
            faces.add(fo);
        }
        meshObj.add("faces", faces);
        root.add("mesh", meshObj);

        JsonObject materials = new JsonObject();
        JsonObject groupsObj = new JsonObject();
        for (Map.Entry<String, PartMeshData.MeshGroup> e : data.groups().entrySet()) {
            JsonObject go = new JsonObject();
            JsonArray tint = new JsonArray();
            for (Float t : e.getValue().tint()) {
                tint.add(t);
            }
            go.add("tint", tint);
            go.addProperty("renderLayer", e.getValue().renderLayer());
            groupsObj.add(e.getKey(), go);
        }
        materials.add("groups", groupsObj);
        materials.addProperty("binding", data.binding());
        root.add("materials", materials);

        JsonObject uvObj = new JsonObject();
        JsonObject setsObj = new JsonObject();
        for (Map.Entry<String, PartMeshData.UvSet> e : data.uvSets().entrySet()) {
            JsonObject so = new JsonObject();
            so.addProperty("atlas", e.getValue().atlas());
            JsonArray facesArr = new JsonArray();
            for (PartMeshData.UvFace uf : e.getValue().faces()) {
                JsonObject ufo = new JsonObject();
                JsonArray rect = new JsonArray();
                for (Float f : uf.rect()) {
                    rect.add(f);
                }
                ufo.add("rect", rect);
                ufo.addProperty("rot", uf.rot());
                facesArr.add(ufo);
            }
            so.add("faces", facesArr);
            setsObj.add(e.getKey(), so);
        }
        uvObj.add("sets", setsObj);
        uvObj.addProperty("activeSet", data.activeUvSet());
        root.add("uv", uvObj);
        return root;
    }

    public static boolean isValid(PartMeshData data) {
        if (data == null || data.vertices().isEmpty() || data.faces().isEmpty()) {
            return false;
        }
        if (data.vertices().size() > PartMeshData.MAX_VERTICES || data.faces().size() > PartMeshData.MAX_FACES) {
            return false;
        }
        int n = data.vertices().size();
        for (float[] v : data.vertices()) {
            if (v == null || v.length != 3 || !finiteCoord(v)) {
                return false;
            }
        }
        for (PartMeshData.MeshFace f : data.faces()) {
            if (f.indices().size() < 3 || f.indices().size() > 8) {
                return false;
            }
            for (int idx : f.indices()) {
                if (idx < 0 || idx >= n) {
                    return false;
                }
            }
            if (f.uvFace() < 0 || f.uvFace() >= data.activeUv().faces().size()) {
                return false;
            }
        }
        return true;
    }

    /** 保证 activeSet.faces 下标与 face.uvFace 对齐（每个面一个独立 UV 槽，方便逐面 UV 编辑）。 */
    public static PartMeshData normalizeActiveUv(PartMeshData data) {
        PartMeshData.UvSet active = data.activeUv();
        List<PartMeshData.UvFace> src = active.faces();
        List<PartMeshData.UvFace> out = new ArrayList<>(data.faces().size());
        List<PartMeshData.MeshFace> newFaces = new ArrayList<>(data.faces().size());
        for (int i = 0; i < data.faces().size(); i++) {
            PartMeshData.MeshFace f = data.faces().get(i);
            PartMeshData.UvFace uv = (f.uvFace() >= 0 && f.uvFace() < src.size())
                    ? src.get(f.uvFace()) : PartMeshData.UvFace.DEFAULT_TILE;
            out.add(uv);
            newFaces.add(new PartMeshData.MeshFace(f.indices(), f.group(), i));
        }
        Map<String, PartMeshData.UvSet> sets = new LinkedHashMap<>(data.uvSets());
        sets.put(data.activeUvSet(), new PartMeshData.UvSet(active.atlas(), out));
        return new PartMeshData(data.vertices(), newFaces, data.groups(), data.binding(), sets, data.activeUvSet());
    }

    private static PartMeshData.UvFace readUvFace(JsonElement el) {
        if (el == null || !el.isJsonObject()) {
            return PartMeshData.UvFace.DEFAULT_TILE;
        }
        JsonObject o = el.getAsJsonObject();
        List<Float> rect = floatList(o.get("rect"), 4);
        int rot = num(o, "rot", 0);
        rot = ((rot % 360) + 360) % 360;
        return new PartMeshData.UvFace(rect == null ? PartMeshData.UvFace.DEFAULT_TILE.rect() : rect, rot);
    }

    private static String atlasOf(JsonObject root) {
        JsonObject uvObj = obj(root, "uv");
        if (uvObj != null) {
            String active = str(uvObj, "activeSet", "default");
            JsonObject sets = obj(uvObj, "sets");
            JsonObject so = sets != null ? obj(sets, active) : null;
            if (so != null) {
                return str(so, "atlas", "");
            }
        }
        return "";
    }

    private static float clampSize(float s) {
        if (!Float.isFinite(s)) {
            return 0.2f;
        }
        return Math.max(0.01f, Math.min(8f, s));
    }

    private static boolean finiteCoord(float[] v) {
        for (float f : v) {
            if (!Float.isFinite(f) || Math.abs(f) > PartMeshData.MAX_COORD) {
                return false;
            }
        }
        return true;
    }

    private static JsonObject obj(JsonObject parent, String key) {
        JsonElement e = parent.get(key);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
    }

    private static JsonArray arr(JsonObject parent, String key) {
        JsonElement e = parent.get(key);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : null;
    }

    private static String str(JsonObject obj, String key, String fallback) {
        JsonElement e = obj.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : fallback;
    }

    private static int num(JsonObject obj, String key, int fallback) {
        JsonElement e = obj.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsInt() : fallback;
    }

    private static float[] floats(JsonElement el, int count) {
        if (el == null || !el.isJsonArray() || el.getAsJsonArray().size() != count) {
            return null;
        }
        JsonArray arr = el.getAsJsonArray();
        float[] out = new float[count];
        for (int i = 0; i < count; i++) {
            JsonElement item = arr.get(i);
            if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isNumber()) {
                return null;
            }
            out[i] = item.getAsFloat();
        }
        return out;
    }

    private static List<Float> floatList(JsonElement el, int count) {
        float[] arr = floats(el, count);
        if (arr == null) {
            return null;
        }
        List<Float> list = new ArrayList<>(count);
        for (float f : arr) {
            if (!Float.isFinite(f)) {
                return null;
            }
            list.add(f);
        }
        return list;
    }
}
