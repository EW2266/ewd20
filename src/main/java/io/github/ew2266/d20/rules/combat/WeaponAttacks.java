package io.github.ew2266.d20.rules.combat;

import io.github.ew2266.d20.rules.data.equipment.WeaponCategory;
import io.github.ew2266.d20.rules.data.equipment.WeaponDefinition;
import io.github.ew2266.d20.rules.data.equipment.WeaponProperty;
import io.github.ew2266.d20.rules.dice.DiceExpression;
import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.rules.sheet.AbilityScores;
import java.util.List;
import java.util.Objects;

/** Builds {@link AttackProfile}s (SRD 5.2.1 weapon properties, Unarmed Strike, Improvised Weapons). Lead-owned signatures. */
public final class WeaponAttacks {
    /** Improvised weapon damage, SRD L33643-33644. */
    public static final DiceExpression IMPROVISED_DAMAGE = DiceExpression.of(1, 4, 0);
    /** Improvised throw range, SRD L33645-33646. */
    public static final int IMPROVISED_NORMAL_RANGE_FT = 20;
    public static final int IMPROVISED_LONG_RANGE_FT = 60;
    /** Unarmed Strike damage before the Strength modifier: a flat 1, no dice (SRD L34506-34510). */
    public static final DiceExpression UNARMED_DAMAGE = DiceExpression.of(List.of(), 1);

    private WeaponAttacks() { }

