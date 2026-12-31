package com.morrow.glorymod.m7;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.assembly.AssemblyRules;
import com.morrow.glorymod.assembly.MazeGenerator;
import com.morrow.glorymod.assembly.MazeReplay;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.config.data.WeaponTypeDef;
import com.morrow.glorymod.material.AttributeResolver;
import com.morrow.glorymod.part.ConnectivityValidator;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.OverlapValidator;
import com.morrow.glorymod.part.PartLink;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.PartTreeHash;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.workbench.WorkbenchSession;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * M7：性能基线（100 部件）与防复制/编辑隔离验证。
 * 输出行 "[M7 baseline] ..." 供 docs/design/08-m7-notes.md 记录实测数据。
 */
class M7HardeningPerfTest {

    private static final ResourceLocation IRON = ResourceLocation.fromNamespaceAndPath("glory_forge", "iron");
    private static final ResourceLocation SWORD = ResourceLocation.fromNamespaceAndPath("glory_forge", "sword");
    private static final ResourceLocation TEMPLATE = ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_blade");
    private static final int N = 100;

    @BeforeEach
    void setUp() {
        GloryData.setMaterials(Map.of(IRON, new MaterialDef(
                "Iron",
                Map.of("ingot", 144, "block", 1000),
                Map.of("ingot", ResourceLocation.fromNamespaceAndPath("minecraft", "iron_ingot"),
                        "block", ResourceLocation.fromNamespaceAndPath("minecraft", "iron_block")),
                Map.of("attack", 2.0, "durability", 250.0, "weight", 1.0),
                List.of(), false, Optional.empty(), List.of(1f, 1f, 1f, 1f))));
        GloryData.setWeaponTypes(Map.of(SWORD, new WeaponTypeDef(
                "Sword", List.of("blade"), Map.of("attack", 1.0, "attackSpeed", -2.4),
                List.of("sword_dig", "sword_sweep"), new WeaponTypeDef.ToolStats(1.5f, 2, "stone"), false, 1.0f)));
        GloryData.setPartTemplates(Map.of(TEMPLATE, new PartTemplateDef(
                "Standard Blade", "blade", false, List.of(1000, 800),
                List.of(0.16f, 0.9f, 0.06f), List.of("base", "tip"))));
    }

