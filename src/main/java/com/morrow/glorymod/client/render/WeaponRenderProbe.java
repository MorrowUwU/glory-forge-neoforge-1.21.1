package com.morrow.glorymod.client.render;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 轻量渲染探针（默认关闭，仅供自动化验证脚本 {@code tools/es_verify.py} 使用）。
 *
 * <p>{@link #ENABLED} 为 false 时各调用点只做一次静态布尔判断，不改变正常渲染行为；开启后记录
 * 本模组武器渲染路径是否真的被调用（手持 BEWLR、腰间入鞘、第一人称取消），用于自动判断
 * EntityStudio 模型/挂载下兼容层是否生效。</p>
 */
public final class WeaponRenderProbe {

    /** 由验证入口打开；正常运行恒为 false。 */
    public static volatile boolean ENABLED;

    private static final AtomicInteger[] BEWLR_DRAWN = new AtomicInteger[ItemDisplayContext.values().length];
    private static final AtomicInteger STOWED_FULL = new AtomicInteger();
    private static final AtomicInteger STOWED_SHEATH_ONLY = new AtomicInteger();
    private static final AtomicInteger FIRST_PERSON_CANCELED = new AtomicInteger();
    // docs/71：腰间挂载已绑定到 EntityStudio 骨架骨骼的次数（0 表示走原版 PlayerModel.body 路径）
    private static final AtomicInteger ES_STOWED_ATTACHED = new AtomicInteger();

    // docs/69：最近一次入鞘渲染实际使用的姿态与握点/刀轴（用于验证 SheathSocket 与 renderStowed 一致）
    private static final AtomicLong STOWED_CAPTURE_SEQ = new AtomicLong();
    private static volatile Matrix4f capturedStowedPose;
    private static volatile Vector3f capturedStowedGripPoseSpace;
    private static volatile Vector3f capturedStowedAxis;
    private static volatile boolean capturedStowedSheathOnly;

    static {
        for (int i = 0; i < BEWLR_DRAWN.length; i++) {
            BEWLR_DRAWN[i] = new AtomicInteger();
        }
    }

    private WeaponRenderProbe() {
    }

    public static void reset() {
        for (AtomicInteger counter : BEWLR_DRAWN) {
            counter.set(0);
        }
        STOWED_FULL.set(0);
        STOWED_SHEATH_ONLY.set(0);
        FIRST_PERSON_CANCELED.set(0);
        ES_STOWED_ATTACHED.set(0);
        STOWED_CAPTURE_SEQ.set(0);
        capturedStowedPose = null;
        capturedStowedGripPoseSpace = null;
        capturedStowedAxis = null;
        capturedStowedSheathOnly = false;
    }

    /**
     * 记录 renderStowed 实际应用的 pose 矩阵与锚点部件原点（assembly 空间）。
     * 探针会自行计算握点在 pose 空间的位置与刀轴方向，测试端再与 SheathSocket 独立计算值比对。
     */
    public static void recordStowedPlacement(Matrix4f pose, Vector3f anchorOriginInAssembly, boolean sheathOnly) {
        if (pose == null) {
            return;
        }
        Matrix4f poseCopy = new Matrix4f(pose);
        Vector3f origin = new Vector3f();
        poseCopy.transformPosition(new Vector3f(0f, 0f, 0f), origin);
        Vector3f yAxisEnd = poseCopy.transformPosition(new Vector3f(0f, 1f, 0f), new Vector3f()).sub(origin);
        float len = yAxisEnd.length();
        if (len > 1e-6f) {
            yAxisEnd.mul(1f / len);
        }
        Vector3f grip = poseCopy.transformPosition(
                anchorOriginInAssembly == null ? new Vector3f() : new Vector3f(anchorOriginInAssembly),
                new Vector3f());
        capturedStowedPose = poseCopy;
        capturedStowedGripPoseSpace = grip;
        capturedStowedAxis = yAxisEnd;
        capturedStowedSheathOnly = sheathOnly;
        STOWED_CAPTURE_SEQ.incrementAndGet();
    }

    public static long stowedCaptureSeq() {
        return STOWED_CAPTURE_SEQ.get();
    }

    public static Matrix4f capturedStowedPose() {
        Matrix4f p = capturedStowedPose;
        return p == null ? null : new Matrix4f(p);
    }

    public static Vector3f capturedStowedGripPoseSpace() {
        Vector3f v = capturedStowedGripPoseSpace;
        return v == null ? null : new Vector3f(v);
    }

    public static Vector3f capturedStowedAxis() {
        Vector3f v = capturedStowedAxis;
        return v == null ? null : new Vector3f(v);
    }

    public static boolean capturedStowedSheathOnly() {
        return capturedStowedSheathOnly;
    }

    /** 手持/图标模型真正进入绘制（已通过入鞘隐藏等提前返回）。 */
    public static void bewlrDrawn(ItemDisplayContext context) {
        if (context != null) {
            BEWLR_DRAWN[context.ordinal()].incrementAndGet();
        }
    }

    /** 腰间入鞘渲染被调用：{@code sheathOnly=true} 表示仅空鞘，false 表示整把带鞘。 */
    public static void stowedDrawn(boolean sheathOnly) {
        (sheathOnly ? STOWED_SHEATH_ONLY : STOWED_FULL).incrementAndGet();
    }

    /** 腰间入鞘挂载成功绑定到 EntityStudio 骨架骨骼（hips/chest 等）。 */
    public static void esStowedAttached(String bone) {
        ES_STOWED_ATTACHED.incrementAndGet();
    }

    /** 入鞘时第一人称主手 RenderHandEvent 被取消。 */
    public static void firstPersonHandCanceled() {
        FIRST_PERSON_CANCELED.incrementAndGet();
    }

    public static int bewlrCount(ItemDisplayContext context) {
        return context == null ? 0 : BEWLR_DRAWN[context.ordinal()].get();
    }

    /** 非 GUI 上下文的 BEWLR 绘制总数（手持/第一人称/第三人称等）。 */
    public static int bewlrNonGui() {
        int total = 0;
        for (ItemDisplayContext context : ItemDisplayContext.values()) {
            if (context != ItemDisplayContext.GUI) {
                total += BEWLR_DRAWN[context.ordinal()].get();
            }
        }
        return total;
    }

    public static int stowedFull() {
        return STOWED_FULL.get();
    }

    public static int stowedSheathOnly() {
        return STOWED_SHEATH_ONLY.get();
    }

    public static int firstPersonCanceled() {
        return FIRST_PERSON_CANCELED.get();
    }

    public static int esStowedAttached() {
        return ES_STOWED_ATTACHED.get();
    }

    public static String snapshot() {
        StringBuilder sb = new StringBuilder();
        for (ItemDisplayContext context : ItemDisplayContext.values()) {
            int count = BEWLR_DRAWN[context.ordinal()].get();
            if (count > 0) {
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append("bewlr[").append(context.getSerializedName()).append("]=").append(count);
            }
        }
        if (sb.length() > 0) {
            sb.append(' ');
        }
        sb.append("stowedFull=").append(STOWED_FULL.get())
                .append(" stowedSheathOnly=").append(STOWED_SHEATH_ONLY.get())
                .append(" fpHandCanceled=").append(FIRST_PERSON_CANCELED.get())
                .append(" esStowed=").append(ES_STOWED_ATTACHED.get());
        return sb.toString();
    }
}
