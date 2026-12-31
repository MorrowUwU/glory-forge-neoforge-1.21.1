package com.morrow.glorymod.part;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class ConnectivityValidatorTest {

    private static final ResourceLocation TPL = ResourceLocation.fromNamespaceAndPath("glory_forge", "standard_blade");

    private static PartState part(String id, boolean allowFloating, PartLink... links) {
        return new PartState(id, id, TPL, "cube", 1000, List.of(), List.of(links), TransformData.IDENTITY, allowFloating);
    }

    @Test
    void singlePartIsConnected() {
        assertTrue(ConnectivityValidator.isConnected(List.of(part("a", false))));
    }

    @Test
    void twoUnlinkedPartsAreDisconnected() {
        assertFalse(ConnectivityValidator.isConnected(List.of(part("a", false), part("b", false))));
    }

    @Test
    void oneSidedLinkCountsAsUndirectedEdge() {
        List<PartState> parts = List.of(
                part("a", false, new PartLink("base", "b", "top")),
                part("b", false));
        assertTrue(ConnectivityValidator.isConnected(parts));
    }

    @Test
    void chainGraphIsConnected() {
        List<PartState> parts = List.of(
                part("a", false, new PartLink("p", "b", "q")),
                part("b", false, new PartLink("q", "c", "r")),
                part("c", false));
        assertTrue(ConnectivityValidator.isConnected(parts));
    }

    @Test
    void separateComponentIsRejected() {
        List<PartState> parts = List.of(
                part("a", false, new PartLink("p", "b", "q")),
                part("b", false),
                part("c", false));
        assertFalse(ConnectivityValidator.isConnected(parts));
    }

    @Test
    void magicPartsAreExemptFromConnectivity() {
        List<PartState> parts = new ArrayList<>(List.of(
                part("a", false),
                part("magic", true)));
        // 一个非魔法 + 一个漂浮魔法部件：非魔法部件集合只有 a（单元素，天然连通）
        assertTrue(ConnectivityValidator.isConnected(parts));

        // 两个非魔法必须连通；魔法仍豁免
        parts = List.of(
                part("a", false, new PartLink("p", "b", "q")),
                part("b", false),
                part("magic", true));
        assertTrue(ConnectivityValidator.isConnected(parts));
    }
}
