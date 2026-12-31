package com.morrow.glorymod.blueprint;

import com.morrow.glorymod.GloryForge;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** 本地蓝图库：保存在运行目录 blueprints/<id>.json，供蓝图绘制台自动保存、武器锻造台“选择蓝图”列表直接加载。 */
public final class BlueprintLibrary {

    private BlueprintLibrary() {
    }

    public static File libraryDir() {
        File base;
        try {
            base = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().toFile();
        } catch (Throwable t) {
            base = new File(System.getProperty("user.dir"));
        }
        File dir = new File(base, "blueprints");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            GloryForge.LOGGER.warn("Could not create blueprint library dir {}", dir);
        }
        return dir;
    }

    public static void saveToLibrary(Blueprint bp) {
        if (bp == null) {
            return;
        }
        try {
            File dir = libraryDir();
            String idPath = bp.manifest().id().getPath().replaceAll("[^A-Za-z0-9_.-]", "_");
            if (idPath.isEmpty()) {
                idPath = "blueprint_" + System.currentTimeMillis();
            }
            File out = new File(dir, idPath + ".json");
            Files.writeString(out.toPath(), BlueprintIO.toJsonString(bp), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            GloryForge.LOGGER.warn("Failed to save blueprint to library: {}", t.toString());
        }
    }
}
