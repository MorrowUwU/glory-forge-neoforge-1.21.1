package com.morrow.glorymod.workbench;

import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.blueprint.*;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.registry.ModItems;
import java.nio.charset.StandardCharsets;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** 纸本只携带设计副本。没有消耗、赠送或缓存任何制作材料。 */
public final class PaperPlans {
    private static final String KEY = "GloryPlan";
    public static final int LIMIT = 900_000;

    private PaperPlans() {
    }

    /** 把蓝图序列化为纸本物品（含手锚点/握姿）；超过体积上限或校验失败返回 null。 */
    public static ItemStack createPlanItem(Blueprint bp, String handAnchor, TransformData handPose) {
        if (bp == null) {
            return null;
        }
        byte[] data = encode(bp);
        if (data == null || data.length > LIMIT || decode(data) == null) {
            return null;
        }
        ItemStack out = new ItemStack(ModItems.WEAPON_BLUEPRINT.get());
        CompoundTag tag = new CompoundTag();
        tag.putByteArray(KEY, data);
        if (handAnchor != null && !handAnchor.isEmpty()) {
            tag.putString("HandAnchor", handAnchor);
        }
        TransformData safePose = handPose == null ? TransformData.IDENTITY : handPose;
        TransformData.CODEC.encodeStart(NbtOps.INSTANCE, safePose).result()
                .ifPresent(pose -> tag.put("HandPose", pose));
        out.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        out.set(DataComponents.CUSTOM_NAME,
                Component.translatable("bench.glory_forge.named", bp.manifest().name()));
        return out;
    }

    /** 编码蓝图 JSON 字节（UTF-8）；失败返回 null。 */
    public static byte[] encode(Blueprint bp) {
        try {
            return BlueprintIO.toJsonString(bp).getBytes(StandardCharsets.UTF_8);
        } catch (BlueprintException e) {
            return null;
        }
    }

    /** 解码并校验纸本携带的蓝图 JSON（含部件数/武器类型/魔法预算修正）。 */
    public static Blueprint decodePlan(byte[] raw) {
        return decode(raw);
    }

    static void print(ServerPlayer player, WeaponWorkbenchBlockEntity be, ItemStack paper) {
        if (!BlueprintService.canEdit(be)) { fail(player, be, "busy"); return; }
        var session = be.session();
        Blueprint draft = session.blueprint().orElse(null);
        if (draft == null && session.parts().isEmpty()) {
            var sword = ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "sword");
            if (GloryData.weaponType(sword) == null) { fail(player, be, "invalid"); return; }
            draft = BlueprintEdits.createStarter(ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "starter_sword"),
                    Component.translatable("bench.glory_forge.starter").getString(), sword);
            draft = BlueprintEdits.withAuthor(draft, player.getGameProfile().getName()).orElse(draft);
        }
        if (draft == null || draft.parts().isEmpty()) { fail(player, be, "empty"); return; }
        byte[] data = encode(draft);
        if (data == null) { fail(player, be, "invalid"); return; }
        if (data.length > LIMIT) { fail(player, be, "large"); return; }
        ItemStack out = createPlanItem(draft, session.handAnchorPartId(), session.handPoseOffset());
        if (out == null) { fail(player, be, "invalid"); return; }
        if (session.blueprint().isEmpty()) be.setSession(session.withBlueprint(draft, BlueprintEdits.freshPartStatesForImport(draft)));
        if (!player.isCreative()) paper.shrink(1);
        if (!player.getInventory().add(out)) player.drop(out, false);
        BenchEffects.signal(be, BenchEffects.DONE);
        player.displayClientMessage(Component.translatable("bench.glory_forge.printed"), true);
    }

    static void load(ServerPlayer player, WeaponWorkbenchBlockEntity be, ItemStack plan) {
        if (!BlueprintService.canEdit(be)) { fail(player, be, "busy"); return; }
        CompoundTag tag = plan.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        Blueprint bp = decode(tag.getByteArray(KEY));
        if (bp == null) { fail(player, be, "invalid"); return; }
        var parts = BlueprintEdits.freshPartStatesForImport(bp);
        TransformData pose = tag.contains("HandPose")
                ? TransformData.CODEC.parse(NbtOps.INSTANCE, tag.get("HandPose")).result()
                    .filter(TransformData::isValid).orElse(TransformData.IDENTITY)
                : TransformData.IDENTITY;
        var next = be.session().withBlueprint(bp, parts).withHandAnchor(WorkbenchSession.defaultHandAnchorId(parts))
                .withHandPoseOffset(pose);
        if (!tag.getString("HandAnchor").isEmpty()) next = next.withHandAnchor(tag.getString("HandAnchor"));
        be.setSession(next);
        BenchEffects.signal(be, BenchEffects.WORK);
        player.displayClientMessage(Component.translatable("bench.glory_forge.loaded", bp.manifest().name()), true);
    }

    private static Blueprint decode(byte[] raw) {
        if (raw.length == 0 || raw.length > LIMIT) return null;
        return BlueprintIO.fromJsonString(new String(raw, StandardCharsets.UTF_8))
                .filter(b -> !b.parts().isEmpty() && b.parts().size() <= BlueprintEdits.MAX_PARTS)
                .filter(b -> GloryData.weaponType(b.manifest().primaryWeaponType()) != null)
                .map(BlueprintEdits::syncMagicBudgets).orElse(null);
    }

    private static void fail(ServerPlayer player, WeaponWorkbenchBlockEntity be, String reason) {
        BenchEffects.signal(be, BenchEffects.FAIL);
        player.displayClientMessage(Component.translatable("bench.glory_forge." + reason), true);
    }
}
