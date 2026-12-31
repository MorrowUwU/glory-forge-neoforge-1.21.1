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
    }
}
