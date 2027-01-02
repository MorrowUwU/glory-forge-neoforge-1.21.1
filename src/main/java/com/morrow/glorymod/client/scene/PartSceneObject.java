package com.morrow.glorymod.client.scene;

import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.ISceneInteractable;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.ISceneRendering;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.SceneObject;
import com.lowdragmc.lowdraglib2.math.Ray;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import com.morrow.glorymod.geometry.BakedPartMesh;
import com.morrow.glorymod.geometry.MeshOps;
import com.morrow.glorymod.geometry.MeshRaycast;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.client.render.PartMaterialResolver;
import com.morrow.glorymod.client.render.PartMeshRenderer;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.part.PartState;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

/**
 * 自定义多面体部件的场景对象：继承 {@link SceneObject}，实现 {@link ISceneRendering} 与
 * {@link ISceneInteractable}，不依赖 {@code BlockModelObject}。
 *
 * <p>M8：直接烘焙并绘制 {@link BakedPartMesh}（顶点/面、材质组、UV 集分离；材质贴图按 fills.group 绑定），
 * 点击场景内对象时通过本地射线求交选择部件与具体面（faceIndex）。</p>
 */
public final class PartSceneObject extends SceneObject implements ISceneRendering, ISceneInteractable {

    public static final int SELECTED_FRAME_ARGB = 0xE833F27A; // 选中改为绿色细描边
    public static final int SELECTED_FACE_ARGB = 0x44B9F6CA;
    public static final int ERROR_FRAME_ARGB = 0xFFFF3B3B;
    public static final int WARNING_FRAME_ARGB = 0xFFFFD54F; // 未正确连接/浮空黄色描边
    public static final int EDGE_FRAME_ARGB = 0xFF40E0FF; // 网格选中边高亮
    public static final int WIREFRAME_EDGE_ARGB = 0xFFFFFFFF; // 选中部件普通网格边线框（亮白细线）
    public static final int VERTEX_NORMAL_ARGB = 0xFFFFEB3B; // 普通顶点手柄（亮黄）
    public static final int VERTEX_SELECTED_ARGB = 0xFFFF6D00; // 当前选中顶点手柄（亮橙）
    public static final int EDGE_ENDPOINT_ARGB = 0xFF40E0FF; // 高亮边端点手柄（青）
    public static final int INSERT_PREVIEW_ARGB = 0xFFFF40FF; // 边上即将插入的新顶点预览（亮紫红）
    public static final int HOVER_VERTEX_ARGB = 0xFF00FF88; // 鼠标悬浮/正在拖动的顶点（亮翠绿）

    /** 网格顶点/边手柄拾取回调（仅在 3D 场景编辑器内触发）。 */
    public interface MeshHandleListener {
        void onVertexPicked(String partId, int vertexIndex);
        void onEdgePicked(String partId, int v0, int v1);
        default void onVertexDragStart(String partId, int vertexIndex) { }
        default void onVertexDragging(String partId, int vertexIndex, float x, float y, float z) { }
        default void onVertexDragEnd(String partId, int vertexIndex, float x, float y, float z) { }
    }

    private final String partId;
    private PartMeshData meshData;
    private BakedPartMesh bakedMesh;
    // docs/71：部件场景对象带非均匀局部缩放时，把缩放烘焙进临时网格再以「撤销缩放」的位姿绘制，
    // 使铭文/宝石/光泽等面局部图层与缩放后的网格同处一个坐标系（贴花不被非均匀缩放拉扁/拉长）。
    private PartMeshData scaledMeshData;
    private BakedPartMesh scaledBakedMesh;
    private PartMeshData scaledSource;
    private float scaledSx = 1f, scaledSy = 1f, scaledSz = 1f;
    private Map<String, PartMaterialResolver.PartLook> looks = Map.of();
    private float sizeX = 0.2f;
    private float sizeY = 0.5f;
    private float sizeZ = 0.1f;
    private PartMaterialResolver.PartLook fallbackLook;

