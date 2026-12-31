package com.morrow.glorymod.part;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TransformDataTest {

    @Test
    void identityIsValid() {
        assertTrue(TransformData.isValid(TransformData.IDENTITY));
    }

    @Test
    void rejectsNonFiniteValues() {
        assertFalse(TransformData.isValid(new TransformData(Float.NaN, 0, 0, 0, 0, 0, 1, 1, 1, 1)));
        assertFalse(TransformData.isValid(new TransformData(0, 0, 0, 0, 0, 0, 1, 1, Float.POSITIVE_INFINITY, 1)));
    }

    @Test
    void rejectsOutOfBoundsPosition() {
        assertFalse(TransformData.isValid(new TransformData(17f, 0, 0, 0, 0, 0, 1, 1, 1, 1)));
        assertTrue(TransformData.isValid(new TransformData(16f, -16f, 16f, 0, 0, 0, 1, 1, 1, 1)));
    }

    @Test
    void rejectsNonPositiveScale() {
        assertFalse(TransformData.isValid(new TransformData(0, 0, 0, 0, 0, 0, 1, 0, 1, 1)));
        assertFalse(TransformData.isValid(new TransformData(0, 0, 0, 0, 0, 0, 1, -1, 1, 1)));
        assertFalse(TransformData.isValid(new TransformData(0, 0, 0, 0, 0, 0, 1, 20, 1, 1)));
    }

    @Test
    void rejectsDegenerateQuaternion() {
        assertFalse(TransformData.isValid(new TransformData(0, 0, 0, 0, 0, 0, 0, 1, 1, 1)));
    }
}
