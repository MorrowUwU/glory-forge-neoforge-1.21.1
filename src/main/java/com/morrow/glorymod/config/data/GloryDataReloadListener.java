package com.morrow.glorymod.config.data;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.GloryForge;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * 数据包三张表的重载监听：材料 / 武器类型 / 部件模板。
 * 目录分别为 data/&lt;ns&gt;/glory/materials、glory/weapon_types、glory/part_templates。
 */
public final class GloryDataReloadListener {

    private static final Gson GSON = new Gson();

    private GloryDataReloadListener() {
    }

    private static <T> Map<ResourceLocation, T> parseAll(
            Map<ResourceLocation, JsonElement> input,
            Codec<T> codec,
            String what,
            Consumer<Map<ResourceLocation, T>> sink) {
        Map<ResourceLocation, T> out = new HashMap<>();
        input.forEach((id, json) -> codec.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(msg -> GloryForge.LOGGER.warn("Invalid {} {}: {}", what, id, msg))
                .ifPresent(value -> out.put(id, value)));
        Map<ResourceLocation, T> immutable = Map.copyOf(out);
        sink.accept(immutable);
        GloryForge.LOGGER.info("Loaded {} {} definition(s)", immutable.size(), what);
        return immutable;
    }

    public static final class Materials extends SimpleJsonResourceReloadListener {
        public Materials() {
            super(GSON, "glory/materials");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> object, ResourceManager resourceManager, ProfilerFiller profiler) {
            // grade（材料品级 0..5）单独读取：MaterialDef.CODEC 已有 16 个字段，保持其结构不变以兼容旧数据包与测试
            Map<ResourceLocation, MaterialDef> out = new HashMap<>();
            object.forEach((id, json) -> {
                int grade = 0;
                try {
                    if (json != null && json.isJsonObject()) {
                        JsonElement g = json.getAsJsonObject().get("grade");
                        if (g != null && g.isJsonPrimitive() && g.getAsJsonPrimitive().isNumber()) {
                            grade = g.getAsInt();
                        }
                    }
                } catch (RuntimeException ignored) {
                }
                final int parsedGrade = grade;
                MaterialDef.CODEC.parse(JsonOps.INSTANCE, json)
                        .resultOrPartial(msg -> GloryForge.LOGGER.warn("Invalid material {}: {}", id, msg))
                        .ifPresent(value -> out.put(id, value.withGrade(parsedGrade)));
            });
            Map<ResourceLocation, MaterialDef> immutable = Map.copyOf(out);
            GloryData.setMaterials(immutable);
            GloryForge.LOGGER.info("Loaded {} material definition(s)", immutable.size());
        }
    }

    public static final class WeaponTypes extends SimpleJsonResourceReloadListener {
        public WeaponTypes() {
            super(GSON, "glory/weapon_types");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> object, ResourceManager resourceManager, ProfilerFiller profiler) {
            parseAll(object, WeaponTypeDef.CODEC, "weapon type", GloryData::setWeaponTypes);
        }
    }

    public static final class PartTemplates extends SimpleJsonResourceReloadListener {
        public PartTemplates() {
            super(GSON, "glory/part_templates");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> object, ResourceManager resourceManager, ProfilerFiller profiler) {
            parseAll(object, PartTemplateDef.CODEC, "part template", GloryData::setPartTemplates);
        }
    }

    /** 剑胚定义：glory/weapon_bases/&lt;id&gt;.json（docs/60 M2）。 */
    public static final class WeaponBases extends SimpleJsonResourceReloadListener {
        public WeaponBases() {
            super(GSON, "glory/weapon_bases");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> object, ResourceManager resourceManager, ProfilerFiller profiler) {
            parseAll(object, WeaponBaseDef.CODEC, "weapon base", GloryData::setWeaponBases);
        }
    }

    /** 内置武器样本：glory/samples/&lt;id&gt;.json 是蓝图内嵌 JSON（{manifest,parts,meshes,animations}）原文。 */
    public static final class Samples extends SimpleJsonResourceReloadListener {
        public Samples() {
            super(GSON, "glory/samples");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> object, ResourceManager resourceManager, ProfilerFiller profiler) {
            Map<ResourceLocation, String> out = new HashMap<>();
            object.forEach((id, json) -> {
                String raw = json == null ? null : GSON.toJson(json);
                if (raw == null || raw.isEmpty()) {
                    return;
                }
                if (com.morrow.glorymod.blueprint.BlueprintIO.fromJsonString(raw).isEmpty()) {
                    GloryForge.LOGGER.warn("Invalid weapon sample {}: not a valid blueprint json", id);
                    return;
                }
                out.put(id, raw);
            });
            Map<ResourceLocation, String> immutable = Map.copyOf(out);
            GloryData.setSamples(immutable);
            GloryForge.LOGGER.info("Loaded {} weapon sample(s)", immutable.size());
        }
    }
}
