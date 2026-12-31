package com.morrow.glorymod.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.morrow.glorymod.client.render.PartMaterialResolver.PartLook;
import com.morrow.glorymod.geometry.MeshOps;
import com.morrow.glorymod.geometry.FaceBasis;
import com.morrow.glorymod.geometry.BakedPartMesh;
import com.morrow.glorymod.geometry.GemPlacement;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.geometry.RuneWrap;
import com.morrow.glorymod.part.GemInlay;
import com.morrow.glorymod.part.GemStyle;
import com.morrow.glorymod.part.GemStyleCatalog;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import org.joml.Vector3f;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * BakedPartMesh 的通用绘制器：按 group 绑定 {@link PartMaterialResolver.PartLook} 贴图，
 * 颜色 = 材料 tint × mesh.groups[group].tint（BakedQuad 内已携带 group tint）。
 */
public final class PartMeshRenderer {

    public static final ResourceLocation WHITE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/white_concrete.png");

    /** 自定义铭文纹饰在根面切平面内的基础占比（正方形边长 = 根面长边 × 该值，实际边长见 {@link RuneWrap}）。 */
    public static final float RUNE_SPAN = RuneWrap.SPAN;

    /** 旧贴纸层（仅旧版无自定义纹饰数据的符文模板兼容）；自定义铭文与 3D 宝石走各自独立图层。 */
    public static void stickers(PoseStack poses,MultiBufferSource buffer,PartMeshData mesh,com.morrow.glorymod.part.PartState part,int light){
        var f=part.finish();
        if(!f.rune().isEmpty() && f.runeFace()<0){
            // 旧版存档兼容：无自定义纹饰数据时沿用固定模板贴纸（按 point 的 5×5 格贴放）
            String id=switch(f.effect()){case "minecraft:sharpness"->"edge";case "minecraft:unbreaking"->"steel";case "minecraft:efficiency"->"dig";default->"wind";};
            decal(poses,buffer,mesh,f.point(),ResourceLocation.parse("glory_forge:textures/item/"+id+"_plate.png"),light,f.glow(),.001f);
        }
    }

    /** 宝石独立图层：旧版贴纸数据按原方式绘贴图，新数据按保存的模型/纹理/位置贴合目标面绘制 3D 宝石模型。 */
    public static void gemLayer(PoseStack poses,MultiBufferSource buffer,PartMeshData mesh,com.morrow.glorymod.part.PartState part,int light){
        if(part==null||mesh==null)return;
        gemLayer(poses,buffer,mesh,part.gems(),part.finish().sparkle(),light);
    }

    /** 自定义宝石列表图层（装配预览中可在原宝石列表基础上替换/追加当前放置的候选宝石）。 */
    public static void gemLayer(PoseStack poses,MultiBufferSource buffer,PartMeshData mesh,List<GemInlay> gems,
                                boolean sparkle,int light){
        if(mesh==null||gems==null||gems.isEmpty())return;
        Map<ResourceLocation,GemStyle> styles=GemStyleCatalog.activeStyles();
        int lgt=sparkle?0xF000F0:light;
        for(GemInlay gem:gems){
            if(gem==null||gem.itemId()==null)continue;
            if(gem.legacySticker()){
                // 旧版存档兼容：5×5 格贴纸
                decal(poses,buffer,mesh,gem.point(),gem.itemId().withPath(p->"textures/item/"+p+".png"),light,sparkle,.002f);
                continue;
            }
            GemStyle style=styles.getOrDefault(gem.itemId(),GemStyleCatalog.resolve(gem.itemId(),null));
            boolean legacyModel=GemStyleCatalog.isLegacyDefaultModelName(gem.model());
            String model=GemStyleCatalog.resolveGemModel(gem.itemId(),gem.model(),style);
            // 旧存档宝石（旧默认模型/旧物品贴图）随模型迁移同时改用该类型当前配置的贴图与 UV 窗口
            ResourceLocation tex=(legacyModel||gem.texture().isEmpty())?style.texture():ResourceLocation.tryParse(gem.texture());
            if(tex==null)tex=style.texture();
            List<GemPlacement.PlacedQuad> placed=GemPlacement.build(mesh,gem.face(),gem.placeU(),gem.placeV(),model,style.scale()*gem.size());
            if(placed.isEmpty())continue;
            int tint=style.tintArgb();
            int r=(tint>>16)&0xFF,g=(tint>>8)&0xFF,b=tint&0xFF,a=(tint>>>24)&0xFF;
            if(a==0)a=255;
            float uSpan=style.uMax()-style.uMin(),vSpan=style.vMax()-style.vMin();
            RenderType rt=RenderType.entityCutoutNoCull(tex);
            VertexConsumer vc=sparkle?ItemRenderer.getFoilBufferDirect(buffer,rt,false,true):buffer.getBuffer(rt);
            PoseStack.Pose pose=poses.last();
            for(GemPlacement.PlacedQuad q:placed){
                float[] xyz=q.xyz(),uv=q.uv(),nrm=q.nrm();
                for(int i=0;i<4;i++){
                    // 归一化 UV 映射到该类型贴图的安全不透明窗口（避免物品贴图透明边角产生镂空缝隙）
                    float uu=style.uMin()+uv[2*i]*uSpan,vv=style.vMin()+uv[2*i+1]*vSpan;
                    vertex(vc,pose,xyz[3*i],xyz[3*i+1],xyz[3*i+2],uu,vv,
                            nrm[3*i],nrm[3*i+1],nrm[3*i+2],r,g,b,a,lgt,OverlayTexture.NO_OVERLAY);
                }
            }
        }
    }

    // ------------------------------------------------------------------ 打磨瑕疵层 / 抛光伪光泽层（docs/54-A2/A3）

