package com.morrow.glorymod.weapon;

import com.google.gson.Gson;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 成品武器的多面体渲染数据（M8 DataComponent：glory_forge:weapon_meshes）。
 *
 * <p>只内嵌该武器实际用到的 mesh JSON（key = PartState.meshId = 蓝图内 mesh 路径），以及材料外观
 * （texture + tint），这样即使客户端没有服务端数据包表，手持/物品栏/掉落渲染也能正确显示蓝图多面体与材料颜色。
 * 编辑器会话本身不依赖它（会话直接持有完整 Blueprint）。handPoseOffset 为手持握点相对锚点部件的局部姿态偏移（仅平移/旋转）。</p>
 */
public record WeaponMeshes(
        Map<String, String> meshes,
        Map<String, MaterialLook> materialLooks,
        String handAnchorPartId,
        TransformData handPoseOffset
) {
    public WeaponMeshes(Map<String, String> meshes, Map<String, MaterialLook> materialLooks, String handAnchorPartId) {
        this(meshes, materialLooks, handAnchorPartId, TransformData.IDENTITY);
    }

    public WeaponMeshes {
        handPoseOffset = handPoseOffset == null || !TransformData.isValid(handPoseOffset) ? TransformData.IDENTITY
                : new TransformData(handPoseOffset.px(), handPoseOffset.py(), handPoseOffset.pz(),
                        handPoseOffset.qx(), handPoseOffset.qy(), handPoseOffset.qz(), handPoseOffset.qw(), 1f, 1f, 1f);
    }

    public record MaterialLook(String texture, List<Float> tint) {
        public MaterialLook {
            texture = texture == null ? "" : texture;
            tint = tint == null || tint.size() != 4 ? List.of(1f, 1f, 1f, 1f) : List.copyOf(tint);
        }

        public static final Codec<MaterialLook> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.optionalFieldOf("texture", "").forGetter(MaterialLook::texture),
                Codec.FLOAT.listOf().optionalFieldOf("tint", List.of(1f, 1f, 1f, 1f)).forGetter(MaterialLook::tint)
        ).apply(instance, MaterialLook::new));
    }

    public static final Codec<WeaponMeshes> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("meshes", Map.of()).forGetter(WeaponMeshes::meshes),
            Codec.unboundedMap(Codec.STRING, MaterialLook.CODEC).optionalFieldOf("materialLooks", Map.of()).forGetter(WeaponMeshes::materialLooks),
            Codec.STRING.optionalFieldOf("handAnchorPartId", "").forGetter(WeaponMeshes::handAnchorPartId),
            TransformData.CODEC.optionalFieldOf("handPoseOffset", TransformData.IDENTITY).forGetter(WeaponMeshes::handPoseOffset)
    ).apply(instance, WeaponMeshes::new));

    public static final int MAX_EMBED_BYTES = 256 * 1024;

    /**
     * 从蓝图与当前部件提取内嵌渲染数据；若没有任何 mesh 或序列化后超过 {@link #MAX_EMBED_BYTES} 返回 null（不挂载组件）。
     */
    public static WeaponMeshes fromBlueprint(Blueprint bp, List<PartState> parts, String handAnchorPartId,
                                             java.util.function.Function<net.minecraft.resources.ResourceLocation, MaterialDef> materialLookup) {
        return fromBlueprint(bp, parts, handAnchorPartId, TransformData.IDENTITY, materialLookup);
    }

    public static WeaponMeshes fromBlueprint(Blueprint bp, List<PartState> parts, String handAnchorPartId,
                                             TransformData handPoseOffset,
                                             java.util.function.Function<net.minecraft.resources.ResourceLocation, MaterialDef> materialLookup) {
        if (bp == null) {
            return null;
        }
        Gson gson = new Gson();
        Map<String, String> meshJsonByPath = new LinkedHashMap<>();
        for (PartState p : parts) {
            if (meshJsonByPath.containsKey(p.meshId())) {
                continue;
            }
            var json = bp.meshes().get(p.meshId());
            if (json != null) {
                meshJsonByPath.put(p.meshId(), gson.toJson(json));
            }
        }
        if (meshJsonByPath.isEmpty()) {
            return null;
        }

        Map<String, MaterialLook> looks = new LinkedHashMap<>();
        for (PartState p : parts) {
            for (MaterialFill f : p.fills()) {
                String key = f.materialId().toString();
                if (looks.containsKey(key)) {
                    continue;
                }
                MaterialDef def = materialLookup.apply(f.materialId());
                if (def != null && def.textureOrNull() != null) {
                    looks.put(key, new MaterialLook(def.textureOrNull().toString(), def.tint()));
                }
            }
        }

        WeaponMeshes result = new WeaponMeshes(Map.copyOf(meshJsonByPath), Map.copyOf(looks),
                handAnchorPartId == null ? "" : handAnchorPartId, handPoseOffset);
        // 粗估体积（key + 字符串长度）
        int approx = 256;
        for (Map.Entry<String, String> e : result.meshes().entrySet()) {
            approx += e.getKey().length() + e.getValue().length();
        }
        if (approx > MAX_EMBED_BYTES) {
            return null;
        }
        return result;
    }

    public Optional<String> meshJson(String meshId) {
        return Optional.ofNullable(meshes.get(meshId));
    }
}
