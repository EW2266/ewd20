package io.github.ew2266.d20.rules.combat;

import static org.junit.jupiter.api.Assertions.*;

import io.github.ew2266.d20.rules.dice.AttackOutcome;
import io.github.ew2266.d20.rules.dice.DiceExpression;
import io.github.ew2266.d20.rules.dice.DieRoll;
import io.github.ew2266.d20.rules.dice.RollMode;
import io.github.ew2266.d20.rules.dice.SeededRng;
import io.github.ew2266.d20.rules.sheet.DamageModifiers;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AttackResolverTest {
    private static final DamageModifiers NONE = DamageModifiers.NONE;

    private static AttackProfile melee(int attackBonus, String damage, int damageBonus) {
        return new AttackProfile("Test", attackBonus, DiceExpression.parse(damage), damageBonus, "slashing", false,
            null, null);
    }

    private static AttackProfile ranged(Integer normal, Integer longRange) {
        return new AttackProfile("Bow", 5, DiceExpression.parse("1d8"), 3, "piercing", true, normal, longRange);
    }

    @Test
    void hitRollsDamageOnceWithBonus() {
        ScriptedRng rng = new ScriptedRng(12, 6);
        AttackResult r = AttackResolver.resolve(rng, melee(5, "1d8", 3), RollMode.NORMAL, 15, NONE);
        assertEquals(AttackOutcome.HIT, r.outcome());
        assertTrue(r.isHit());
        assertEquals(17, r.roll().total());
        assertEquals(5, r.roll().modifier());
        assertEquals(15, r.targetArmorClass());
        assertEquals(List.of(new DieRoll(8, 6)), r.damageRoll().dice());
        assertEquals(3, r.damageRoll().modifier());
        assertEquals(9, r.damageRoll().total());
        assertFalse(r.damageRoll().critical());
        assertEquals(9, r.damageBeforeModifiers());
        assertEquals(9, r.damageDealt());
        assertEquals(List.of(20, 8), rng.sidesAsked);
        assertTrue(rng.exhausted());
    }

    @Test
    void totalEqualToArmorClassHits() {
        AttackResult r = AttackResolver.resolve(new ScriptedRng(10, 1), melee(5, "1d8", 0), RollMode.NORMAL, 15, NONE);
        assertEquals(AttackOutcome.HIT, r.outcome());
    }

    @Test
    void totalBelowArmorClassMissesAndRollsNoDamage() {
        ScriptedRng rng = new ScriptedRng(9);
        AttackResult r = AttackResolver.resolve(rng, melee(5, "1d8", 3), RollMode.NORMAL, 15, NONE);
        assertEquals(AttackOutcome.MISS, r.outcome());
        assertFalse(r.isHit());
        assertNull(r.damageRoll());
        assertEquals(0, r.damageBeforeModifiers());
        assertEquals(0, r.damageDealt());
        assertEquals(List.of(20), rng.sidesAsked);
    }

    @Test
    void naturalOneAlwaysMisses() {
        ScriptedRng rng = new ScriptedRng(1);
        AttackResult r = AttackResolver.resolve(rng, melee(30, "1d8", 3), RollMode.NORMAL, 5, NONE);
        assertEquals(AttackOutcome.MISS, r.outcome());
        assertNull(r.damageRoll());
        assertTrue(rng.exhausted());
    }

    @Test
    void naturalTwentyAlwaysHitsCritically() {
        ScriptedRng rng = new ScriptedRng(20, 1, 1);
        AttackResult r = AttackResolver.resolve(rng, melee(-10, "1d8", 0), RollMode.NORMAL, 40, NONE);
        assertEquals(AttackOutcome.CRITICAL_HIT, r.outcome());
        assertTrue(r.isHit());
        assertEquals(2, r.damageDealt());
    }

    @Test
    void criticalDoublesDiceButNotBonus() {
        // 2d6+1 with damage bonus 4: crit rolls 4d6, adds 1 + 4 once.
        ScriptedRng rng = new ScriptedRng(20, 6, 5, 4, 3);
        AttackResult r = AttackResolver.resolve(rng, melee(5, "2d6+1", 4), RollMode.NORMAL, 15, NONE);
        assertEquals(AttackOutcome.CRITICAL_HIT, r.outcome());
        assertTrue(r.damageRoll().critical());
        assertEquals(4, r.damageRoll().dice().size());
        assertEquals(18, r.damageRoll().diceTotal());
        assertEquals(5, r.damageRoll().modifier());
        assertEquals(23, r.damageRoll().total());
        assertEquals(23, r.damageDealt());
        assertEquals(List.of(20, 6, 6, 6, 6), rng.sidesAsked);
        assertTrue(rng.exhausted());
    }

    @Test
    void criticalWithMixedDiceDoublesEveryGroup() {
        ScriptedRng rng = new ScriptedRng(20, 1, 2, 3, 4);
        AttackResult r = AttackResolver.resolve(rng, melee(0, "1d8+1d6", 2), RollMode.NORMAL, 10, NONE);
        assertEquals(List.of(20, 8, 8, 6, 6), rng.sidesAsked);
        assertEquals(12, r.damageDealt());
    }

    @Test
    void criticalFlatDamageIsNotDoubled() {
        // Unarmed strike: "1" + STR mod, no dice, so a crit adds nothing.
        ScriptedRng rng = new ScriptedRng(20);
        AttackResult r = AttackResolver.resolve(rng, melee(4, "1", 2), RollMode.NORMAL, 10, NONE);
        assertEquals(AttackOutcome.CRITICAL_HIT, r.outcome());
        assertEquals(3, r.damageDealt());
        assertTrue(r.damageRoll().dice().isEmpty());
        assertTrue(rng.exhausted());
    }

    @Test
    void damageClampedAtZero() {
        ScriptedRng rng = new ScriptedRng(15, 1);
        AttackResult r = AttackResolver.resolve(rng, melee(0, "1d4", -3), RollMode.NORMAL, 10, NONE);
        assertEquals(AttackOutcome.HIT, r.outcome());
        assertEquals(-2, r.damageRoll().total());
        assertEquals(0, r.damageBeforeModifiers());
        assertEquals(0, r.damageDealt());
    }

    @Test
    void resistanceHalvesRoundedDown() {
        DamageModifiers resist = new DamageModifiers(Set.of("slashing"), Set.of(), Set.of());
        AttackResult r = AttackResolver.resolve(new ScriptedRng(15, 6), melee(0, "1d8", 3), RollMode.NORMAL, 10, resist);
        assertEquals(9, r.damageBeforeModifiers());
        assertEquals(4, r.damageDealt());
    }

    @Test
    void vulnerabilityDoubles() {
        DamageModifiers vuln = new DamageModifiers(Set.of(), Set.of("slashing"), Set.of());
        AttackResult r = AttackResolver.resolve(new ScriptedRng(15, 6), melee(0, "1d8", 3), RollMode.NORMAL, 10, vuln);
        assertEquals(18, r.damageDealt());
    }

    @Test
    void immunityZeroesDamage() {
        DamageModifiers immune = new DamageModifiers(Set.of(), Set.of(), Set.of("slashing"));
        AttackResult r = AttackResolver.resolve(new ScriptedRng(20, 8, 8), melee(0, "1d8", 3), RollMode.NORMAL, 10, immune);
        assertEquals(AttackOutcome.CRITICAL_HIT, r.outcome());
        assertEquals(19, r.damageBeforeModifiers());
        assertEquals(0, r.damageDealt());
    }

    @Test
    void otherDamageTypeModifiersIgnored() {
        DamageModifiers fire = new DamageModifiers(Set.of("fire"), Set.of("cold"), Set.of("poison"));
        AttackResult r = AttackResolver.resolve(new ScriptedRng(15, 6), melee(0, "1d8", 3), RollMode.NORMAL, 10, fire);
        assertEquals(9, r.damageDealt());
    }

    @Test
    void advantageUsesHigherDie() {
        ScriptedRng rng = new ScriptedRng(3, 18, 4);
        AttackResult r = AttackResolver.resolve(rng, melee(2, "1d8", 0), RollMode.ADVANTAGE, 15, NONE);
        assertEquals(List.of(3, 18), r.roll().naturals());
        assertEquals(18, r.roll().natural());
        assertEquals(RollMode.ADVANTAGE, r.roll().mode());
        assertEquals(AttackOutcome.HIT, r.outcome());
    }

    @Test
    void disadvantageUsesLowerDieIncludingNaturalOne() {
        AttackResult r = AttackResolver.resolve(new ScriptedRng(20, 1), melee(30, "1d8", 0), RollMode.DISADVANTAGE,
            5, NONE);
        assertEquals(1, r.roll().natural());
        assertEquals(AttackOutcome.MISS, r.outcome());
    }

    @Test
    void disadvantageCritOnlyWhenBothTwenty() {
        AttackResult r = AttackResolver.resolve(new ScriptedRng(20, 19, 5), melee(0, "1d8", 0), RollMode.DISADVANTAGE,
            10, NONE);
        assertEquals(AttackOutcome.HIT, r.outcome());
        AttackResult crit = AttackResolver.resolve(new ScriptedRng(20, 20, 5, 5), melee(0, "1d8", 0),
            RollMode.DISADVANTAGE, 10, NONE);
        assertEquals(AttackOutcome.CRITICAL_HIT, crit.outcome());
        assertEquals(10, crit.damageDealt());
    }

    @Test
    void resultKeepsProfile() {
        AttackProfile p = melee(1, "1d6", 1);
        assertSame(p, AttackResolver.resolve(new ScriptedRng(2), p, RollMode.NORMAL, 20, NONE).profile());
    }

    @Test
    void seededRngInvariants() {
        SeededRng rng = new SeededRng(42L);
        AttackProfile p = melee(4, "2d6", 3);
        int crits = 0;
        for (int i = 0; i < 2000; i++) {
            AttackResult r = AttackResolver.resolve(rng, p, RollMode.NORMAL, 14, NONE);
            if (r.roll().natural() == 1) assertEquals(AttackOutcome.MISS, r.outcome());
            if (r.roll().natural() == 20) assertEquals(AttackOutcome.CRITICAL_HIT, r.outcome());
            if (r.isHit()) {
                int dice = r.outcome() == AttackOutcome.CRITICAL_HIT ? 4 : 2;
                assertEquals(dice, r.damageRoll().dice().size());
                assertEquals(3, r.damageRoll().modifier());
                assertTrue(r.damageDealt() >= dice + 3 && r.damageDealt() <= dice * 6 + 3);
                if (r.outcome() == AttackOutcome.CRITICAL_HIT) crits++;
            } else {
                assertNull(r.damageRoll());
                assertEquals(0, r.damageDealt());
            }
        }
        assertTrue(crits > 0);
    }

    @Test
    void nullArgumentsRejected() {
        AttackProfile p = melee(0, "1d4", 0);
        assertThrows(NullPointerException.class, () -> AttackResolver.resolve(null, p, RollMode.NORMAL, 10, NONE));
        assertThrows(NullPointerException.class,
            () -> AttackResolver.resolve(new ScriptedRng(10), null, RollMode.NORMAL, 10, NONE));
        assertThrows(NullPointerException.class, () -> AttackResolver.resolve(new ScriptedRng(10), p, null, 10, NONE));
        assertThrows(NullPointerException.class,
            () -> AttackResolver.resolve(new ScriptedRng(10), p, RollMode.NORMAL, 10, null));
    }

    // ---- rangeMode ----

    @Test
    void meleeIsAlwaysNormal() {
        assertEquals(Optional.of(RollMode.NORMAL), AttackResolver.rangeMode(melee(0, "1d4", 0), 0));
        assertEquals(Optional.of(RollMode.NORMAL), AttackResolver.rangeMode(melee(0, "1d4", 0), 1000));
    }

    @Test
    void rangedBands() {
        AttackProfile bow = ranged(150, 600);
        assertEquals(Optional.of(RollMode.NORMAL), AttackResolver.rangeMode(bow, 0));
        assertEquals(Optional.of(RollMode.NORMAL), AttackResolver.rangeMode(bow, 150));
        assertEquals(Optional.of(RollMode.DISADVANTAGE), AttackResolver.rangeMode(bow, 150.01));
        assertEquals(Optional.of(RollMode.DISADVANTAGE), AttackResolver.rangeMode(bow, 600));
        assertEquals(Optional.empty(), AttackResolver.rangeMode(bow, 600.01));
    }

    @Test
    void singleRangeCannotBeExceeded() {
        AttackProfile p = ranged(30, null);
        assertEquals(Optional.of(RollMode.NORMAL), AttackResolver.rangeMode(p, 30));
        assertEquals(Optional.empty(), AttackResolver.rangeMode(p, 31));
    }

    @Test
    void rangedWithoutRangeIsUnlimited() {
        assertEquals(Optional.of(RollMode.NORMAL), AttackResolver.rangeMode(ranged(null, null), 5000));
    }

    @Test
    void badDistanceRejected() {
        assertThrows(IllegalArgumentException.class, () -> AttackResolver.rangeMode(ranged(80, 320), -1));
        assertThrows(IllegalArgumentException.class, () -> AttackResolver.rangeMode(ranged(80, 320), Double.NaN));
        assertThrows(NullPointerException.class, () -> AttackResolver.rangeMode(null, 5));
    }

    // ---- AttackProfile helper ----

    @Test
    void withAttackBonusDeltaChangesOnlyAttackBonus() {
        AttackProfile bow = ranged(150, 600);
        AttackProfile weaker = bow.withAttackBonusDelta(-5);
        assertEquals(0, weaker.attackBonus());
        assertEquals(new AttackProfile("Bow", 0, DiceExpression.parse("1d8"), 3, "piercing", true, 150, 600), weaker);
        assertEquals(5, bow.attackBonus());
    }
}
