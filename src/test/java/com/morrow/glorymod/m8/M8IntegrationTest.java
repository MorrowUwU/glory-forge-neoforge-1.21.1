package com.morrow.glorymod.m8;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.blueprint.BlueprintIO;
import com.morrow.glorymod.client.render.PartMaterialResolver;
import com.morrow.glorymod.client.render.PartMaterialResolver.PartLook;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.geometry.MeshJson;
import com.morrow.glorymod.geometry.MeshOps;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.net.payload.C2SBlueprintOpPayload;
import com.morrow.glorymod.net.payload.C2SFillPartPayload;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartLink;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.PartTreeHash;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.weapon.AssemblyProgress;
import com.morrow.glorymod.weapon.WeaponMeshes;
import com.morrow.glorymod.workbench.WorkbenchSession;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * M8 收尾集成测试：覆盖 Task #4/#5 新增的非 UI 纯逻辑（组装哈希、按组填充、材质组外观解析、
 * 新 C2S 包编解码、UV/面组编辑后的蓝图导入导出保留）。
 */
class M8IntegrationTest {

    private static final ResourceLocation BP_ID = ResourceLocation.parse("glory_forge:m8_test");
    private static final ResourceLocation SWORD = ResourceLocation.parse("glory_forge:sword");
    private static final ResourceLocation IRON = ResourceLocation.parse("glory_forge:iron");
    private static final ResourceLocation GOLD = ResourceLocation.parse("glory_forge:gold");
    private static final ResourceLocation TPL = ResourceLocation.parse("glory_forge:standard_blade");

    @BeforeEach
    void setup() {
        GloryData.setPartTemplates(Map.of(
                TPL, new PartTemplateDef("Blade", "blade", false,
                        List.of(1000, 800), List.of(0.16f, 0.9f, 0.06f), List.of("base", "tip"))));
        GloryData.setWeaponTypes(Map.of(
                SWORD, new WeaponTypeDef("Sword", List.of("blade"), Map.of(), List.of(), null, false, 1f)));
    }

