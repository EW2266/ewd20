package io.github.ew2266.d20.rules.combat;

import static io.github.ew2266.d20.rules.combat.AbilityScoreRules.Method.POINT_BUY;
import static io.github.ew2266.d20.rules.combat.AbilityScoreRules.Method.STANDARD_ARRAY;
import static org.junit.jupiter.api.Assertions.*;

import io.github.ew2266.d20.rules.sheet.AbilityScores;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class AbilityScoreRulesTest {

    @Test
    void pointCostTable() {
        int[] expected = {0, 1, 2, 3, 4, 5, 7, 9};
        for (int score = 8; score <= 15; score++) {
            assertEquals(expected[score - 8], AbilityScoreRules.pointCost(score), "score " + score);
        }
    }

    @Test
    void pointCostOutOfRangeThrows() {
        assertThrows(IllegalArgumentException.class, () -> AbilityScoreRules.pointCost(7));
        assertThrows(IllegalArgumentException.class, () -> AbilityScoreRules.pointCost(16));
        assertThrows(IllegalArgumentException.class, () -> AbilityScoreRules.pointCost(0));
    }

    @Test
    void pointBuyTotalSums() {
        assertEquals(OptionalInt.of(0), AbilityScoreRules.pointBuyTotal(AbilityScores.of(8, 8, 8, 8, 8, 8)));
        assertEquals(OptionalInt.of(54), AbilityScoreRules.pointBuyTotal(AbilityScores.of(15, 15, 15, 15, 15, 15)));
        // Standard array costs exactly 27 under point buy.
        assertEquals(OptionalInt.of(27), AbilityScoreRules.pointBuyTotal(AbilityScoreRules.DEFAULT));
    }

    @Test
    void pointBuyTotalEmptyOutsideRange() {
        assertTrue(AbilityScoreRules.pointBuyTotal(AbilityScores.of(16, 8, 8, 8, 8, 8)).isEmpty());
        assertTrue(AbilityScoreRules.pointBuyTotal(AbilityScores.of(8, 8, 8, 8, 8, 7)).isEmpty());
        assertTrue(AbilityScoreRules.pointBuyTotal(AbilityScores.of(10, 10, 10, 10, 10, 20)).isEmpty());
    }

    @Test
    void pointBuyValidity() {
        assertTrue(AbilityScoreRules.isValid(POINT_BUY, AbilityScores.of(15, 15, 15, 8, 8, 8)));   // 27 exactly
        assertTrue(AbilityScoreRules.isValid(POINT_BUY, AbilityScores.of(8, 8, 8, 8, 8, 8)));      // 0, under budget
        assertTrue(AbilityScoreRules.isValid(POINT_BUY, AbilityScores.of(13, 13, 13, 12, 12, 12))); // 5*3+4*3 = 27
        assertTrue(AbilityScoreRules.isValid(POINT_BUY, AbilityScores.of(14, 14, 14, 10, 10, 8)));  // 7*3+2+2 = 25
        assertFalse(AbilityScoreRules.isValid(POINT_BUY, AbilityScores.of(15, 15, 15, 9, 8, 8)));  // 28
        assertFalse(AbilityScoreRules.isValid(POINT_BUY, AbilityScores.of(16, 8, 8, 8, 8, 8)));    // above max
        assertFalse(AbilityScoreRules.isValid(POINT_BUY, AbilityScores.of(15, 15, 15, 8, 8, 7)));  // below min
    }

    @Test
    void standardArrayAcceptsEveryPermutation() {
        List<int[]> perms = new ArrayList<>();
        permute(AbilityScoreRules.STANDARD_ARRAY.clone(), 0, perms);
        assertEquals(720, perms.size());
        for (int[] p : perms) {
            AbilityScores s = AbilityScores.of(p[0], p[1], p[2], p[3], p[4], p[5]);
            assertTrue(AbilityScoreRules.isValid(STANDARD_ARRAY, s), s.toString());
        }
    }

    @Test
    void standardArrayRejectsOtherSets() {
        assertFalse(AbilityScoreRules.isValid(STANDARD_ARRAY, AbilityScores.of(15, 15, 13, 12, 10, 8)));
        assertFalse(AbilityScoreRules.isValid(STANDARD_ARRAY, AbilityScores.of(15, 14, 13, 12, 10, 9)));
        assertFalse(AbilityScoreRules.isValid(STANDARD_ARRAY, AbilityScores.of(14, 14, 13, 12, 10, 8)));
        assertFalse(AbilityScoreRules.isValid(STANDARD_ARRAY, AbilityScores.AVERAGE));
        // A valid point buy that is not the array.
        assertFalse(AbilityScoreRules.isValid(STANDARD_ARRAY, AbilityScores.of(15, 15, 15, 8, 8, 8)));
    }

    @Test
    void defaultIsValidUnderBoth() {
        assertTrue(AbilityScoreRules.isValid(STANDARD_ARRAY, AbilityScoreRules.DEFAULT));
        assertTrue(AbilityScoreRules.isValid(POINT_BUY, AbilityScoreRules.DEFAULT));
    }

    @Test
    void standardArrayConstantNotMutatedByValidation() {
        AbilityScoreRules.isValid(STANDARD_ARRAY, AbilityScores.of(8, 10, 12, 13, 14, 15));
        assertArrayEquals(new int[] {15, 14, 13, 12, 10, 8}, AbilityScoreRules.STANDARD_ARRAY);
    }

    @Test
    void nullsRejected() {
        assertThrows(NullPointerException.class, () -> AbilityScoreRules.isValid(null, AbilityScores.AVERAGE));
        assertThrows(NullPointerException.class, () -> AbilityScoreRules.isValid(POINT_BUY, null));
        assertThrows(NullPointerException.class, () -> AbilityScoreRules.pointBuyTotal(null));
    }

    private static void permute(int[] a, int k, List<int[]> out) {
        if (k == a.length) {
            out.add(a.clone());
            return;
        }
        for (int i = k; i < a.length; i++) {
            int t = a[k]; a[k] = a[i]; a[i] = t;
            permute(a, k + 1, out);
            t = a[k]; a[k] = a[i]; a[i] = t;
        }
    }
}
