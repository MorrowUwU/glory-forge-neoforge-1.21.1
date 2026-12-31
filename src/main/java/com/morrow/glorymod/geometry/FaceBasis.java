package com.morrow.glorymod.geometry;

import java.util.List;

/** 网格某个面的右手正交基（origin, ex, ey=normal×ex, normal）与本地 2D 顶点坐标。 */
public final class FaceBasis {

    public final int face;
    public final float ox, oy, oz;
    public final float exx, exy, exz;
    public final float eyx, eyy, eyz;
    public final float nx, ny, nz;
    public final int[] ids;
    public final float[] lx, ly;
    public final float minX, minY, maxX, maxY;

    private FaceBasis(int face, float ox, float oy, float oz,
                      float exx, float exy, float exz, float eyx, float eyy, float eyz,
                      float nx, float ny, float nz, int[] ids, float[] lx, float[] ly) {
        this.face = face;
        this.ox = ox; this.oy = oy; this.oz = oz;
        this.exx = exx; this.exy = exy; this.exz = exz;
        this.eyx = eyx; this.eyy = eyy; this.eyz = eyz;
        this.nx = nx; this.ny = ny; this.nz = nz;
        this.ids = ids;
        this.lx = lx;
        this.ly = ly;
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int i = 0; i < lx.length; i++) {
            x0 = Math.min(x0, lx[i]);
            y0 = Math.min(y0, ly[i]);
            x1 = Math.max(x1, lx[i]);
            y1 = Math.max(y1, ly[i]);
        }
        this.minX = x0; this.minY = y0; this.maxX = x1; this.maxY = y1;
    }

    /** 构建面基；无效面返回 null。 */
    public static FaceBasis of(PartMeshData mesh, int fi) {
        if (mesh == null || fi < 0 || fi >= mesh.faces().size()) {
            return null;
        }
        PartMeshData.MeshFace f = mesh.faces().get(fi);
        List<Integer> idxList = f.indices();
        int n = idxList.size();
        if (n < 3) {
            return null;
        }
        float[] normal = MeshOps.faceNormal(mesh, f);
        if (normal == null) {
            return null;
        }
        float[] v0 = mesh.vertices().get(idxList.get(0));
        float exx = 0, exy = 0, exz = 0;
        boolean found = false;
        for (int k = 1; k < n; k++) {
            float[] vk = mesh.vertices().get(idxList.get(k));
            float dx = vk[0] - v0[0], dy = vk[1] - v0[1], dz = vk[2] - v0[2];
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len > 1e-5f) {
                exx = dx / len; exy = dy / len; exz = dz / len;
                found = true;
                break;
            }
        }
        if (!found) {
            return null;
        }
        float dot = exx * normal[0] + exy * normal[1] + exz * normal[2];
        exx -= dot * normal[0]; exy -= dot * normal[1]; exz -= dot * normal[2];
        float elen = (float) Math.sqrt(exx * exx + exy * exy + exz * exz);
        if (elen < 1e-5f) {
            return null;
        }
        exx /= elen; exy /= elen; exz /= elen;
        // ey = n × ex（右手系，ex × ey = n）
        float eyx = normal[1] * exz - normal[2] * exy;
        float eyy = normal[2] * exx - normal[0] * exz;
        float eyz = normal[0] * exy - normal[1] * exx;
        int[] ids = new int[n];
        float[] lx = new float[n], ly = new float[n];
        for (int k = 0; k < n; k++) {
            ids[k] = idxList.get(k);
            float[] v = mesh.vertices().get(ids[k]);
            float dx = v[0] - v0[0], dy = v[1] - v0[1], dz = v[2] - v0[2];
            lx[k] = dx * exx + dy * exy + dz * exz;
            ly[k] = dx * eyx + dy * eyy + dz * eyz;
        }
        return new FaceBasis(fi, v0[0], v0[1], v0[2],
                exx, exy, exz, eyx, eyy, eyz, normal[0], normal[1], normal[2], ids, lx, ly);
    }

    /** 按前 4 个顶点的双线性参数化把面内归一化 (u,v) 换算为本地切平面坐标 [x, y]。 */
    public float[] anchorLocal(float u, float v) {
        int n = ids.length;
        float uu = Float.isFinite(u) ? Math.max(0f, Math.min(1f, u)) : 0.5f;
        float vv = Float.isFinite(v) ? Math.max(0f, Math.min(1f, v)) : 0.5f;
        float w0 = (1f - uu) * (1f - vv), w1 = uu * (1f - vv), w2 = uu * vv, w3 = (1f - uu) * vv;
        float x = w0 * lx[0] + w1 * lx[Math.min(1, n - 1)] + w2 * lx[Math.min(2, n - 1)] + w3 * lx[Math.min(3, n - 1)];
        float y = w0 * ly[0] + w1 * ly[Math.min(1, n - 1)] + w2 * ly[Math.min(2, n - 1)] + w3 * ly[Math.min(3, n - 1)];
        return new float[]{x, y};
    }

    /** 本地切平面 (x,y,zOut) → 部件本地 3D 坐标。 */
    public float[] toWorld(float x, float y, float zOut) {
        return new float[]{
                ox + x * exx + y * eyx + zOut * nx,
                oy + x * exy + y * eyy + zOut * ny,
                oz + x * exz + y * eyz + zOut * nz};
    }
}
