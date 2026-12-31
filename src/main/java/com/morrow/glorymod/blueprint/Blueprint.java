package com.morrow.glorymod.blueprint;

import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 解析后的蓝图内存模型（M1：manifest/parts 强类型；meshes/animations 先保留原始 Json，
 * 等 M2 做几何烘焙时再转成强类型）。
 */
public record Blueprint(
        BlueprintManifest manifest,
        List<PartEntry> parts,
        Map<String, JsonObject> meshes,
        Map<String, JsonObject> animations
) {
    public Blueprint {
        parts = List.copyOf(parts);
        meshes = Map.copyOf(meshes);
        animations = Map.copyOf(animations);
    }

    public Optional<BlueprintPart> partById(String id) {
        for (PartEntry entry : parts) {
            if (entry.part().id().equals(id)) {
                return Optional.of(entry.part());
            }
        }
        return Optional.empty();
    }

    public Set<String> partIds() {
        return parts.stream().map(e -> e.part().id()).collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    public Map<String, BlueprintPart> partsById() {
        Map<String, BlueprintPart> map = new LinkedHashMap<>();
        for (PartEntry entry : parts) {
            map.put(entry.part().id(), entry.part());
        }
        return map;
    }
}