    private static PartState part(int index, boolean filled, boolean linked) {
        List<MaterialFill> fills = filled ? List.of(new MaterialFill(IRON, 1000, null, "block")) : List.of();
        // 沿 X 轴按部件宽度 0.16 无缝接触排开：既不重叠，也满足物理接触（非浮空）校验
        TransformData tf = new TransformData(index * 0.16f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
        List<PartLink> links = linked && index < N - 1
                ? List.of(new PartLink("tip", "p" + (index + 1), "base")) : List.of();
        return new PartState("p" + index, "blade", TEMPLATE, "cube", 1000, fills, links, tf, false);
    }

    private static List<PartState> parts(boolean filled, boolean linked) {
        List<PartState> parts = new ArrayList<>(N);
        for (int i = 0; i < N; i++) {
            parts.add(part(i, filled, linked));
        }
        return parts;
    }

    private static WorkbenchSession session(List<PartState> parts) {
        return new WorkbenchSession(Optional.empty(), WorkbenchSession.DEFAULT_WEAPON_TYPE,
                List.of("blade"), parts, WorkbenchSession.Phase.EDITING, 0);
    }

    @Test
    void draggingOnePartAmong100OnlyReplacesThatPart() {
        List<PartState> original = parts(true, true);
        WorkbenchSession s = session(original);
        TransformData moved = new TransformData(42f, 0.5f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);

        long t0 = System.nanoTime();
        WorkbenchSession next = null;
        for (int i = 0; i < 200; i++) {
            next = s.withPartTransform("p50", moved).orElseThrow();
        }
        long elapsedUs = (System.nanoTime() - t0) / 1000;
        System.out.println("[M7 baseline] withPartTransform x200 on 100 parts: " + elapsedUs + " us ("
                + (elapsedUs / 200.0) + " us/op)");

        assertEquals(100, next.parts().size());
        assertEquals(moved, next.part("p50").transform());
        // 其余 99 个部件保持同一实例（未重建），只替换被操作部件
        for (int i = 0; i < N; i++) {
            if (i == 50) {
                assertNotSame(original.get(i), next.parts().get(i));
            } else {
                assertSame(original.get(i), next.parts().get(i));
            }
        }
        assertTrue(elapsedUs < 2_000_000, "200 次单部件变换应远小于 2s");
    }

    @Test
    void fillingOnePartAmong100OnlyReplacesThatPart() {
        List<PartState> original = parts(false, true);
        WorkbenchSession s = session(original);
        WorkbenchSession next = s.withPartFill("p50", IRON, 200, null, "block").orElseThrow();
        assertEquals(200, next.part("p50").filledMb());
        for (int i = 0; i < N; i++) {
            if (i == 50) {
                assertNotSame(original.get(i), next.parts().get(i));
            } else {
                assertSame(original.get(i), next.parts().get(i));
            }
        }
    }

    @Test
    void clearedFillsCannotBeReassembledWithoutNewMaterials() {
        WorkbenchSession filled = session(parts(true, true)).withClearedFills();
        assertTrue(filled.parts().stream().allMatch(p -> p.fills().isEmpty()));
        AssemblyRules.Validation validation = AssemblyRules.validate(
                filled.parts(), filled.requiredSlots(), 0.15);
        assertFalse(validation.ok());
        assertTrue(validation.errors().contains(AssemblyRules.Error.MISSING_MATERIAL));
        // 属性结算同样拒绝（防止用清空填充后的会话继续生成武器属性）
        assertFalse(AttributeResolver.resolve(filled.parts(), SWORD, 1.0f).ok());
    }

    @Test
    void baselineValidatorsAndAttributeResolveOn100Parts() {
        List<PartState> parts = parts(true, true);
        WorkbenchSession s = session(parts);

        long t0 = System.nanoTime();
        long hash = 0;
        for (int i = 0; i < 50; i++) {
            hash = hash * 31 + PartTreeHash.of(parts);
        }
        long hashUs = (System.nanoTime() - t0) / 1000;

        t0 = System.nanoTime();
        boolean connected = ConnectivityValidator.isConnected(parts);
        long connUs = (System.nanoTime() - t0) / 1000;

        t0 = System.nanoTime();
        String[] overlap = OverlapValidator.findTooMuchOverlap(parts, 0.15);
        long overlapUs = (System.nanoTime() - t0) / 1000;

        t0 = System.nanoTime();
        AttributeResolver.Result resolved = null;
        for (int i = 0; i < 20; i++) {
            resolved = AttributeResolver.resolve(parts, SWORD, 1.0f);
        }
        long attrUs = (System.nanoTime() - t0) / 1000;

        t0 = System.nanoTime();
        AssemblyRules.Validation validation = AssemblyRules.validate(parts, s.requiredSlots(), 0.15);
        long rulesUs = (System.nanoTime() - t0) / 1000;

        t0 = System.nanoTime();
        long seed = 123456789L;
        MazeGenerator.Params params = new MazeGenerator.Params(7, 7, 4, 33, 33, 600);
        MazeGenerator.MazeInstance maze = MazeGenerator.generate(seed, 400, params);
        byte[] moves = new byte[600];
        for (int i = 0; i < moves.length; i++) {
            moves[i] = (byte) (i % 4);
        }
        MazeReplay.Result replay = MazeReplay.replay(maze, moves, 600);
        long mazeUs = (System.nanoTime() - t0) / 1000;

        System.out.println("[M7 baseline] partTreeHash x50 (100 parts): " + hashUs + " us");
        System.out.println("[M7 baseline] connectivity (100 parts): " + connUs + " us");
        System.out.println("[M7 baseline] overlap O(n^2) (100 parts): " + overlapUs + " us");
        System.out.println("[M7 baseline] AttributeResolver x20 (100 parts): " + attrUs + " us ("
                + (attrUs / 20.0) + " us/op)");
        System.out.println("[M7 baseline] AssemblyRules (100 parts): " + rulesUs + " us");
        System.out.println("[M7 baseline] maze generate+replay 600 moves: " + mazeUs + " us");

        assertTrue(connected);
        assertNull(overlap);
        assertTrue(validation.ok(), () -> "errors=" + validation.errors());
        assertTrue(resolved != null && resolved.ok());
        assertTrue(replay != null);
        assertTrue(hash != 0L);
        // 宽松上限：只捕捉数量级退化（实际通常为微秒~毫秒级）
        assertTrue(hashUs < 1_000_000 && connUs < 1_000_000 && overlapUs < 2_000_000);
        assertTrue(attrUs < 2_000_000 && rulesUs < 2_000_000 && mazeUs < 3_000_000);
    }
}