    /** 打磨页专用：按给定瑕疵列表绘制（瑕疵只在打磨界面显示，不渲染到武器本体，docs/54-A2-v3）。 */
    public static void blemishSpotsLayer(PoseStack poses, MultiBufferSource buffer, PartMeshData mesh,
                                         List<com.morrow.glorymod.polish.Blemishes.Spot> spots, int light) {
        if (mesh == null || spots == null || spots.isEmpty() || mesh.faces().isEmpty()) {
            return;
        }
        VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEXTURE));
        PoseStack.Pose pose = poses.last();
        for (int si = 0; si < spots.size(); si++) {
            var sp = spots.get(si);
            FaceBasis basis = FaceBasis.of(mesh, sp.face());
            if (basis == null) {
                continue;
            }
            float w = basis.maxX - basis.minX, h = basis.maxY - basis.minY;
            float minDim = Math.min(w, h);
            if (!(minDim > 1e-5f)) {
                continue;
            }
            // 小尺寸现实锻造瑕疵：氧化斑 / 锤印 / 划痕 / 砂眼 / 夹渣低凸点 / 少量小毛刺
            float size = sp.size() * minDim;
            int shade = Math.max(96, Math.min(240, sp.shade()));
            float[] ac = basis.anchorLocal(sp.u(), sp.v());
            switch (sp.kind()) {
                case com.morrow.glorymod.polish.Blemishes.OXIDE -> {
                    float cx = clampLocal(ac[0], basis.minX + size * 1.15f, basis.maxX - size * 1.15f);
                    float cy = clampLocal(ac[1], basis.minY + size * 1.15f, basis.maxY - size * 1.15f);
                    int sides = 5 + (sp.sides() % 2);
                    flatFan(vc, pose, basis, cx, cy, size * 1.12f, sides, sp.twist(), 0.0007f,
                            shade * 62 / 100, shade * 52 / 100, shade * 40 / 100,
                            shade * 70 / 100, shade * 58 / 100, shade * 44 / 100, light);
                    flatFan(vc, pose, basis, cx + size * .08f, cy - size * .06f, size * .58f, 4, sp.twist() + .7f, 0.0010f,
                            shade * 82 / 100, shade * 62 / 100, shade * 44 / 100,
                            shade * 88 / 100, shade * 66 / 100, shade * 46 / 100, light);
                }
                case com.morrow.glorymod.polish.Blemishes.DENT -> {
                    float cx = clampLocal(ac[0], basis.minX + size, basis.maxX - size);
                    float cy = clampLocal(ac[1], basis.minY + size, basis.maxY - size);
                    // 外圈略亮边 + 内圈深色浅凹印
                    flatFan(vc, pose, basis, cx, cy, size, 10, sp.twist(), 0.0006f,
                            shade * 120 / 100 > 255 ? 255 : shade * 114 / 100, shade * 110 / 100, shade * 102 / 100,
                            255, 250, 238, light, true);
                    flatFan(vc, pose, basis, cx, cy, size * .70f, 9, sp.twist() + .2f, 0.0009f,
                            shade * 50 / 100, shade * 50 / 100, shade * 52 / 100,
                            shade * 62 / 100, shade * 60 / 100, shade * 58 / 100, light);
                }
                case com.morrow.glorymod.polish.Blemishes.SCRATCH -> {
                    float len = sp.length() * minDim * .5f, halfW = Math.max(0.0007f, size * .20f);
                    float cx = clampLocal(ac[0], basis.minX + len + halfW, basis.maxX - len - halfW);
                    float cy = clampLocal(ac[1], basis.minY + len + halfW, basis.maxY - len - halfW);
                    float dx = (float) Math.cos(sp.twist()), dy = (float) Math.sin(sp.twist());
                    float px = -dy * halfW, py = dx * halfW;
                    float[] a = basis.toWorld(cx - dx * len - px, cy - dy * len - py, 0.0008f);
                    float[] b = basis.toWorld(cx + dx * len - px, cy + dy * len - py, 0.0008f);
                    float[] c = basis.toWorld(cx + dx * len + px, cy + dy * len + py, 0.0008f);
                    float[] d = basis.toWorld(cx - dx * len + px, cy - dy * len + py, 0.0008f);
                    int sr = shade * 42 / 100, sg = shade * 43 / 100, sb = shade * 46 / 100;
                    vertex(vc, pose, a[0], a[1], a[2], .5f, .5f, basis.nx, basis.ny, basis.nz, sr, sg, sb, 255, light, OverlayTexture.NO_OVERLAY);
                    vertex(vc, pose, b[0], b[1], b[2], .5f, .5f, basis.nx, basis.ny, basis.nz, sr, sg, sb, 255, light, OverlayTexture.NO_OVERLAY);
                    vertex(vc, pose, c[0], c[1], c[2], .5f, .5f, basis.nx, basis.ny, basis.nz, sr, sg, sb, 255, light, OverlayTexture.NO_OVERLAY);
                    vertex(vc, pose, d[0], d[1], d[2], .5f, .5f, basis.nx, basis.ny, basis.nz, sr, sg, sb, 255, light, OverlayTexture.NO_OVERLAY);
                }
                case com.morrow.glorymod.polish.Blemishes.PIT -> {
                    float r = Math.max(0.0010f, size * .42f);
                    for (int k = 0; k < 3; k++) {
                        float ang = sp.twist() + k * 2.1f;
                        float off = k == 0 ? 0f : size * .85f;
                        float cx = clampLocal(ac[0] + (float) Math.cos(ang) * off, basis.minX + r, basis.maxX - r);
                        float cy = clampLocal(ac[1] + (float) Math.sin(ang) * off, basis.minY + r, basis.maxY - r);
                        flatFan(vc, pose, basis, cx, cy, r, 5, ang, 0.0007f + k * 0.00015f,
                                shade * 34 / 100, shade * 34 / 100, shade * 36 / 100,
                                shade * 46 / 100, shade * 45 / 100, shade * 46 / 100, light);
                    }
                }
                case com.morrow.glorymod.polish.Blemishes.SLAG -> {
                    float r = size * .95f, hgt = Math.max(0.0012f, sp.height() * minDim);
                    float cx = clampLocal(ac[0], basis.minX + r, basis.maxX - r);
                    float cy = clampLocal(ac[1], basis.minY + r, basis.maxY - r);
                    // 低矮不规则夹渣凸点（非尖刺），颜色偏深灰
                    emitBump(vc, pose, basis, cx, cy, r, hgt, 4 + (sp.sides() % 3), sp.twist(),
                            shade * 66 / 100, shade * 66 / 100, shade * 68 / 100,
                            shade * 84 / 100, shade * 82 / 100, shade * 80 / 100,
                            r * .25f, r * .25f, light);
                }
                default -> {
                    // 毛刺：少量、细小尖刺，金属亮色
                    float r = Math.max(0.0009f, size * .42f), hgt = Math.max(0.0022f, size * 1.7f);
                    float cx = clampLocal(ac[0], basis.minX + r, basis.maxX - r);
                    float cy = clampLocal(ac[1], basis.minY + r, basis.maxY - r);
                    emitBump(vc, pose, basis, cx, cy, r, hgt, 3, sp.twist(),
                            Math.min(255, shade + 40), Math.min(255, shade + 30), Math.min(255, shade + 16),
                            Math.min(255, shade + 70), Math.min(255, shade + 58), Math.min(255, shade + 40),
                            r * .45f, r * .45f, light);
                }
            }
        }
    }

    /** 兼容旧调用：按部件当前剩余瑕疵绘制（已清掉的跳过）。 */
    public static void blemishLayer(PoseStack poses, MultiBufferSource buffer, PartMeshData mesh,
                                    com.morrow.glorymod.part.PartState part, int light) {
        if (mesh == null || part == null || mesh.faces().isEmpty()) {
            return;
        }
        int total = com.morrow.glorymod.polish.Blemishes.total(part);
        if (total <= 0) {
            return;
        }
        int cleared = Math.max(0, Math.min(total, com.morrow.glorymod.polish.Blemishes.cleared(part)));
        if (cleared >= total) {
            return;
        }
        var all = com.morrow.glorymod.polish.Blemishes.spots(part, mesh.faces().size());
        if (all.size() <= cleared) {
            return;
        }
        blemishSpotsLayer(poses, buffer, mesh, all.subList(cleared, all.size()), light);
    }

    private static float clampLocal(float v, float lo, float hi) {
        if (lo > hi) {
            return (lo + hi) * 0.5f;
        }
        return Math.max(lo, Math.min(hi, v));
    }

    /** 平面扇形（中心 + 边缘顶点，纯色两段着色），用于氧化斑/锤印/凹坑/砂纸痕等贴面瑕疵；QUAD 缓冲每三角补重复尾顶点。 */
    private static void flatFan(VertexConsumer vc, PoseStack.Pose pose, FaceBasis basis, float cx, float cy,
                                float radius, int sides, float twist, float zOff,
                                int cr, int cg, int cb, int rr, int rg, int rb, int light) {
        flatFan(vc, pose, basis, cx, cy, radius, sides, twist, zOff, cr, cg, cb, rr, rg, rb, light, false);
    }

    private static void flatFan(VertexConsumer vc, PoseStack.Pose pose, FaceBasis basis, float cx, float cy,
                                float radius, int sides, float twist, float zOff,
                                int cr, int cg, int cb, int rr, int rg, int rb, int light,
                                boolean hollow) {
        int n = Math.max(3, sides);
        if (hollow) {
            // 环形：内半径 0.72，外半径 1.0，呈现锤印浅碟边缘
            float ir = radius * 0.72f;
            for (int k = 0; k < n; k++) {
                float a0 = twist + (float) (k * 2 * Math.PI / n), a1 = twist + (float) ((k + 1) * 2 * Math.PI / n);
                float[] o0 = basis.toWorld(cx + (float) Math.cos(a0) * radius, cy + (float) Math.sin(a0) * radius, zOff);
                float[] o1 = basis.toWorld(cx + (float) Math.cos(a1) * radius, cy + (float) Math.sin(a1) * radius, zOff);
                float[] i0 = basis.toWorld(cx + (float) Math.cos(a0) * ir, cy + (float) Math.sin(a0) * ir, zOff);
                float[] i1 = basis.toWorld(cx + (float) Math.cos(a1) * ir, cy + (float) Math.sin(a1) * ir, zOff);
                vertex(vc, pose, o0[0], o0[1], o0[2], .5f, .5f, basis.nx, basis.ny, basis.nz, rr, rg, rb, 255, light, OverlayTexture.NO_OVERLAY);
                vertex(vc, pose, o1[0], o1[1], o1[2], .5f, .5f, basis.nx, basis.ny, basis.nz, rr, rg, rb, 255, light, OverlayTexture.NO_OVERLAY);
                vertex(vc, pose, i1[0], i1[1], i1[2], .5f, .5f, basis.nx, basis.ny, basis.nz, rr, rg, rb, 255, light, OverlayTexture.NO_OVERLAY);
                vertex(vc, pose, i0[0], i0[1], i0[2], .5f, .5f, basis.nx, basis.ny, basis.nz, rr, rg, rb, 255, light, OverlayTexture.NO_OVERLAY);
            }
            return;
        }
        float[] c = basis.toWorld(cx, cy, zOff);
        for (int k = 0; k < n; k++) {
            float a0 = twist + (float) (k * 2 * Math.PI / n), a1 = twist + (float) ((k + 1) * 2 * Math.PI / n);
            float[] p0 = basis.toWorld(cx + (float) Math.cos(a0) * radius, cy + (float) Math.sin(a0) * radius, zOff);
            float[] p1 = basis.toWorld(cx + (float) Math.cos(a1) * radius, cy + (float) Math.sin(a1) * radius, zOff);
            vertex(vc, pose, c[0], c[1], c[2], .5f, .5f, basis.nx, basis.ny, basis.nz, cr, cg, cb, 255, light, OverlayTexture.NO_OVERLAY);
            vertex(vc, pose, p0[0], p0[1], p0[2], .5f, .5f, basis.nx, basis.ny, basis.nz, rr, rg, rb, 255, light, OverlayTexture.NO_OVERLAY);
            vertex(vc, pose, p1[0], p1[1], p1[2], .5f, .5f, basis.nx, basis.ny, basis.nz, rr, rg, rb, 255, light, OverlayTexture.NO_OVERLAY);
            vertex(vc, pose, p1[0], p1[1], p1[2], .5f, .5f, basis.nx, basis.ny, basis.nz, rr, rg, rb, 255, light, OverlayTexture.NO_OVERLAY);
        }
    }

    /** 低矮不规则凸起（夹渣/毛刺）：底边 n 边形贴面、尖端略偏心的棱锥；侧面较暗、尖端提亮。 */
    private static void emitBump(VertexConsumer vc, PoseStack.Pose pose, FaceBasis basis, float cx, float cy,
                                 float radius, float height, int sides, float twist,
                                 int cr, int cg, int cb, int tr, int tg, int tb,
                                 float tipOffX, float tipOffY, int light) {
        int n = Math.max(3, Math.min(6, sides));
        float[] bx = new float[n], by = new float[n];
        for (int k = 0; k < n; k++) {
            float a = twist + (float) (k * 2.0 * Math.PI / n);
            float rr = radius * (0.78f + 0.22f * ((k * 37 + cr) % 10) / 9f);
            bx[k] = cx + (float) Math.cos(a) * rr;
            by[k] = cy + (float) Math.sin(a) * rr;
        }
        float[] tip = basis.toWorld(cx + tipOffX, cy + tipOffY, height);
        for (int k = 0; k < n; k++) {
            int k2 = (k + 1) % n;
            float[] p1 = basis.toWorld(bx[k], by[k], 0.0006f);
            float[] p2 = basis.toWorld(bx[k2], by[k2], 0.0006f);
            float e1x = p2[0] - p1[0], e1y = p2[1] - p1[1], e1z = p2[2] - p1[2];
            float e2x = tip[0] - p1[0], e2y = tip[1] - p1[1], e2z = tip[2] - p1[2];
            float nx = e1y * e2z - e1z * e2y, ny = e1z * e2x - e1x * e2z, nz = e1x * e2y - e1y * e2x;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len > 1e-7f) {
                nx /= len; ny /= len; nz /= len;
            } else {
                nx = basis.nx; ny = basis.ny; nz = basis.nz;
            }
            if (nx * basis.nx + ny * basis.ny + nz * basis.nz < 0f) {
                nx = -nx; ny = -ny; nz = -nz;
            }
            vertex(vc, pose, p1[0], p1[1], p1[2], .5f, .5f, nx, ny, nz, cr, cg, cb, 255, light, OverlayTexture.NO_OVERLAY);
            vertex(vc, pose, p2[0], p2[1], p2[2], .5f, .5f, nx, ny, nz, cr, cg, cb, 255, light, OverlayTexture.NO_OVERLAY);
            vertex(vc, pose, tip[0], tip[1], tip[2], .5f, .5f, nx, ny, nz, tr, tg, tb, 255, light, OverlayTexture.NO_OVERLAY);
            vertex(vc, pose, tip[0], tip[1], tip[2], .5f, .5f, nx, ny, nz, tr, tg, tb, 255, light, OverlayTexture.NO_OVERLAY);
        }
    }

    /** 抛光后轻量「伪光泽」层（docs/54-A3）：加色混合、随主光方向与缓慢脉动变化的低强度高光，无需光影/PBR。 */
    public static void glossLayer(PoseStack poses, MultiBufferSource buffer, PartMeshData mesh,
                                  com.morrow.glorymod.part.PartState part, int light) {
        if (mesh == null || part == null || part.polish() == null || !part.polish().polished()) {
            return;
        }
        boolean enabled;
        try {
            enabled = com.morrow.glorymod.config.GloryConfig.POLISH_GLOSS.get();
        } catch (Throwable ignored) {
            enabled = true;
        }
        if (!enabled) {
            return;
        }
        float pulse = defaultPulse(System.currentTimeMillis());
        float strength = 0.070f + 0.055f * pulse;
        float kx = 0.32f, ky = 0.52f, kz = 0.79f;
        VertexConsumer vc = buffer.getBuffer(RenderType.eyes(WHITE_TEXTURE));
        PoseStack.Pose pose = poses.last();
        for (int fi = 0; fi < mesh.faces().size(); fi++) {
            var face = mesh.faces().get(fi);
            List<Integer> ids = face.indices();
            if (ids.size() < 3) {
                continue;
            }
            float[] n = MeshOps.faceNormal(mesh, face);
            if (n == null) {
                n = new float[]{0f, 1f, 0f};
            }
            float ndl = Math.max(0f, n[0] * kx + n[1] * ky + n[2] * kz);
            float lum = strength * (0.36f + 0.64f * ndl);
            int r = Math.max(0, Math.min(255, (int) (255f * lum)));
            int g = Math.max(0, Math.min(255, (int) (247f * lum)));
            int b = Math.max(0, Math.min(255, (int) (226f * lum)));
            if (r + g + b < 4) {
                continue;
            }
            float ox = n[0] * 0.0012f, oy = n[1] * 0.0012f, oz = n[2] * 0.0012f;
            float[] v0 = mesh.vertices().get(ids.get(0));
            for (int i = 1; i < ids.size() - 1; i++) {
                float[] v1 = mesh.vertices().get(ids.get(i));
                float[] v2 = mesh.vertices().get(ids.get(i + 1));
                vertex(vc, pose, v0[0] + ox, v0[1] + oy, v0[2] + oz, .5f, .5f, n[0], n[1], n[2], r, g, b, 255, 0xF000F0, OverlayTexture.NO_OVERLAY);
                vertex(vc, pose, v1[0] + ox, v1[1] + oy, v1[2] + oz, .5f, .5f, n[0], n[1], n[2], r, g, b, 255, 0xF000F0, OverlayTexture.NO_OVERLAY);
                vertex(vc, pose, v2[0] + ox, v2[1] + oy, v2[2] + oz, .5f, .5f, n[0], n[1], n[2], r, g, b, 255, 0xF000F0, OverlayTexture.NO_OVERLAY);
                vertex(vc, pose, v2[0] + ox, v2[1] + oy, v2[2] + oz, .5f, .5f, n[0], n[1], n[2], r, g, b, 255, 0xF000F0, OverlayTexture.NO_OVERLAY);
            }
        }
    }

    /** 自定义铭文独立图层：与原有贴纸分开绘制，半透明缓慢闪烁；按正方形比例并连续环绕相邻面。 */
    public static void runeLayer(PoseStack poses,MultiBufferSource buffer,PartMeshData mesh,com.morrow.glorymod.part.PartState part,int light){
        if(part==null||mesh==null)return;
        var f=part.finish();
        // 普通部件 1 槽；金部件 2 槽（第二槽为新自定义纹饰）
        for(int slot=0;slot<2;slot++){
            if(f.runeAt(slot).isEmpty()||f.faceAt(slot)<0||f.artAt(slot).isEmpty())continue;
            runeLayer(poses,buffer,mesh,f.faceAt(slot),f.uAt(slot),f.vAt(slot),f.artAt(slot),light,f.glow(),-1f,f.sizeAt(slot));
        }
    }

    /** 兼容旧调用：大小默认 1.0。 */
    public static void runeLayer(PoseStack poses,MultiBufferSource buffer,PartMeshData mesh,int face,float u,float v,
                                 String art,int light,boolean glow,float alpha){
        runeLayer(poses,buffer,mesh,face,u,v,art,light,glow,alpha,1f);
    }

    /**
     * 默认缓慢脉动透明度（约 3.9 秒周期，0.86~1.00）：发光铭文主体保持较高不透明度，
     * 配合柔光光晕与提亮核心呈现自发光贴图观感。
     */
    public static float defaultPulse(long millis) {
        return 0.86f + 0.14f * (0.5f + 0.5f * (float) Math.sin(millis / 620.0));
    }

    /**
     * 自定义铭文图层（独立位姿栈）。alpha&lt;0 时使用默认缓慢脉冲；位置与展开见 {@link RuneWrap}。
     *
     * <p>绘制分两层呈现「发光贴图」：先以加色混合绘制半分辨率柔光光晕（不受场景光照影响，包围纹饰边缘），
     * 再绘制提亮后的自发光核心；两层共用同一脉动节奏。</p>
     */
    public static void runeLayer(PoseStack poses,MultiBufferSource buffer,PartMeshData mesh,int face,float u,float v,
                                 String art,int light,boolean glow,float alpha,float sizeScale){
        if(mesh==null||face<0||face>=mesh.faces().size()||art==null||art.isEmpty())return;
        RuneWrap.Layout layout=runeLayout(mesh,face,u,v,art,sizeScale);
        if(layout==null||layout.polys().isEmpty())return;
        float pulse=alpha>=0f?alpha:defaultPulse(System.currentTimeMillis());
        int lgt=glow?0xF000F0:light;
        poses.pushPose();
        try{
            PoseStack.Pose pose=poses.last();
            // 柔光光晕：加色混合（ONE,ONE），颜色按光晕衰减预乘；eyes 着色器不含光照贴图，自发光
            List<RuneWrap.Poly> halo=layout.glow();
            if(!halo.isEmpty()){
                VertexConsumer hvc=buffer.getBuffer(RenderType.eyes(WHITE_TEXTURE));
                for(RuneWrap.Poly poly:halo){
                    int argb=poly.argb();
                    float a=((argb>>>24)&0xFF)/255f*pulse;
                    if(a<=0.004f)continue;
                    int r=Math.min(255,Math.round(((argb>>16)&0xFF)*a));
                    int g=Math.min(255,Math.round(((argb>>8)&0xFF)*a));
                    int b=Math.min(255,Math.round((argb&0xFF)*a));
                    emitRunePolys(hvc,pose,poly,r,g,b,255,0xF000F0);
                }
            }
            // 核心贴片：普通混合保留纹饰颜色，再叠加一层不受光照朝向影响的加色自发光（eyes 着色器只乘顶点色）
            VertexConsumer vc=buffer.getBuffer(RenderType.entityTranslucent(WHITE_TEXTURE));
            int ai=Math.max(0,Math.min(255,Math.round(pulse*255f)));
            for(RuneWrap.Poly poly:layout.polys()){
                int argb=poly.argb();
                int r=glowCore((argb>>16)&0xFF),g=glowCore((argb>>8)&0xFF),b=glowCore(argb&0xFF);
                emitRunePolys(vc,pose,poly,r,g,b,ai,lgt);
            }
            float emit=(glow?0.82f:0.34f)*pulse;
            VertexConsumer evc=buffer.getBuffer(RenderType.eyes(WHITE_TEXTURE));
            for(RuneWrap.Poly poly:layout.polys()){
                int argb=poly.argb();
                int r=Math.min(255,Math.round((((argb>>16)&0xFF)+(255-((argb>>16)&0xFF))*0.45f)*emit));
                int g=Math.min(255,Math.round((((argb>>8)&0xFF)+(255-((argb>>8)&0xFF))*0.45f)*emit));
                int b=Math.min(255,Math.round(((argb&0xFF)+(255-(argb&0xFF))*0.45f)*emit));
                emitRunePolys(evc,pose,poly,r,g,b,255,0xF000F0);
            }
        }finally{
            poses.popPose();
        }
    }

    /** 发光核心提亮：把调色盘颜色向白色混合，形成高亮自发光观感。 */
    private static int glowCore(int c){
        return Math.min(255,Math.round(c+(255-c)*0.42f));
    }

    /** 按扇形三角化输出一个凸多边形贴片；entityTranslucent 缓冲按 QUAD（4 顶点）成组，
     *  每个三角形必须补一个重复尾顶点，否则 3 顶点一组会错位拼成乱序四边形（docs/37）。 */
    private static void emitRunePolys(VertexConsumer vc,PoseStack.Pose pose,RuneWrap.Poly poly,int r,int g,int b,int a,int light){
        float[] xyz=poly.xyz();
        int n=xyz.length/3;
        for(int k=1;k+1<n;k++){
            vertex(vc,pose,xyz[0],xyz[1],xyz[2],0.5f,0.5f,poly.nx(),poly.ny(),poly.nz(),r,g,b,a,light,OverlayTexture.NO_OVERLAY);
            vertex(vc,pose,xyz[3*k],xyz[3*k+1],xyz[3*k+2],0.5f,0.5f,poly.nx(),poly.ny(),poly.nz(),r,g,b,a,light,OverlayTexture.NO_OVERLAY);
            vertex(vc,pose,xyz[3*(k+1)],xyz[3*(k+1)+1],xyz[3*(k+1)+2],0.5f,0.5f,poly.nx(),poly.ny(),poly.nz(),r,g,b,a,light,OverlayTexture.NO_OVERLAY);
            vertex(vc,pose,xyz[3*(k+1)],xyz[3*(k+1)+1],xyz[3*(k+1)+2],0.5f,0.5f,poly.nx(),poly.ny(),poly.nz(),r,g,b,a,light,OverlayTexture.NO_OVERLAY);
        }
    }

    private record RuneCacheKey(int meshId,int vertexCount,int faceCount,int face,int uBits,int vBits,int artHash,int sizeBits){}
    private static final int RUNE_CACHE_MAX=16;
    private static final Map<RuneCacheKey,RuneWrap.Layout> RUNE_CACHE=new LinkedHashMap<>(16,0.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<RuneCacheKey,RuneWrap.Layout> e){return size()>RUNE_CACHE_MAX;}
    };

    /** 纹饰投影缓存（默认大小）：同一网格/面/位置/纹饰只做一次裁剪。 */
    public static RuneWrap.Layout runeLayout(PartMeshData mesh,int face,float u,float v,String art){
        return runeLayout(mesh,face,u,v,art,1f);
    }

    /** 纹饰投影缓存：带玩家可调大小倍率。 */
    public static RuneWrap.Layout runeLayout(PartMeshData mesh,int face,float u,float v,String art,float sizeScale){
        int[] cells=com.morrow.glorymod.part.RunePattern.decode(art);
        if(com.morrow.glorymod.part.RunePattern.isBlank(cells))return null;
        float size=com.morrow.glorymod.part.Finish.clampRuneSize(sizeScale);
        RuneCacheKey key=new RuneCacheKey(System.identityHashCode(mesh),mesh.vertices().size(),mesh.faces().size(),face,
                Float.floatToIntBits(u),Float.floatToIntBits(v),art.hashCode(),Float.floatToIntBits(size));
        RuneWrap.Layout layout=RUNE_CACHE.get(key);
        if(layout==null){
            layout=RuneWrap.build(mesh,face,u,v,cells,RuneWrap.DEPTH,size);
            RUNE_CACHE.put(key,layout);
        }
        return layout;
    }

    private static void decal(PoseStack poses,MultiBufferSource buffer,PartMeshData mesh,int point,ResourceLocation texture,int light,boolean glow,float depth){
        if(point<0||point/100>=mesh.faces().size())return;
        var face=mesh.faces().get(point/100);var ids=face.indices();if(ids.size()<3)return;
        var n=MeshOps.faceNormal(mesh,face);if(n==null)return;
        var vc=ItemRenderer.getFoilBufferDirect(buffer,RenderType.entityCutoutNoCull(texture),false,glow);
        for(int i=0;i<4;i++){
            float u=i==1||i==2?1:0,v=i>1?1:0;
            float a=(point%5+.1f+.8f*u)/5,b=(point%100/5+.1f+.8f*v)/5;
            float[] w={(1-a)*(1-b),a*(1-b),a*b,(1-a)*b};
            Vector3f pos=new Vector3f();for(int j=0;j<4;j++)pos.fma(w[j],new Vector3f(mesh.vertices().get(ids.get(Math.min(j,ids.size()-1)))));
            vertex(vc,poses.last(),pos.x+n[0]*depth,pos.y+n[1]*depth,pos.z+n[2]*depth,u,v,n[0],n[1],n[2],255,255,255,255,glow?0xf000f0:light,OverlayTexture.NO_OVERLAY);
        }
    }

    private PartMeshRenderer() {
    }

    public static void drawMesh(PoseStack poseStack, MultiBufferSource buffer, BakedPartMesh mesh,
                                Map<String, PartLook> looks, int light, boolean foil) {
        drawMesh(poseStack, buffer, mesh, looks, light, OverlayTexture.NO_OVERLAY, foil);
    }

    public static void drawMesh(PoseStack poseStack, MultiBufferSource buffer, BakedPartMesh mesh,
                                Map<String, PartLook> looks, int light, int overlay, boolean foil) {
        if (mesh == null || mesh.quads().isEmpty()) {
            return;
        }
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer currentVc = null;
        RenderType currentRt = null;
        for (BakedPartMesh.BakedQuad q : mesh.quads()) {
            PartLook look = PartMaterialResolver.lookFor(looks, q.group());
            boolean translucent = "translucent".equalsIgnoreCase(look.renderLayer());
            RenderType rt = translucent ? RenderType.entityTranslucent(look.texture())
                    : RenderType.entityCutoutNoCull(look.texture());
            VertexConsumer vc;
            if (foil) {
                vc = ItemRenderer.getFoilBufferDirect(buffer, rt, false, true);
            } else if (rt == currentRt && currentVc != null) {
                vc = currentVc;
            } else {
                vc = buffer.getBuffer(rt);
            }
            currentRt = rt;
            currentVc = vc;
            int[] rgba = PartMaterialResolver.argbToChannels(look.argb(), q.tint());
            for (int i = 0; i < 4; i++) {
                vertex(vc, pose, q.xs()[i], q.ys()[i], q.zs()[i], q.us()[i], q.vs()[i],
                        q.nx(), q.ny(), q.nz(), rgba[0], rgba[1], rgba[2], rgba[3], light, overlay);
            }
        }
    }

    /** 选中面高亮：沿面法线微偏移绘制半透明面（不依赖 glLineWidth / line shader）。 */
    public static void drawFaceHighlight(PoseStack poseStack, MultiBufferSource buffer,
                                         PartMeshData mesh, int faceIndex, int argb, float offset) {
        if (mesh == null || faceIndex < 0 || faceIndex >= mesh.faces().size()) {
            return;
        }
        PartMeshData.MeshFace face = mesh.faces().get(faceIndex);
        List<Integer> idx = face.indices();
        if (idx.size() < 3) {
            return;
        }
        float[] n = MeshOps.faceNormal(mesh, face);
        if (n == null) {
            n = new float[]{0f, 1f, 0f};
        }
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF, a = (argb >>> 24) & 0xFF;
        VertexConsumer vc = buffer.getBuffer(RenderType.entityTranslucent(WHITE_TEXTURE));
        PoseStack.Pose pose = poseStack.last();
        for (int i = 1; i < idx.size() - 1; i++) {
            float[] v0 = mesh.vertices().get(idx.get(0));
            float[] v1 = mesh.vertices().get(idx.get(i));
            float[] v2 = mesh.vertices().get(idx.get(i + 1));
            float ox = n[0] * offset, oy = n[1] * offset, oz = n[2] * offset;
            // 退化 quad (v0, v1, v2, v2)：仅三角形 (v0, v1, v2) 有面积
            quad(vc, pose,
                    v0[0] + ox, v0[1] + oy, v0[2] + oz,
                    v1[0] + ox, v1[1] + oy, v1[2] + oz,
                    v2[0] + ox, v2[1] + oy, v2[2] + oz,
                    v2[0] + ox, v2[1] + oy, v2[2] + oz,
                    n[0], n[1], n[2], r, g, b, a, 0xF000F0);
        }
    }

    /** 绘制本地 AABB 的 12 边框（细方条，不依赖线宽状态）。bounds = [minX,minY,minZ,maxX,maxY,maxZ]。 */
    public static void drawBoundsFrame(PoseStack poseStack, MultiBufferSource buffer, float[] bounds,
                                       float thickness, int argb) {
        if (bounds == null || bounds.length < 6) {
            return;
        }
        float t = Math.max(0.001f, thickness * 0.5f);
        float x0 = bounds[0], y0 = bounds[1], z0 = bounds[2];
        float x1 = bounds[3], y1 = bounds[4], z1 = bounds[5];
        RenderType rt = RenderType.entityCutoutNoCull(WHITE_TEXTURE);
        VertexConsumer vc = buffer.getBuffer(rt);
        PoseStack.Pose pose = poseStack.last();
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF, a = (argb >>> 24) & 0xFF;

        // 4 条 X 向边
        for (int yi = 0; yi < 2; yi++) {
            for (int zi = 0; zi < 2; zi++) {
                float y = yi == 0 ? y0 : y1, z = zi == 0 ? z0 : z1;
                box(pose, vc, x0, y - t, z - t, x1, y + t, z + t, r, g, b, a);
            }
        }
        // 4 条 Y 向边
        for (int xi = 0; xi < 2; xi++) {
            for (int zi = 0; zi < 2; zi++) {
                float x = xi == 0 ? x0 : x1, z = zi == 0 ? z0 : z1;
                box(pose, vc, x - t, y0, z - t, x + t, y1, z + t, r, g, b, a);
            }
        }
        // 4 条 Z 向边
        for (int xi = 0; xi < 2; xi++) {
            for (int yi = 0; yi < 2; yi++) {
                float x = xi == 0 ? x0 : x1, y = yi == 0 ? y0 : y1;
                box(pose, vc, x - t, y - t, z0, x + t, y + t, z1, r, g, b, a);
            }
        }
    }

    /** 沿任意两点连线绘制细棒（用于高亮选中边，避免与网格表面重叠闪烁）。 */
    public static void drawEdgeLine(PoseStack poseStack, MultiBufferSource buffer, float[] a, float[] b,
                                    float thickness, int argb) {
        if (a == null || b == null || a.length < 3 || b.length < 3) {
            return;
        }
        float dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-5f) {
            return;
        }
        float h = Math.max(0.0006f, thickness * 0.5f);
        Vector3f dir = new Vector3f(dx / len, dy / len, dz / len);
        Vector3f up = Math.abs(dir.y) < 0.95f ? new Vector3f(0f, 1f, 0f) : new Vector3f(1f, 0f, 0f);
        Vector3f u = new Vector3f(dir).cross(up).normalize();
        Vector3f v = new Vector3f(dir).cross(u).normalize();
        VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEXTURE));
        PoseStack.Pose pose = poseStack.last();
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, bl = argb & 0xFF, al = (argb >>> 24) & 0xFF;
        // 四个纵向侧面（绕 dir 轴的截面由 u/v 张成）
        float[][] corners = new float[][]{{-h, -h}, {h, -h}, {h, h}, {-h, h}};
        for (int i = 0; i < 4; i++) {
            float[] c0 = corners[i], c1 = corners[(i + 1) % 4];
            float ux0 = u.x * c0[0] + v.x * c0[1], uy0 = u.y * c0[0] + v.y * c0[1], uz0 = u.z * c0[0] + v.z * c0[1];
            float ux1 = u.x * c1[0] + v.x * c1[1], uy1 = u.y * c1[0] + v.y * c1[1], uz1 = u.z * c1[0] + v.z * c1[1];
            float nx = (u.x * (c0[0] + c1[0]) * 0.5f + v.x * (c0[1] + c1[1]) * 0.5f);
            float ny = (u.y * (c0[0] + c1[0]) * 0.5f + v.y * (c0[1] + c1[1]) * 0.5f);
            float nz = (u.z * (c0[0] + c1[0]) * 0.5f + v.z * (c0[1] + c1[1]) * 0.5f);
            float norm = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (norm > 1e-6f) { nx /= norm; ny /= norm; nz /= norm; }
            float p0x = a[0] + ux0, p0y = a[1] + uy0, p0z = a[2] + uz0;
            float p1x = a[0] + ux1, p1y = a[1] + uy1, p1z = a[2] + uz1;
            float p2x = b[0] + ux1, p2y = b[1] + uy1, p2z = b[2] + uz1;
            float p3x = b[0] + ux0, p3y = b[1] + uy0, p3z = b[2] + uz0;
            vertex(vc, pose, p0x, p0y, p0z, 0, 0, nx, ny, nz, r, g, bl, al, 0xF000F0, OverlayTexture.NO_OVERLAY);
            vertex(vc, pose, p1x, p1y, p1z, 1, 0, nx, ny, nz, r, g, bl, al, 0xF000F0, OverlayTexture.NO_OVERLAY);
            vertex(vc, pose, p2x, p2y, p2z, 1, 1, nx, ny, nz, r, g, bl, al, 0xF000F0, OverlayTexture.NO_OVERLAY);
            vertex(vc, pose, p3x, p3y, p3z, 0, 1, nx, ny, nz, r, g, bl, al, 0xF000F0, OverlayTexture.NO_OVERLAY);
        }
    }

    /** 纯色立方体（每面外法线，颜色 uniform，满亮）。 */
    public static void drawColorBox(PoseStack poseStack, MultiBufferSource buffer,
                                    float minX, float minY, float minZ,
                                    float maxX, float maxY, float maxZ, int argb) {
        VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(WHITE_TEXTURE));
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF, a = (argb >>> 24) & 0xFF;
        box(poseStack.last(), vc, minX, minY, minZ, maxX, maxY, maxZ, r, g, b, a);
    }

    /** 贴图立方体（无独立 mesh 时的回退渲染）。 */
    public static void drawTexturedCube(PoseStack poseStack, MultiBufferSource buffer, float sx, float sy, float sz,
                                        PartLook look, int light, boolean foil) {
        ResourceLocation tex = look != null ? look.texture() : PartMaterialResolver.FALLBACK_TEXTURE;
        RenderType rt = RenderType.entityCutoutNoCull(tex);
        VertexConsumer vc = foil ? ItemRenderer.getFoilBufferDirect(buffer, rt, false, true) : buffer.getBuffer(rt);
        PoseStack.Pose pose = poseStack.last();
        float[] argb = look != null ? look.argb() : PartMaterialResolver.WHITE_ARGB;
        int r = Math.round(argb[1] * 255f), g = Math.round(argb[2] * 255f),
                b = Math.round(argb[3] * 255f), a = Math.round(argb[0] * 255f);
        float x = sx * 0.5f, y = sy * 0.5f, z = sz * 0.5f;

        quad(vc, pose, -x, -y, z, x, -y, z, x, y, z, -x, y, z, 0, 0, 1, r, g, b, a, light);
        quad(vc, pose, x, -y, -z, -x, -y, -z, -x, y, -z, x, y, -z, 0, 0, -1, r, g, b, a, light);
        quad(vc, pose, x, -y, z, x, -y, -z, x, y, -z, x, y, z, 1, 0, 0, r, g, b, a, light);
        quad(vc, pose, -x, -y, -z, -x, -y, z, -x, y, z, -x, y, -z, -1, 0, 0, r, g, b, a, light);
        quad(vc, pose, -x, y, z, x, y, z, x, y, -z, -x, y, -z, 0, 1, 0, r, g, b, a, light);
        quad(vc, pose, -x, -y, -z, x, -y, -z, x, -y, z, -x, -y, z, 0, -1, 0, r, g, b, a, light);
    }

    private static void box(PoseStack.Pose pose, VertexConsumer vc,
                            float x0, float y0, float z0, float x1, float y1, float z1,
                            int r, int g, int b, int a) {
        // +Z
        vertex(vc, pose, x0, y0, z1, 0, 0, 0, 0, 1, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x1, y0, z1, 1, 0, 0, 0, 1, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x1, y1, z1, 1, 1, 0, 0, 1, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x0, y1, z1, 0, 1, 0, 0, 1, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        // -Z
        vertex(vc, pose, x1, y0, z0, 0, 0, 0, 0, -1, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x0, y0, z0, 1, 0, 0, 0, -1, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x0, y1, z0, 1, 1, 0, 0, -1, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x1, y1, z0, 0, 1, 0, 0, -1, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        // +X
        vertex(vc, pose, x1, y0, z1, 0, 0, 1, 0, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x1, y0, z0, 1, 0, 1, 0, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x1, y1, z0, 1, 1, 1, 0, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x1, y1, z1, 0, 1, 1, 0, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        // -X
        vertex(vc, pose, x0, y0, z0, 0, 0, -1, 0, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x0, y0, z1, 1, 0, -1, 0, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x0, y1, z1, 1, 1, -1, 0, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x0, y1, z0, 0, 1, -1, 0, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        // +Y
        vertex(vc, pose, x0, y1, z1, 0, 0, 0, 1, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x1, y1, z1, 1, 0, 0, 1, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x1, y1, z0, 1, 1, 0, 1, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x0, y1, z0, 0, 1, 0, 1, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        // -Y
        vertex(vc, pose, x0, y0, z0, 0, 0, 0, -1, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x1, y0, z0, 1, 0, 0, -1, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x1, y0, z1, 1, 1, 0, -1, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x0, y0, z1, 0, 1, 0, -1, 0, r, g, b, a, 0xF000F0, OverlayTexture.NO_OVERLAY);
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose pose,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float x4, float y4, float z4,
                             float nx, float ny, float nz, int r, int g, int b, int a, int light) {
        vertex(vc, pose, x1, y1, z1, 0f, 0f, nx, ny, nz, r, g, b, a, light, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x2, y2, z2, 1f, 0f, nx, ny, nz, r, g, b, a, light, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x3, y3, z3, 1f, 1f, nx, ny, nz, r, g, b, a, light, OverlayTexture.NO_OVERLAY);
        vertex(vc, pose, x4, y4, z4, 0f, 1f, nx, ny, nz, r, g, b, a, light, OverlayTexture.NO_OVERLAY);
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose,
                               float x, float y, float z, float u, float v,
                               float nx, float ny, float nz, int r, int g, int b, int a, int light, int overlay) {
        vc.addVertex(pose, x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(overlay)
                .setLight(light)
                .setNormal(pose, nx, ny, nz);
    }
}
