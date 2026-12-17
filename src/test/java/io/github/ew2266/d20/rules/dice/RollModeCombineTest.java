package io.github.ew2266.d20.rules.dice;

import static io.github.ew2266.d20.rules.dice.RollMode.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class RollModeCombineTest {

    @Test
    void pairs() {
        assertEquals(NORMAL, RollMode.combine(NORMAL, NORMAL));
        assertEquals(ADVANTAGE, RollMode.combine(NORMAL, ADVANTAGE));
        assertEquals(ADVANTAGE, RollMode.combine(ADVANTAGE, NORMAL));
        assertEquals(DISADVANTAGE, RollMode.combine(NORMAL, DISADVANTAGE));
        assertEquals(DISADVANTAGE, RollMode.combine(DISADVANTAGE, NORMAL));
        assertEquals(ADVANTAGE, RollMode.combine(ADVANTAGE, ADVANTAGE));
        assertEquals(DISADVANTAGE, RollMode.combine(DISADVANTAGE, DISADVANTAGE));
        assertEquals(NORMAL, RollMode.combine(ADVANTAGE, DISADVANTAGE));
        assertEquals(NORMAL, RollMode.combine(DISADVANTAGE, ADVANTAGE));
    }

    @Test
    void anyNumberOfSourcesCancel() {
        assertEquals(NORMAL, RollMode.combine(ADVANTAGE, DISADVANTAGE, DISADVANTAGE));
        assertEquals(NORMAL, RollMode.combine(DISADVANTAGE, ADVANTAGE, ADVANTAGE, ADVANTAGE));
        assertEquals(DISADVANTAGE, RollMode.combine(DISADVANTAGE, NORMAL, DISADVANTAGE));
        assertEquals(ADVANTAGE, RollMode.combine(ADVANTAGE));
        assertEquals(NORMAL, RollMode.combine());
    }

    @Test
    void nullRejected() {
        assertThrows(NullPointerException.class, () -> RollMode.combine(ADVANTAGE, null));
    }

    @Test
    void booleanOverloadUnchanged() {
        assertEquals(NORMAL, RollMode.combine(true, true));
        assertEquals(NORMAL, RollMode.combine(false, false));
        assertEquals(ADVANTAGE, RollMode.combine(true, false));
        assertEquals(DISADVANTAGE, RollMode.combine(false, true));
    }
}
