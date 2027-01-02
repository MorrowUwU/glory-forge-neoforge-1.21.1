package com.morrow.glorymod.client.render;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.morrow.glorymod.geometry.BakedPartMesh;
import com.morrow.glorymod.geometry.MeshJson;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.weapon.AssemblyProgress;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import com.morrow.glorymod.weapon.WeaponForm;
import com.morrow.glorymod.weapon.WeaponForms;
import com.morrow.glorymod.weapon.WeaponMeshes;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.renderer.GeoItemRenderer;

/**
 * 蓝图多面体成品渲染器（继承 GeckoLib {@link GeoItemRenderer} 以满足 GeoItem 渲染管线要求）：
 *
 * <ul>
 *   <li>物品携带 {@code WEAPON_MESHES} 与部件时按 {@link BakedPartMesh} 绘制，不再画静态 geo 立方体；</li>
 *   <li>握持对齐：以 {@code handAnchorPartId} 部件变换的逆矩阵对齐到物品空间原点；GUI 内再做 AABB 居中与自适应缩放；</li>
 *   <li>形态切换：检测 {@link WeaponForms#currentIndex()} 变化后做 450ms 平滑插值（位移/缩放 lerp、旋转 slerp）；</li>
 *   <li>材质：按 {@code fills[].group} 从内嵌 {@link WeaponMeshes#materialLooks()} 绑定贴图与 tint，不依赖客户端数据包表。</li>
 * </ul>
 */
public class WeaponBlueprintRenderer extends GeoItemRenderer<ModularWeaponItem> {

    private static final long SWITCH_DURATION_MS = 450L;

