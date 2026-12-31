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
            parseAll(object, MaterialDef.CODEC, "material", GloryData::setMaterials);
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
}
