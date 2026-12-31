package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.assembly.AssemblyService;
import com.morrow.glorymod.net.NetGuards;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S：按形态与材质组填充部件材料。服务端按部件剩余预算与 form（"block" / "ingot"）计算单位数量，写入材料计划 fills（不扣背包；组装成武器时才一次性扣料）。
 *
 * <p>M8：新增 {@code group}（网格材质组名；空串表示未指定）与 {@code units}：
 * <ul>
 *   <li>{@code units == 0}：尽量填满剩余预算（M3 旧行为）；</li>
 *   <li>{@code units > 0}（1..64）：最多填充 units 个单位，便于给同部件不同材质组分次填不同材料。</li>
 * </ul>
 */
public record C2SFillPartPayload(String partId, ResourceLocation materialId, String form, String group, int units)
        implements CustomPacketPayload {

    /** 兼容旧调用：未指定组、尽量填满剩余预算。 */
    public C2SFillPartPayload(String partId, ResourceLocation materialId, String form) {
        this(partId, materialId, form, "", 0);
    }

    /** 指定材质组：默认每次点击填充 1 个单位（1 锭或 1 块），避免第一组吃光全部预算。 */
    public C2SFillPartPayload(String partId, ResourceLocation materialId, String form, String group) {
        this(partId, materialId, form, group, 1);
    }

    public C2SFillPartPayload {
        group = group == null ? "" : group.trim();
        units = Math.max(0, Math.min(64, units));
    }

    public static final Type<C2SFillPartPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "fill_part"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SFillPartPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, C2SFillPartPayload::partId,
            ResourceLocation.STREAM_CODEC, C2SFillPartPayload::materialId,
            ByteBufCodecs.STRING_UTF8, C2SFillPartPayload::form,
            ByteBufCodecs.stringUtf8(64), C2SFillPartPayload::group,
            ByteBufCodecs.INT, C2SFillPartPayload::units,
            C2SFillPartPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SFillPartPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            WeaponWorkbenchBlockEntity be = NetGuards.workbench(player);
            if (be != null) {
                AssemblyService.fillPart(player, be, payload.partId(), payload.materialId(),
                        payload.form(), payload.group(), payload.units());
            }
        });
    }
}