    /**
     * A weapon attack. Ability: ranged weapons DEX, melee STR, finesse the higher of the two; a thrown melee weapon
     * uses its melee ability. Attack bonus = ability mod + (proficient ? pb : 0); damage bonus = ability mod.
     * Versatile weapons use their versatile die when {@code otherHandFree}. {@code thrown}: the attack is a throw
     * (ranged, weapon's range); a melee weapon without Thrown thrown, or a ranged weapon used in melee, is improvised.
     * {@code tier} (data-format.md "tiers": wooden/gold 0 … netherite 4) is added to both the attack bonus and the
     * damage bonus.
     * <p>
     * Details (rules worker): ranged vs melee is decided by {@link WeaponCategory} ({@code *_RANGED}), not by the
     * range, so a Thrown melee weapon (trident) stays a STR/finesse weapon when thrown. A ranged weapon ignores
     * {@code thrown} and always makes its normal ranged attack (firing a bow, throwing a dart). A ranged weapon used
     * in melee (a bow bash) or hurled itself can't be told apart here: callers build it with {@link #improvised}. Category {@code IMPROVISED} never adds
     * the proficiency bonus; category {@code UNARMED} matches {@link #unarmedStrike} (plus {@code tier}). The
     * versatile die is used only for a melee attack (SRD L20400-20405), never for a throw. {@code tier} is added in
     * every case, also when the weapon counts as improvised.
     */
    public static AttackProfile forWeapon(String name, WeaponDefinition weapon, int tier, AbilityScores scores,
                                          int proficiencyBonus, boolean proficient, boolean otherHandFree, boolean thrown) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(scores, "scores");
        WeaponCategory category = weapon.category();
        if (category == WeaponCategory.UNARMED && !thrown) {
            int str = scores.modifier(Ability.STR);
            return new AttackProfile(name, str + proficiencyBonus + tier, weapon.damage(), str + tier,
                weapon.damageType(), false, null, null);
        }
        boolean rangedWeapon = category == WeaponCategory.SIMPLE_RANGED || category == WeaponCategory.MARTIAL_RANGED;
        boolean improvisedUse = category == WeaponCategory.IMPROVISED || category == WeaponCategory.UNARMED
            // SRD L33634-33639: throwing a Melee weapon that lacks Thrown counts as improvised. Ranged weapons
            // ignore the flag (a bow's "throw" is its shot).
            || (thrown && !rangedWeapon && !weapon.has(WeaponProperty.THROWN));
        if (improvisedUse) {
            // Improvised: STR, no proficiency, 1d4 (a category IMPROVISED file keeps its own damage dice).
            DiceExpression dice = category == WeaponCategory.IMPROVISED ? weapon.damage() : IMPROVISED_DAMAGE;
            int str = scores.modifier(Ability.STR);
            return new AttackProfile(name, str + tier, dice, str + tier, weapon.damageType(), thrown,
                thrown ? IMPROVISED_NORMAL_RANGE_FT : null, thrown ? IMPROVISED_LONG_RANGE_FT : null);
        }
        int mod = abilityModifier(weapon, rangedWeapon, scores);
        int attackBonus = mod + (proficient ? proficiencyBonus : 0) + tier;
        boolean rangedAttack = rangedWeapon || thrown;
        DiceExpression dice = !rangedAttack && otherHandFree && weapon.has(WeaponProperty.VERSATILE)
            && weapon.versatileDamage() != null ? weapon.versatileDamage() : weapon.damage();
        Integer normal = null;
        Integer longRange = null;
        if (rangedAttack && weapon.range() != null) {
            normal = weapon.range().normalFt();
            longRange = weapon.range().longFt();
        } else if (rangedAttack) {
            // Data without a range (shouldn't happen for ranged/thrown weapons): fall back to the improvised range.
            normal = IMPROVISED_NORMAL_RANGE_FT;
            longRange = IMPROVISED_LONG_RANGE_FT;
        }
        return new AttackProfile(name, attackBonus, dice, mod + tier, weapon.damageType(), rangedAttack, normal,
            longRange);
    }

    /**
     * Ability modifier for a weapon attack: ranged weapons DEX, melee STR (also when thrown, SRD L20386-20391);
     * Finesse the higher of the two, used for both attack and damage (SRD L20326-20329).
     */
    private static int abilityModifier(WeaponDefinition weapon, boolean rangedWeapon, AbilityScores scores) {
        int str = scores.modifier(Ability.STR);
        int dex = scores.modifier(Ability.DEX);
        if (weapon.has(WeaponProperty.FINESSE)) return Math.max(str, dex);
        return rangedWeapon ? dex : str;
    }

    /** Unarmed Strike (SRD L34496-34509): STR mod + pb to hit, damage 1 + STR mod bludgeoning (no dice). */
    public static AttackProfile unarmedStrike(AbilityScores scores, int proficiencyBonus) {
        Objects.requireNonNull(scores, "scores");
        int str = scores.modifier(Ability.STR);
        return new AttackProfile("Unarmed Strike", str + proficiencyBonus, UNARMED_DAMAGE, str, "bludgeoning", false,
            null, null);
    }

    /**
     * Improvised weapon (SRD L33632-33650): no proficiency bonus, 1d4 of {@code damageType}, STR (throw: range 20/60).
     */
    public static AttackProfile improvised(String name, String damageType, AbilityScores scores, boolean thrown) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(damageType, "damageType");
        Objects.requireNonNull(scores, "scores");
        int str = scores.modifier(Ability.STR);
        return new AttackProfile(name, str, IMPROVISED_DAMAGE, str, damageType, thrown,
            thrown ? IMPROVISED_NORMAL_RANGE_FT : null, thrown ? IMPROVISED_LONG_RANGE_FT : null);
    }

    /**
     * A stat block attack (docs/data-format.md L100-101): attack bonus = {@code toHit} if given, else pb + ability
     * modifier (0 without an ability); damage = {@code damage} + ability modifier (0 without an ability).
     *
     * @param abilityModifier the creature's modifier for the attack's ability, null if the attack has no ability
     */
    public static AttackProfile creatureAttack(String name, boolean ranged, Integer abilityModifier, Integer toHit,
                                               DiceExpression damage, String damageType, int proficiencyBonus,
                                               Integer normalRangeFeet, Integer longRangeFeet) {
        int mod = abilityModifier == null ? 0 : abilityModifier;
        int attackBonus = toHit != null ? toHit : proficiencyBonus + mod;
        return new AttackProfile(name, attackBonus, damage, mod, damageType, ranged,
            ranged ? normalRangeFeet : null, ranged ? longRangeFeet : null);
    }
}
