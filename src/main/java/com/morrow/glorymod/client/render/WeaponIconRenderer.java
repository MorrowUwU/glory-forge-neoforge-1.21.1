package com.morrow.glorymod.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.morrow.glorymod.blueprint.WeaponIconData;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * 自定义 2D 物品图标贴图管理（仅客户端）：按 Base64 PNG 内容哈希缓存为动态纹理，
 * 供蓝图属性页预览与成品武器在物品栏/背包（GUI）中的平面图标渲染使用。
 */
public final class WeaponIconRenderer {

    public record IconTexture(ResourceLocation location, int width, int height) {
    }

    private static final int MAX_CACHE = 64;
    private static final Map<String, IconTexture> CACHE = new LinkedHashMap<>(16, 0.75f, true);

    private WeaponIconRenderer() {
    }

    /** 取得（必要时解码并注册）图标动态纹理；失败返回 null（调用方回退 3D 渲染）。 */
    public static IconTexture textureFor(String base64) {
        if (base64 == null || base64.isEmpty()) {
            return null;
        }
        String key = hash(base64);
        IconTexture hit = CACHE.get(key);
        if (hit != null) {
            return hit;
        }
        try {
            WeaponIconData.Info info = WeaponIconData.decodeAndValidate(base64);
            NativeImage image = NativeImage.read(info.bytes());
            ResourceLocation rl = ResourceLocation.fromNamespaceAndPath("glory_forge", "dynamic/weapon_icon_" + key);
            Minecraft.getInstance().getTextureManager().register(rl, new DynamicTexture(image));
            IconTexture tex = new IconTexture(rl, image.getWidth(), image.getHeight());
            if (CACHE.size() >= MAX_CACHE) {
                Iterator<Map.Entry<String, IconTexture>> it = CACHE.entrySet().iterator();
                if (it.hasNext()) {
                    IconTexture old = it.next().getValue();
                    it.remove();
                    Minecraft.getInstance().getTextureManager().release(old.location());
                }
            }
            CACHE.put(key, tex);
            return tex;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 在物品栏/背包等 GUI 上下文绘制 16×16 平面图标。
     * 调用位置与 {@link WeaponBlueprintRenderer#renderByItem} 一致：poseStack 已被原版平移 (-0.5,-0.5,-0.5)，
     * 先平移回物品模型空间 [0,1] 后绘制满格四边形。
     */
    public static boolean renderGuiIcon(PoseStack poseStack, MultiBufferSource bufferSource, String base64) {
        IconTexture tex = textureFor(base64);
        if (tex == null) {
            return false;
        }
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(tex.location()));
        PoseStack.Pose pose = poseStack.last();
        // 与 3D 渲染器一致：+0.5 回到物品中心空间，绘制 1×1 满格平面（贴图上下方向按 GUI Y 翻转对齐）
        poseStack.pushPose();
        poseStack.translate(0.5f, 0.5f, 0.5f);
        PoseStack.Pose p2 = poseStack.last();
        float x0 = -0.5f, x1 = 0.5f, y0 = -0.5f, y1 = 0.5f;
        vertex(vc, p2, x0, y1, 0f, 0f, 0f);
        vertex(vc, p2, x1, y1, 0f, 1f, 0f);
        vertex(vc, p2, x1, y0, 0f, 1f, 1f);
        vertex(vc, p2, x0, y0, 0f, 0f, 1f);
        poseStack.popPose();
        return true;
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, float u, float v) {
        vc.addVertex(pose, x, y, z)
                .setColor(255, 255, 255, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(0xF000F0)
                .setNormal(pose, 0f, 0f, 1f);
    }

    private static String hash(String base64) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(base64.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(24);
            for (int i = 0; i < 12; i++) {
                sb.append(String.format("%02x", d[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(base64.hashCode());
        }
    }
}
