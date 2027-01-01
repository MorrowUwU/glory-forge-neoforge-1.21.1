package com.morrow.glorymod.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.morrow.glorymod.GloryForge;
import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;

/**
 * 外部导入模型的内嵌贴图动态注册（docs/60 M6）：
 * base64 PNG → sha1 → {@code glory_forge:dynamic/<hash>}，首次使用时解码为 {@link NativeImage} 并注册
 * {@link DynamicTexture}。贴图随网格 JSON / 成品组件同步，因此整合包多人环境下所有客户端都能看到。
 */
public final class ImportedTextures {

    private static final Map<String, ResourceLocation> BY_HASH = new ConcurrentHashMap<>();

    private ImportedTextures() {
    }

    /** 解析 base64 PNG；失败返回 null（调用方回退材料外观）。 */
    public static ResourceLocation resolveBase64(String base64) {
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        try {
            return resolveBytes(Base64.getDecoder().decode(base64));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static ResourceLocation resolveBytes(byte[] png) {
        if (png == null || png.length == 0) {
            return null;
        }
        String hash = sha1Hex(png);
        ResourceLocation loc = ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "dynamic/" + hash);
        ResourceLocation cached = BY_HASH.get(hash);
        if (cached != null) {
            return cached;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            TextureManager tm = mc.getTextureManager();
            if (tm.getTexture(loc, null) == null) {
                NativeImage image = NativeImage.read(new ByteArrayInputStream(png));
                DynamicTexture texture = new DynamicTexture(image);
                tm.register(loc, texture);
            }
            BY_HASH.put(hash, loc);
            return loc;
        } catch (Throwable t) {
            GloryForge.LOGGER.warn("Failed to register imported texture {}: {}", hash, t.toString());
            return null;
        }
    }

    private static String sha1Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(data);
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(java.util.Arrays.hashCode(data));
        }
    }
}
