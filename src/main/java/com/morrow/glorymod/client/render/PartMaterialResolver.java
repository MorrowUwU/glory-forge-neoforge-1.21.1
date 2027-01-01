package com.morrow.glorymod.client.render;

import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.weapon.WeaponMeshes;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/**
 * 材质外观解析（编辑器 PartSceneObject 与成品武器渲染器共用规则，见 01-data-and-schema.md §1.3）：
 * 面 group → fills 中 fill.group == group 的填充 → 否则体积最大的填充 → 否则网格 uv.atlas → 默认铁块贴图。
 *
 * <p>tint 通道顺序按文档约定为 ARGB（0..1），绘制时再乘网格 group 自身的 tint。</p>
 */
public final class PartMaterialResolver {

    public static final ResourceLocation FALLBACK_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/iron_block.png");
    public static final float[] WHITE_ARGB = {1f, 1f, 1f, 1f};

    /** 解析后的单个材质组外观：贴图 + 材料侧 ARGB tint + 渲染层（solid/cutout/translucent）。 */
    public record PartLook(ResourceLocation texture, float[] argb, String renderLayer) {
        public PartLook {
            if (texture == null) {
                texture = FALLBACK_TEXTURE;
            }
            argb = sanitizeArgb(argb);
            renderLayer = renderLayer == null || renderLayer.isBlank() ? "solid" : renderLayer;
        }
    }

    private PartMaterialResolver() {
    }

    /** 编辑器用：直接从会话 PartState.fills + GloryData 材料表解析所有材质组外观。 */
    public static Map<String, PartLook> forEditor(PartState part, PartMeshData mesh) {
        Map<String, MaterialLookData> materialData = new HashMap<>();
        for (Map.Entry<ResourceLocation, MaterialDef> e : GloryData.materials().entrySet()) {
            MaterialDef def = e.getValue();
            ResourceLocation tex = def.textureOrNull();
            materialData.put(e.getKey().toString(),
                    new MaterialLookData(tex != null ? tex.toString() : "", def.tint()));
        }
        return resolve(part.fills(), materialData, mesh);
    }

    /** 成品武器用：优先读内嵌 WeaponMeshes.materialLooks，单机内若 GloryData 可用则补充未内嵌的材料。 */
    public static Map<String, PartLook> forItem(List<MaterialFill> fills, WeaponMeshes meshes, PartMeshData mesh) {
        Map<String, MaterialLookData> materialData = new HashMap<>();
        for (Map.Entry<String, WeaponMeshes.MaterialLook> e : meshes.materialLooks().entrySet()) {
            WeaponMeshes.MaterialLook look = e.getValue();
            materialData.put(e.getKey(), new MaterialLookData(look.texture(), look.tint()));
        }
        try {
            for (Map.Entry<ResourceLocation, MaterialDef> e : GloryData.materials().entrySet()) {
                materialData.putIfAbsent(e.getKey().toString(),
                        new MaterialLookData(defTexture(e.getValue()), e.getValue().tint()));
            }
        } catch (Throwable ignored) {
            // 远程客户端数据包表未同步时忽略，依赖 WeaponMeshes 内嵌外观
        }
        return resolve(fills, materialData, mesh);
    }

    public static PartLook lookFor(Map<String, PartLook> looks, String group) {
        if (looks != null) {
            PartLook direct = looks.get(group);
            if (direct != null) {
                return direct;
            }
            PartLook body = looks.get("body");
            if (body != null) {
                return body;
            }
            if (!looks.isEmpty()) {
                return looks.values().iterator().next();
            }
        }
        return new PartLook(FALLBACK_TEXTURE, WHITE_ARGB, "solid");
    }

    /** 无网格数据时的单材质外观（按最大体积填充材料解析贴图与 tint）。 */
    public static PartLook singleLook(List<MaterialFill> fills, String atlas, String renderLayer) {
        PartMeshData fake = new PartMeshData(
                List.of(new float[]{0, 0, 0}, new float[]{1, 0, 0}, new float[]{0, 1, 0}),
                List.of(new PartMeshData.MeshFace(List.of(0, 1, 2), "body", 0)),
                Map.of("body", new PartMeshData.MeshGroup(List.of(1f, 1f, 1f, 1f), renderLayer == null ? "solid" : renderLayer)),
                "from_fills",
                Map.of("default", new PartMeshData.UvSet(atlas == null ? "" : atlas, List.of(PartMeshData.UvFace.FULL))),
                "default");
        return resolveGroup("body", fills, collectMaterialData(), fake);
    }

    private static Map<String, MaterialLookData> collectMaterialData() {
        Map<String, MaterialLookData> map = new HashMap<>();
        for (Map.Entry<ResourceLocation, MaterialDef> e : GloryData.materials().entrySet()) {
            MaterialDef def = e.getValue();
            map.put(e.getKey().toString(), new MaterialLookData(defTexture(def), def.tint()));
        }
        return map;
    }

    // ------------------------------------------------------------------ 内部实现

    private record MaterialLookData(String texture, List<Float> tint) {
    }