    static final class CachedMesh {
        final PartMeshData data;
        final BakedPartMesh baked;
        // docs/71：部件非均匀缩放烘焙后的网格缓存（键=三轴缩放；少量 LRU，避免逐帧重复缩放顶点）
        private record ScaleKey(float sx, float sy, float sz) {
        }
        private final Map<ScaleKey, com.morrow.glorymod.geometry.PartRenderSpace.RenderMesh> scaledCache =
                new LinkedHashMap<>(4, 0.75f, true) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<ScaleKey, com.morrow.glorymod.geometry.PartRenderSpace.RenderMesh> eldest) {
                        return size() > 8;
                    }
                };

        CachedMesh(PartMeshData data) {
            this.data = data;
            this.baked = BakedPartMesh.bake(data);
        }

        synchronized com.morrow.glorymod.geometry.PartRenderSpace.RenderMesh scaledMesh(float sx, float sy, float sz) {
            ScaleKey key = new ScaleKey(sx, sy, sz);
            var hit = scaledCache.get(key);
            if (hit != null) {
                return hit;
            }
            var rm = com.morrow.glorymod.geometry.PartRenderSpace.scaleRenderMesh(data, baked, sx, sy, sz);
            scaledCache.put(key, rm);
            return rm;
        }
    }

    private static final class SwitchAnimState {
        int lastIndex;
        long startMillis;
        Map<String, TransformData> lastComputed = Map.of();
        Map<String, TransformData> fromMap = Map.of();

        SwitchAnimState(int lastIndex) {
            this.lastIndex = lastIndex;
        }
    }

    private static final Map<String, CachedMesh> meshCache = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, CachedMesh> eldest) {
            return size() > 128;
        }
    };
    private final Map<String, SwitchAnimState> switchStates = new HashMap<>();

    public WeaponBlueprintRenderer() {
        super(new WeaponGeoModel());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext transformType, PoseStack poseStack,
                             MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        // 物品栏/背包等 GUI 上下文：若成品带自定义 2D 图标，直接画平面图标（跳过 3D 网格烘焙/材质/动画渲染）
        if (transformType == ItemDisplayContext.GUI) {
            String icon = stack.get(ModDataComponents.WEAPON_ICON.get());
            if (icon != null && !icon.isEmpty() && WeaponIconRenderer.renderGuiIcon(poseStack, bufferSource, icon)) {
                return;
            }
        }
        WeaponMeshes wm = stack.get(ModDataComponents.WEAPON_MESHES.get());
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        if (wm == null || wm.meshes().isEmpty() || progress == null || progress.parts().isEmpty()) {
            // 旧式/非蓝图部件武器：沿用 GeckoLib 单立方体模型与 triggerAnim 动画
            super.renderByItem(stack, transformType, poseStack, bufferSource, packedLight, packedOverlay);
            return;
        }

        boolean isGui = transformType == ItemDisplayContext.GUI;
        boolean handContext = transformType == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || transformType == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                || transformType == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || transformType == ItemDisplayContext.FIRST_PERSON_LEFT_HAND;

        List<PartState> parts = progress.parts();
        // docs/67 打刀：入鞘时手持渲染隐藏（整把武器由腰间挂鞘渲染绘制）；出鞘时手持只画刀身（鞘在腰间）
        boolean sheathWeapon = com.morrow.glorymod.weapon.SheathState.requiresSheath(stack);
        boolean drawn = com.morrow.glorymod.weapon.SheathState.isDrawn(stack);
        if (handContext && com.morrow.glorymod.weapon.SheathState.hideInHand(sheathWeapon, drawn)) {
            return;
        }
        // docs/60 M4：手持/第一人称隐藏刀鞘部件（出鞘时刀身在手、空鞘挂腰）；GUI 图标显示含鞘全貌
        List<PartState> drawParts;
        if (isGui) {
            drawParts = parts;
        } else {
            java.util.Set<String> sheathIds = com.morrow.glorymod.weapon.SheathState.sheathPartIds(stack, parts);
            drawParts = parts.stream().filter(p -> !sheathIds.contains(p.partId())).toList();
        }
        // docs/69：带鞘武器的手持归一化基准必须与入鞘渲染一致（全部部件，含鞘），否则拔刀交接时刀身大小会跳变；
        // 非带鞘武器保持原行为（仅按实际绘制部件，双持时排除左手组）。
        List<PartState> spanParts = sheathWeapon ? parts : drawParts;
        this.animatable = (ModularWeaponItem) stack.getItem();
        this.currentItemStack = stack;
        this.renderPerspective = transformType;
        if (WeaponRenderProbe.ENABLED) {
            WeaponRenderProbe.bewlrDrawn(transformType);
        }
        WeaponForms forms = stack.get(ModDataComponents.WEAPON_FORMS.get());
        // docs/60 M5：双持生效且当前为主手上下文时只画右手组（左手组由 DualWieldRenderer 按左锚点/左手姿态单独绘制）
        com.morrow.glorymod.weapon.DualWield dualForRender = forms != null && forms.currentForm() != null
                ? forms.currentForm().dual().orElse(null) : null;
        boolean rightHandCtx = transformType == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || transformType == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        if (dualForRender != null && rightHandCtx) {
            net.minecraft.client.player.LocalPlayer local = Minecraft.getInstance().player;
            boolean localMain = local != null && com.morrow.glorymod.weapon.DualWield.isMainHandStack(local, stack);
            boolean dualActive = localMain
                    ? com.morrow.glorymod.weapon.DualWield.isActive(local, stack)
                    : local == null || local.getOffhandItem().isEmpty();
            if (dualActive) {
                java.util.Set<String> leftIds = dualForRender.offhandSet();
                drawParts = drawParts.stream().filter(p -> !leftIds.contains(p.partId())).toList();
            }
        }
        // 原始基础姿态表：来自 WEAPON_FORMS.forms[0]（切换提交改写 ASSEMBLY_PROGRESS.parts 时也不会变化），
        // 保证 uniformScale / 基础锚点在任何形态、任何提交时刻都恒定。
        Map<String, TransformData> baseMap = forms != null ? forms.basePartTransforms(parts) : fallbackBaseMap(parts);
        Map<String, TransformData> target = targetTransforms(parts, forms, baseMap);
        Map<String, TransformData> interpolated = interpolate(stack, target);

        // 1) 解析每部件网格缓存与包围盒（spanParts 可能包含不直接绘制的鞘部件，用于统一缩放基准）
        Map<String, CachedMesh> partMeshes = new HashMap<>();
        Map<String, float[]> localBounds = new HashMap<>();
        for (PartState p : spanParts) {
            CachedMesh cm = cachedMesh(p, wm);
            if (cm != null) {
                partMeshes.put(p.partId(), cm);
                localBounds.put(p.partId(), cm.data.bounds());
            } else {
                localBounds.put(p.partId(), fallbackBounds(p));
            }
        }

        // 2) 锚点变换的逆矩阵：把握持部件原点与朝向对齐到物品空间；再叠加上手部握点姿态偏移的逆矩阵（调整手持姿势同步到成品）
        String anchorId = resolveAnchorId(spanParts, wm.handAnchorPartId());
        TransformData anchorTf = interpolated.getOrDefault(anchorId, baseMap.getOrDefault(anchorId, TransformData.IDENTITY));
        TransformData ho = wm.handPoseOffset();
        Quaternionf hoq = new Quaternionf(ho.qx(), ho.qy(), ho.qz(), ho.qw()).normalize();
        Matrix4f handOffsetInv = new Matrix4f().translate(ho.px(), ho.py(), ho.pz()).rotate(hoq).invert();
        Matrix4f anchorInv = new Matrix4f(handOffsetInv).mul(new Matrix4f(rigidMatrix(anchorTf)).invert());

        // 缩放比例与基础锚点固定由形态 0 原始姿态决定（绝不因切换形态或切换提交改变整把武器的缩放比例）
        Matrix4f baseAnchorInv = new Matrix4f(rigidMatrix(baseMap.getOrDefault(anchorId, TransformData.IDENTITY))).invert();
        float bMinX = Float.MAX_VALUE, bMinY = Float.MAX_VALUE, bMinZ = Float.MAX_VALUE;
        float bMaxX = -Float.MAX_VALUE, bMaxY = -Float.MAX_VALUE, bMaxZ = -Float.MAX_VALUE;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (PartState p : spanParts) {
            float[] b = localBounds.get(p.partId());
            TransformData tf = interpolated.getOrDefault(p.partId(), baseMap.getOrDefault(p.partId(), p.transform()));
            Matrix4f local = new Matrix4f(anchorInv).mul(toMatrix(tf));
            Matrix4f baseLocal = new Matrix4f(baseAnchorInv).mul(toMatrix(baseMap.getOrDefault(p.partId(), p.transform())));
            for (int cx = 0; cx < 2; cx++) {
                for (int cy = 0; cy < 2; cy++) {
                    for (int cz = 0; cz < 2; cz++) {
                        Vector3f v = new Vector3f(cx == 0 ? b[0] : b[3], cy == 0 ? b[1] : b[4], cz == 0 ? b[2] : b[5]);
                        Vector3f bv = new Vector3f(v);
                        local.transformPosition(v);
                        baseLocal.transformPosition(bv);
                        minX = Math.min(minX, v.x);
                        minY = Math.min(minY, v.y);
                        minZ = Math.min(minZ, v.z);
                        maxX = Math.max(maxX, v.x);
                        maxY = Math.max(maxY, v.y);
                        maxZ = Math.max(maxZ, v.z);
                        bMinX = Math.min(bMinX, bv.x);
                        bMinY = Math.min(bMinY, bv.y);
                        bMinZ = Math.min(bMinZ, bv.z);
                        bMaxX = Math.max(bMaxX, bv.x);
                        bMaxY = Math.max(bMaxY, bv.y);
                        bMaxZ = Math.max(bMaxZ, bv.z);
                    }
                }
            }
        }
        float baseMaxSpan = Math.max(0.001f, Math.max(bMaxX - bMinX, Math.max(bMaxY - bMinY, bMaxZ - bMinZ)));
        float targetSize = isGui ? 0.92f : 1.05f;
        float uniformScale = Math.max(0.02f, Math.min(8f, targetSize / baseMaxSpan));

        // docs/67 修订：先缩放再平移中心（S * T(-C) * anchorInv）。若写成 T(-C)*S*anchorInv，中心会被缩放成 (S-1)C，
        // 长武器/非居中锚点会出现明显偏移（实际武器与蓝图人形参考位置不一致）。
        Matrix4f root = new Matrix4f();
        root.scale(uniformScale);
        if (isGui) {
            root.translate(-(minX + maxX) * 0.5f, -(minY + maxY) * 0.5f, -(minZ + maxZ) * 0.5f);
        }
        root.mul(anchorInv);

        if (isGui) {
            Lighting.setupFor3DItems();
            RenderSystem.enableDepthTest();
        }

        poseStack.pushPose();
        // 原版 ItemRenderer 在进入 BEWLR 前平移了 (-0.5, -0.5, -0.5)，这里回到物品中心空间
        poseStack.translate(0.5f, 0.5f, 0.5f);
        if (!isGui) {
            applyThirdPersonBehaviorPose(poseStack, stack, transformType);
        }
        poseStack.mulPose(root);

        drawParts(poseStack, bufferSource, drawParts, partMeshes, localBounds, interpolated, wm,
                packedLight, packedOverlay, stack.hasFoil());
        poseStack.popPose();

        if (isGui) {
            MultiBufferSource.BufferSource bs = bufferSource instanceof MultiBufferSource.BufferSource bsrc
                    ? bsrc : Minecraft.getInstance().renderBuffers().bufferSource();
            bs.endBatch();
            RenderSystem.enableDepthTest();
            Lighting.setupFor3DItems();
        }
        this.animatable = null;
        this.currentItemStack = null;
    }


    /** 绘制部件列表（docs/60 M4 公共底座：手持/GUI 与入鞘腰间渲染共用同一套网格缓存与贴花层）。 */
    static void drawParts(PoseStack poseStack, MultiBufferSource bufferSource, List<PartState> parts,
                          Map<String, CachedMesh> partMeshes, Map<String, float[]> localBounds,
                          Map<String, TransformData> transforms, WeaponMeshes wm,
                          int packedLight, int packedOverlay, boolean foil) {
        for (PartState part : parts) {
            TransformData tf = transforms.getOrDefault(part.partId(), part.transform());
            poseStack.pushPose();
            CachedMesh cm = partMeshes.get(part.partId());
            if (cm != null) {
                // docs/71：位姿只保留平移+旋转，部件缩放（sx/sy/sz）烘焙进网格顶点本身。
                // 这样基础网格与铭文/宝石/瑕疵/光泽图层同处一个已缩放坐标系：最终外观与旧的 T*R*S 完全一致，
                // 但按网格局部面基构建的贴花不再被父级非均匀缩放拉扁/拉长（铭文/宝石不变形）。
                poseStack.mulPose(rigidMatrix(tf));
                PartMeshData layerMesh = cm.data;
                BakedPartMesh layerBaked = cm.baked;
                if (!com.morrow.glorymod.geometry.PartRenderSpace.isUnitScale(tf.sx(), tf.sy(), tf.sz())) {
                    var rm = cm.scaledMesh(tf.sx(), tf.sy(), tf.sz());
                    layerMesh = rm.data();
                    layerBaked = rm.baked();
                }
                Map<String, PartMaterialResolver.PartLook> looks =
                        PartMaterialResolver.forItem(part.fills(), wm, layerMesh);
                PartMeshRenderer.drawMesh(poseStack, bufferSource, layerBaked, looks, packedLight,
                        packedOverlay, part.finish().glow() && part.finish().runeCount() > 0);
                PartMeshRenderer.stickers(poseStack, bufferSource, layerMesh, part, packedLight);
                PartMeshRenderer.gemLayer(poseStack, bufferSource, layerMesh, part, packedLight);
                PartMeshRenderer.runeLayer(poseStack, bufferSource, layerMesh, part, packedLight);
                PartMeshRenderer.glossLayer(poseStack, bufferSource, layerMesh, part, packedLight);
            } else {
                // 无网格的兜底方块仍走完整 T*R*S 位姿（尺寸未烘焙缩放）
                poseStack.mulPose(toMatrix(tf));
                float[] b = localBounds.getOrDefault(part.partId(), fallbackBounds(part));
                PartMaterialResolver.PartLook look = PartMaterialResolver.singleLook(part.fills(), null, "solid");
                PartMeshRenderer.drawTexturedCube(poseStack, bufferSource,
                        b[3] - b[0], b[4] - b[1], b[5] - b[2], look, packedLight, foil);
            }
            poseStack.popPose();
        }
    }

    /**
     * 入鞘态渲染（docs/60 M4）：在调用方已定位到「身体挂点局部空间」（Body 模型空间：+Y 向下、-Z 向前、+X 玩家左侧，
     * 1 单位 = 1 格）后调用。绘制整把武器（含 sheath 部件）：先把武器空间归一到握持锚点与统一尺寸，
     * 再按「武器竖直（+Y 向上）→ 身体模型（+Y 向下）绕 Z 旋转 180°」的基准，叠加 {@code stowed.transform} 相对姿态。
     */
    public static void renderStowed(PoseStack poseStack, MultiBufferSource bufferSource, ItemStack stack,
                                    int packedLight, int packedOverlay) {
        renderStowed(poseStack, bufferSource, stack, packedLight, packedOverlay, false);
    }

    /**
     * 入鞘/挂腰渲染重载（docs/67）：{@code sheathOnly=true} 时只绘制刀鞘部件（打刀出鞘时腰间空鞘），
     * 位置与缩放仍按整把武器计算，保证空鞘与带鞘武器处于同一挂点位置。
     */
    public static void renderStowed(PoseStack poseStack, MultiBufferSource bufferSource, ItemStack stack,
                                    int packedLight, int packedOverlay, boolean sheathOnly) {
        WeaponMeshes wm = stack.get(ModDataComponents.WEAPON_MESHES.get());
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        com.morrow.glorymod.blueprint.BlueprintStowed stowed = com.morrow.glorymod.weapon.SheathState.stowedOrDefault(stack);
        if (wm == null || wm.meshes().isEmpty() || progress == null || progress.parts().isEmpty() || stowed == null) {
            return;
        }
        List<PartState> parts = progress.parts();
        java.util.Set<String> sheathIds = com.morrow.glorymod.weapon.SheathState.sheathPartIds(stack, parts);
        List<PartState> drawParts = parts;
        if (sheathOnly) {
            drawParts = parts.stream().filter(p -> sheathIds.contains(p.partId())).toList();
            if (drawParts.isEmpty()) {
                return;
            }
        }
        if (WeaponRenderProbe.ENABLED) {
            WeaponRenderProbe.stowedDrawn(sheathOnly);
        }
        WeaponForms forms = stack.get(ModDataComponents.WEAPON_FORMS.get());
        Map<String, TransformData> transforms = forms != null ? forms.basePartTransforms(parts) : fallbackBaseMap(parts);

        Map<String, CachedMesh> partMeshes = new HashMap<>();
        Map<String, float[]> localBounds = new HashMap<>();
        for (PartState p : parts) {
            CachedMesh cm = cachedMesh(p, wm);
            if (cm != null) {
                partMeshes.put(p.partId(), cm);
                localBounds.put(p.partId(), cm.data.bounds());
            } else {
                localBounds.put(p.partId(), fallbackBounds(p));
            }
        }
        // docs/69：与编辑器预览、ES 拔刀 Socket 共用同一套入鞘放置计算（SheathSocket）
        com.morrow.glorymod.weapon.SheathSocket.Placement placement =
                com.morrow.glorymod.weapon.SheathSocket.compute(parts, transforms, wm.handAnchorPartId(), stowed,
                        sheathIds, p -> localBounds.get(p.partId()));
        if (placement == null) {
            return;
        }
        Matrix4f pose = placement.poseMatrix();
        if (WeaponRenderProbe.ENABLED) {
            TransformData anchorTf = transforms.getOrDefault(placement.anchorId(), TransformData.IDENTITY);
            WeaponRenderProbe.recordStowedPlacement(pose,
                    new Vector3f(anchorTf.px(), anchorTf.py(), anchorTf.pz()), sheathOnly);
        }
        poseStack.pushPose();
        poseStack.mulPose(pose);
        drawParts(poseStack, bufferSource, drawParts, partMeshes, localBounds, transforms, wm,
                packedLight, packedOverlay, stack.hasFoil());
        poseStack.popPose();
    }

    /**
     * 双持左手组渲染（docs/60 M5）：只画当前形态左手组部件，以 {@code offhandAnchorPartId} 为锚点、
     * {@code offhandPoseOffset} 为握姿偏移对齐到方格原点（调用方已定位到左手握持空间）。不做镜像/复制，
     * 左手就是蓝图里拆出来的那一组部件。
     */
    public static void renderDualLeftHand(PoseStack poseStack, MultiBufferSource bufferSource, ItemStack stack,
                                          int packedLight, int packedOverlay) {
        WeaponMeshes wm = stack.get(ModDataComponents.WEAPON_MESHES.get());
        AssemblyProgress progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        com.morrow.glorymod.weapon.DualWield dual = com.morrow.glorymod.weapon.DualWield.current(stack);
        if (dual == null || wm == null || wm.meshes().isEmpty() || progress == null || progress.parts().isEmpty()) {
            return;
        }
        List<PartState> leftParts = dual.leftParts(progress.parts());
        if (leftParts.isEmpty()) {
            return;
        }
        WeaponForms forms = stack.get(ModDataComponents.WEAPON_FORMS.get());
        Map<String, TransformData> baseMap = forms != null ? forms.basePartTransforms(progress.parts()) : fallbackBaseMap(progress.parts());
        Map<String, TransformData> target = targetTransforms(progress.parts(), forms, baseMap);

        Map<String, CachedMesh> partMeshes = new HashMap<>();
        Map<String, float[]> localBounds = new HashMap<>();
        for (PartState p : leftParts) {
            CachedMesh cm = cachedMesh(p, wm);
            if (cm != null) {
                partMeshes.put(p.partId(), cm);
                localBounds.put(p.partId(), cm.data.bounds());
            } else {
                localBounds.put(p.partId(), fallbackBounds(p));
            }
        }
        String anchorId = dual.offhandAnchorPartId();
        boolean anchorInLeft = false;
        for (PartState lp : leftParts) {
            if (lp.partId().equals(anchorId)) {
                anchorInLeft = true;
                break;
            }
        }
        if (!anchorInLeft) {
            anchorId = resolveAnchorId(leftParts, "");
        }
        TransformData anchorTf = target.getOrDefault(anchorId, baseMap.getOrDefault(anchorId, TransformData.IDENTITY));
        TransformData ho = dual.offhandPoseOffset();
        Quaternionf hoq = new Quaternionf(ho.qx(), ho.qy(), ho.qz(), ho.qw()).normalize();
        Matrix4f handOffsetInv = new Matrix4f().translate(ho.px(), ho.py(), ho.pz()).rotate(hoq).invert();
        Matrix4f anchorInv = new Matrix4f(handOffsetInv).mul(new Matrix4f(rigidMatrix(anchorTf)).invert());

        // 缩放基准按左手组自身基础姿态（与主手同样算法，切换形态不改变左手的整体缩放）
        TransformData baseAnchorTf = baseMap.getOrDefault(anchorId, TransformData.IDENTITY);
        Matrix4f baseAnchorInv = new Matrix4f(rigidMatrix(baseAnchorTf)).invert();
        float bMinX = Float.MAX_VALUE, bMinY = Float.MAX_VALUE, bMinZ = Float.MAX_VALUE;
        float bMaxX = -Float.MAX_VALUE, bMaxY = -Float.MAX_VALUE, bMaxZ = -Float.MAX_VALUE;
        for (PartState p : leftParts) {
            float[] b = localBounds.get(p.partId());
            TransformData btf = baseMap.getOrDefault(p.partId(), p.transform());
            Matrix4f baseLocal = new Matrix4f(baseAnchorInv).mul(toMatrix(btf));
            for (int cx = 0; cx < 2; cx++) {
                for (int cy = 0; cy < 2; cy++) {
                    for (int cz = 0; cz < 2; cz++) {
                        Vector3f bv = new Vector3f(cx == 0 ? b[0] : b[3], cy == 0 ? b[1] : b[4], cz == 0 ? b[2] : b[5]);
                        baseLocal.transformPosition(bv);
                        bMinX = Math.min(bMinX, bv.x);
                        bMaxX = Math.max(bMaxX, bv.x);
                        bMinY = Math.min(bMinY, bv.y);
                        bMaxY = Math.max(bMaxY, bv.y);
                        bMinZ = Math.min(bMinZ, bv.z);
                        bMaxZ = Math.max(bMaxZ, bv.z);
                    }
                }
            }
        }
        float baseSpan = Math.max(0.001f, Math.max(bMaxX - bMinX, Math.max(bMaxY - bMinY, bMaxZ - bMinZ)));
        float uniformScale = Math.max(0.02f, Math.min(8f, 1.05f / baseSpan));
        Matrix4f root = new Matrix4f();
        root.scale(uniformScale);
        root.mul(anchorInv);

        poseStack.pushPose();
        poseStack.mulPose(root);
        drawParts(poseStack, bufferSource, leftParts, partMeshes, localBounds, target, wm,
                packedLight, packedOverlay, stack.hasFoil());
        poseStack.popPose();
    }

    /** 第三人称手持（非第一人称）针对弓/弩/三叉戟的杆身轴向微调：模型柄部在根原点、杆身沿 +Y。 */
    private static void applyThirdPersonBehaviorPose(PoseStack poseStack, ItemStack stack, ItemDisplayContext context) {
        boolean tpRight = context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        boolean tpLeft = context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        if (!tpRight && !tpLeft) {
            return;
        }
        int sign = tpRight ? 1 : -1;
        String behavior = com.morrow.glorymod.weapon.VanillaWeaponBehavior.behaviorOf(stack);
        switch (behavior) {
            case "bow" -> {
                poseStack.translate(0.0f, 0.0f, 0.08f);
                poseStack.mulPose(Axis.XP.rotationDegrees(70.0f));
                poseStack.mulPose(Axis.ZP.rotationDegrees(sign * -12.0f));
            }
            case "crossbow" -> {
                poseStack.mulPose(Axis.XP.rotationDegrees(78.0f));
                poseStack.mulPose(Axis.ZP.rotationDegrees(sign * -35.0f));
                poseStack.translate(0.0f, -0.05f, 0.05f);
            }
            case "trident" -> {
                poseStack.mulPose(Axis.XP.rotationDegrees(40.0f));
                poseStack.mulPose(Axis.YP.rotationDegrees(sign * 18.0f));
                poseStack.mulPose(Axis.ZP.rotationDegrees(sign * -18.0f));
            }
            default -> {
            }
        }
    }

    static CachedMesh cachedMesh(PartState part, WeaponMeshes wm) {
        String json = wm.meshes().get(part.meshId());
        if (json == null) {
            json = wm.meshes().get("meshes/" + part.partId() + ".json");
        }
        if (json == null) {
            return null;
        }
        CachedMesh hit = meshCache.get(json);
        if (hit != null) {
            return hit;
        }
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            CachedMesh cm = MeshJson.fromJson(root).map(m -> new CachedMesh(m)).orElse(null);
            if (cm != null) {
                meshCache.put(json, cm);
            }
            return cm;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static float[] fallbackBounds(PartState part) {
        List<Float> ms = part.meshSize();
        float sx = ms.size() == 3 ? ms.get(0) : 0.16f;
        float sy = ms.size() == 3 ? ms.get(1) : 0.5f;
        float sz = ms.size() == 3 ? ms.get(2) : 0.08f;
        return new float[]{-sx / 2f, -sy / 2f, -sz / 2f, sx / 2f, sy / 2f, sz / 2f};
    }

    private static int partsKeyHash(ItemStack stack) {
        com.morrow.glorymod.weapon.AssemblyProgress pr = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        if (pr == null) {
            return 0;
        }
        int h = 1;
        for (com.morrow.glorymod.part.PartState p : pr.parts()) {
            h = 31 * h + p.partId().hashCode();
        }
        return h;
    }

    private Map<String, TransformData> interpolate(ItemStack stack, Map<String, TransformData> target) {
        WeaponForms wf = stack.get(ModDataComponents.WEAPON_FORMS.get());
        // 稳定的渲染实例 key：不随 currentIndex 或背包同步后的新 stack 引用变化（否则切换时会新建 SwitchAnimState 导致瞬间跳到目标而闪一下）
        String id = "f" + (wf != null ? wf.forms().hashCode() : 0) + "_" + partsKeyHash(stack);
        int currentIndex = -1;
        if (wf != null) {
            currentIndex = wf.currentIndex();
        }
        SwitchAnimState st = switchStates.get(id);
        if (st == null) {
            if (switchStates.size() > 32) {
                switchStates.clear();
            }
            st = new SwitchAnimState(currentIndex);
            st.lastComputed = new LinkedHashMap<>(target);
            switchStates.put(id, st);
        }
        if (st.lastIndex != currentIndex) {
            st.fromMap = new LinkedHashMap<>(st.lastComputed);
            st.startMillis = System.currentTimeMillis();
            st.lastIndex = currentIndex;
        }
        long elapsed = System.currentTimeMillis() - st.startMillis;
        float t = st.fromMap.isEmpty() ? 1f : Math.max(0f, Math.min(1f, (float) elapsed / SWITCH_DURATION_MS));
        t = t * t * (3f - 2f * t); // smoothstep
        Map<String, TransformData> out = new LinkedHashMap<>();
        for (Map.Entry<String, TransformData> e : target.entrySet()) {
            TransformData dst = e.getValue();
            TransformData src = st.fromMap.get(e.getKey());
            out.put(e.getKey(), src == null || t >= 1f ? dst : lerpTransform(src, dst, t));
        }
        st.lastComputed = out;
        return out;
    }

    static TransformData lerpTransform(TransformData a, TransformData b, float t) {
        Quaternionf qa = new Quaternionf(a.qx(), a.qy(), a.qz(), a.qw()).normalize();
        Quaternionf qb = new Quaternionf(b.qx(), b.qy(), b.qz(), b.qw()).normalize();
        qa.slerp(qb, t);
        return new TransformData(
                a.px() + (b.px() - a.px()) * t,
                a.py() + (b.py() - a.py()) * t,
                a.pz() + (b.pz() - a.pz()) * t,
                qa.x, qa.y, qa.z, qa.w,
                a.sx() + (b.sx() - a.sx()) * t,
                a.sy() + (b.sy() - a.sy()) * t,
                a.sz() + (b.sz() - a.sz()) * t);
    }

    private static Map<String, TransformData> targetTransforms(List<PartState> parts, WeaponForms forms,
                                                                Map<String, TransformData> baseMap) {
        Map<String, TransformData> out = new LinkedHashMap<>();
        WeaponForm form = forms != null ? forms.currentForm() : null;
        Map<String, TransformData> formMap = form != null ? form.partTransforms() : Map.of();
        for (PartState p : parts) {
            TransformData dst = formMap.getOrDefault(p.partId(), baseMap.getOrDefault(p.partId(), p.transform()));
            TransformData base = baseMap.getOrDefault(p.partId(), p.transform());
            // 魔法部件（勾选“魔法部件”）的变形动画允许缩放：保留形态目标缩放；非魔法部件仍锁定基础姿态缩放
            float sx = p.allowFloating() ? dst.sx() : base.sx();
            float sy = p.allowFloating() ? dst.sy() : base.sy();
            float sz = p.allowFloating() ? dst.sz() : base.sz();
            out.put(p.partId(), new TransformData(dst.px(), dst.py(), dst.pz(), dst.qx(), dst.qy(), dst.qz(), dst.qw(),
                    sx, sy, sz));
        }
        return out;
    }

    private static Map<String, TransformData> fallbackBaseMap(List<PartState> parts) {
        Map<String, TransformData> m = new LinkedHashMap<>();
        for (PartState p : parts) {
            m.put(p.partId(), p.transform());
        }
        return m;
    }

    private static String resolveAnchorId(List<PartState> parts, String declared) {
        return com.morrow.glorymod.weapon.SheathSocket.resolveAnchorId(parts, declared);
    }

    private static Matrix4f toMatrix(TransformData t) {
        Quaternionf q = new Quaternionf(t.qx(), t.qy(), t.qz(), t.qw()).normalize();
        return new Matrix4f().translate(t.px(), t.py(), t.pz()).rotate(q).scale(t.sx(), t.sy(), t.sz());
    }

    /**
     * 仅平移+旋转的刚体矩阵（不含缩放）。docs/67 修复：握持锚点部件在蓝图里被非均匀缩放（如拉长握柄）时，
     * 若锚点逆矩阵带缩放会把整把武器全局压扁/拉伸，再经 uniformScale 归一后表现为实际武器比蓝图更粗。
     * 对齐到锚点握持坐标系只应使用刚体逆变换，各部件自身缩放仍由各自变换保留。
     */
    private static Matrix4f rigidMatrix(TransformData t) {
        Quaternionf q = new Quaternionf(t.qx(), t.qy(), t.qz(), t.qw()).normalize();
        return new Matrix4f().translate(t.px(), t.py(), t.pz()).rotate(q);
    }
}
