package io.github.ew2266.d20.rules.combat;

import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.rules.sheet.AbilityScores;
import java.util.Arrays;
import java.util.Objects;
import java.util.OptionalInt;

/**
 * Generating a player's ability scores (SRD 5.2.1 "Generate Your Scores", L2798-2812; the point cost table is only in
 * the PDF's layout text: 8→0, 9→1, 10→2, 11→3, 12→4, 13→5, 14→7, 15→9). Random generation is not offered in v1.
 * Lead-owned signatures.
 */
public final class AbilityScoreRules {
    public enum Method { STANDARD_ARRAY, POINT_BUY }

    /** SRD L2802-2803. */
    public static final int[] STANDARD_ARRAY = {15, 14, 13, 12, 10, 8};
    public static final int POINT_BUY_BUDGET = 27;
    public static final int POINT_BUY_MIN = 8;
    public static final int POINT_BUY_MAX = 15;

    /**
     * Scores a player has before choosing (provisional lead decision 2026-12-16, to confirm with the user): the standard
     * array as STR 15, DEX 14, CON 13, INT 10, WIS 12, CHA 8.
     */
    public static final AbilityScores DEFAULT = AbilityScores.of(15, 14, 13, 10, 12, 8);

    private AbilityScoreRules() { }

    /** Point cost of one score, 8..15; throws outside that range. */
    public static int pointCost(int score) {
        if (score < POINT_BUY_MIN || score > POINT_BUY_MAX) {
            throw new IllegalArgumentException("point buy score must be " + POINT_BUY_MIN + "-" + POINT_BUY_MAX
                + ", got " + score);
        }
        // 8..13 cost one point per step; 14 and 15 cost two each (8→0 … 13→5, 14→7, 15→9).
        return score <= 13 ? score - 8 : 5 + 2 * (score - 13);
    }

    /** Total point cost if every score is within 8..15, else empty. */
    public static OptionalInt pointBuyTotal(AbilityScores scores) {
        Objects.requireNonNull(scores, "scores");
        int total = 0;
        for (Ability a : Ability.values()) {
            int score = scores.score(a);
            if (score < POINT_BUY_MIN || score > POINT_BUY_MAX) return OptionalInt.empty();
            total += pointCost(score);
        }
        return OptionalInt.of(total);
    }

    /** Valid under the method: STANDARD_ARRAY = a permutation of the array; POINT_BUY = all 8..15, total ≤ 27. */
    public static boolean isValid(Method method, AbilityScores scores) {
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(scores, "scores");
        return switch (method) {
            case STANDARD_ARRAY -> {
                int[] given = new int[Ability.values().length];
                for (Ability a : Ability.values()) given[a.ordinal()] = scores.score(a);
                int[] expected = STANDARD_ARRAY.clone();
                Arrays.sort(given);
                Arrays.sort(expected);
                yield Arrays.equals(given, expected);
            }
            case POINT_BUY -> {
                OptionalInt total = pointBuyTotal(scores);
                yield total.isPresent() && total.getAsInt() <= POINT_BUY_BUDGET;
            }
        };
    }
}
