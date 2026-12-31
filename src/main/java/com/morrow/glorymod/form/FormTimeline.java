package com.morrow.glorymod.form;

import com.morrow.glorymod.part.TransformData;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * 形态切换时间轴（M6）：关键帧 + {@code commit_form} 标记（纯数据/纯函数）。
 *
 * <p>关键帧为部件在时间轴上的局部变换采样；标记 {@code commit_form} 指定服务端提交形态的 tick
 * （动画期间锁定、过程不做浮空判定）。完整蓝图动画解析在 M8 接入，本阶段提供演示时间轴
 * {@link #demoSwitch()} 与单元测试覆盖的通用模型。</p>
 */
public record FormTimeline(String id, int durationTicks, List<Track> tracks, List<Marker> markers) {

    public static final String MARKER_COMMIT_FORM = "commit_form";

    public record Keyframe(int tick, float px, float py, float pz,
                           float qx, float qy, float qz, float qw,
                           float sx, float sy, float sz) {
        public TransformData toTransform() {
            return new TransformData(px, py, pz, qx, qy, qz, qw, sx, sy, sz);
        }
    }

    public record Track(String partId, List<Keyframe> keys) {
    }

    public record Marker(int tick, String type, ResourceLocation formId) {
    }

    public FormTimeline {
        tracks = List.copyOf(tracks);
        markers = List.copyOf(markers);
    }

    /** 最早的 {@code commit_form} 标记（带合法 formId）。 */
    public Optional<Marker> commitFormMarker() {
        return markers.stream()
                .filter(m -> MARKER_COMMIT_FORM.equals(m.type()) && m.formId() != null)
                .min(Comparator.comparingInt(Marker::tick));
    }

    /** 提交形态的 tick：取最早的 commit_form 标记并夹在 [0, durationTicks]；没有标记则用 fallback。 */
    public int commitTick(int fallback) {
        return commitFormMarker()
                .map(m -> Math.max(0, Math.min(durationTicks, m.tick())))
                .orElse(fallback);
    }

    /** 找部件轨道（先精确 partId，再通配 "*"）；没有返回 null。 */
    public Track trackFor(String partId) {
        for (Track track : tracks) {
            if (track.partId().equals(partId)) {
                return track;
            }
        }
        for (Track track : tracks) {
            if ("*".equals(track.partId())) {
                return track;
            }
        }
        return null;
    }

    /** 轨道末帧的目标变换；无轨道/无关键帧时返回 fallback。 */
    public TransformData targetTransform(String partId, TransformData fallback) {
        Track track = trackFor(partId);
        if (track == null || track.keys().isEmpty()) {
            return fallback;
        }
        return track.keys().get(track.keys().size() - 1).toTransform();
    }

    /** 轨道在 tick 处的线性插值（用于编辑器预览/测试；超出两端取端点）。 */
    public TransformData sample(String partId, int tick, TransformData fallback) {
        Track track = trackFor(partId);
        if (track == null || track.keys().isEmpty()) {
            return fallback;
        }
        List<Keyframe> keys = track.keys();
        if (tick <= keys.get(0).tick()) {
            return keys.get(0).toTransform();
        }
        Keyframe last = keys.get(keys.size() - 1);
        if (tick >= last.tick()) {
            return last.toTransform();
        }
        for (int i = 0; i < keys.size() - 1; i++) {
            Keyframe a = keys.get(i);
            Keyframe b = keys.get(i + 1);
            if (tick >= a.tick() && tick <= b.tick()) {
                int span = Math.max(1, b.tick() - a.tick());
                float t = (tick - a.tick()) / (float) span;
                return new TransformData(
                        lerp(a.px(), b.px(), t), lerp(a.py(), b.py(), t), lerp(a.pz(), b.pz(), t),
                        lerp(a.qx(), b.qx(), t), lerp(a.qy(), b.qy(), t), lerp(a.qz(), b.qz(), t), lerp(a.qw(), b.qw(), t),
                        lerp(a.sx(), b.sx(), t), lerp(a.sy(), b.sy(), t), lerp(a.sz(), b.sz(), t));
            }
        }
        return last.toTransform();
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /**
     * 演示时间轴：14 ticks（0.7s），tick 7 为 commit_form；通配轨道 "*" 让部件从原位旋转/上移到第二形态。
     * 动画键名 "switch" 对应 GeckoLib AnimationController#triggerableAnim("switch", ...)。
     */
    public static FormTimeline demoSwitch() {
        float half = (float) Math.toRadians(17.5);
        float qz = (float) Math.sin(half);
        float qw = (float) Math.cos(half);
        TransformData base = TransformData.IDENTITY;
        TransformData target = new TransformData(0.0f, 0.08f, 0.0f, 0f, 0f, qz, qw, 0.86f, 1.12f, 0.86f);
        Track track = new Track("*", List.of(
                key(0, base),
                key(7, new TransformData(0.0f, 0.04f, 0.0f, 0f, 0f, (float) Math.sin(half / 2), (float) Math.cos(half / 2), 0.93f, 1.06f, 0.93f)),
                key(14, target)));
        Marker commit = new Marker(7, MARKER_COMMIT_FORM, ResourceLocation.fromNamespaceAndPath("glory_forge", "axe"));
        return new FormTimeline("switch", 14, List.of(track), List.of(commit));
    }

    private static Keyframe key(int tick, TransformData t) {
        return new Keyframe(tick, t.px(), t.py(), t.pz(), t.qx(), t.qy(), t.qz(), t.qw(), t.sx(), t.sy(), t.sz());
    }
}
