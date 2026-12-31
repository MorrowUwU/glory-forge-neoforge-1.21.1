package com.morrow.glorymod.client.ui;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.morrow.glorymod.geometry.MeshOps;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.geometry.UvOps;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector2f;

/**
 * UV 编辑器画布：在 atlas 上显示每面 UV 矩形，选中面可拖动整体、拖四角缩放、右键旋转 90°，
 * 点击其他面的 UV 框可选中对应面。所有修改只作用于 UV 集（{@link MeshOps#setUvFace}），不动几何顶点与面。
 */
public final class UvCanvasWidget extends UIElement {

    private static final Object DRAG_TOKEN = new Object();
    private static final float PAD = 3f;

    private static final int COL_BG = 0xFF161B22;
    private static final int COL_GRID = 0x2EFFFFFF;
    private static final int COL_OTHER_BORDER = 0x99A6C8FF;
    private static final int COL_SEL_FILL = 0x3AFFD84D;
    private static final int COL_SEL_BORDER = 0xFFFFD84D;
    private static final int COL_HANDLE = 0xFF4DD0E1;

    public interface Listener {
        void onUvSelectFace(int faceIndex);

        /** 拖拽过程中：更新本地 3D 预览与数值框（不发服务端包、不压撤销栈）。 */
        void onUvPreview(PartMeshData previewMesh, PartMeshData.UvFace uv);

        /** 拖拽结束或点按提交：发送 uv_set 到服务端（撤销栈已在开始时压入）。 */
        void onUvCommit(PartMeshData.UvFace uv);

        /** 开始一次新的 UV 编辑前调用（压入撤销栈快照）。 */
        void onBeforeUvEdit();
    }

    private final ColorRectTexture fillTex = new ColorRectTexture(0xFF000000);
    private final ColorRectTexture lineTex = new ColorRectTexture(0xFFFFFFFF);
    private final ColorRectTexture handleTex = new ColorRectTexture(COL_HANDLE);

    private Listener listener;
    private String partId = "";
    private PartMeshData mesh;
    private int selectedFace = -1;
    private ResourceLocation atlasTexture;
    private String atlasKey = "";
    private SpriteTexture atlasSprite;

    // 拖拽状态
    private int dragMode; // 0 none, 1 move, 2 resize
    private int dragCorner;
    private float grabOffsetU, grabOffsetV;
    private PartMeshData.UvFace previewUv;
    private long previewHoldUntilMs;