    private boolean selected;
    private boolean errorHighlight;
    private boolean warningHighlight;
    private int edgeVertexA = -1;
    private int edgeVertexB = -1;
    private int selectedFace = -1;
    private BiConsumer<String, Integer> pickListener;
    private boolean wireframeVisible = false;
    private int selectedVertexIndex = -1;
    private float edgePreviewT = -1f; // <0 不绘制插入位置预览点
    private MeshHandleListener meshHandleListener;
    private boolean solidPreviewMode;
    private int solidPreviewArgb = 0xFF64B5F6;
    private PartState lastPart;
    private int hoveredVertexIndex = -1;
    private int draggingVertexIndex = -1;
    private Vector3f dragPlanePoint = new Vector3f();
    private Vector3f dragPlaneNormal = new Vector3f(0f, 0f, 1f);
    private Vector3f dragGrabOffsetWorld = new Vector3f();
    private float dragLastX, dragLastY, dragLastZ;

    public PartSceneObject(PartState part) {
        this(part, null);
    }

    public PartSceneObject(PartState part, PartMeshData initialMesh) {
        this.partId = part.partId();
        refresh(part, initialMesh);
    }

    /** 更新运行时外观（fills 变化、替换后）；mesh 为 null 时保留已有网格。 */
    public void refresh(PartState part) {
        refresh(part, meshData);
    }

    /** 更新网格几何与材质外观（mesh 为 null 时回退标准立方体）。顶点拖动期间保留本地实时预览网格不被旧同步覆盖。 */
    public void refresh(PartState part, PartMeshData mesh) {
        if (draggingVertexIndex >= 0 && this.meshData != null) {
            // 拖动中只更新外观与 lastPart，几何由本地拖动实时维护
            this.lastPart = part;
            this.looks = PartMaterialResolver.forEditor(part, this.meshData);
            this.fallbackLook = PartMaterialResolver.singleLook(part.fills(), null, "solid");
            if (this.solidPreviewMode) {
                applySolidPreviewLooks();
            }
            return;
        }
        this.meshData = mesh != null ? mesh : null;
        this.bakedMesh = this.meshData != null ? BakedPartMesh.bake(this.meshData) : null;
        this.looks = PartMaterialResolver.forEditor(part, this.meshData);
        float[] size = resolveCubeSize(part);
        this.sizeX = size[0];
        this.sizeY = size[1];
        this.sizeZ = size[2];
        this.lastPart = part;
        this.fallbackLook = PartMaterialResolver.singleLook(part.fills(), null, "solid");
        if (this.solidPreviewMode) {
            applySolidPreviewLooks();
        }
        if (this.meshData != null) {
            float[] b = this.meshData.bounds();
            if (b[3] - b[0] > 1e-4f) {
                this.sizeX = b[3] - b[0];
                this.sizeY = b[4] - b[1];
                this.sizeZ = b[5] - b[2];
            }
        }
        if (this.selectedFace >= meshFaceCount()) {
            this.selectedFace = -1;
        }
    }

    public String partId() {
        return partId;
    }

    public PartMeshData meshData() {
        return meshData;
    }

    public BakedPartMesh bakedMesh() {
        return bakedMesh;
    }

    /** 当前渲染使用的材质组（供铭文界面等外部预览复用）。 */
    public java.util.Map<String, com.morrow.glorymod.client.render.PartMaterialResolver.PartLook> renderLooks() {
        return looks;
    }

    public int meshFaceCount() {
        return meshData != null ? meshData.faces().size() : 0;
    }

    public boolean selected() {
        return selected;
    }

    public boolean errorHighlight() {
        return errorHighlight;
    }

    public void setErrorHighlight(boolean errorHighlight) {
        this.errorHighlight = errorHighlight;
    }

    public boolean warningHighlight() {
        return warningHighlight;
    }

    public void setWarningHighlight(boolean warningHighlight) {
        this.warningHighlight = warningHighlight;
    }

