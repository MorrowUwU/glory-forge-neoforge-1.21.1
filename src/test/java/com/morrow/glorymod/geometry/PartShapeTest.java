package com.morrow.glorymod.geometry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** 新建部件基础几何体（PartShapes）测试：形状生成、封闭体积、朝外绕序、JSON 往返与参数清洗。 */
class PartShapeTest {

    private static PartShapeParams params(PartShape shape) {
        return PartShapeParams.DEFAULT.withShape(shape).sanitized();
    }

    private static double signedVolume(PartMeshData m) {
        double sum = 0.0;
        for (PartMeshData.MeshFace f : m.faces()) {
            List<Integer> idx = f.indices();
            float[] a = m.vertices().get(idx.get(0));
            for (int k = 1; k + 1 < idx.size(); k++) {
                float[] b = m.vertices().get(idx.get(k));
                float[] c = m.vertices().get(idx.get(k + 1));
                sum += a[0] * (b[1] * c[2] - b[2] * c[1])
                        + a[1] * (b[2] * c[0] - b[0] * c[2])
                        + a[2] * (b[0] * c[1] - b[1] * c[0]);
            }
        }
        return sum / 6.0;
    }

    @Test
    void everyShapeBuildsValidOrientedMeshAndRoundTripsJson() {
        for (PartShape shape : PartShape.values()) {
            PartMeshData mesh = PartShapes.build(params(shape), "").orElse(null);
            assertNotNull(mesh, shape + " should build");
            assertTrue(MeshJson.isValid(mesh), shape + " mesh must be valid");
            assertTrue(mesh.vertices().size() <= PartMeshData.MAX_VERTICES, shape + " vertex limit");
            assertTrue(mesh.faces().size() <= PartMeshData.MAX_FACES, shape + " face limit");
            double sv = signedVolume(mesh);
            assertTrue(sv > 1e-6, shape + " closed mesh must have positive signed volume (outward CCW), got " + sv);
            assertTrue(Math.abs(sv - MeshOps.volume(mesh)) < 1e-6, shape + " MeshOps.volume matches signed volume");

            JsonObject json = MeshJson.toJson("m", mesh);
            Optional<PartMeshData> back = MeshJson.fromJson(json);
            assertTrue(back.isPresent(), shape + " JSON roundtrip");
            assertEquals(mesh.vertices().size(), back.get().vertices().size(), shape + " vertex count kept");
            assertEquals(mesh.faces().size(), back.get().faces().size(), shape + " face count kept");
            assertTrue(Math.abs(MeshOps.volume(back.get()) - sv) < 1e-5, shape + " volume kept after roundtrip");
        }
    }

    @Test
    void analyticVolumesMatchExpectedFormulas() {
        // 方形 0.3^3
        PartMeshData cube = PartShapes.build(params(PartShape.CUBE), "").orElseThrow();
        assertEquals(0.027, signedVolume(cube), 1e-6);

        // 棱锥: 1/3 * baseX * baseZ * height = 1/3 * 0.3 * 0.3 * 0.3
        PartMeshData pyramid = PartShapes.build(params(PartShape.PYRAMID), "").orElseThrow();
        assertEquals(0.3 * 0.3 * 0.3 / 3.0, signedVolume(pyramid), 1e-6);

        // 平面薄片: sizeX * thickness * sizeZ = 0.3 * 0.04 * 0.3
        PartMeshData plane = PartShapes.build(params(PartShape.PLANE), "").orElseThrow();
        assertEquals(0.3 * 0.04 * 0.3, signedVolume(plane), 1e-6);

        // 圆柱/圆形: 正 n 边形面积 * 高；默认 r=0.15, h=0.3, n=12
        double polyArea = 0.5 * 12 * 0.15 * 0.15 * Math.sin(2 * Math.PI / 12);
        PartMeshData cyl = PartShapes.build(params(PartShape.CYLINDER), "").orElseThrow();
        assertEquals(polyArea * 0.3, signedVolume(cyl), 1e-5);
        PartMeshData circle = PartShapes.build(params(PartShape.CIRCLE), "").orElseThrow();
        assertEquals(polyArea * 0.04, signedVolume(circle), 1e-5, "圆形为薄圆柱片（厚度沿 Y）");

        // 圆筒: (外正 n 边形面积 - 内正 n 边形面积) * 高；壁厚 0.04 -> 内半径 0.11
        double innerArea = 0.5 * 12 * 0.11 * 0.11 * Math.sin(2 * Math.PI / 12);
        PartMeshData tube = PartShapes.build(params(PartShape.TUBE), "").orElseThrow();
        assertEquals((polyArea - innerArea) * 0.3, signedVolume(tube), 1e-5);

        // 圆锥: 1/3 * 底面积 * 高
        PartMeshData cone = PartShapes.build(params(PartShape.CONE), "").orElseThrow();
        assertEquals(polyArea * 0.3 / 3.0, signedVolume(cone), 1e-5);

        // 球形: 半径 0.15，多面体近似应接近 (4/3)πr³ 且不超过它
        double sphereExact = 4.0 / 3.0 * Math.PI * 0.15 * 0.15 * 0.15;
        PartMeshData sphere = PartShapes.build(params(PartShape.SPHERE), "").orElseThrow();
        double sphereVol = signedVolume(sphere);
        assertTrue(sphereVol > sphereExact * 0.8 && sphereVol <= sphereExact + 1e-9,
                "sphere volume " + sphereVol + " vs " + sphereExact);

        // 圆环: 主半径 0.15，管半径 0.04 -> 近似 2π²Rr²
        double torusExact = 2.0 * Math.PI * Math.PI * 0.15 * 0.04 * 0.04;
        PartMeshData torus = PartShapes.build(params(PartShape.TORUS), "").orElseThrow();
        double torusVol = signedVolume(torus);
        assertTrue(torusVol > torusExact * 0.7 && torusVol <= torusExact + 1e-9,
                "torus volume " + torusVol + " vs " + torusExact);

        // 斜角方形: 体积因切角略小于同尺寸长方体
        PartMeshData bevel = PartShapes.build(params(PartShape.BEVELED_CUBE), "").orElseThrow();
        double bevelVol = signedVolume(bevel);
        assertTrue(bevelVol < 0.027 && bevelVol > 0.027 * 0.6, "beveled cube volume " + bevelVol);
        assertEquals(24, bevel.vertices().size(), "斜角方形 8 角 × 3 顶点");
        assertEquals(26, bevel.faces().size(), "斜角方形 6 主面 + 12 棱带 + 8 角");
    }

