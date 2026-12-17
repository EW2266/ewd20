package io.github.ew2266.d20.client.sheet;

import io.github.ew2266.d20.rules.combat.AbilityScoreRules;
import io.github.ew2266.d20.rules.combat.AbilityScoreRules.Method;
import io.github.ew2266.d20.rules.sheet.AbilityScores;
import java.util.Arrays;
import java.util.List;

/**
 * The editor's draft of six ability scores (preview only; the server validates the real choice). Costs and validity
 * come from {@link AbilityScoreRules}, the same rules the server applies.
 */
final class ScoreDraft {
    private static final int[] ARRAY_ASC = sortedArray();

    private Method method;
    private final int[] scores = new int[6];

    private ScoreDraft(Method method) { this.method = method; }

    /** A draft for {@code method}, starting from {@code current} when that is already valid under it. */
    static ScoreDraft start(Method method, List<Integer> current) {
        ScoreDraft d = new ScoreDraft(method);
        for (int i = 0; i < 6; i++) d.scores[i] = current.get(i);
        if (!d.isValid()) {
            if (method == Method.STANDARD_ARRAY) System.arraycopy(AbilityScoreRules.STANDARD_ARRAY, 0, d.scores, 0, 6);
            else Arrays.fill(d.scores, AbilityScoreRules.POINT_BUY_MIN);
        }
        return d;
    }

    Method method() { return method; }
    int score(int i) { return scores[i]; }
    List<Integer> scores() { return Arrays.stream(scores).boxed().toList(); }

    boolean canRaise(int i) {
        if (method == Method.STANDARD_ARRAY) return arrayIndex(scores[i]) < ARRAY_ASC.length - 1;
        if (scores[i] >= AbilityScoreRules.POINT_BUY_MAX || scores[i] < AbilityScoreRules.POINT_BUY_MIN) return false;
        return cost(scores[i] + 1) - cost(scores[i]) <= pointsLeft();
    }

    boolean canLower(int i) {
        if (method == Method.STANDARD_ARRAY) return arrayIndex(scores[i]) > 0;
        return scores[i] > AbilityScoreRules.POINT_BUY_MIN && scores[i] <= AbilityScoreRules.POINT_BUY_MAX;
    }

    void raise(int i) {
        if (!canRaise(i)) return;
        scores[i] = method == Method.STANDARD_ARRAY ? ARRAY_ASC[arrayIndex(scores[i]) + 1] : scores[i] + 1;
    }

    void lower(int i) {
        if (!canLower(i)) return;
        scores[i] = method == Method.STANDARD_ARRAY ? ARRAY_ASC[arrayIndex(scores[i]) - 1] : scores[i] - 1;
    }

    /** Point buy: budget minus the total cost (only meaningful while every score is 8..15). */
    int pointsLeft() {
        int total = 0;
        for (int s : scores) total += cost(s);
        return AbilityScoreRules.POINT_BUY_BUDGET - total;
    }

    /** Standard array values not assigned to any ability yet, highest first. */
    List<Integer> unusedArrayValues() {
        int[] left = AbilityScoreRules.STANDARD_ARRAY.clone();
        for (int s : scores) {
            for (int k = 0; k < left.length; k++) {
                if (left[k] == s) { left[k] = -1; break; }
            }
        }
        return Arrays.stream(left).filter(v -> v >= 0).boxed().toList();
    }

    boolean isValid() {
        return AbilityScoreRules.isValid(method,
            AbilityScores.of(scores[0], scores[1], scores[2], scores[3], scores[4], scores[5]));
    }

    /** Point cost; outside 8..15 a large number so such a draft never looks affordable. */
    private static int cost(int score) {
        return score < AbilityScoreRules.POINT_BUY_MIN || score > AbilityScoreRules.POINT_BUY_MAX ? 1000
            : AbilityScoreRules.pointCost(score);
    }

    /**
     * Position in the ascending array. A standard-array draft only ever holds array values ({@link #start} begins
     * from a permutation and steps stay inside the array), so this is never negative in practice.
     */
    private static int arrayIndex(int score) {
        return Math.max(0, Arrays.binarySearch(ARRAY_ASC, score));
    }

    private static int[] sortedArray() {
        int[] a = AbilityScoreRules.STANDARD_ARRAY.clone();
        Arrays.sort(a);
        return a;
    }
}