    /** 设置多面体编辑中要高亮的边端点（无网格或越界自动忽略）；-1 表示取消高亮。 */
    public void setHighlightedEdge(int vertexA, int vertexB) {
        this.edgeVertexA = vertexA;
        this.edgeVertexB = vertexB;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
        if (!selected) {
            this.selectedFace = -1;
        }
    }

    public int selectedFace() {
        return selectedFace;
    }

    public void setSelectedFace(int faceIndex) {
        this.selectedFace = (faceIndex >= 0 && faceIndex < meshFaceCount()) ? faceIndex : -1;
    }

    public void setPickListener(BiConsumer<String, Integer> listener) {
        this.pickListener = listener;
    }

    /** 是否绘制该部件的网格线框、顶点手柄与边加点预览点（通常仅选中部件开启）。 */
    public void setWireframeVisible(boolean wireframeVisible) {
        this.wireframeVisible = wireframeVisible;
    }

    public boolean wireframeVisible() {
        return wireframeVisible;
    }

    /** 直接以指定顶点序号进入顶点拖动（供网格页顶点优先拾取调用，跳过面/Gizmo 争抢）。 */
    public boolean beginVertexDragAt(Ray mouseRay, int vi) {
        if (meshData == null || vi < 0 || vi >= meshData.vertices().size() || mouseRay == null) {
            return false;
        }
        this.selectedVertexIndex = vi;
        beginVertexDrag(vi, mouseRay);
        if (meshHandleListener != null) {
            meshHandleListener.onVertexPicked(partId, vi);
            meshHandleListener.onVertexDragStart(partId, vi);
        }
        return true;
    }

    /** 顶点到射线方向的垂直距离（米），用于跨部件全局选最近手柄顶点。 */
    public double vertexPerpDistance(int vi, Ray mouseRay) {
        Vector3f dir = new Vector3f(mouseRay.getDirection());
        if (dir.lengthSquared() < 1e-12f || vi < 0 || meshData == null || vi >= meshData.vertices().size()) {
            return Double.POSITIVE_INFINITY;
        }
        dir.normalize();
        float[] v = meshData.vertices().get(vi);
        Vector3f vw = transform().localToWorldMatrix().transformPosition(new Vector3f(v[0], v[1], v[2]), new Vector3f());
        Vector3f wp = vw.sub(mouseRay.startPos());
        double t = wp.dot(dir);
        if (t <= 0) return Double.POSITIVE_INFINITY;
        return wp.sub(new Vector3f(dir).mul((float) t)).length();
    }

    public void setSelectedVertexIndex(int selectedVertexIndex) {
        this.selectedVertexIndex = selectedVertexIndex;
    }

    /** 边上新顶点预览位置的比例 t（0..1）；传负值关闭预览点。 */
    public void setEdgePreviewT(float edgePreviewT) {
        this.edgePreviewT = edgePreviewT;
    }

    public void setMeshHandleListener(MeshHandleListener meshHandleListener) {
        this.meshHandleListener = meshHandleListener;
    }

    /** 开启纯色预览模式（蓝图绘制台用于区分部件；武器锻造台对未填材料部件也可临时使用纯色）。 */
    public void setSolidPreview(boolean on, int argb) {
        if (this.solidPreviewMode != on || this.solidPreviewArgb != argb) {
            this.solidPreviewMode = on;
            this.solidPreviewArgb = argb == 0 ? 0xFF64B5F6 : argb;
            applySolidPreviewLooks();
        }
    }

    private void applySolidPreviewLooks() {
        if (!solidPreviewMode) {
            if (lastPart != null) {
                this.looks = PartMaterialResolver.forEditor(lastPart, this.meshData);
                this.fallbackLook = PartMaterialResolver.singleLook(lastPart.fills(), null, "solid");
            }
            return;
        }
        int a = (solidPreviewArgb >>> 24) & 0xFF;
        int r = (solidPreviewArgb >>> 16) & 0xFF;
        int g = (solidPreviewArgb >>> 8) & 0xFF;
        int b = solidPreviewArgb & 0xFF;
        float[] argbF = new float[]{a / 255f, r / 255f, g / 255f, b / 255f};
        String layer = a < 255 ? "translucent" : "solid";
        PartMaterialResolver.PartLook look = new PartMaterialResolver.PartLook(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/white_concrete.png"),
                argbF, layer);
        this.looks = Map.of("body", look);
        this.fallbackLook = look;
    }

