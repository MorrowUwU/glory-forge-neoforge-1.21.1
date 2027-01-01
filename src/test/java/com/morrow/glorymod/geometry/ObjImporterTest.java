package com.morrow.glorymod.geometry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.Random;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** docs/60 M6：OBJ 导入（分组/焊接/归一/绕序/逐角 UV/贴图）、MeshJson 扩展往返与外观策略。 */
class ObjImporterTest {

    private static byte[] png(int w, int h, boolean noisy) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Random r = new Random(1234);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = noisy ? r.nextInt(0xFFFFFF) : ((x * 7 + y * 13) & 0xFFFFFF);
                img.setRGB(x, y, 0xFF000000 | c);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private static String cubeObj() {
        return """
                # unit cube
                v -1 -1 -1
                v 1 -1 -1
                v 1 1 -1
                v -1 1 -1
                v -1 -1 1
                v 1 -1 1
                v 1 1 1
                v -1 1 1
                vt 0 0
                vt 1 0
                vt 1 1
                vt 0 1
                g body
                f 5/1 6/2 7/3 8/4
                f 2/1 1/2 4/3 3/4
                f 6/1 2/2 3/3 7/4
                f 1/1 5/2 8/3 4/4
                f 8/1 7/2 3/3 4/4
                f 1/1 2/2 6/3 5/4
                """;
    }

    @Test
    void importsTexturedCubeWithCornerUvsNormalizedAndEmbeddedTexture() throws Exception {
        byte[] png = png(16, 16, false);
        ObjImporter.Result res = ObjImporter.importMesh(cubeObj(), png, 0.6f);
        assertTrue(res.ok(), () -> "error=" + res.error());
        PartMeshData mesh = res.mesh();
        assertEquals(6, mesh.faces().size());
        for (PartMeshData.MeshFace f : mesh.faces()) {
            assertTrue(f.hasCornerUvs(), "有 vt 应产生逐角 UV");
            assertEquals(4, f.cornerUvs().size());
        }
        float[] b = mesh.bounds();
        float longest = Math.max(b[3] - b[0], Math.max(b[4] - b[1], b[5] - b[2]));
        assertEquals(0.6f, longest, 2e-3f, "最长边归一化到目标长度");
        assertEquals(0f, (b[0] + b[3]) * 0.5f, 2e-3f, "包围盒中心在原点");
        assertEquals(0f, (b[1] + b[4]) * 0.5f, 2e-3f);
        assertEquals(0f, (b[2] + b[5]) * 0.5f, 2e-3f);
        PartMeshData.MeshGroup g = mesh.groups().get("body");
        assertNotNull(g);
        assertTrue(g.hasEmbeddedTexture());
        assertEquals("base", g.texture());
        assertTrue(g.tintFromMaterial(), "默认外观：自带贴图 + 材料色调");
        assertEquals(Base64.getEncoder().encodeToString(png), mesh.textures().get("base"));
        assertTrue(MeshJson.isValid(mesh));

        // 绕序朝外：每个面的法线点积面心 > 0（立方体中心在原点）
        for (PartMeshData.MeshFace f : mesh.faces()) {
            float[] v0 = mesh.vertices().get(f.indices().get(0));
            float[] v1 = mesh.vertices().get(f.indices().get(1));
            float[] v2 = mesh.vertices().get(f.indices().get(2));
            float nx = (v1[1] - v0[1]) * (v2[2] - v0[2]) - (v1[2] - v0[2]) * (v2[1] - v0[1]);
            float ny = (v1[2] - v0[2]) * (v2[0] - v0[0]) - (v1[0] - v0[0]) * (v2[2] - v0[2]);
            float nz = (v1[0] - v0[0]) * (v2[1] - v0[1]) - (v1[1] - v0[1]) * (v2[0] - v0[0]);
            float cx = (v0[0] + v1[0] + v2[0]) / 3f, cy = (v0[1] + v1[1] + v2[1]) / 3f, cz = (v0[2] + v1[2] + v2[2]) / 3f;
            assertTrue(nx * cx + ny * cy + nz * cz > 0f, "面应朝外");
        }

        // 烘焙保留逐角 UV
        BakedPartMesh baked = BakedPartMesh.bake(mesh);
        assertEquals(6, baked.quads().size());

        // MeshJson 往返：逐角 UV、textures、材质组外观
        JsonObject json = MeshJson.toJson("meshes/imported.json", mesh);
        assertTrue(json.has("textures"));
        assertTrue(json.getAsJsonObject("mesh").getAsJsonArray("faces").get(0).getAsJsonObject().has("uv"));
        JsonObject groupJson = json.getAsJsonObject("materials").getAsJsonObject("groups").getAsJsonObject("body");
        assertEquals("base", groupJson.get("texture").getAsString());
        assertTrue(groupJson.get("tintFromMaterial").getAsBoolean());
        PartMeshData back = MeshJson.fromJson(json).orElseThrow();
        assertEquals(mesh.textures(), back.textures());
        assertEquals("base", back.groups().get("body").texture());
        assertTrue(back.faces().get(0).hasCornerUvs());
        assertEquals(mesh.faces().get(0).cornerUvs().get(0)[0], back.faces().get(0).cornerUvs().get(0)[0], 1e-4f);
        assertEquals(6, BakedPartMesh.bake(back).quads().size());
    }

