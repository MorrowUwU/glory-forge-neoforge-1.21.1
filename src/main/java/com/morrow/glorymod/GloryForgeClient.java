package com.morrow.glorymod;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

/**
 * 客户端入口（仅物理客户端加载）。
 *
 * <p>M2 起在此注册：LDLib2 UI 相关、SceneEditor 渲染辅助、按键映射（RegisterKeyMappingsEvent）、
 * GeckoLib 渲染器等。M0 先留空壳。</p>
 */
@Mod(value = GloryForge.MODID, dist = Dist.CLIENT)
public final class GloryForgeClient {
    public GloryForgeClient() {
        // EntityStudio 自动化验证探针（docs/design/68）：仅显式带 -Dglory.esverify=true 时反射加载，
        // 验证类不进入发布 jar（见 build.gradle 的 jar 排除），正常游戏不加载。
        if (Boolean.getBoolean("glory.esverify")) {
            try {
                Class.forName("com.morrow.glorymod.client.verify.EsVerifyRunner")
                        .getMethod("install")
                        .invoke(null);
            } catch (Throwable failure) {
                GloryForge.LOGGER.error("[es-verify] failed to install verification runner", failure);
            }
        }
    }
}
