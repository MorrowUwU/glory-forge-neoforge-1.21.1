package com.morrow.glorymod.weapon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.blueprint.BlueprintStowed;
import com.morrow.glorymod.material.SheathRules;
import com.morrow.glorymod.part.Finish;
import com.morrow.glorymod.part.PartConfig;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** docs/69：SheathSocket 纯几何计算——统一缩放基准、握点/刀轴/拔刀行程与各挂点配置。 */
class SheathSocketTest {

    private static final ResourceLocation BLADE_TPL = ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_blade");
    private static final ResourceLocation GRIP_TPL = ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_grip");
    private static final ResourceLocation SHEATH_TPL = ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_sheath");

    private static PartState part(String id, String slot, ResourceLocation template, TransformData tf, float sx, float sy, float sz) {
        return new PartState(id, slot, template, id, 288, List.of(), List.of(), tf, false,
                null, List.of(sx, sy, sz), List.of(), PartConfig.DEFAULT, Finish.NEW);
    }

    private static TransformData pos(float x, float y, float z) {
        return new TransformData(x, y, z, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
    }

    private static TransformData rot(Quaternionf q) {
        return new TransformData(0f, 0f, 0f, q.x, q.y, q.z, q.w, 1f, 1f, 1f);
    }

    private static final class Fixture {
        final List<PartState> parts = new ArrayList<>();
        final Map<String, TransformData> transforms = new LinkedHashMap<>();
        final Set<String> sheathIds = new LinkedHashSet<>();
        final SheathSocket.BoundsLookup bounds = p -> {
            List<Float> ms = p.meshSize();
            float sx = ms.get(0), sy = ms.get(1), sz = ms.get(2);
            return new float[]{-sx / 2f, -sy / 2f, -sz / 2f, sx / 2f, sy / 2f, sz / 2f};
        };

        Fixture() {
            // grip 在原点；blade 在上方（+Y），鞘包住 blade；meshSize 直接作为包围盒尺寸
            PartState grip = part("grip", "grip", GRIP_TPL, TransformData.IDENTITY, 0.10f, 0.20f, 0.10f);
            PartState blade = part("blade", "blade", BLADE_TPL, pos(0f, 0.40f, 0f), 0.10f, 0.60f, 0.05f);
            PartState sheath = part("sheath", "sheath", SHEATH_TPL, pos(0f, 0.20f, 0.07f), 0.16f, 0.90f, 0.10f);
            parts.add(blade);
            parts.add(grip);
            parts.add(sheath);
            transforms.put("grip", TransformData.IDENTITY);
            transforms.put("blade", pos(0f, 0.40f, 0f));
            transforms.put("sheath", pos(0f, 0.20f, 0.07f));
            sheathIds.add("sheath");
        }

        SheathSocket.Placement compute(String anchor, TransformData stowedTf) {
            return SheathSocket.compute(parts, transforms, "grip",
                    new BlueprintStowed(anchor, stowedTf), sheathIds, bounds);
        }
    }

    private static void assertVec(Vector3f expected, Vector3f actual, float tol, String msg) {
        assertNotNull(actual, msg);
        assertEquals(expected.x, actual.x, tol, msg + " x");
        assertEquals(expected.y, actual.y, tol, msg + " y");
        assertEquals(expected.z, actual.z, tol, msg + " z");
    }

    private static float maxDiff(Matrix4f a, Matrix4f b) {
        float[] fa = a.get(new float[16]);
        float[] fb = b.get(new float[16]);
        float max = 0f;
        for (int i = 0; i < 16; i++) {
            max = Math.max(max, Math.abs(fa[i] - fb[i]));
        }
        return max;
    }

    @Test
    void anchorOffsetsAndFallback() {
        assertTrue(SheathSocket.anchorOffset(BlueprintStowed.WAIST_LEFT)[0] > 0f, "左腰在 +X");
        assertTrue(SheathSocket.anchorOffset(BlueprintStowed.WAIST_RIGHT)[0] < 0f, "右腰在 -X");
        assertEquals(0f, SheathSocket.anchorOffset(BlueprintStowed.BACK)[0], 1e-6f, "背后 X=0");
        float[] unknown = SheathSocket.anchorOffset("not_an_anchor");
        float[] left = SheathSocket.anchorOffset(BlueprintStowed.WAIST_LEFT);
        assertEquals(left[0], unknown[0], 1e-6f, "未知挂点回退左腰");
        assertEquals(left[1], unknown[1], 1e-6f, "未知挂点回退左腰");
        assertEquals(left[2], unknown[2], 1e-6f, "未知挂点回退左腰");
    }

    @Test
    void anchorResolutionFallbacks() {
        Fixture f = new Fixture();
        assertEquals("grip", SheathSocket.resolveAnchorId(f.parts, "missing"), "声明 id 不存在回退 grip");
        assertEquals("blade", SheathSocket.resolveAnchorId(f.parts, "blade"), "声明存在则采用");
        List<PartState> noGrip = List.of(part("a", "blade", BLADE_TPL, TransformData.IDENTITY, 0.1f, 0.5f, 0.1f),
                part("b", "handle", GRIP_TPL, TransformData.IDENTITY, 0.1f, 0.2f, 0.1f));
        assertEquals("b", SheathSocket.resolveAnchorId(noGrip, ""), "无 grip 时回退 handle");
        assertEquals("b", SheathSocket.resolveAnchorId(noGrip, "nope"), "声明不存在时也回退 handle");
        List<PartState> plain = List.of(part("a", "blade", BLADE_TPL, TransformData.IDENTITY, 0.1f, 0.5f, 0.1f),
                part("c", "pommel", GRIP_TPL, TransformData.IDENTITY, 0.1f, 0.2f, 0.1f));
        assertEquals("a", SheathSocket.resolveAnchorId(plain, "nope"), "grip/handle 都没有则回退第一个部件");
    }

    @Test
    void normalizationSpanSharedAndIncludesSheath() {
        Fixture f = new Fixture();
        SheathSocket.Placement p = f.compute(BlueprintStowed.WAIST_LEFT, TransformData.IDENTITY);
        assertNotNull(p);
        // 全部部件（含鞘）在锚点对齐后的 Y 跨度：鞘 -0.25 .. blade 0.70 = 0.95
        assertEquals(0.95f, p.span(), 1e-4f, "归一化跨度含鞘部件");
        assertEquals(1.05f / 0.95f, p.uniformScale(), 1e-4f, "统一缩放 1.05/跨度");
        assertEquals(p.span(), SheathSocket.normalizationSpan(f.parts, f.transforms, "grip", f.bounds), 1e-5f,
                "手持渲染与入鞘渲染取同一跨度函数");
        // 去掉鞘后跨度变小（证明带鞘武器手持必须把鞘算进归一化，否则与入鞘渲染大小不一致）
        List<PartState> noSheath = f.parts.stream().filter(x -> !"sheath".equals(x.partId())).toList();
        float noSheathSpan = SheathSocket.normalizationSpan(noSheath, f.transforms, "grip", f.bounds);
        assertTrue(noSheathSpan < p.span() - 0.1f, "仅刀身跨度明显小于整把含鞘跨度：" + noSheathSpan);
    }

    @Test
    void anchorPresetsDifferAsExpected() {
        Fixture f = new Fixture();
        SheathSocket.Placement left = f.compute(BlueprintStowed.WAIST_LEFT, TransformData.IDENTITY);
        SheathSocket.Placement right = f.compute(BlueprintStowed.WAIST_RIGHT, TransformData.IDENTITY);
        SheathSocket.Placement back = f.compute(BlueprintStowed.BACK, TransformData.IDENTITY);
        assertNotNull(left);
        assertNotNull(right);
        assertNotNull(back);

        // 同一姿态下不同锚点只平移：左→右 X 差 -0.60；左→背 (-0.30, -0.20, +0.18)
        Vector3f dLR = new Vector3f(right.gripPos()).sub(left.gripPos());
        assertVec(new Vector3f(-0.60f, 0f, 0f), dLR, 1e-4f, "左腰/右腰握点差");
        Vector3f dLB = new Vector3f(back.gripPos()).sub(left.gripPos());
        assertVec(new Vector3f(-0.30f, -0.20f, 0.18f), dLB, 1e-4f, "左腰/背后握点差");
        assertEquals(left.span(), right.span(), 1e-6f, "挂点不影响归一化跨度");
        assertEquals(left.uniformScale(), right.uniformScale(), 1e-6f, "挂点不影响缩放");
        assertVec(new Vector3f(0f, -1f, 0f), left.bladeAxis(), 1e-4f, "默认姿态刀轴（武器 +Y → 身体 -Y）");
        assertVec(new Vector3f(0f, 1f, 0f), left.drawDirection(), 1e-4f, "拔刀方向 = -刀轴");
    }

    @Test
    void pullDistanceUsesNonSheathParts() {
        Fixture f = new Fixture();
        SheathSocket.Placement p = f.compute(BlueprintStowed.WAIST_LEFT, TransformData.IDENTITY);
        assertNotNull(p);
        // 非鞘部件（grip+blade）Y 跨度：-0.10 .. 0.70 = 0.80，乘统一缩放
        float expected = 0.80f * p.uniformScale();
        assertEquals(expected, p.pullDistance(), 1e-3f, "拔刀行程按非鞘部件长度归一化计算");
        // 不传鞘集合时把鞘也算进去，行程明显更长（证明 sheathIds 生效）
        SheathSocket.Placement withSheath = SheathSocket.compute(f.parts, f.transforms, "grip",
                new BlueprintStowed(BlueprintStowed.WAIST_LEFT, TransformData.IDENTITY), Set.of(), f.bounds);
        assertNotNull(withSheath);
        assertTrue(withSheath.pullDistance() > p.pullDistance() + 0.1f, "排除鞘后的行程应更短");
    }

    @Test
    void stowedTranslationShiftsGripExactly() {
        Fixture f = new Fixture();
        SheathSocket.Placement base = f.compute(BlueprintStowed.WAIST_LEFT, TransformData.IDENTITY);
        SheathSocket.Placement moved = f.compute(BlueprintStowed.WAIST_LEFT, pos(0.25f, -0.15f, -0.30f));
        assertNotNull(base);
        assertNotNull(moved);
        Vector3f delta = new Vector3f(moved.gripPos()).sub(base.gripPos());
        assertVec(new Vector3f(0.25f, -0.15f, -0.30f), delta, 1e-4f, "stowed 平移直接平移握点");
        assertVec(base.bladeAxis(), moved.bladeAxis(), 1e-4f, "纯平移不改变刀轴");
        assertEquals(base.pullDistance(), moved.pullDistance(), 1e-5f, "纯平移不改变行程");
        assertEquals(base.uniformScale(), moved.uniformScale(), 1e-6f, "stowed 配置不改变归一化");
    }

    @Test
    void stowedRotationRotatesGripAndAxis() {
        Fixture f = new Fixture();
        SheathSocket.Placement base = f.compute(BlueprintStowed.WAIST_LEFT, TransformData.IDENTITY);
        Quaternionf q = new Quaternionf().rotationZ((float) (Math.PI / 2.0));
        SheathSocket.Placement rotated = f.compute(BlueprintStowed.WAIST_LEFT, rot(q));
        assertNotNull(base);
        assertNotNull(rotated);

        // 绕 Z 90°：原刀轴 (0,-1,0) → (1,0,0)
        Vector3f expectedAxis = new Vector3f(0f, -1f, 0f).rotate(q);
        assertVec(expectedAxis, rotated.bladeAxis(), 1e-4f, "刀轴随 stowed 旋转");
        assertEquals(-1f, rotated.drawDirection().dot(rotated.bladeAxis()), 1e-4f, "拔刀方向与刀轴反向");

        // 握点相对锚点偏移部分随旋转：gripRel' = R * gripRel + stowed 平移
        float[] ao = SheathSocket.anchorOffset(BlueprintStowed.WAIST_LEFT);
        Vector3f baseRel = new Vector3f(base.gripPos()).sub(ao[0], ao[1], ao[2]);
        Vector3f expectedRel = new Vector3f(baseRel).rotate(q);
        Vector3f actualRel = new Vector3f(rotated.gripPos()).sub(ao[0], ao[1], ao[2]);
        assertVec(expectedRel, actualRel, 1e-4f, "握点相对锚点部分随 stowed 旋转");

        // 握点朝向四元数应等于 base 旋转再叠 q（q * baseRot）
        Quaternionf expectedRot = new Quaternionf(q).mul(base.gripRot()).normalize();
        float dot = Math.abs(expectedRot.dot(rotated.gripRot()));
        assertTrue(dot > 0.999f, "gripRot 应叠加 stowed 旋转，dot=" + dot);
        assertNull(SheathSocket.compute(f.parts, f.transforms, "grip", null, f.sheathIds, f.bounds),
                "stowed 为 null 返回 null");
    }

    @Test
    void poseMatrixMapsAnchorOriginToExpectedGrip() {
        Fixture f = new Fixture();
        Quaternionf q = new Quaternionf().rotationX((float) (Math.PI / 3.0));
        BlueprintStowed st = new BlueprintStowed(BlueprintStowed.BACK, new TransformData(0.1f, 0.2f, -0.1f,
                q.x, q.y, q.z, q.w, 1f, 1f, 1f));
        SheathSocket.Placement p = SheathSocket.compute(f.parts, f.transforms, "grip", st, f.sheathIds, f.bounds);
        assertNotNull(p);
        float[] ao = SheathSocket.anchorOffset(BlueprintStowed.BACK);
        Vector3f anchorOrigin = f.transforms.get("grip") == null ? new Vector3f()
                : new Vector3f(f.transforms.get("grip").px(), f.transforms.get("grip").py(), f.transforms.get("grip").pz());
        Vector3f inPose = p.poseMatrix().transformPosition(anchorOrigin, new Vector3f());
        Vector3f expected = new Vector3f(ao[0] + inPose.x, ao[1] + inPose.y, ao[2] + inPose.z);
        assertVec(expected, p.gripPos(), 1e-5f, "gripPos = 挂点偏移 + pose * 锚点原点");
        // pose 矩阵的线性部分应为 均匀缩放 × 旋转：旋转即 gripRot
        Quaternionf rotFromPose = new Quaternionf(p.gripRot());
        Vector3f axisFromPose = rotFromPose.transform(new Vector3f(0f, 1f, 0f), new Vector3f()).normalize();
        assertVec(axisFromPose, p.bladeAxis(), 1e-4f, "bladeAxis 与 pose 旋转一致");
        assertTrue(maxDiff(new Matrix4f(), new Matrix4f()) < 1e-6f, "sanity");
    }

    @Test
    void coreSlotsResolveSheathIdsFromRules() {
        // 与 SheathRules 联动：打刀核心槽含 sheath 时能识别鞘部件
        Fixture f = new Fixture();
        Set<String> ids = SheathRules.sheathPartIds(f.parts, Set.of("blade", "sheath", "grip"));
        assertTrue(ids.contains("sheath"), "sheath 槽部件识别为鞘");
        assertTrue(!ids.contains("grip") && !ids.contains("blade"), "刃/握柄不是鞘");
    }
}