    @Test
    void appearanceFlagTextureOnlyRoundTripsAndOldMeshJsonDefaults() {
        ObjImporter.Result res = ObjImporter.importMesh(cubeObj(), null, 0.6f, false);
        assertTrue(res.ok(), () -> "error=" + res.error());
        PartMeshData mesh = res.mesh();
        assertTrue(mesh.groups().get("body").tintFromMaterial(), "无 PNG 时是材料染色（无内嵌贴图）");
        assertTrue(mesh.textures().isEmpty(), "无 PNG 则不带内嵌贴图");
        // 没有贴图时即使传 tintFromMaterial=false，组也是材质模式（无 texture 字段）
        JsonObject jsonNoTex = MeshJson.toJson("m", mesh);
        assertFalse(jsonNoTex.getAsJsonObject("materials").getAsJsonObject("groups").getAsJsonObject("body").has("texture"));

        try {
            ObjImporter.Result texOnly = ObjImporter.importMesh(cubeObj(), png(8, 8, false), 0.6f, false);
            assertTrue(texOnly.ok());
            assertEquals("base", texOnly.mesh().groups().get("body").texture());
            assertFalse(texOnly.mesh().groups().get("body").tintFromMaterial());
            PartMeshData parsed = MeshJson.fromJson(MeshJson.toJson("m", texOnly.mesh())).orElseThrow();
            assertFalse(parsed.groups().get("body").tintFromMaterial());
            assertEquals(texOnly.mesh().textures().get("base"), parsed.textures().get("base"));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        // 旧网格 JSON（无 cornerUvs / textures / 组外观字段）兼容
        JsonObject oldCube = MeshJson.cubeJson("cube", 0.2f, 1.0f, 0.1f, "");
        PartMeshData old = MeshJson.fromJson(oldCube).orElseThrow();
        assertTrue(old.textures().isEmpty());
        assertNull(old.faces().get(0).cornerUvs());
        assertFalse(old.groups().get("body").hasEmbeddedTexture());
        assertTrue(old.groups().get("body").tintFromMaterial());
        // 旧 JSON 显式加入带贴图组但缺 textures → 校验拒绝
        JsonObject bad = JsonParser.parseString(oldCube.toString()).getAsJsonObject();
        JsonObject g = bad.getAsJsonObject("materials").getAsJsonObject("groups").getAsJsonObject("body");
        g.addProperty("texture", "missing");
        assertTrue(MeshJson.fromJson(bad).isEmpty(), "组引用不存在的贴图名应被拒绝");
    }

    @Test
    void polygonsAreFanTriangulatedAndGroupsAndWeldingWork() {
        // 平面五边形（有 vt）→ 3 个三角形
        String pent = """
                v 0 0 0
                v 1 0 0
                v 1.5 1 0
                v 0.5 2 0
                v -0.5 1 0
                vt 0 0
                vt 1 0
                vt 1 0.5
                vt 0.5 1
                vt 0 0.5
                g wing
                f 1/1 2/2 3/3 4/4 5/5
                """;
        ObjImporter.Result r1 = ObjImporter.importMesh(pent, null, 0.6f);
        assertTrue(r1.ok(), () -> "error=" + r1.error());
        assertEquals(3, r1.mesh().faces().size(), "五边形三角化为 3 个三角形");
        for (PartMeshData.MeshFace f : r1.mesh().faces()) {
            assertEquals(3, f.indices().size());
            assertEquals("wing", f.group());
            assertTrue(f.hasCornerUvs());
        }
        assertTrue(r1.mesh().groups().containsKey("wing"));

        // 焊接：重复顶点/uv 的四边面只保留 4 个顶点
        String dup = """
                v 0 0 0
                v 1 0 0
                v 1 1 0
                v 0 1 0
                v 0 0 0
                v 1 0 0
                v 1 1 0
                v 0 1 0
                vt 0 0
                vt 1 0
                vt 1 1
                vt 0 1
                f 1/1 2/2 3/3 4/4
                f 5/1 6/2 7/3 8/4
                f 1/1 1/1 1/1 2/2
                """;
        ObjImporter.Result r2 = ObjImporter.importMesh(dup, null, 0.5f);
        assertTrue(r2.ok(), () -> "error=" + r2.error());
        assertEquals(4, r2.mesh().vertices().size(), "重复顶点按位置+uv 焊接");
        assertEquals(2, r2.mesh().faces().size(), "退化面被去掉");

        // 无 vt 回退：cornerUvs 为空，走材料图集模式
        String noVt = "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n";
        ObjImporter.Result r3 = ObjImporter.importMesh(noVt, null, 0.4f);
        assertTrue(r3.ok(), () -> "error=" + r3.error());
        assertNull(r3.mesh().faces().get(0).cornerUvs());
        assertFalse(r3.mesh().groups().get("body").hasEmbeddedTexture());
        assertEquals(1, r3.mesh().faces().size());
    }

    @Test
    void limitsAndInvalidTexturesAreRejected() throws Exception {
        // 超过面数上限
        StringBuilder sb = new StringBuilder("v 0 0 0\nv 1 0 0\nv 0 1 0\nv 0 0 1\n");
        for (int i = 0; i < PartMeshData.MAX_FACES + 1; i++) {
            sb.append("f 1 2 3 4\n");
        }
        ObjImporter.Result tooMany = ObjImporter.importMesh(sb.toString(), null, 0.5f);
        assertFalse(tooMany.ok());
        assertEquals("too_many_faces", tooMany.error());

        // 空 / 非法索引 / 空 OBJ
        assertFalse(ObjImporter.importMesh("", null, 0.5f).ok());
        assertEquals("empty_obj", ObjImporter.importMesh("v 0 0 0\n", null, 0.5f).error());
        assertEquals("bad_face_index", ObjImporter.importMesh("v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 9\n", null, 0.5f).error());
        assertEquals("bad_uv_index", ObjImporter.importMesh(
                "v 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\nf 1/1 2/5 3/1\n", null, 0.5f).error());

        // 贴图校验：非 PNG、超 64KB、超 256px
        byte[] tiny = png(8, 8, false);
        String cube = cubeObj();
        assertEquals("texture_not_png", ObjImporter.importMesh(cube, new byte[]{1, 2, 3}, 0.6f).error());
        byte[] big = new byte[PartMeshData.MAX_TEXTURE_BYTES + 10];
        System.arraycopy(tiny, 0, big, 0, 8);
        assertEquals("texture_too_large", ObjImporter.importMesh(cube, big, 0.6f).error());
        byte[] wide = png(300, 8, false);
        assertEquals("texture_dimensions", ObjImporter.importMesh(cube, wide, 0.6f).error());

        // fitPng：超限 PNG 缩放到 ≤256px 且 ≤64KB
        byte[] noisyLarge = png(320, 320, true);
        assertTrue(noisyLarge.length > PartMeshData.MAX_TEXTURE_BYTES || ObjImporter.pngDimensions(noisyLarge)[0] > 256);
        byte[] fitted = ObjImporter.fitPng(noisyLarge);
        int[] dims = ObjImporter.pngDimensions(fitted);
        assertNotNull(dims);
        assertTrue(dims[0] <= 256 && dims[1] <= 256, "dimensions=" + dims[0] + "x" + dims[1]);
        assertTrue(fitted.length <= PartMeshData.MAX_TEXTURE_BYTES, "size=" + fitted.length);
        assertTrue(ObjImporter.importMesh(cube, fitted, 0.6f).ok(), "fitPng 结果可直接导入");
        // 已满足限制的 PNG 原样返回
        byte[] small = png(8, 8, false);
        assertEquals(small.length, ObjImporter.fitPng(small).length);
    }
}