    /** 本地网格包围盒 [minX, minY, minZ, maxX, maxY, maxZ]。 */
    public float[] localBounds() {
        if (meshData != null) {
            return meshData.bounds();
        }
        float hx = sizeX * 0.5f, hy = sizeY * 0.5f, hz = sizeZ * 0.5f;
        return new float[]{-hx, -hy, -hz, hx, hy, hz};
    }

    @Override
    public VoxelShape getCollisionShape() {
        float[] b = localBounds();
        // 外扩碰撞盒以覆盖顶点/边手柄的可点击光环（否则点在方块角点外侧手柄上时会被 ScenePicking 预筛掉）
        float pad = 0.05f;
        float minX = Math.min(b[0], b[3]) - pad, maxX = Math.max(b[0], b[3]) + pad;
        float minY = Math.min(b[1], b[4]) - pad, maxY = Math.max(b[1], b[4]) + pad;
        float minZ = Math.min(b[2], b[5]) - pad, maxZ = Math.max(b[2], b[5]) + pad;
        return Shapes.create(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
    }

    public int hoveredVertexIndex() {
        return hoveredVertexIndex;
    }

    public void setHoveredVertexIndex(int hoveredVertexIndex) {
        this.hoveredVertexIndex = hoveredVertexIndex;
    }

    public boolean isVertexDragging() {
        return draggingVertexIndex >= 0;
    }

    /** 在世界空间拾取距离鼠标射线最近的顶点（忽略非均匀缩放造成的椭球畸变），未命中返回 -1。 */
    public int pickVertexWorld(Ray mouseRay) {
        if (!wireframeVisible || meshData == null || mouseRay == null) {
            return -1;
        }
        Vector3f dir = new Vector3f(mouseRay.getDirection());
        if (dir.lengthSquared() < 1e-12f) {
            return -1;
        }
        dir.normalize();
        Vector3f start = new Vector3f(mouseRay.startPos());
        Matrix4f world = transform().localToWorldMatrix();
        float wx = (float) Math.sqrt(world.m00() * world.m00() + world.m10() * world.m10() + world.m20() * world.m20());
        float wy = (float) Math.sqrt(world.m01() * world.m01() + world.m11() * world.m11() + world.m21() * world.m21());
        float wz = (float) Math.sqrt(world.m02() * world.m02() + world.m12() * world.m12() + world.m22() * world.m22());
        float avgW = Math.max(1e-4f, (wx + wy + wz) / 3f);
        float[] localHalf = handleHalfExtentsLocal(currentSpan());
        // 拾取半径比手柄绘制盒更大（约屏幕 10~15px），且最终选垂直距离最近的顶点，避免点小顶点块经常落空
        float worldTol = Math.min(0.035f, Math.max(0.014f, localHalf[3] * 6.0f * avgW));

        int best = -1;
        double bestPerp = Double.POSITIVE_INFINITY;
        double bestT = Double.POSITIVE_INFINITY;
        for (int i = 0; i < meshData.vertices().size(); i++) {
            float[] v = meshData.vertices().get(i);
            Vector3f wp = world.transformPosition(new Vector3f(v[0], v[1], v[2]), new Vector3f()).sub(start);
            double t = wp.dot(dir);
            if (t <= 0) {
                continue;
            }
            Vector3f perpV = new Vector3f(wp).sub(new Vector3f(dir).mul((float) t));
            double perp = perpV.length();
            if (perp <= worldTol && (perp < bestPerp - 0.0015 || (Math.abs(perp - bestPerp) <= 0.0015 && t < bestT))) {
                bestPerp = perp;
                bestT = t;
                best = i;
            }
        }
        return best;
    }

    private float currentSpan() {
        float[] b = localBounds();
        return Math.max(0.001f, Math.max(b[3] - b[0], Math.max(b[4] - b[1], b[5] - b[2])));
    }

    private void beginVertexDrag(int vi, Ray mouseRay) {
        Vector3f dir = new Vector3f(mouseRay.getDirection());
        if (dir.lengthSquared() < 1e-12f) {
            dir.set(0f, 0f, -1f);
        }
        dir.normalize();
        this.draggingVertexIndex = vi;
        this.dragPlaneNormal = new Vector3f(dir).negate();
        float[] localV = meshData.vertices().get(vi);
        Vector3f vw = transform().localToWorldMatrix().transformPosition(new Vector3f(localV[0], localV[1], localV[2]), new Vector3f());
        this.dragPlanePoint = new Vector3f(vw);
        Vector3f hit = intersectDragPlane(mouseRay);
        if (hit != null) {
            this.dragGrabOffsetWorld = new Vector3f(vw).sub(hit);
        } else {
            this.dragGrabOffsetWorld = new Vector3f();
        }
        this.dragLastX = localV[0];
        this.dragLastY = localV[1];
        this.dragLastZ = localV[2];
    }

    private Vector3f intersectDragPlane(Ray mouseRay) {
        Vector3f dir = new Vector3f(mouseRay.getDirection());
        double denom = dir.dot(dragPlaneNormal);
        if (Math.abs(denom) < 1e-7) {
            return null;
        }
        Vector3f toPlane = new Vector3f(dragPlanePoint).sub(mouseRay.startPos());
        double t = toPlane.dot(dragPlaneNormal) / denom;
        if (t <= 0) {
            return null;
        }
        return new Vector3f(dir).mul((float) t).add(mouseRay.startPos());
    }

    @Override
    public void onMouseDrag(Ray mouseRay) {
        if (draggingVertexIndex < 0 || meshData == null || mouseRay == null) {
            return;
        }
        Vector3f planeHit = intersectDragPlane(mouseRay);
        if (planeHit == null) {
            return;
        }
        Vector3f newWorld = planeHit.add(dragGrabOffsetWorld);
        Vector3f local = new Matrix4f(transform().worldToLocalMatrix()).transformPosition(newWorld, new Vector3f());
        float x = clampCoord(round3(local.x));
        float y = clampCoord(round3(local.y));
        float z = clampCoord(round3(local.z));
        var moved = MeshOps.moveVertex(meshData, draggingVertexIndex, x, y, z);
        if (moved.isPresent()) {
            this.meshData = moved.get();
            this.bakedMesh = BakedPartMesh.bake(this.meshData);
            float[] b = this.meshData.bounds();
            if (b[3] - b[0] > 1e-4f) {
                this.sizeX = b[3] - b[0];
                this.sizeY = b[4] - b[1];
                this.sizeZ = b[5] - b[2];
            }
            this.dragLastX = x;
            this.dragLastY = y;
            this.dragLastZ = z;
            if (meshHandleListener != null) {
                meshHandleListener.onVertexDragging(partId, draggingVertexIndex, x, y, z);
            }
        }
    }

    @Override
    public void onMouseRelease(Ray mouseRay) {
        finishVertexDrag();
    }

    /** 结束顶点拖动并提交最终结果（幂等：未在拖动时不做任何事）。 */
    public void finishVertexDrag() {
        if (draggingVertexIndex < 0) {
            return;
        }
        int vi = draggingVertexIndex;
        draggingVertexIndex = -1;
        if (meshHandleListener != null) {
            meshHandleListener.onVertexDragEnd(partId, vi, dragLastX, dragLastY, dragLastZ);
        }
    }

    private static float round3(float v) {
        return Math.round(v * 1000f) / 1000f;
    }

    private static float clampCoord(float v) {
        float max = PartMeshData.MAX_COORD;
        return Math.max(-max, Math.min(max, v));
    }

    @Override
    public boolean onMouseClick(Ray mouseRay) {
        Ray local = mouseRay.worldToLocal(transform());
        Vector3f d = local.getDirection();
        if (d.lengthSquared() < 1e-10f) {
            return false;
        }
        d.normalize();
        float[] origin = {local.startPos().x, local.startPos().y, local.startPos().z};
        float[] dir = {d.x, d.y, d.z};
        if (wireframeVisible && meshData != null) {
            float[] b = localBounds();
            float span = Math.max(0.001f, Math.max(b[3] - b[0], Math.max(b[4] - b[1], b[5] - b[2])));
            float r = handleHalfExtentsLocal(span)[3];
            int vi = pickVertexWorld(mouseRay);
            if (vi >= 0) {
                return beginVertexDragAt(mouseRay, vi);
            }
            int[] edge = MeshRaycast.pickEdge(meshData, origin, dir, r * 2.2f);
            if (edge != null) {
                if (meshHandleListener != null) {
                    meshHandleListener.onEdgePicked(partId, edge[0], edge[1]);
                }
                return true;
            }
        }
        int face = meshData != null ? MeshRaycast.pickFace(meshData, origin, dir) : -1;
        if (meshData != null && face < 0) {
            return false;
        }
        this.selectedFace = face;
        if (pickListener != null) {
            pickListener.accept(partId, face);
        }
        return true;
    }

    private boolean ensureScaledMesh(float sx, float sy, float sz) {
        if (meshData == null) {
            return false;
        }
        if (scaledSource == meshData && scaledBakedMesh != null
                && Math.abs(scaledSx - sx) < 1e-6f && Math.abs(scaledSy - sy) < 1e-6f && Math.abs(scaledSz - sz) < 1e-6f) {
            return true;
        }
        PartMeshData scaled = com.morrow.glorymod.geometry.PartRenderSpace.scaleMesh(meshData, sx, sy, sz);
        if (scaled == meshData) {
            return false;
        }
        scaledMeshData = scaled;
        scaledBakedMesh = BakedPartMesh.bake(scaled);
        scaledSource = meshData;
        scaledSx = sx;
        scaledSy = sy;
        scaledSz = sz;
        return true;
    }

    @Override
    public void drawInternal(PoseStack poseStack, MultiBufferSource buffer, float partialTick) {
        int light = 0xF000F0;
        PartMeshData layerMesh = meshData;
        BakedPartMesh layerBaked = bakedMesh;
        boolean cancelScale = false;
        Vector3f ls = transform().localScale();
        if (meshData != null && bakedMesh != null && ls != null
                && !com.morrow.glorymod.geometry.PartRenderSpace.isUnitScale(ls.x, ls.y, ls.z)
                && Math.abs(ls.x) > 1e-4f && Math.abs(ls.y) > 1e-4f && Math.abs(ls.z) > 1e-4f
                && ensureScaledMesh(ls.x, ls.y, ls.z)) {
            layerMesh = scaledMeshData;
            layerBaked = scaledBakedMesh;
            cancelScale = true;
        }
        if (layerBaked != null && !layerBaked.quads().isEmpty()) {
            if (cancelScale) {
                poseStack.pushPose();
                // 场景对象位姿末尾是 localScale(sx,sy,sz)；右乘其逆再画已缩放网格，世界结果不变，图层基于缩放后的网格保持形状
                poseStack.scale(1f / ls.x, 1f / ls.y, 1f / ls.z);
            }
            PartMeshRenderer.drawMesh(poseStack, buffer, layerBaked, looks, light, lastPart!=null && lastPart.finish().glow() && lastPart.finish().runeCount() > 0);
            if(lastPart!=null && layerMesh!=null){
                PartMeshRenderer.stickers(poseStack,buffer,layerMesh,lastPart,light);
                PartMeshRenderer.gemLayer(poseStack,buffer,layerMesh,lastPart,light);
                PartMeshRenderer.runeLayer(poseStack,buffer,layerMesh,lastPart,light);
                PartMeshRenderer.glossLayer(poseStack,buffer,layerMesh,lastPart,light);
            }
            if (cancelScale) {
                poseStack.popPose();
            }
        } else {
            PartMaterialResolver.PartLook look = fallbackLook != null ? fallbackLook
                    : new PartMaterialResolver.PartLook(PartMaterialResolver.FALLBACK_TEXTURE,
                            PartMaterialResolver.WHITE_ARGB, "solid");
            PartMeshRenderer.drawTexturedCube(poseStack, buffer, sizeX, sizeY, sizeZ, look, light, false);
        }
        if (selectedFace >= 0 && meshData != null) {
            PartMeshRenderer.drawFaceHighlight(poseStack, buffer, meshData, selectedFace, SELECTED_FACE_ARGB, 0.002f);
        }
        float[] b = localBounds();
        float span = Math.max(0.001f, Math.max(b[3] - b[0], Math.max(b[4] - b[1], b[5] - b[2])));
        float thin = Math.max(0.0012f, Math.min(0.004f, span * 0.0055f));
        float basePad = Math.max(0.0025f, span * 0.01f);
        if (warningHighlight) {
            float pad = errorHighlight ? basePad * 2.1f : basePad;
            float[] wb = {b[0] - pad, b[1] - pad, b[2] - pad, b[3] + pad, b[4] + pad, b[5] + pad};
            PartMeshRenderer.drawBoundsFrame(poseStack, buffer, wb, thin, WARNING_FRAME_ARGB);
        }
        if (errorHighlight) {
            float pad = basePad * 1.3f;
            float[] rb = {b[0] - pad, b[1] - pad, b[2] - pad, b[3] + pad, b[4] + pad, b[5] + pad};
            PartMeshRenderer.drawBoundsFrame(poseStack, buffer, rb, thin, ERROR_FRAME_ARGB);
        }
        if (wireframeVisible && meshData != null) {
            float[] localHalf = handleHalfExtentsLocal(span);
            float lx = localHalf[0], ly = localHalf[1], lz = localHalf[2];
            float avgLocal = localHalf[3];
            float wireThick = Math.max(0.0005f, avgLocal * 0.16f);
            for (int[] e : MeshOps.uniqueEdges(meshData)) {
                float[] pa = meshData.vertices().get(e[0]);
                float[] pb = meshData.vertices().get(e[1]);
                PartMeshRenderer.drawEdgeLine(poseStack, buffer, pa, pb, wireThick, WIREFRAME_EDGE_ARGB);
            }
            if (edgeVertexA >= 0 && edgeVertexB >= 0
                    && edgeVertexA < meshData.vertices().size() && edgeVertexB < meshData.vertices().size()
                    && edgeVertexA != edgeVertexB) {
                float[] pa = meshData.vertices().get(edgeVertexA);
                float[] pb = meshData.vertices().get(edgeVertexB);
                PartMeshRenderer.drawEdgeLine(poseStack, buffer, pa, pb, avgLocal * 0.32f, EDGE_FRAME_ARGB);
            }
            for (int i = 0; i < meshData.vertices().size(); i++) {
                float[] p = meshData.vertices().get(i);
                boolean isEdgeEnd = i == edgeVertexA || i == edgeVertexB;
                boolean hovered = i == hoveredVertexIndex || i == draggingVertexIndex;
                int color = hovered ? HOVER_VERTEX_ARGB : (i == selectedVertexIndex ? VERTEX_SELECTED_ARGB
                        : (isEdgeEnd ? EDGE_ENDPOINT_ARGB : VERTEX_NORMAL_ARGB));
                float mul = hovered ? 1.55f : (i == selectedVertexIndex ? 1.3f : 1.0f);
                PartMeshRenderer.drawColorBox(poseStack, buffer,
                        p[0] - lx * mul, p[1] - ly * mul, p[2] - lz * mul,
                        p[0] + lx * mul, p[1] + ly * mul, p[2] + lz * mul, color);
            }
            if (edgePreviewT > 0f && edgePreviewT < 1f && edgeVertexA >= 0 && edgeVertexB >= 0
                    && edgeVertexA < meshData.vertices().size() && edgeVertexB < meshData.vertices().size()
                    && MeshOps.isMeshEdge(meshData, edgeVertexA, edgeVertexB)) {
                float[] pa = meshData.vertices().get(edgeVertexA);
                float[] pb = meshData.vertices().get(edgeVertexB);
                float t = edgePreviewT;
                float px = pa[0] + (pb[0] - pa[0]) * t;
                float py = pa[1] + (pb[1] - pa[1]) * t;
                float pz = pa[2] + (pb[2] - pa[2]) * t;
                PartMeshRenderer.drawColorBox(poseStack, buffer,
                        px - lx * 1.15f, py - ly * 1.15f, pz - lz * 1.15f,
                        px + lx * 1.15f, py + ly * 1.15f, pz + lz * 1.15f, INSERT_PREVIEW_ARGB);
            }
        } else if (meshData != null && edgeVertexA >= 0 && edgeVertexB >= 0
                && edgeVertexA < meshData.vertices().size() && edgeVertexB < meshData.vertices().size()
                && edgeVertexA != edgeVertexB) {
            float[] pa = meshData.vertices().get(edgeVertexA);
            float[] pb = meshData.vertices().get(edgeVertexB);
            PartMeshRenderer.drawEdgeLine(poseStack, buffer, pa, pb, thin * 1.6f, EDGE_FRAME_ARGB);
        }
        if (selected) {
            float pad = basePad * 0.55f;
            float[] gb = {b[0] - pad, b[1] - pad, b[2] - pad, b[3] + pad, b[4] + pad, b[5] + pad};
            PartMeshRenderer.drawBoundsFrame(poseStack, buffer, gb, thin, SELECTED_FRAME_ARGB);
        }
    }

    /** 返回按部件当前世界变换换算的本地手柄半长 {lx, ly, lz, 平均半长}：屏幕/世界中约 5% 部件跨度、易点易看。 */
    private float[] handleHalfExtentsLocal(float localSpan) {
        Matrix4f w = transform().localToWorldMatrix();
        float wx = (float) Math.sqrt(w.m00() * w.m00() + w.m10() * w.m10() + w.m20() * w.m20());
        float wy = (float) Math.sqrt(w.m01() * w.m01() + w.m11() * w.m11() + w.m21() * w.m21());
        float wz = (float) Math.sqrt(w.m02() * w.m02() + w.m12() * w.m12() + w.m22() * w.m22());
        wx = Math.max(1e-4f, wx);
        wy = Math.max(1e-4f, wy);
        wz = Math.max(1e-4f, wz);
        float avgW = (wx + wy + wz) / 3f;
        float worldSpan = localSpan * avgW;
        float worldHalf = Math.max(0.0025f, Math.min(0.011f, worldSpan * 0.022f));
        float lx = worldHalf / wx, ly = worldHalf / wy, lz = worldHalf / wz;
        return new float[]{lx, ly, lz, (lx + ly + lz) / 3f};
    }

    private static float[] resolveCubeSize(PartState part) {
        List<Float> ms = part.meshSize();
        if (ms != null && ms.size() == 3) {
            return new float[]{Math.max(0.01f, ms.get(0)), Math.max(0.01f, ms.get(1)), Math.max(0.01f, ms.get(2))};
        }
        PartTemplateDef template = GloryData.partTemplate(part.templateId());
        if (template != null && template.defaultCubeSize().size() == 3) {
            return new float[]{
                    Math.max(0.01f, template.defaultCubeSize().get(0)),
                    Math.max(0.01f, template.defaultCubeSize().get(1)),
                    Math.max(0.01f, template.defaultCubeSize().get(2))};
        }
        return new float[]{0.16f, 0.5f, 0.08f};
    }
}