    @Test
    void highSegmentShapesStayWithinMeshLimits() {
        PartShapeParams max = new PartShapeParams(PartShape.SPHERE, 0.3f, 0.3f, 0.3f,
                0.15f, 0.3f, 0.04f, PartShapeParams.MAX_SEGMENTS, 0.04f);
        PartMeshData sphere = PartShapes.build(max, "").orElse(null);
        assertNotNull(sphere, "球体最大段数应可生成");
        assertTrue(sphere.vertices().size() <= PartMeshData.MAX_VERTICES);
        assertTrue(MeshJson.isValid(sphere));

        PartShapeParams maxTorus = max.withShape(PartShape.TORUS);
        PartMeshData torus = PartShapes.build(maxTorus, "").orElse(null);
        assertNotNull(torus, "圆环最大段数应可生成");
        assertTrue(torus.vertices().size() <= PartMeshData.MAX_VERTICES);
        assertTrue(MeshJson.isValid(torus));

        PartShapeParams maxTube = max.withShape(PartShape.TUBE);
        PartMeshData tube = PartShapes.build(maxTube, "").orElse(null);
        assertNotNull(tube, "圆筒最大段数应可生成");
        assertTrue(MeshJson.isValid(tube));
    }

    @Test
    void paramsAreSanitizedAndParsedFromJson() {
        PartShapeParams p = new PartShapeParams(PartShape.TUBE, -1f, 99f, 0.3f, 0.1f, 0.3f, 0.5f, 99, -3f);
        PartShapeParams sp = p.sanitized();
        assertEquals(PartShapeParams.MAX_SEGMENTS, sp.segments(), "段数上限 32");
        assertEquals(PartShapeParams.MAX_DIM, sp.sizeY(), "尺寸上限 4m");
        assertEquals(0.09f, sp.thickness(), 1e-6, "圆筒壁厚不超过 0.9×半径");
        assertTrue(sp.sizeX() >= PartShapeParams.MIN_DIM, "尺寸下限");

        PartShapeParams tiny = new PartShapeParams(PartShape.SPHERE, 0.3f, 0.3f, 0.3f, 0.15f, 0.3f, 0.04f, 1, 0.04f);
        assertEquals(PartShapeParams.MIN_SEGMENTS, tiny.sanitized().segments(), "段数下限 3");

        assertTrue(PartShapeParams.DEFAULT.shape() == PartShape.CUBE);
        assertEquals(PartShape.TORUS, PartShape.fromId("torus"), "按 id 解析");
        assertEquals(PartShape.BEVELED_CUBE, PartShape.fromId("beveled_cube"));
        assertEquals(PartShape.CUBE, PartShape.fromId("unknown_shape"), "未知形状回退方形");
        assertFalse(PartShape.TORUS.label().isBlank());

        JsonObject args = new JsonObject();
        args.addProperty("shape", "cylinder");
        args.addProperty("radius", 0.2f);
        args.addProperty("height", 0.5f);
        args.addProperty("segments", 20);
        PartShapeParams parsed = PartShapeParams.fromJson(args, new float[]{0.3f, 0.3f, 0.3f});
        assertEquals(PartShape.CYLINDER, parsed.shape());
        assertEquals(0.2f, parsed.radius(), 1e-6f);
        assertEquals(0.5f, parsed.height(), 1e-6f);
        assertEquals(20, parsed.segments());

        JsonObject legacy = new JsonObject();
        PartShapeParams old = PartShapeParams.fromJson(legacy, new float[]{0.2f, 0.4f, 0.1f});
        assertEquals(PartShape.CUBE, old.shape(), "旧请求无 shape 字段回退方形");
        assertEquals(0.2f, old.sizeX(), 1e-6f);
        assertEquals(0.4f, old.sizeY(), 1e-6f);
        assertEquals(0.1f, old.sizeZ(), 1e-6f);
    }
}
