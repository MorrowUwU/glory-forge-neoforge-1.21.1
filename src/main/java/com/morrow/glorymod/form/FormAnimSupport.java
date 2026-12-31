package com.morrow.glorymod.form;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.morrow.glorymod.part.TransformData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 蓝图切换动画（animations/*.json）关键帧读写、采样与净化（纯函数，客户端预览与服务端校验共用）。
 *
 * <p>JSON 结构（与 {@link FormTimeline} 对应）：</p>
 * <pre>
 * {
 *   "formatVersion": 1, "id": "switch_xxx", "durationTicks": 14,
 *   "tracks": [ { "part": "blade", "keys": [ {"tick":0,"pos":[x,y,z],"rot":[qx,qy,qz,qw],"scale":[sx,sy,sz]} ] } ],
 *   "markers": [ { "tick": 7, "type": "commit_form", "formId": "glory_forge:xxx" } ]
 * }
 * </pre>
 *
 * <p>重要：没有轨道或没有关键帧的部件返回 <b>fallback 基础变换</b>，绝不套用演示用的 35° 倾斜变换。</p>
 */
public final class FormAnimSupport {

    public static final int MIN_DURATION = 1;
    public static final int MAX_DURATION = 200;
    public static final int MAX_KEYS_PER_TRACK = 64;
    public static final int MAX_TRACKS = 40;

    private FormAnimSupport() {
    }

    // ------------------------------------------------------------------ 查询与采样

    public static int durationTicks(JsonObject anim) {
        if (anim != null && anim.get("durationTicks") != null && anim.get("durationTicks").isJsonPrimitive()) {
            try {
                return clamp(anim.get("durationTicks").getAsInt(), MIN_DURATION, MAX_DURATION);
            } catch (NumberFormatException ignored) {
            }
        }
        return 14;
    }