    private static Map<String, PartLook> resolve(List<MaterialFill> fills, Map<String, MaterialLookData> materials,
                                                 PartMeshData mesh) {
        Map<String, PartLook> out = new HashMap<>();
        if (mesh == null) {
            return out;
        }
        for (String group : mesh.groups().keySet()) {
            PartLook look = resolveGroup(group, fills, materials, mesh);
            out.put(group, look);
        }
        for (PartMeshData.MeshFace face : mesh.faces()) {
            out.computeIfAbsent(face.group(), g -> resolveGroup(g, fills, materials, mesh));
        }
        if (out.isEmpty()) {
            out.put("body", resolveGroup("body", fills, materials, mesh));
        }
        return out;
    }

    private static PartLook resolveGroup(String group, List<MaterialFill> fills,
                                         Map<String, MaterialLookData> materials, PartMeshData mesh) {
        PartMeshData.MeshGroup mg = mesh.groups().getOrDefault(group, PartMeshData.MeshGroup.DEFAULT);
        String renderLayer = mg.renderLayer();
        MaterialFill chosen = null;
        if (group != null && fills != null) {
            for (MaterialFill f : fills) {
                if (group.equals(f.group()) && (chosen == null || f.volumeMb() > chosen.volumeMb())) {
                    chosen = f;
                }
            }
            if (chosen == null) {
                for (MaterialFill f : fills) {
                    if (chosen == null || f.volumeMb() > chosen.volumeMb()) {
                        chosen = f;
                    }
                }
            }
        }
        // docs/60 M6：材质组自带内嵌贴图（外观策略：自带贴图+材料色 / 仅自带贴图）
        if (mg.hasEmbeddedTexture()) {
            String b64 = mesh.textures().get(mg.texture());
            ResourceLocation embedded = b64 == null ? null : ImportedTextures.resolveBase64(b64);
            if (embedded != null) {
                float[] argb = WHITE_ARGB.clone();
                if (mg.tintFromMaterial() && chosen != null) {
                    MaterialLookData m = materials.get(chosen.materialId().toString());
                    if (m != null) {
                        argb = toFloats(m.tint());
                    } else {
                        MaterialDef def = GloryData.material(chosen.materialId());
                        if (def != null) {
                            argb = toFloats(def.tint());
                        }
                    }
                }
                return new PartLook(embedded, argb, renderLayer);
            }
        }
        if (chosen != null) {
            MaterialLookData m = materials.get(chosen.materialId().toString());
            if (m != null) {
                ResourceLocation tex = parseTexture(m.texture());
                if (tex != null) {
                    return new PartLook(tex, toFloats(m.tint()), renderLayer);
                }
            }
            // 服务端材料存在但 texture 未内嵌或资源缺失：尝试 GloryData
            MaterialDef def = GloryData.material(chosen.materialId());
            if (def != null) {
                ResourceLocation tex = validTexture(def.textureOrNull());
                if (tex != null) {
                    return new PartLook(tex, toFloats(def.tint()), renderLayer);
                }
            }
        }
        // 回落到网格 uv.atlas
        ResourceLocation atlas = parseTexture(mesh.activeUv().atlas());
        if (atlas != null) {
            return new PartLook(atlas, WHITE_ARGB, renderLayer);
        }
        return new PartLook(FALLBACK_TEXTURE, WHITE_ARGB, renderLayer);
    }

    private static String defTexture(MaterialDef def) {
        ResourceLocation tex = def.textureOrNull();
        return tex == null ? "" : tex.toString();
    }

    private static ResourceLocation parseTexture(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        ResourceLocation rl = ResourceLocation.tryParse(raw.trim());
        return validTexture(rl);
    }

    private static ResourceLocation validTexture(ResourceLocation rl) {
        if (rl == null) {
            return null;
        }
        try {
            return Minecraft.getInstance().getResourceManager().getResource(rl).isPresent() ? rl : null;
        } catch (Throwable ignored) {
            return rl; // 资源管理器尚未就绪时直接采用声明值
        }
    }

    private static float[] toFloats(List<Float> tint) {
        if (tint == null || tint.size() != 4) {
            return WHITE_ARGB.clone();
        }
        return new float[]{tint.get(0), tint.get(1), tint.get(2), tint.get(3)};
    }

    public static float[] sanitizeArgb(float[] argb) {
        if (argb == null || argb.length != 4) {
            return WHITE_ARGB.clone();
        }
        float[] out = new float[4];
        for (int i = 0; i < 4; i++) {
            float v = argb[i];
            out[i] = Float.isFinite(v) ? Math.max(0f, Math.min(1f, v)) : 1f;
        }
        return out;
    }

    /** ARGB [a,r,g,b] → 打包 8bit ABGR/RGBA 分量。 */
    public static int[] argbToChannels(float[] argb, float[] quadTint) {
        float[] a = sanitizeArgb(argb);
        float[] q = sanitizeArgb(quadTint);
        return new int[]{
                Math.round(q[1] * a[1] * 255f),
                Math.round(q[2] * a[2] * 255f),
                Math.round(q[3] * a[3] * 255f),
                Math.round(q[0] * a[0] * 255f)
        };
    }
}