    public UvCanvasWidget() {
        layout(l -> {
            l.width(236f);
            l.height(236f);
        });
        setFocusable(false);
        addEventListener(UIEvents.MOUSE_DOWN, this::onMouseDown, true);
        addEventListener(UIEvents.DRAG_SOURCE_UPDATE, this::onDragSourceUpdate);
        addEventListener(UIEvents.DRAG_END, this::onDragEnd);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setData(String partId, PartMeshData mesh, int selectedFace, ResourceLocation atlasTexture) {
        this.partId = partId == null ? "" : partId;
        this.mesh = mesh;
        this.selectedFace = selectedFace;
        this.atlasTexture = atlasTexture;
        String key = atlasTexture == null ? "" : atlasTexture.toString();
        if (!key.equals(atlasKey)) {
            atlasKey = key;
            atlasSprite = atlasTexture == null ? null : SpriteTexture.of(atlasTexture);
        }
        // 服务端回同步已包含本次预览结果或预览超时：清除本地覆盖
        if (previewUv != null) {
            PartMeshData.UvFace serverUv = serverUv(selectedFace);
            if (now() > previewHoldUntilMs || sameUv(serverUv, previewUv)) {
                previewUv = null;
            }
        }
    }

    /** 若本地正在预览（未落盘确认），返回应用预览后的网格供 3D 场景同步使用。 */
    public PartMeshData effectiveMesh(String forPartId, PartMeshData base) {
        if (previewUv != null && this.partId.equals(forPartId) && base != null
                && selectedFace >= 0 && selectedFace < base.faces().size() && now() <= previewHoldUntilMs) {
            return applyUv(base, selectedFace, previewUv);
        }
        return base;
    }

    public boolean isHoldingPreview(String forPartId) {
        return previewUv != null && this.partId.equals(forPartId) && now() <= previewHoldUntilMs;
    }

    public void clearPreview() {
        previewUv = null;
        dragMode = 0;
    }

    // ------------------------------------------------------------------ 事件处理

    private void onMouseDown(UIEvent event) {
        if (event.button != 0 && event.button != 1) {
            return;
        }
        if (mesh == null || mesh.faces().isEmpty()) {
            return;
        }
        float[] uv = toUv(event.x, event.y);
        float u = uv[0], v = uv[1];

        if (event.button == 1) {
            // 右键：选中面（或点到的面）旋转 90°
            int target = selectedFace;
            if (target < 0 || !insideRect(currentUv(target), u, v)) {
                target = findFaceAt(u, v, false);
            }
            if (target >= 0 && listener != null) {
                PartMeshData.UvFace cur = currentUv(target);
                PartMeshData.UvFace rotated = UvOps.rect(cur.u0(), cur.v0(), cur.u1(), cur.v1(), UvOps.cycleRot(cur.rot()));
                if (target != selectedFace) {
                    listener.onUvSelectFace(target);
                }
                listener.onBeforeUvEdit();
                previewUv = rotated;
                previewHoldUntilMs = now() + 1500L;
                if (listener != null) {
                    listener.onUvPreview(applyUv(mesh, target, rotated), rotated);
                    listener.onUvCommit(rotated);
                }
            }
            event.stopPropagation();
            return;
        }

        // 左键：1) 优先命中选中面角手柄；2) 命中选中面内部平移；3) 命中其他面 UV 框选中面
        PartMeshData.UvFace sel = selectedFace >= 0 ? currentUv(selectedFace) : null;
        if (sel != null) {
            int corner = UvOps.hitCorner(sel, u, v, 7f / innerSize());
            if (corner >= 0) {
                dragMode = 2;
                dragCorner = corner;
            } else if (insideRect(sel, u, v)) {
                dragMode = 1;
                grabOffsetU = u - sel.u0();
                grabOffsetV = v - sel.v0();
            }
        }
        if (dragMode != 0) {
            if (listener != null) {
                listener.onBeforeUvEdit();
            }
            startDrag(DRAG_TOKEN, null);
            event.stopPropagation();
            return;
        }
        int hit = findFaceAt(u, v, true);
        if (hit >= 0 && listener != null) {
            listener.onUvSelectFace(hit);
        }
        event.stopPropagation();
    }

    private void onDragSourceUpdate(UIEvent event) {
        if (dragMode == 0 || event.dragHandler == null || event.dragHandler.getDraggingObject() != DRAG_TOKEN) {
            return;
        }
        applyDragAt(event.x, event.y);
    }

    private void onDragEnd(UIEvent event) {
        if (dragMode == 0) {
            return;
        }
        applyDragAt(event.x, event.y);
        int finishedMode = dragMode;
        dragMode = 0;
        if (previewUv != null && listener != null && selectedFace >= 0 && mesh != null) {
            PartMeshData.UvFace committed = previewUv;
            listener.onUvPreview(applyUv(mesh, selectedFace, committed), committed);
            listener.onUvCommit(committed);
        }
        if (finishedMode != 0) {
            event.stopPropagation();
        }
    }

    private void applyDragAt(float mouseX, float mouseY) {
        if (mesh == null || selectedFace < 0 || selectedFace >= mesh.faces().size()) {
            return;
        }
        float[] uv = toUv(mouseX, mouseY);
        PartMeshData.UvFace base = previewUv != null ? previewUv : currentUv(selectedFace);
        PartMeshData.UvFace next;
        if (dragMode == 2) {
            next = UvOps.resizeCorner(base, dragCorner, uv[0], uv[1]);
        } else {
            float du = (uv[0] - grabOffsetU) - Math.min(base.u0(), base.u1());
            float dv = (uv[1] - grabOffsetV) - Math.min(base.v0(), base.v1());
            next = UvOps.move(base, du, dv);
        }
        previewUv = next;
        previewHoldUntilMs = now() + 1500L;
        if (listener != null) {
            listener.onUvPreview(applyUv(mesh, selectedFace, next), next);
        }
    }

    // ------------------------------------------------------------------ 绘制

    @Override
    public void drawBackgroundOverlay(GUIContext ctx) {
        super.drawBackgroundOverlay(ctx);
        float x = getPositionX(), y = getPositionY(), w = getSizeWidth(), h = getSizeHeight();
        float px = x + PAD, py = y + PAD, pw = w - 2 * PAD, ph = h - 2 * PAD;

        fillTex.setColor(COL_BG);
        ctx.drawTexture(fillTex, x, y, w, h);
        if (atlasSprite != null) {
            ctx.drawTexture(atlasSprite, px, py, pw, ph);
        }

        // 8x8 参考网格线
        for (int i = 1; i < 8; i++) {
            float gx = px + pw * i / 8f;
            float gy = py + ph * i / 8f;
            drawLine(ctx, gx, py, 0.6f, ph, COL_GRID);
            drawLine(ctx, px, gy, pw, 0.6f, COL_GRID);
        }

        if (mesh != null) {
            for (int i = 0; i < mesh.faces().size(); i++) {
                if (i == selectedFace) {
                    continue;
                }
                PartMeshData.UvFace uv = serverUv(i);
                drawRectOutline(ctx, px + uv.u0() * pw, py + uv.v0() * ph,
                        Math.abs(uv.u1() - uv.u0()) * pw, Math.abs(uv.v1() - uv.v0()) * ph, 1f, COL_OTHER_BORDER);
            }
            if (selectedFace >= 0 && selectedFace < mesh.faces().size()) {
                PartMeshData.UvFace uv = currentUv(selectedFace);
                float rx = px + uv.u0() * pw, ry = py + uv.v0() * ph;
                float rw = Math.abs(uv.u1() - uv.u0()) * pw, rh = Math.abs(uv.v1() - uv.v0()) * ph;
                fillTex.setColor(COL_SEL_FILL);
                ctx.drawTexture(fillTex, rx, ry, rw, rh);
                drawRectOutline(ctx, rx, ry, rw, rh, 1.6f, COL_SEL_BORDER);

                float hs = 6f;
                drawHandle(ctx, rx, ry, hs);
                drawHandle(ctx, rx + rw, ry, hs);
                drawHandle(ctx, rx + rw, ry + rh, hs);
                drawHandle(ctx, rx, ry + rh, hs);
            }
        }

        // 外框
        drawRectOutline(ctx, x, y, w, h, 1.2f, COL_SEL_BORDER);
    }

    private void drawLine(GUIContext ctx, float lx, float ly, float lw, float lh, int color) {
        lineTex.setColor(color);
        ctx.drawTexture(lineTex, lx, ly, lw, lh);
    }

    private void drawRectOutline(GUIContext ctx, float rx, float ry, float rw, float rh, float t, int color) {
        drawLine(ctx, rx - t * 0.5f, ry - t * 0.5f, rw + t, t, color);
        drawLine(ctx, rx - t * 0.5f, ry + rh - t * 0.5f, rw + t, t, color);
        drawLine(ctx, rx - t * 0.5f, ry, t, rh, color);
        drawLine(ctx, rx + rw - t * 0.5f, ry, t, rh, color);
    }

    private void drawHandle(GUIContext ctx, float cx, float cy, float size) {
        handleTex.setColor(COL_HANDLE);
        ctx.drawTexture(handleTex, cx - size * 0.5f, cy - size * 0.5f, size, size);
    }

    // ------------------------------------------------------------------ 工具

    private PartMeshData.UvFace currentUv(int faceIndex) {
        if (previewUv != null && faceIndex == selectedFace) {
            return previewUv;
        }
        return serverUv(faceIndex);
    }

    private PartMeshData.UvFace serverUv(int faceIndex) {
        if (mesh == null || faceIndex < 0 || faceIndex >= mesh.faces().size()) {
            return PartMeshData.UvFace.DEFAULT_TILE;
        }
        return mesh.uvOf(mesh.faces().get(faceIndex));
    }

    private int findFaceAt(float u, float v, boolean preferSelectedArea) {
        if (mesh == null) {
            return -1;
        }
        List<PartMeshData.MeshFace> faces = mesh.faces();
        for (int i = faces.size() - 1; i >= 0; i--) {
            if (insideRect(serverUv(i), u, v)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean insideRect(PartMeshData.UvFace uv, float u, float v) {
        float x0 = Math.min(uv.u0(), uv.u1()), x1 = Math.max(uv.u0(), uv.u1());
        float y0 = Math.min(uv.v0(), uv.v1()), y1 = Math.max(uv.v0(), uv.v1());
        return u >= x0 && u <= x1 && v >= y0 && v <= y1;
    }

    private float innerSize() {
        return Math.max(10f, getSizeWidth() - 2 * PAD);
    }

    private float[] toUv(float mouseX, float mouseY) {
        // 兼容坐标空间：以元素本地变换反推，再回退到屏幕差值
        Vector2f local = worldToLocalLayoutOffset(new Vector2f(mouseX, mouseY));
        float lx = local.x;
        float ly = local.y;
        if (!Float.isFinite(lx) || Math.abs(lx) > getSizeWidth() * 4f) {
            lx = mouseX - getPositionX();
        }
        float u = (lx - PAD) / Math.max(1f, getSizeWidth() - 2 * PAD);
        float v = (ly - PAD) / Math.max(1f, getSizeHeight() - 2 * PAD);
        return new float[]{UvOps.clamp01(u), UvOps.clamp01(v)};
    }

    private static PartMeshData applyUv(PartMeshData base, int faceIndex, PartMeshData.UvFace uv) {
        return MeshOps.setUvFace(base, faceIndex, uv.u0(), uv.v0(), uv.u1(), uv.v1(), uv.rot()).orElse(base);
    }

    private static boolean sameUv(PartMeshData.UvFace a, PartMeshData.UvFace b) {
        if (a == null || b == null) {
            return false;
        }
        return Math.abs(a.u0() - b.u0()) < 1e-3f && Math.abs(a.v0() - b.v0()) < 1e-3f
                && Math.abs(a.u1() - b.u1()) < 1e-3f && Math.abs(a.v1() - b.v1()) < 1e-3f
                && a.rot() == b.rot();
    }

    private static long now() {
        return System.currentTimeMillis();
    }
}