    public static int commitTick(JsonObject anim) {
        int dur = durationTicks(anim);
        if (anim != null && anim.get("markers") != null && anim.get("markers").isJsonArray()) {
            for (JsonElement me : anim.getAsJsonArray("markers")) {
                if (me.isJsonObject()) {
                    JsonObject mo = me.getAsJsonObject();
                    if (mo.get("type") != null && "commit_form".equals(mo.get("type").getAsString())
                            && mo.get("tick") != null && mo.get("tick").isJsonPrimitive()) {
                        try {
                            return clamp(mo.get("tick").getAsInt(), 0, dur);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            }
        }
        return dur / 2;
    }

    /** 按 tick 采样某部件的变换（四元数 slerp，位移/缩放 lerp；无轨道/无帧返回 fallback）。 */
    public static TransformData sample(JsonObject anim, String partId, TransformData fallback, float tick) {
        JsonObject track = findTrack(anim, partId);
        List<JsonObject> keys = sortedKeys(track);
        if (keys.isEmpty()) {
            return fallback;
        }
        if (tick <= keyTick(keys.get(0))) {
            return transformOf(keys.get(0), fallback);
        }
        JsonObject last = keys.get(keys.size() - 1);
        if (tick >= keyTick(last)) {
            return transformOf(last, fallback);
        }
        for (int i = 0; i < keys.size() - 1; i++) {
            JsonObject a = keys.get(i);
            JsonObject b = keys.get(i + 1);
            float ta = keyTick(a), tb = keyTick(b);
            if (tick >= ta && tick <= tb) {
                float t = tb - ta > 1e-5f ? (tick - ta) / (tb - ta) : 1f;
                return lerpTransform(transformOf(a, fallback), transformOf(b, fallback), t);
            }
        }
        return transformOf(last, fallback);
    }

    /** 动画末端（最大 tick 关键帧）目标变换；无轨道返回 fallback（不倾斜）。 */
    public static TransformData target(JsonObject anim, String partId, TransformData fallback) {
        List<JsonObject> keys = sortedKeys(findTrack(anim, partId));
        if (keys.isEmpty()) {
            return fallback;
        }
        return transformOf(keys.get(keys.size() - 1), fallback);
    }

    public static JsonObject findTrack(JsonObject anim, String partId) {
        if (anim == null || anim.get("tracks") == null || !anim.get("tracks").isJsonArray()) {
            return null;
        }
        JsonObject wildcard = null;
        for (JsonElement te : anim.getAsJsonArray("tracks")) {
            if (!te.isJsonObject()) {
                continue;
            }
            JsonObject t = te.getAsJsonObject();
            String p = str(t, "part", "");
            if (p.equals(partId)) {
                return t;
            }
            if ("*".equals(p)) {
                wildcard = t;
            }
        }
        return wildcard;
    }

    // ------------------------------------------------------------------ 编辑（返回深拷贝副本，不改入参）

    /** 在指定 tick 写入/覆盖关键帧（按 tick 升序排列，返回新的 anim JsonObject）。 */
    public static JsonObject upsertKey(JsonObject anim, String partId, int tick, TransformData tf) {
        if (partId == null || partId.isEmpty() || !TransformData.isValid(tf)) {
            return anim != null ? anim.deepCopy() : new JsonObject();
        }
        JsonObject copy = anim != null ? anim.deepCopy() : baseEmptyAnim(14);
        int dur = durationTicks(copy);
        int t = clamp(tick, 0, dur);
        JsonArray tracks = ensureArray(copy, "tracks");
        JsonObject track = null;
        for (int i = 0; i < tracks.size(); i++) {
            if (tracks.get(i).isJsonObject() && partId.equals(str(tracks.get(i).getAsJsonObject(), "part", ""))) {
                track = tracks.get(i).getAsJsonObject();
                break;
            }
        }
        if (track == null) {
            track = new JsonObject();
            track.addProperty("part", partId);
            track.add("keys", new JsonArray());
            tracks.add(track);
        }
        JsonArray keys = ensureArray(track, "keys");
        JsonObject newKey = keyObject(t, tf);
        // 移除同 tick 旧帧
        for (int i = keys.size() - 1; i >= 0; i--) {
            if (keys.get(i).isJsonObject() && keyTick(keys.get(i).getAsJsonObject()) == t) {
                keys.remove(i);
            }
        }
        if (keys.size() >= MAX_KEYS_PER_TRACK) {
            return copy; // 超出轨道帧数上限忽略新增
        }
        keys.add(newKey);
        List<JsonElement> list = new ArrayList<>();
        for (JsonElement e : keys) {
            list.add(e);
        }
        list.sort(Comparator.comparingInt(e -> e.isJsonObject() ? (int) keyTick(e.getAsJsonObject()) : 0));
        JsonArray sorted = new JsonArray();
        for (JsonElement e : list) {
            sorted.add(e);
        }
        track.add("keys", sorted);
        return copy;
    }

    /** 删除指定 tick（误差 &lt;0.51 tick）的关键帧；返回深拷贝副本。 */
    public static JsonObject removeKeyAtTick(JsonObject anim, String partId, int tick) {
        JsonObject copy = anim != null ? anim.deepCopy() : new JsonObject();
        JsonObject track = findTrack(copy, partId);
        if (track == null) {
            return copy;
        }
        JsonArray keys = ensureArray(track, "keys");
        for (int i = keys.size() - 1; i >= 0; i--) {
            if (keys.get(i).isJsonObject() && Math.abs(keyTick(keys.get(i).getAsJsonObject()) - tick) < 0.51f) {
                keys.remove(i);
            }
        }
        return copy;
    }

    /** 重置某部件轨道为基础姿态两帧（tick=0 与 tick=duration），返回深拷贝副本。 */
    public static JsonObject resetTrackToBase(JsonObject anim, String partId, TransformData base) {
        JsonObject copy = anim != null ? anim.deepCopy() : baseEmptyAnim(14);
        int dur = durationTicks(copy);
        JsonArray tracks = ensureArray(copy, "tracks");
        for (int i = tracks.size() - 1; i >= 0; i--) {
            if (tracks.get(i).isJsonObject() && partId.equals(str(tracks.get(i).getAsJsonObject(), "part", ""))) {
                tracks.remove(i);
            }
        }
        if (base != null) {
            JsonObject track = new JsonObject();
            track.addProperty("part", partId);
            JsonArray keys = new JsonArray();
            keys.add(keyObject(0, base));
            if (dur > 0) {
                keys.add(keyObject(dur, base));
            }
            track.add("keys", keys);
            tracks.add(track);
        }
        return copy;
    }

    public static JsonObject withDurationTicks(JsonObject anim, int newDuration, String defaultFormId) {
        JsonObject copy = anim != null ? anim.deepCopy() : baseEmptyAnim(newDuration);
        int dur = clamp(newDuration, MIN_DURATION, MAX_DURATION);
        copy.addProperty("durationTicks", dur);
        setCommitTickInPlace(copy, Math.min(commitTick(copy), dur), defaultFormId);
        return copy;
    }

    public static JsonObject withCommitTick(JsonObject anim, int commitTick, String defaultFormId) {
        JsonObject copy = anim != null ? anim.deepCopy() : baseEmptyAnim(14);
        setCommitTickInPlace(copy, clamp(commitTick, 0, durationTicks(copy)), defaultFormId);
        return copy;
    }

    public static JsonObject baseEmptyAnim(int durationTicks) {
        JsonObject o = new JsonObject();
        o.addProperty("formatVersion", 1);
        o.addProperty("id", "switch_custom");
        o.addProperty("durationTicks", clamp(durationTicks, MIN_DURATION, MAX_DURATION));
        o.add("tracks", new JsonArray());
        JsonArray markers = new JsonArray();
        JsonObject m = new JsonObject();
        m.addProperty("tick", clamp(durationTicks, MIN_DURATION, MAX_DURATION) / 2);
        m.addProperty("type", FormTimeline.MARKER_COMMIT_FORM);
        m.addProperty("formId", "glory_forge:form");
        markers.add(m);
        o.add("markers", markers);
        return o;
    }

    // ------------------------------------------------------------------ 服务端严格净化

    /**
     * 把客户端上传的动画 JSON 净化为服务端可信结构：限制时长、轨道数（部件 id 必须在 baseByPart 内或为 "*"）、
     * 每轨道关键帧数、数值合法范围，并保证恰好至少一个合法 {@code commit_form} 标记。
     *
     * @return 净化后的 JsonObject；输入非法（非对象/空轨道超限/整体无法解析）返回 null
     */
    public static JsonObject sanitize(JsonObject input, Map<String, TransformData> baseByPart, String formIdStr) {
        return sanitize(input, baseByPart, formIdStr, Set.of());
    }

    /** 带魔法部件集合的净化：魔法部件允许关键帧缩放（保持提交值），非魔法部件仍强制缩放等于基础姿态。 */
    public static JsonObject sanitize(JsonObject input, Map<String, TransformData> baseByPart, String formIdStr,
                                      Set<String> magicPartIds) {
        if (input == null || baseByPart == null) {
            return null;
        }
        int dur = durationTicks(input);
        JsonObject out = baseEmptyAnim(dur);
        out.addProperty("id", str(input, "id", "switch_custom").replaceAll("[^A-Za-z0-9_.-]", "_"));

        JsonArray outTracks = new JsonArray();
        Map<String, List<JsonObject>> merged = new java.util.LinkedHashMap<>();
        if (input.get("tracks") != null && input.get("tracks").isJsonArray()) {
            JsonArray inTracks = input.getAsJsonArray("tracks");
            if (inTracks.size() > MAX_TRACKS) {
                return null;
            }
            for (JsonElement te : inTracks) {
                if (!te.isJsonObject()) {
                    return null;
                }
                JsonObject to = te.getAsJsonObject();
                String part = str(to, "part", "");
                boolean validPart = "*".equals(part) || baseByPart.containsKey(part);
                if (!validPart || part.isEmpty()) {
                    continue;
                }
                List<JsonObject> list = merged.computeIfAbsent(part, k -> new ArrayList<>());
                JsonArray inKeys = to.get("keys") != null && to.get("keys").isJsonArray()
                        ? to.getAsJsonArray("keys") : new JsonArray();
                if (inKeys.size() > MAX_KEYS_PER_TRACK * 2) {
                    return null;
                }
                for (JsonElement ke : inKeys) {
                    if (!ke.isJsonObject()) {
                        return null;
                    }
                    JsonObject ko = ke.getAsJsonObject();
                    int tick = clamp((int) keyTick(ko), 0, dur);
                    TransformData fallback = baseByPart.getOrDefault(part, TransformData.IDENTITY);
                    TransformData tf = transformOf(ko, fallback);
                    if (!TransformData.isValid(tf)) {
                        return null;
                    }
                    // 去同 tick 旧帧；魔法部件允许缩放（保留关键帧 scale），非魔法部件强制缩放等于基础姿态
                    list.removeIf(prev -> keyTick(prev) == tick);
                    boolean allowScale = magicPartIds != null && magicPartIds.contains(part);
                    TransformData fixedScale = allowScale ? tf : new TransformData(tf.px(), tf.py(), tf.pz(),
                            tf.qx(), tf.qy(), tf.qz(), tf.qw(), fallback.sx(), fallback.sy(), fallback.sz());
                    list.add(keyObject(tick, normalizeQuatTransform(fixedScale)));
                }
            }
        }
        for (Map.Entry<String, List<JsonObject>> e : merged.entrySet()) {
            List<JsonObject> list = e.getValue();
            list.sort(Comparator.comparingInt(k -> (int) keyTick(k)));
            if (list.size() > MAX_KEYS_PER_TRACK) {
                list = new ArrayList<>(list.subList(0, MAX_KEYS_PER_TRACK));
            }
            if (list.isEmpty()) {
                continue;
            }
            JsonObject track = new JsonObject();
            track.addProperty("part", e.getKey());
            JsonArray keys = new JsonArray();
            for (JsonObject k : list) {
                keys.add(k);
            }
            track.add("keys", keys);
            outTracks.add(track);
        }
        out.add("tracks", outTracks);

        // commit_form 标记：取输入第一个合法 commit_form 或默认 dur/2
        int ct = commitTick(input);
        String mf = formIdStr != null && !formIdStr.isEmpty() ? formIdStr : "glory_forge:form";
        // 只有未指定权威目标形态 id 时才参考客户端上传的 formId；否则强制写入服务端目标形态，防止引用不存在的形态
        if ((formIdStr == null || formIdStr.isEmpty()) && input.get("markers") != null && input.get("markers").isJsonArray()) {
            for (JsonElement me : input.getAsJsonArray("markers")) {
                if (me.isJsonObject()) {
                    JsonObject mo = me.getAsJsonObject();
                    if (FormTimeline.MARKER_COMMIT_FORM.equals(str(mo, "type", ""))) {
                        String inFid = str(mo, "formId", "");
                        if (!inFid.isEmpty() && inFid.length() <= 128) {
                            mf = inFid;
                        }
                        break;
                    }
                }
            }
        }
        JsonArray markers = new JsonArray();
        JsonObject m = new JsonObject();
        m.addProperty("tick", clamp(ct, 0, dur));
        m.addProperty("type", FormTimeline.MARKER_COMMIT_FORM);
        m.addProperty("formId", mf);
        markers.add(m);
        out.add("markers", markers);
        return out;
    }

    // ------------------------------------------------------------------ 数学与内部工具

    /** 某部件在动画（含基础姿态兜底）中的最大体积缩放系数 max(|sx*sy*sz|)，用于魔法部件按最大体积计算体积预算。 */
    public static double maxScaleVolumeFactor(JsonObject anim, String partId,
                                              float baseSx, float baseSy, float baseSz) {
        double baseFactor = Math.abs((double) baseSx * baseSy * baseSz);
        double best = Double.isFinite(baseFactor) ? baseFactor : 1.0;
        List<JsonObject> keys = sortedKeys(findTrack(anim, partId));
        for (JsonObject key : keys) {
            float[] sc = readFloats(key.get("scale"), 3);
            float sx = sc != null ? sc[0] : baseSx;
            float sy = sc != null ? sc[1] : baseSy;
            float sz = sc != null ? sc[2] : baseSz;
            if (!Float.isFinite(sx) || !Float.isFinite(sy) || !Float.isFinite(sz)
                    || sx <= 0f || sy <= 0f || sz <= 0f || sx > 16f || sy > 16f || sz > 16f) {
                continue;
            }
            double factor = Math.abs((double) sx * sy * sz);
            if (Double.isFinite(factor) && factor > best) {
                best = factor;
            }
        }
        return best;
    }

    public static TransformData lerpTransform(TransformData a, TransformData b, float t) {
        float[] q = slerp(new float[]{a.qx(), a.qy(), a.qz(), a.qw()},
                new float[]{b.qx(), b.qy(), b.qz(), b.qw()}, clamp01(t));
        float tc = clamp01(t);
        float sx = Math.max(0.01f, a.sx() + (b.sx() - a.sx()) * tc);
        float sy = Math.max(0.01f, a.sy() + (b.sy() - a.sy()) * tc);
        float sz = Math.max(0.01f, a.sz() + (b.sz() - a.sz()) * tc);
        return new TransformData(a.px() + (b.px() - a.px()) * tc, a.py() + (b.py() - a.py()) * tc,
                a.pz() + (b.pz() - a.pz()) * tc, q[0], q[1], q[2], q[3], sx, sy, sz);
    }

    /** 四元数 [x,y,z,w] 转欧拉角 XYZ（角度制，返回 [rxDeg, ryDeg, rzDeg]，与 JOML getEulerAnglesXYZ / rotationXYZ 配对）。 */
    public static float[] quaternionToEulerDegrees(TransformData t) {
        org.joml.Vector3f e = new org.joml.Quaternionf(t.qx(), t.qy(), t.qz(), t.qw()).normalize()
                .getEulerAnglesXYZ(new org.joml.Vector3f());
        return new float[]{(float) Math.toDegrees(e.x), (float) Math.toDegrees(e.y), (float) Math.toDegrees(e.z)};
    }

    /** 欧拉角 XYZ（角度制，q = qx*qy*qz）转单位四元数变换，与 quaternionToEulerDegrees 严格互逆。 */
    public static TransformData fromEulerDegrees(float px, float py, float pz, float rxDeg, float ryDeg, float rzDeg,
                                                 float sx, float sy, float sz) {
        org.joml.Quaternionf q = new org.joml.Quaternionf().rotationXYZ(
                (float) Math.toRadians(rxDeg), (float) Math.toRadians(ryDeg), (float) Math.toRadians(rzDeg));
        q.normalize();
        return new TransformData(px, py, pz, q.x, q.y, q.z, q.w,
                Math.max(0.01f, sx), Math.max(0.01f, sy), Math.max(0.01f, sz));
    }

    private static TransformData normalizeQuatTransform(TransformData t) {
        float[] q = new float[]{t.qx(), t.qy(), t.qz(), t.qw()};
        float l = (float) Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        if (l < 1e-6f) {
            return new TransformData(t.px(), t.py(), t.pz(), 0f, 0f, 0f, 1f, t.sx(), t.sy(), t.sz());
        }
        return new TransformData(t.px(), t.py(), t.pz(), q[0] / l, q[1] / l, q[2] / l, q[3] / l, t.sx(), t.sy(), t.sz());
    }

    private static float[] slerp(float[] a, float[] b, float t) {
        float bx = b[0], by = b[1], bz = b[2], bw = b[3];
        float dot = a[0] * bx + a[1] * by + a[2] * bz + a[3] * bw;
        if (dot < 0f) {
            dot = -dot;
            bx = -bx; by = -by; bz = -bz; bw = -bw;
        }
        float[] out = new float[4];
        if (dot > 0.9995f) {
            out[0] = a[0] + (bx - a[0]) * t;
            out[1] = a[1] + (by - a[1]) * t;
            out[2] = a[2] + (bz - a[2]) * t;
            out[3] = a[3] + (bw - a[3]) * t;
        } else {
            double theta0 = Math.acos(Math.min(1.0, dot));
            double sin0 = Math.sin(theta0);
            double s0 = Math.sin((1 - t) * theta0) / sin0;
            double s1 = Math.sin(t * theta0) / sin0;
            out[0] = (float) (a[0] * s0 + bx * s1);
            out[1] = (float) (a[1] * s0 + by * s1);
            out[2] = (float) (a[2] * s0 + bz * s1);
            out[3] = (float) (a[3] * s0 + bw * s1);
        }
        float l = (float) Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2] + out[3] * out[3]);
        if (l < 1e-6f) {
            return new float[]{0f, 0f, 0f, 1f};
        }
        out[0] /= l; out[1] /= l; out[2] /= l; out[3] /= l;
        return out;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : Math.min(1f, v);
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static void setCommitTickInPlace(JsonObject anim, int tick, String defaultFormId) {
        JsonArray markers = ensureArray(anim, "markers");
        JsonObject found = null;
        for (int i = 0; i < markers.size(); i++) {
            if (markers.get(i).isJsonObject()
                    && FormTimeline.MARKER_COMMIT_FORM.equals(str(markers.get(i).getAsJsonObject(), "type", ""))) {
                found = markers.get(i).getAsJsonObject();
                break;
            }
        }
        if (found == null) {
            found = new JsonObject();
            found.addProperty("type", FormTimeline.MARKER_COMMIT_FORM);
            found.addProperty("formId", defaultFormId == null ? "glory_forge:form" : defaultFormId);
            markers.add(found);
        }
        found.addProperty("tick", tick);
    }

    private static List<JsonObject> sortedKeys(JsonObject track) {
        List<JsonObject> keys = new ArrayList<>();
        if (track != null && track.get("keys") != null && track.get("keys").isJsonArray()) {
            for (JsonElement e : track.getAsJsonArray("keys")) {
                if (e.isJsonObject()) {
                    keys.add(e.getAsJsonObject());
                }
            }
        }
        keys.sort(Comparator.comparingInt(k -> (int) keyTick(k)));
        return keys;
    }

    private static float keyTick(JsonObject k) {
        if (k.get("tick") != null && k.get("tick").isJsonPrimitive()) {
            try {
                return k.get("tick").getAsFloat();
            } catch (NumberFormatException ignored) {
            }
        }
        return 0f;
    }

    public static JsonObject keyObject(int tick, TransformData tf) {
        JsonObject k = new JsonObject();
        k.addProperty("tick", tick);
        JsonArray pos = new JsonArray();
        pos.add(tf.px()); pos.add(tf.py()); pos.add(tf.pz());
        k.add("pos", pos);
        JsonArray rot = new JsonArray();
        rot.add(tf.qx()); rot.add(tf.qy()); rot.add(tf.qz()); rot.add(tf.qw());
        k.add("rot", rot);
        JsonArray scale = new JsonArray();
        scale.add(tf.sx()); scale.add(tf.sy()); scale.add(tf.sz());
        k.add("scale", scale);
        return k;
    }

    public static TransformData transformOf(JsonObject key, TransformData fallback) {
        float px = fallback.px(), py = fallback.py(), pz = fallback.pz();
        float qx = fallback.qx(), qy = fallback.qy(), qz = fallback.qz(), qw = fallback.qw();
        float sx = fallback.sx(), sy = fallback.sy(), sz = fallback.sz();
        float[] pos = readFloats(key.get("pos"), 3);
        if (pos != null) {
            px = pos[0]; py = pos[1]; pz = pos[2];
        }
        float[] rot = readFloats(key.get("rot"), 4);
        if (rot != null) {
            qx = rot[0]; qy = rot[1]; qz = rot[2]; qw = rot[3];
        }
        float[] sc = readFloats(key.get("scale"), 3);
        if (sc != null) {
            sx = sc[0]; sy = sc[1]; sz = sc[2];
        }
        return normalizeQuatTransform(new TransformData(px, py, pz, qx, qy, qz, qw, sx, sy, sz));
    }

    private static float[] readFloats(JsonElement el, int len) {
        if (el == null || !el.isJsonArray()) {
            return null;
        }
        JsonArray a = el.getAsJsonArray();
        if (a.size() != len) {
            return null;
        }
        float[] out = new float[len];
        for (int i = 0; i < len; i++) {
            try {
                out[i] = a.get(i).getAsFloat();
            } catch (RuntimeException ex) {
                return null;
            }
            if (!Float.isFinite(out[i])) {
                return null;
            }
        }
        return out;
    }

    private static JsonArray ensureArray(JsonObject o, String key) {
        if (o.get(key) != null && o.get(key).isJsonArray()) {
            return o.getAsJsonArray(key);
        }
        JsonArray a = new JsonArray();
        o.add(key, a);
        return a;
    }

    private static String str(JsonObject o, String key, String fallback) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : fallback;
    }
}
