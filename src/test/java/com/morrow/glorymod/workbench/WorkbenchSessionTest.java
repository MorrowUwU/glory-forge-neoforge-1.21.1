package com.morrow.glorymod.workbench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartLink;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.polish.PolishState;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class WorkbenchSessionTest {

    private static final TransformData MOVED = new TransformData(0.5f, 0.25f, -0.5f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
    private static final ResourceLocation IRON = ResourceLocation.fromNamespaceAndPath("glory_forge", "iron");
    private static final ResourceLocation BLADE_TPL = ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_blade");

    @Test
    void demoPartIsCreatedOnce() {
        WorkbenchSession s = WorkbenchSession.EMPTY.withDemoPart();
        assertEquals(1, s.parts().size());
        PartState part = s.parts().get(0);
        assertEquals(WorkbenchSession.DEMO_PART_ID, part.partId());
        assertEquals("blade", part.slot());
        assertEquals(1000, part.budgetMb());
        assertEquals(TransformData.IDENTITY, part.transform());
        assertEquals(List.of("blade"), s.requiredSlots());
        assertEquals(WorkbenchSession.DEFAULT_WEAPON_TYPE, s.weaponType());
        assertEquals(WorkbenchSession.Phase.EDITING, s.phase());
        assertEquals(1, s.revision());

        // 已有部件时不再重复添加
        assertEquals(s, s.withDemoPart());
    }

    @Test
    void withPartTransformUpdatesOnlyTargetPart() {
        WorkbenchSession s = WorkbenchSession.EMPTY.withDemoPart();
        Optional<WorkbenchSession> next = s.withPartTransform(WorkbenchSession.DEMO_PART_ID, MOVED);
        assertTrue(next.isPresent());
        assertEquals(2, next.get().revision());
        assertEquals(MOVED, next.get().part(WorkbenchSession.DEMO_PART_ID).transform());
        // 原会话不可变
        assertEquals(TransformData.IDENTITY, s.part(WorkbenchSession.DEMO_PART_ID).transform());
    }

    @Test
    void withPartTransformUnknownPartIsEmpty() {
        WorkbenchSession s = WorkbenchSession.EMPTY.withDemoPart();
        assertTrue(s.withPartTransform("nope", MOVED).isEmpty());
    }

    @Test
    void partFillAddsMergesAndValidatesBudget() {
        WorkbenchSession s = WorkbenchSession.EMPTY.withDemoPart();

        // 6 个锭 → 864mb
        WorkbenchSession ingots = s.withPartFill("blade", IRON, 864, null, "ingot").orElseThrow();
        assertEquals(864, ingots.part("blade").filledMb());
        assertEquals(136, ingots.part("blade").remainingMb());
        assertEquals(1, ingots.part("blade").fills().size());
        assertEquals("ingot", ingots.part("blade").fills().get(0).form());
        assertEquals(2, ingots.revision());
        // 原会话不变
        assertEquals(0, s.part("blade").filledMb());

        // 同材料同形态同 group(都 null) 合并体积
        WorkbenchSession merged = ingots.withPartFill("blade", IRON, 136, null, "ingot").orElseThrow();
        assertEquals(1000, merged.part("blade").filledMb());
        assertEquals(1, merged.part("blade").fills().size());
        assertEquals(1000, merged.part("blade").fills().get(0).volumeMb());

        // 不同形态不合并（即使体积可能相同也保留成两条）
        WorkbenchSession blockThen = s.withPartFill("blade", IRON, 500, null, "block").orElseThrow();
        WorkbenchSession mixed = blockThen.withPartFill("blade", IRON, 500, null, "ingot").orElseThrow();
        assertEquals(2, mixed.part("blade").fills().size());
        assertEquals(1000, mixed.part("blade").filledMb());

        // 非法输入
        assertTrue(s.withPartFill("blade", IRON, 1001, null, "block").isEmpty());
        assertTrue(s.withPartFill("blade", IRON, 0, null, "ingot").isEmpty());
        assertTrue(s.withPartFill("blade", IRON, -5, null, "ingot").isEmpty());
        assertTrue(s.withPartFill("nope", IRON, 100, null, "ingot").isEmpty());
        assertTrue(s.withPartFill(null, IRON, 100, null, "ingot").isEmpty());
        assertTrue(s.withPartFill("blade", null, 100, null, "ingot").isEmpty());
    }

    @Test
    void clearedFillsClearsFillsAndResetsPhase() {
        WorkbenchSession s = WorkbenchSession.EMPTY.withDemoPart()
                .withPartFill("blade", IRON, 1000, null, "block").orElseThrow()
                .withPhase(WorkbenchSession.Phase.MAZE);
        WorkbenchSession cleared = s.withClearedFills();
        assertTrue(cleared.part("blade").fills().isEmpty());
        assertEquals(0, cleared.part("blade").filledMb());
        assertEquals(WorkbenchSession.Phase.EDITING, cleared.phase());
        assertTrue(s.part("blade").fills().size() == 1);
    }

    @Test
    void sessionCodecRoundTripsWithAllFields() {
        PartState part = new PartState(
                "blade", "blade", BLADE_TPL, "cube", 800,
                List.of(new MaterialFill(IRON, 576, "body", "ingot")),
                List.of(new PartLink("base", "grip", "top")),
                MOVED, false);
        WorkbenchSession original = new WorkbenchSession(
                Optional.of(ResourceLocation.fromNamespaceAndPath("glory_forge", "iron_longsword")),
                WorkbenchSession.DEFAULT_WEAPON_TYPE,
                List.of("blade", "grip"),
                List.of(part),
                WorkbenchSession.Phase.EDITING,
                7);

        JsonElement json = WorkbenchSession.CODEC.encodeStart(JsonOps.INSTANCE, original)
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                })
                .orElseThrow();
        WorkbenchSession decoded = WorkbenchSession.CODEC.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                })
                .orElseThrow();

        assertEquals(original, decoded);
        assertEquals("body", decoded.parts().get(0).fills().get(0).group());
        assertEquals("ingot", decoded.parts().get(0).fills().get(0).form());
        assertEquals(576, decoded.parts().get(0).fills().get(0).volumeMb());
        assertEquals("grip", decoded.parts().get(0).links().get(0).toPart());
        assertFalse(decoded.parts().get(0).allowFloating());
    }

    @Test
    void oldSessionWithRemovedMaterialStockFieldStillParses() {
        // M3 旧存档带 materialStockMb（库存字段已删除）：未知字段应被忽略，会话照常解析
        JsonElement json = JsonParser.parseString("""
                {
                  "weaponType": "glory_forge:sword",
                  "requiredSlots": ["blade"],
                  "parts": [],
                  "materialStockMb": { "glory_forge:iron": 432 },
                  "phase": "EDITING",
                  "revision": 3
                }
                """);
        WorkbenchSession decoded = WorkbenchSession.CODEC.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                })
                .orElseThrow();
        assertEquals(3, decoded.revision());
        assertEquals(WorkbenchSession.Phase.EDITING, decoded.phase());
        assertTrue(decoded.parts().isEmpty());
    }

    @Test
    void withPartPolishWritesRecordAndBumpsRevision() {
        WorkbenchSession s = WorkbenchSession.EMPTY.withDemoPart();
        PolishState rec = new PolishState(0.12f, 0.06f, 0.03f, 0.04f, 2, 4, 4, true);
        Optional<WorkbenchSession> next = s.withPartPolish(WorkbenchSession.DEMO_PART_ID, rec);
        assertTrue(next.isPresent());
        assertEquals(rec, next.get().part(WorkbenchSession.DEMO_PART_ID).polish());
        assertTrue(next.get().part(WorkbenchSession.DEMO_PART_ID).polished());
        assertEquals(2, next.get().revision());
        // 原会话不变（不可变）
        assertFalse(s.part(WorkbenchSession.DEMO_PART_ID).polished());
        // 未知部件 / 空记录
        assertTrue(s.withPartPolish("nope", rec).isEmpty());
        assertTrue(s.withPartPolish(WorkbenchSession.DEMO_PART_ID, null).isEmpty());

        // transform / fills 更新都必须保留打磨结果
        WorkbenchSession moved = next.get().withPartTransform(WorkbenchSession.DEMO_PART_ID, MOVED).orElseThrow();
        assertEquals(rec, moved.part(WorkbenchSession.DEMO_PART_ID).polish());
        WorkbenchSession filled = moved.withPartFill(WorkbenchSession.DEMO_PART_ID, IRON, 864, null, "ingot").orElseThrow();
        assertEquals(rec, filled.part(WorkbenchSession.DEMO_PART_ID).polish());
        WorkbenchSession cleared = filled.withClearedFills();
        assertEquals(rec, cleared.part(WorkbenchSession.DEMO_PART_ID).polish());
    }

    @Test
    void polishRecordCodecRoundTripsAndOldDataDefaultsToUnpolished() {
        PartState polished = new PartState("blade", "blade", BLADE_TPL, "cube", 1000,
                List.of(new MaterialFill(IRON, 1000, null, "block")), List.of(), MOVED, false)
                .withPolish(new PolishState(0.12f, 0.08f, 0.04f, 0.02f, 3, 2, 5, false));
        JsonElement json = PartState.CODEC.encodeStart(JsonOps.INSTANCE, polished)
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                })
                .orElseThrow();
        PartState decoded = PartState.CODEC.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                })
                .orElseThrow();
        assertEquals(polished, decoded);
        assertEquals(0.12f, decoded.polish().edge(), 1e-6f);
        assertEquals(0.08f, decoded.polish().dense(), 1e-6f);
        assertEquals(0.04f, decoded.polish().swift(), 1e-6f);
        assertEquals(0.02f, decoded.polish().lightness(), 1e-6f);
        assertEquals(3, decoded.polish().sessions());
        assertEquals(2, decoded.polish().cleared());
        assertEquals(5, decoded.polish().total());
        assertFalse(decoded.polished());

        // 旧数据（无 polish 字段）解析为未打磨，且编码时省略 polish
        PartState plain = new PartState("blade", "blade", BLADE_TPL, "cube", 1000,
                List.of(), List.of(), TransformData.IDENTITY, false);
        JsonElement plainJson = PartState.CODEC.encodeStart(JsonOps.INSTANCE, plain)
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                })
                .orElseThrow();
        assertFalse(plainJson.getAsJsonObject().has("polish"));
        PartState plainDecoded = PartState.CODEC.parse(JsonOps.INSTANCE, plainJson)
                .resultOrPartial(msg -> {
                    throw new AssertionError(msg);
                })
                .orElseThrow();
        assertEquals(plain, plainDecoded);
        assertFalse(plainDecoded.polished());
    }
}
