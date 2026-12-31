package com.morrow.glorymod.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morrow.glorymod.part.TransformData;
import java.util.List;
import org.junit.jupiter.api.Test;
import net.minecraft.resources.ResourceLocation;

class FormTimelineTest {

    @Test
    void demoSwitchHasDurationCommitMarkerAndWildcardTrack() {
        FormTimeline timeline = FormTimeline.demoSwitch();
        assertEquals(14, timeline.durationTicks());
        assertEquals(7, timeline.commitTick(0));
        assertTrue(timeline.commitFormMarker().isPresent());
        assertEquals(FormTimeline.MARKER_COMMIT_FORM, timeline.commitFormMarker().get().type());
        assertEquals(ResourceLocation.fromNamespaceAndPath("glory_forge", "axe"), timeline.commitFormMarker().get().formId());
        assertTrue(timeline.trackFor("blade") != null);
        assertEquals("*", timeline.trackFor("blade").partId());
        assertEquals(3, timeline.trackFor("blade").keys().size());
    }

    @Test
    void sampleInterpolatesKeyframesAndClampsEnds() {
        FormTimeline timeline = FormTimeline.demoSwitch();
        TransformData start = timeline.sample("blade", -5, TransformData.IDENTITY);
        assertEquals(0f, start.py(), 1e-6f);
        assertEquals(1f, start.sy(), 1e-6f);

        TransformData mid = timeline.sample("blade", 7, TransformData.IDENTITY);
        assertEquals(0.04f, mid.py(), 1e-5f);
        assertEquals(1.06f, mid.sy(), 1e-4f);

        TransformData end = timeline.sample("blade", 99, TransformData.IDENTITY);
        assertEquals(0.08f, end.py(), 1e-5f);
        assertEquals(1.12f, end.sy(), 1e-4f);
        // 关键帧之间线性插值（tick 0→7：py 0→0.04，tick 3 时 0.04 × 3/7）
        TransformData quarter = timeline.sample("blade", 3, TransformData.IDENTITY);
        assertEquals(0.04f * 3f / 7f, quarter.py(), 1e-4f);
    }

    @Test
    void commitTickUsesEarliestMarkerClampedToDuration() {
        ResourceLocation form = ResourceLocation.fromNamespaceAndPath("glory_forge", "axe");
        FormTimeline timeline = new FormTimeline("t", 10, List.of(), List.of(
                new FormTimeline.Marker(8, FormTimeline.MARKER_COMMIT_FORM, form),
                new FormTimeline.Marker(4, FormTimeline.MARKER_COMMIT_FORM, form),
                new FormTimeline.Marker(2, "other", form),
                new FormTimeline.Marker(1, FormTimeline.MARKER_COMMIT_FORM, null)));
        assertEquals(4, timeline.commitTick(0));

        FormTimeline clamped = new FormTimeline("t", 10, List.of(), List.of(
                new FormTimeline.Marker(99, FormTimeline.MARKER_COMMIT_FORM, form)));
        assertEquals(10, clamped.commitTick(3));

        FormTimeline none = new FormTimeline("t", 10, List.of(), List.of());
        assertEquals(3, none.commitTick(3));
        assertFalse(none.commitFormMarker().isPresent());
    }

    @Test
    void exactTrackTakesPrecedenceAndFallbackWhenNoTrack() {
        TransformData fallback = new TransformData(1f, 2f, 3f, 0f, 0f, 0f, 1f, 1f, 1f, 1f);
        FormTimeline.Track wildcard = new FormTimeline.Track("*", List.of(
                new FormTimeline.Keyframe(0, 0.5f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f)));
        FormTimeline.Track exact = new FormTimeline.Track("blade", List.of(
                new FormTimeline.Keyframe(0, 0.25f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f)));
        FormTimeline timeline = new FormTimeline("t", 5, List.of(wildcard, exact), List.of());

        assertEquals(0.25f, timeline.targetTransform("blade", fallback).px(), 1e-6f);
        assertEquals(0.5f, timeline.targetTransform("grip", fallback).px(), 1e-6f);

        FormTimeline empty = new FormTimeline("e", 5, List.of(), List.of());
        assertEquals(fallback, empty.targetTransform("blade", fallback));
        assertEquals(fallback, empty.sample("blade", 2, fallback));
    }
}
