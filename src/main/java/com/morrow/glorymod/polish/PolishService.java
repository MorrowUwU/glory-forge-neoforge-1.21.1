package com.morrow.glorymod.polish;

import com.morrow.glorymod.net.payload.S2CNoticePayload;
import com.morrow.glorymod.net.payload.S2CPolishResultPayload;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 旧版独立打磨九宫格入口（docs/54-A 起废弃）：打磨已并入 CraftServer 的 `polish` 流程
 * （无次数限制、每次选方向累积加成、消除部件瑕疵）。保留旧网络包仅为兼容旧客户端，不再写入任何状态。
 */
public final class PolishService {

    /** 旧版单次打磨挑战有效期（保留常量供旧载荷/测试引用）。 */
    public static final long ATTEMPT_TIMEOUT_TICKS = 20L * 60L;

    private PolishService() {
    }

    private static void reject(ServerPlayer player, WeaponWorkbenchBlockEntity be) {
        if (be != null) {
            be.setPendingPolish(null);
        }
        PacketDistributor.sendToPlayer(player, new S2CPolishResultPayload(false, 0f, PolishRecord.TIER_NONE));
        PacketDistributor.sendToPlayer(player, new S2CNoticePayload("glory_forge.msg.polish_failed", "", true));
    }

    public static void requestStart(ServerPlayer player, WeaponWorkbenchBlockEntity be, String partId) {
        reject(player, be);
    }

    public static void submit(ServerPlayer player, WeaponWorkbenchBlockEntity be,
                              int attemptId, byte[] order, int clientElapsedMs) {
        reject(player, be);
    }
}