    private static PartState part(String id, float px, String group) {
        TransformData t = new TransformData(px, 0.25f, -0.5f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
        return new PartState(id, "blade", TPL, "meshes/" + id + ".json", 1000,
                List.of(new MaterialFill(IRON, 500, group, "ingot")),
                List.of(new PartLink("base", "grip", "top")), t, false);
    }

    // ------------------------------------------------------------------ partTreeHash 与 AssemblyProgress

    @Test
    void assemblyProgressComputesAndCodecRoundTripsPartTreeHash() {
        List<PartState> parts = List.of(part("blade", 0f, "body"), part("grip", 0.5f, null));
        AssemblyProgress p = new AssemblyProgress(Optional.of(BP_ID), SWORD, parts, 3);
        long expected = PartTreeHash.of(parts);
        assertNotEquals(0L, expected);
        assertEquals(expected, p.partTreeHash());

        JsonElement json = AssemblyProgress.CODEC.encodeStart(JsonOps.INSTANCE, p)
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                }).orElseThrow();
        AssemblyProgress decoded = AssemblyProgress.CODEC.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                }).orElseThrow();
        assertEquals(p, decoded);

        // 旧数据没有 partTreeHash 字段：反序列化默认 0L 后由紧凑构造器自动补算
        JsonObject legacyObj = json.getAsJsonObject();
        legacyObj.remove("partTreeHash");
        AssemblyProgress legacy = AssemblyProgress.CODEC.parse(JsonOps.INSTANCE, legacyObj)
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                }).orElseThrow();
        assertEquals(expected, legacy.partTreeHash());

        // 无部件空会话保持 0
        assertEquals(0L, new AssemblyProgress(Optional.empty(), SWORD, List.of(), 0, 0L).partTreeHash());
    }

    @Test
    void partTreeHashIsOrderIndependentAndTracksStructureAndGroup() {
        PartState a = part("a", 0f, "body");
        PartState b = part("b", 0.5f, "edge");
        long base = PartTreeHash.of(List.of(a, b));
        assertEquals(base, PartTreeHash.of(List.of(b, a)), "排序后哈希应与列表顺序无关");

        // 位置微小抖动（<0.0005）被量化吸收
        PartState jitter = a.withTransform(new TransformData(0.0002f, 0.25f, -0.5f, 0f, 0f, 0f, 1f, 1f, 1f, 1f));
        assertEquals(base, PartTreeHash.of(List.of(jitter, b)));

        // 结构变换改变哈希
        assertNotEquals(base, PartTreeHash.of(List.of(a.withTransform(TransformData.IDENTITY), b)));

        // 材质组归属改变哈希（材质贴图绑定属于外观来源的一部分）
        PartState regrouped = a.withFills(List.of(new MaterialFill(IRON, 500, "edge", "ingot")));
        assertNotEquals(base, PartTreeHash.of(List.of(regrouped, b)));
    }

    // ------------------------------------------------------------------ 按组填充

    @Test
    void withPartFillSeparatesDifferentGroupsAndMergesSameGroup() {
        WorkbenchSession s = WorkbenchSession.EMPTY.withDemoPart();
        WorkbenchSession filled = s.withPartFill("blade", IRON, 300, "body", "ingot").orElseThrow()
                .withPartFill("blade", IRON, 200, "edge", "ingot").orElseThrow();
        assertEquals(2, filled.part("blade").fills().size(), "不同 group 的同种材料不能合并");
        assertEquals(500, filled.part("blade").filledMb());

        WorkbenchSession merged = filled.withPartFill("blade", IRON, 100, "body", "ingot").orElseThrow();
        assertEquals(2, merged.part("blade").fills().size());
        assertEquals(600, merged.part("blade").filledMb());
        assertEquals(1000, s.part("blade").remainingMb());
        assertEquals(0, s.part("blade").filledMb());
    }

    // ------------------------------------------------------------------ 材质外观解析（编辑器/成品共用）

    @Test
    void materialResolverPrefersMatchingGroupOverLargestFillAndAppliesTint() {
        Map<String, PartMeshData.MeshGroup> groups = new LinkedHashMap<>();
        groups.put("body", new PartMeshData.MeshGroup(List.of(1f, 1f, 1f, 1f), "solid"));
        groups.put("edge", new PartMeshData.MeshGroup(List.of(1f, 1f, 1f, 1f), "solid"));
        groups.put("tip", new PartMeshData.MeshGroup(List.of(1f, 1f, 1f, 1f), "translucent"));

        PartMeshData mesh = new PartMeshData(
                List.of(new float[]{0, 0, 0}, new float[]{1, 0, 0}, new float[]{0, 1, 0}, new float[]{1, 1, 1}),
                List.of(
                        new PartMeshData.MeshFace(List.of(0, 1, 2), "body", 0),
                        new PartMeshData.MeshFace(List.of(1, 3, 2), "edge", 1),
                        new PartMeshData.MeshFace(List.of(0, 2, 3), "tip", 2)),
                groups, "from_fills",
                Map.of("default", new PartMeshData.UvSet("minecraft:textures/block/iron_block.png",
                        List.of(PartMeshData.UvFace.FULL, PartMeshData.UvFace.FULL, PartMeshData.UvFace.FULL))),
                "default");

        Map<String, WeaponMeshes.MaterialLook> looks = new LinkedHashMap<>();
        float[] goldArgb = {0.5f, 1f, 0.25f, 0.75f};
        looks.put(IRON.toString(), new WeaponMeshes.MaterialLook(
                "minecraft:textures/block/iron_block.png", List.of(1f, 1f, 1f, 1f)));
        looks.put(GOLD.toString(), new WeaponMeshes.MaterialLook(
                "minecraft:textures/block/gold_block.png", List.of(0.5f, 1f, 0.25f, 0.75f)));

        // iron 体积 600 > gold 200，但 body 组显式绑定 gold，edge 组显式绑定 iron
        List<MaterialFill> fills = List.of(
                new MaterialFill(IRON, 600, "edge", "block"),
                new MaterialFill(GOLD, 200, "body", "block"));

        Map<String, PartLook> resolved = PartMaterialResolver.forItem(fills, new WeaponMeshes(Map.of(), looks, ""), mesh);
        assertEquals("minecraft:textures/block/gold_block.png", resolved.get("body").texture().toString());
        assertArrayEquals(goldArgb, resolved.get("body").argb(), 1e-5f);
        assertEquals("minecraft:textures/block/iron_block.png", resolved.get("edge").texture().toString());
        // tip 没有精确 group 匹配：回落体积最大填充（iron），同时保留 group 自身 renderLayer
        assertEquals("minecraft:textures/block/iron_block.png", resolved.get("tip").texture().toString());
        assertEquals("translucent", resolved.get("tip").renderLayer());

        // argbToChannels 为 ARGB [a,r,g,b] 逐通道相乘后输出 [r,g,b,a]
        float[] quadTint = {1f, 0.5f, 1f, 0.5f};
        assertArrayEquals(new int[]{128, 64, 96, 128}, PartMaterialResolver.argbToChannels(goldArgb, quadTint));
        // {a=NaN→1, r=3→1, g=-1→0, b=1→1} × 默认白 → [r,g,b,a] = {255, 0, 255, 255}
        assertArrayEquals(new int[]{255, 0, 255, 255},
                PartMaterialResolver.argbToChannels(new float[]{Float.NaN, 3f, -1f, 1f}, null));

        // lookFor 回退顺序：直接 group → body → 首个 → 默认铁块
        assertEquals(resolved.get("body"), PartMaterialResolver.lookFor(resolved, "body"));
        assertEquals(resolved.get("body"), PartMaterialResolver.lookFor(Map.of("body", resolved.get("body")), "missing"));
        assertEquals(PartMaterialResolver.FALLBACK_TEXTURE,
                PartMaterialResolver.lookFor(Map.of(), "missing").texture());
    }

    // ------------------------------------------------------------------ C2S 网络包编解码

    @Test
    void fillAndBlueprintOpPayloadsRoundTrip() {
        C2SFillPartPayload fill = new C2SFillPartPayload("blade", IRON, "ingot", " edge ");
        assertEquals("edge", fill.group());
        assertEquals(1, fill.units(), "指定材质组的 4 参构造器默认每次填 1 单位");
        assertEquals("", new C2SFillPartPayload("blade", IRON, "ingot").group());
        assertEquals(0, new C2SFillPartPayload("blade", IRON, "ingot").units(), "旧 3 参构造器保持尽量填满");
        assertEquals("", new C2SFillPartPayload("blade", IRON, "block", null).group());
        assertEquals(64, new C2SFillPartPayload("blade", IRON, "block", "b", 999).units());
        assertEquals(0, new C2SFillPartPayload("blade", IRON, "block", "b", -5).units());

        ByteBuf raw = Unpooled.buffer();
        RegistryFriendlyByteBuf enc = new RegistryFriendlyByteBuf(raw, RegistryAccess.EMPTY);
        C2SFillPartPayload.STREAM_CODEC.encode(enc, fill);
        RegistryFriendlyByteBuf dec = new RegistryFriendlyByteBuf(raw, RegistryAccess.EMPTY);
        assertEquals(fill, C2SFillPartPayload.STREAM_CODEC.decode(dec));
        assertEquals(0, raw.readableBytes());

        C2SBlueprintOpPayload op = new C2SBlueprintOpPayload("uv_set",
                "{\"partId\":\"blade\",\"faceIndex\":2,\"u0\":0.1,\"v0\":0.2,\"u1\":0.6,\"v1\":0.8,\"rot\":90}");
        ByteBuf raw2 = Unpooled.buffer();
        C2SBlueprintOpPayload.STREAM_CODEC.encode(new RegistryFriendlyByteBuf(raw2, RegistryAccess.EMPTY), op);
        assertEquals(op, C2SBlueprintOpPayload.STREAM_CODEC
                .decode(new RegistryFriendlyByteBuf(raw2, RegistryAccess.EMPTY)));
        assertEquals(0, raw2.readableBytes());
    }

    // ------------------------------------------------------------------ UV / 面组编辑经导出导入完整保留

    @Test
    void uvAndFaceGroupEditsSurviveBlueprintZipRoundTrip() throws Exception {
        Blueprint bp = BlueprintEdits.createStarter(BP_ID, "M8 UV", SWORD);
        String partId = bp.parts().get(0).part().id();
        PartMeshData base = BlueprintEdits.partMesh(bp, partId).orElseThrow();

        PartMeshData edited = MeshOps.moveVertex(base, 0, -0.12f, -0.4f, 0.05f).orElseThrow();
        edited = MeshOps.setFaceGroup(edited, 1, "edge").orElseThrow();
        edited = MeshOps.setUvFace(edited, 2, 0.15f, 0.25f, 0.55f, 0.75f, 270).orElseThrow();
        Blueprint withMesh = BlueprintEdits.withPartMesh(bp, partId, edited).orElseThrow();

        byte[] zip = BlueprintIO.write(withMesh);
        Blueprint imported = BlueprintIO.read(zip);
        PartMeshData readBack = BlueprintEdits.partMesh(imported, partId).orElseThrow();

        assertEquals(MeshJson.toJson(partId, edited).getAsJsonObject("mesh"),
                MeshJson.toJson(partId, readBack).getAsJsonObject("mesh"), "导出/导入后 mesh 顶点与面 JSON 不变");
        assertEquals(edited.faces().size(), readBack.faces().size());
        assertEquals("edge", readBack.faces().get(1).group());
        PartMeshData.UvFace uv = readBack.uvOf(readBack.faces().get(2));
        assertEquals(List.of(0.15f, 0.25f, 0.55f, 0.75f), uv.rect());
        assertEquals(270, uv.rot());
        assertEquals(6, base.faces().size(), "原网格未被修改");
        List<Float> expectedUv = edited.uvOf(edited.faces().get(2)).rect();
        assertEquals(expectedUv, uv.rect());
        assertTrue(readBack.groups().containsKey("body"));
    }
}
