package com.morrow.glorymod.blueprint;

import com.google.gson.JsonObject;

/**
 * 蓝图格式迁移。CURRENT_VERSION = 1；未来新增格式时，在此按版本逐级升级 manifest。
 */
public final class BlueprintMigrations {

    public static final int CURRENT_VERSION = 1;

    private BlueprintMigrations() {
    }

    /**
     * 把 fromVersion 的 manifest 升级到 {@link #CURRENT_VERSION}。
     *
     * @return 迁移后的 manifest（深拷贝，不修改入参）
     * @throws BlueprintException 不支持的版本
     */
    public static JsonObject migrate(JsonObject manifest, int fromVersion) throws BlueprintException {
        if (fromVersion > CURRENT_VERSION) {
            throw new BlueprintException(BlueprintError.UNSUPPORTED_VERSION,
                    "formatVersion " + fromVersion + " is newer than supported " + CURRENT_VERSION);
        }
        if (fromVersion < 1) {
            throw new BlueprintException(BlueprintError.UNSUPPORTED_VERSION, "formatVersion must be >= 1, got " + fromVersion);
        }
        // v1 是当前版本，无需迁移。未来：for (int v = fromVersion; v < CURRENT_VERSION; v++) manifest = migrateStep(manifest, v);
        JsonObject copy = manifest.deepCopy();
        copy.addProperty("formatVersion", CURRENT_VERSION);
        return copy;
    }
}
