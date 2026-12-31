package com.morrow.glorymod.net.payload;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.form.FormService;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S：请求切换手持银武到下一个形态（M6；默认按键 V）。
 * 服务端校验手持物品/形态表/动画锁/端点浮空 → 在 commit_form tick 应用属性与 ItemAbility 整包替换。
 */
public record C2SRequestFormSwitchPayload() implements CustomPacketPayload {

    public static final C2SRequestFormSwitchPayload INSTANCE = new C2SRequestFormSwitchPayload();

    public static final Type<C2SRequestFormSwitchPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "request_form_switch"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SRequestFormSwitchPayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SRequestFormSwitchPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                FormService.requestSwitch(player);
            }
        });
    }
}
