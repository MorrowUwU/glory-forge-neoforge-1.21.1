package com.morrow.glorymod.client.render;

import com.morrow.glorymod.GloryForge;
import java.lang.reflect.Method;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.ModList;

/**
 * DBE（星火引擎）客户端软兼容桥（docs/67）：仅通过反射调用其公开 API，不产生编译期依赖。
 *
 * <p>当 DBE 已安装时，调用 {@code NativeSkillPlayback.ensure(entity)} 取动画控制器，再用
 * {@code ActionSlotPlaybackRequests.submit(controller, actionId, packId, slotId)} 提交动作；
 * 动作本身（拔刀/收刀/攻击）在 DBE 编辑器里制作，id 由服务端配置下发。DBE 未安装时静默忽略。</p>
 */
public final class DbeAnimClient {

    private static final String CLS_NATIVE = "cn.dbe.action.runtime.playback.NativeSkillPlayback";
    private static final String CLS_REQUESTS = "cn.dbe.action.runtime.playback.ActionSlotPlaybackRequests";
    private static final String CLS_CONTROLLER = "cn.dbe.animation_graph.integration.GraphAnimationController";

    private static Boolean dbeLoaded;
    private static Object nativeInstance;
    private static Method ensureMethod;
    private static Method submitMethod;
    private static boolean reflectionReady;
    private static boolean warned;

    private DbeAnimClient() {
    }

    /** 供测试/其它客户端代码判断 DBE 是否安装。 */
    public static boolean isDbeLoaded() {
        if (dbeLoaded == null) {
            dbeLoaded = ModList.get() != null && ModList.get().isLoaded("dbe");
        }
        return dbeLoaded;
    }

    private static boolean init() {
        if (reflectionReady) {
            return true;
        }
        if (!isDbeLoaded()) {
            return false;
        }
        try {
            Class<?> nativeCls = Class.forName(CLS_NATIVE);
            Class<?> requestCls = Class.forName(CLS_REQUESTS);
            Class<?> controllerCls = Class.forName(CLS_CONTROLLER);
            nativeInstance = nativeCls.getField("INSTANCE").get(null);
            ensureMethod = nativeCls.getMethod("ensure", Entity.class);
            submitMethod = requestCls.getMethod("submit", controllerCls, String.class, String.class, String.class);
            reflectionReady = true;
            return true;
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                GloryForge.LOGGER.warn("[glory_forge] DBE compatibility bridge unavailable: {}", t.toString());
            }
            return false;
        }
    }

    /**
     * 在客户端为指定实体播放一个 DBE 动作。
     *
     * @return 是否成功提交且被 DBE 接受
     */
    public static boolean play(Entity entity, String actionId, String packId, String slotId) {
        if (entity == null || actionId == null || actionId.isBlank()) {
            return false;
        }
        try {
            if (!init()) {
                return false;
            }
            Object controller = ensureMethod.invoke(nativeInstance, entity);
            if (controller == null) {
                return false;
            }
            Object submission = submitMethod.invoke(null, controller, actionId,
                    packId == null ? "" : packId, slotId == null ? "" : slotId);
            if (submission == null) {
                return false;
            }
            Object accepted = submission.getClass().getMethod("getAccepted").invoke(submission);
            boolean ok = Boolean.TRUE.equals(accepted);
            if (!ok && !warned) {
                warned = true;
                Object reason = submission.getClass().getMethod("getFailureReason").invoke(submission);
                GloryForge.LOGGER.info("[glory_forge] DBE action '{}' not played: {}", actionId, reason);
            }
            return ok;
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                GloryForge.LOGGER.warn("[glory_forge] DBE action playback failed: {}", t.toString());
            }
            return false;
        }
    }
}
