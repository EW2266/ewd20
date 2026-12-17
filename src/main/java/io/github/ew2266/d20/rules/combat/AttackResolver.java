package io.github.ew2266.d20.rules.combat;

import io.github.ew2266.d20.rules.dice.AttackOutcome;
import io.github.ew2266.d20.rules.dice.D20Resolution;
import io.github.ew2266.d20.rules.dice.D20Result;
import io.github.ew2266.d20.rules.dice.D20Roller;
import io.github.ew2266.d20.rules.dice.DiceExpression;
import io.github.ew2266.d20.rules.dice.DiceRollResult;
import io.github.ew2266.d20.rules.dice.Rng;
import io.github.ew2266.d20.rules.dice.RollMode;
import io.github.ew2266.d20.rules.sheet.DamageModifiers;
import java.util.Objects;
import java.util.Optional;

/** Rolls attacks (SRD 5.2.1 "Making an Attack", "Critical Hits"). Pure Java. Lead-owned signatures. */
public final class AttackResolver {
    private AttackResolver() { }

    /**
     * Roll {@code profile} against a target: d20 + attack bonus in {@code mode} vs {@code targetArmorClass}; on a hit
     * roll damage (critical: dice twice) + damage bonus, minimum 0, then apply {@code targetModifiers}.
     */
    public static AttackResult resolve(Rng rng, AttackProfile profile, RollMode mode, int targetArmorClass,
                                       DamageModifiers targetModifiers) {
        Objects.requireNonNull(rng, "rng");
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(targetModifiers, "targetModifiers");
        D20Result roll = D20Roller.roll(rng, profile.attackBonus(), mode);
        // SRD "Rolling 20 or 1" L989-994 (via D20Resolution): natural 1 misses, natural 20 hits as a Critical Hit,
        // else total >= AC hits. Critical damage (dice twice, modifiers once): "Critical Hits" L2205-2210.
        AttackOutcome outcome = D20Resolution.attack(roll, targetArmorClass);
        if (!outcome.isHit()) {
            return new AttackResult(profile, roll, targetArmorClass, outcome, null, 0, 0);
        }
        // The flat bonus joins the expression's own modifier, so a Critical Hit doubles only the dice.
        DiceExpression damage = DiceExpression.of(profile.damage().dice(),
            Math.addExact(profile.damage().modifier(), profile.damageBonus()));
        DiceRollResult damageRoll = outcome == AttackOutcome.CRITICAL_HIT ? damage.rollCritical(rng) : damage.roll(rng);
        int before = Math.max(0, damageRoll.total());
        int dealt = targetModifiers.adjust(before, profile.damageType());
        return new AttackResult(profile, roll, targetArmorClass, outcome, damageRoll, before, dealt);
    }

    /**
     * Roll mode from distance for a ranged attack: within normal range NORMAL, up to long range DISADVANTAGE,
     * beyond long range empty (the attack can't be made). Melee profiles always NORMAL. Boundaries are inclusive
     * (exactly at normal range is NORMAL, exactly at long range is DISADVANTAGE). A ranged profile with only a
     * normal range is empty beyond it; one with no range at all is always NORMAL.
     *
     * @throws IllegalArgumentException if {@code distanceFeet} is negative or NaN
     */
    public static Optional<RollMode> rangeMode(AttackProfile profile, double distanceFeet) {
        Objects.requireNonNull(profile, "profile");
        if (Double.isNaN(distanceFeet) || distanceFeet < 0) {
            throw new IllegalArgumentException("distance must be >= 0 feet, got " + distanceFeet);
        }
        if (!profile.ranged()) return Optional.of(RollMode.NORMAL);
        Integer normal = profile.normalRangeFeet();
        Integer longRange = profile.longRangeFeet();
        // A ranged profile with no range at all (e.g. a stat block attack without one): no range limit.
        if (normal == null) return Optional.of(RollMode.NORMAL);
        if (distanceFeet <= normal) return Optional.of(RollMode.NORMAL);
        // SRD L2044-2048: a single range can't be exceeded; with two, beyond normal range is Disadvantage
        // (L2056-2060, L20370-20378) and beyond long range the attack can't be made.
        if (longRange != null && distanceFeet <= longRange) return Optional.of(RollMode.DISADVANTAGE);
        return Optional.empty();
    }
}
