package io.github.ew2266.d20.rules.dice;

/** How a d20 test is rolled. Advantage and disadvantage cancel out to NORMAL (see {@link #combine}). Lead-owned. */
public enum RollMode {
    NORMAL, ADVANTAGE, DISADVANTAGE;

    /** Combines sources: any advantage plus any disadvantage = NORMAL, regardless of counts. */
    public static RollMode combine(boolean anyAdvantage, boolean anyDisadvantage) {
        if (anyAdvantage == anyDisadvantage) return NORMAL;
        return anyAdvantage ? ADVANTAGE : DISADVANTAGE;
    }

    /**
     * Combines two raw sources (SRD 5.2.1 L1056, L32629): ADVANTAGE + DISADVANTAGE = NORMAL, ADVANTAGE + ADVANTAGE =
     * ADVANTAGE, DISADVANTAGE + DISADVANTAGE = DISADVANTAGE, NORMAL adds nothing. Do NOT chain this for three or more
     * sources: a NORMAL that came from cancelling loses that fact (ADV, DIS, DIS must be NORMAL, but chaining gives
     * DISADVANTAGE). Use {@link #combine(RollMode...)} for any number of sources.
     */
    public static RollMode combine(RollMode a, RollMode b) {
        return combine(new RollMode[] {a, b});
    }

    /** Combines any number of raw sources: any ADVANTAGE plus any DISADVANTAGE = NORMAL, regardless of counts. */
    public static RollMode combine(RollMode... sources) {
        boolean adv = false;
        boolean dis = false;
        for (RollMode m : sources) {
            if (m == null) throw new NullPointerException("roll mode");
            adv |= m == ADVANTAGE;
            dis |= m == DISADVANTAGE;
        }
        return combine(adv, dis);
    }
}
