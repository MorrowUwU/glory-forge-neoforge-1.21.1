package com.morrow.glorymod.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.network.codec.StreamCodec;

/**
 * 部件在武器空间中的变换（纯数据；与 LDLib2 的 Transform 互相转换在客户端 Scene 层做）。
 * 位置单位：格；旋转四元数 [x,y,z,w]；缩放为局部缩放。
 */
public record TransformData(
        float px, float py, float pz,
        float qx, float qy, float qz, float qw,
        float sx, float sy, float sz
) {

    public static final TransformData IDENTITY = new TransformData(0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);

    public static final Codec<TransformData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.FLOAT.optionalFieldOf("px", 0f).forGetter(TransformData::px),
            Codec.FLOAT.optionalFieldOf("py", 0f).forGetter(TransformData::py),
            Codec.FLOAT.optionalFieldOf("pz", 0f).forGetter(TransformData::pz),
            Codec.FLOAT.optionalFieldOf("qx", 0f).forGetter(TransformData::qx),
            Codec.FLOAT.optionalFieldOf("qy", 0f).forGetter(TransformData::qy),
            Codec.FLOAT.optionalFieldOf("qz", 0f).forGetter(TransformData::qz),
            Codec.FLOAT.optionalFieldOf("qw", 1f).forGetter(TransformData::qw),
            Codec.FLOAT.optionalFieldOf("sx", 1f).forGetter(TransformData::sx),
            Codec.FLOAT.optionalFieldOf("sy", 1f).forGetter(TransformData::sy),
            Codec.FLOAT.optionalFieldOf("sz", 1f).forGetter(TransformData::sz)
    ).apply(instance, TransformData::new));

    /** 网络编解码（C2S 更新部件变换 / S2C 会话同步用）。 */
    public static final StreamCodec<ByteBuf, TransformData> STREAM_CODEC = StreamCodec.of(
            (ByteBuf buf, TransformData t) -> {
                buf.writeFloat(t.px);
                buf.writeFloat(t.py);
                buf.writeFloat(t.pz);
                buf.writeFloat(t.qx);
                buf.writeFloat(t.qy);
                buf.writeFloat(t.qz);
                buf.writeFloat(t.qw);
                buf.writeFloat(t.sx);
                buf.writeFloat(t.sy);
                buf.writeFloat(t.sz);
            },
            (ByteBuf buf) -> new TransformData(
                    buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat())
    );

    /** 服务端校验：数值有限、位置有界、缩放为正且有界、四元数非零。 */
    public static boolean isValid(TransformData t) {
        if (t == null) {
            return false;
        }
        float[] f = {t.px, t.py, t.pz, t.qx, t.qy, t.qz, t.qw, t.sx, t.sy, t.sz};
        for (float v : f) {
            if (!Float.isFinite(v)) {
                return false;
            }
        }
        if (Math.abs(t.px) > 16f || Math.abs(t.py) > 16f || Math.abs(t.pz) > 16f) {
            return false;
        }
        if (t.sx <= 0f || t.sy <= 0f || t.sz <= 0f || t.sx > 16f || t.sy > 16f || t.sz > 16f) {
            return false;
        }
        float qLen = t.qx * t.qx + t.qy * t.qy + t.qz * t.qz + t.qw * t.qw;
        return qLen > 1e-6f && qLen < 1e6f;
    }
}
