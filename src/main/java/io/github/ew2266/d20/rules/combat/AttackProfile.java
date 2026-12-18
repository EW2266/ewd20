package io.github.ew2266.d20.rules.combat;

import io.github.ew2266.d20.rules.dice.DiceExpression;
import java.util.Objects;

/**
 * One fully computed attack, ready to roll: everything the attacker contributes. Built by {@link WeaponAttacks}
 * (players' weapons, unarmed strike, improvised weapons, mobs' stat block attacks). Lead-owned contract.
 *
 * @param name           display name ("Iron Sword", "Unarmed Strike", "Slam")
 * @param attackBonus    total added to the d20 (ability modifier + proficiency bonus if proficient, or a fixed to-hit)
 * @param damage         damage dice as rolled; a critical hit rolls these dice twice (SRD "Critical Hits", L2205)
 * @param damageBonus    flat damage added once, also on a critical hit (usually the ability modifier; may be negative)
 * @param damageType     SRD damage type id, lower case ("slashing", "piercing", "bludgeoning", …)
 * @param ranged         ranged attack (bow, crossbow, thrown weapon, ranged stat block attack)
 * @param normalRangeFeet normal range in feet for ranged attacks, else null
 * @param longRangeFeet  long range in feet for ranged attacks, else null
 */
public record AttackProfile(String name, int attackBonus, DiceExpression damage, int damageBonus, String damageType,
                            boolean ranged, Integer normalRangeFeet, Integer longRangeFeet) {
    public AttackProfile {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(damage, "damage");
        Objects.requireNonNull(damageType, "damageType");
    }

    /** A copy with {@code delta} added to {@link #attackBonus()} (e.g. -5 for a partly charged swing). */
    public AttackProfile withAttackBonusDelta(int delta) {
        return new AttackProfile(name, Math.addExact(attackBonus, delta), damage, damageBonus, damageType, ranged,
            normalRangeFeet, longRangeFeet);
    }

    /** A copy with {@code delta} added to {@link #damageBonus()} (e.g. the off-hand attack's dropped ability modifier). */
    public AttackProfile withDamageBonusDelta(int delta) {
        return new AttackProfile(name, attackBonus, damage, Math.addExact(damageBonus, delta), damageType, ranged,
            normalRangeFeet, longRangeFeet);
    }
}
