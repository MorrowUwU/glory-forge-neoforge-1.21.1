package com.morrow.glorymod.net;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.net.payload.C2SFillPartPayload;
import com.morrow.glorymod.net.payload.C2SMazeSubmitPayload;
import com.morrow.glorymod.net.payload.C2SRequestAssemblyPayload;
import com.morrow.glorymod.net.payload.C2SRequestFormSwitchPayload;
import com.morrow.glorymod.net.payload.C2SRequestPolishStartPayload;
import com.morrow.glorymod.net.payload.C2SRequestReplacePayload;
import com.morrow.glorymod.net.payload.C2SSubmitPolishPayload;
import com.morrow.glorymod.net.payload.C2SUpdatePartTransformPayload;
import com.morrow.glorymod.net.payload.S2CMazeResultPayload;
import com.morrow.glorymod.net.payload.S2CMazeStartPayload;
import com.morrow.glorymod.net.payload.S2CNoticePayload;
import com.morrow.glorymod.net.payload.S2CPolishResultPayload;
import com.morrow.glorymod.net.payload.S2CPolishStartPayload;
import com.morrow.glorymod.net.payload.S2CReplaceResultPayload;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** 网络包注册。 */
@EventBusSubscriber(modid = GloryForge.MODID)
public final class GloryNetwork {

    public static final String PROTOCOL_VERSION = "1";

    private GloryNetwork() {
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION);

        registrar.playBidirectional(com.morrow.glorymod.craft.CraftPacket.TYPE,com.morrow.glorymod.craft.CraftPacket.CODEC,com.morrow.glorymod.craft.CraftPacket::handle);
        // C2S
        registrar.playToServer(C2SUpdatePartTransformPayload.TYPE, C2SUpdatePartTransformPayload.STREAM_CODEC, C2SUpdatePartTransformPayload::handle);
        registrar.playToServer(C2SFillPartPayload.TYPE, C2SFillPartPayload.STREAM_CODEC, C2SFillPartPayload::handle);
        registrar.playToServer(C2SRequestReplacePayload.TYPE, C2SRequestReplacePayload.STREAM_CODEC, C2SRequestReplacePayload::handle);
        registrar.playToServer(C2SRequestFormSwitchPayload.TYPE, C2SRequestFormSwitchPayload.STREAM_CODEC, C2SRequestFormSwitchPayload::handle);
        registrar.playToServer(com.morrow.glorymod.net.payload.C2SRequestSheathPayload.TYPE,
                com.morrow.glorymod.net.payload.C2SRequestSheathPayload.STREAM_CODEC,
                com.morrow.glorymod.net.payload.C2SRequestSheathPayload::handle);
        registrar.playToServer(C2SRequestAssemblyPayload.TYPE, C2SRequestAssemblyPayload.STREAM_CODEC, C2SRequestAssemblyPayload::handle);
        registrar.playToServer(C2SMazeSubmitPayload.TYPE, C2SMazeSubmitPayload.STREAM_CODEC, C2SMazeSubmitPayload::handle);
        registrar.playToServer(com.morrow.glorymod.net.payload.C2SCancelChallengePayload.TYPE,
                com.morrow.glorymod.net.payload.C2SCancelChallengePayload.STREAM_CODEC,
                com.morrow.glorymod.net.payload.C2SCancelChallengePayload::handle);
        // 打磨只通过 craft 的逐步校验入口结算。
        registrar.playToServer(com.morrow.glorymod.net.payload.C2SImportBlueprintPayload.TYPE,
                com.morrow.glorymod.net.payload.C2SImportBlueprintPayload.STREAM_CODEC,
                com.morrow.glorymod.net.payload.C2SImportBlueprintPayload::handle);
        registrar.playToServer(com.morrow.glorymod.net.payload.C2SBlueprintOpPayload.TYPE,
                com.morrow.glorymod.net.payload.C2SBlueprintOpPayload.STREAM_CODEC,
                com.morrow.glorymod.net.payload.C2SBlueprintOpPayload::handle);
        registrar.playToServer(com.morrow.glorymod.net.payload.C2SRefineWeaponPayload.TYPE,
                com.morrow.glorymod.net.payload.C2SRefineWeaponPayload.STREAM_CODEC,
                com.morrow.glorymod.net.payload.C2SRefineWeaponPayload::handle);

        // S2C
        registrar.playToClient(S2CMazeStartPayload.TYPE, S2CMazeStartPayload.STREAM_CODEC, S2CMazeStartPayload::handle);
        registrar.playToClient(S2CMazeResultPayload.TYPE, S2CMazeResultPayload.STREAM_CODEC, S2CMazeResultPayload::handle);
        registrar.playToClient(S2CPolishStartPayload.TYPE, S2CPolishStartPayload.STREAM_CODEC, S2CPolishStartPayload::handle);
        registrar.playToClient(S2CPolishResultPayload.TYPE, S2CPolishResultPayload.STREAM_CODEC, S2CPolishResultPayload::handle);
        registrar.playToClient(S2CReplaceResultPayload.TYPE, S2CReplaceResultPayload.STREAM_CODEC, S2CReplaceResultPayload::handle);
        registrar.playToClient(S2CNoticePayload.TYPE, S2CNoticePayload.STREAM_CODEC, S2CNoticePayload::handle);
        registrar.playToClient(com.morrow.glorymod.net.payload.S2CPlayDbeAnimPayload.TYPE,
                com.morrow.glorymod.net.payload.S2CPlayDbeAnimPayload.STREAM_CODEC,
                com.morrow.glorymod.net.payload.S2CPlayDbeAnimPayload::handle);
    }
}
