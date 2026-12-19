package io.github.ew2266.d20.rules.combat;

import io.github.ew2266.d20.rules.sheet.Ability;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static io.github.ew2266.d20.rules.data.equipment.WeaponProperty.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.ew2266.d20.rules.data.equipment.WeaponCategory;
import io.github.ew2266.d20.rules.data.equipment.WeaponDefinition;
import io.github.ew2266.d20.rules.data.equipment.WeaponProperty;
import io.github.ew2266.d20.rules.dice.DiceExpression;
import io.github.ew2266.d20.rules.sheet.AbilityScores;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WeaponAttacksTest {
    /** STR 16 (+3), DEX 12 (+1). */
    private static final AbilityScores STRONG = AbilityScores.of(16, 12, 10, 10, 10, 10);
    /** STR 8 (-1), DEX 18 (+4). */
    private static final AbilityScores NIMBLE = AbilityScores.of(8, 18, 10, 10, 10, 10);

    private static WeaponDefinition weapon(WeaponCategory cat, String dmg, String type, Set<WeaponProperty> props,
                                           String versatile, WeaponDefinition.Range range) {
        return new WeaponDefinition("ewd20:test", "Test", cat, DiceExpression.parse(dmg), type, props,
            versatile == null ? null : DiceExpression.parse(versatile), range, null, null, null, "test");
    }

    private static final WeaponDefinition LONGSWORD =
        weapon(WeaponCategory.MARTIAL_MELEE, "1d8", "slashing", Set.of(VERSATILE), "1d10", null);
    private static final WeaponDefinition RAPIER =
        weapon(WeaponCategory.MARTIAL_MELEE, "1d8", "piercing", Set.of(FINESSE), null, null);
    private static final WeaponDefinition DAGGER = weapon(WeaponCategory.SIMPLE_MELEE, "1d4", "piercing",
        Set.of(FINESSE, LIGHT, THROWN), null, new WeaponDefinition.Range(20, 60));
    private static final WeaponDefinition TRIDENT = weapon(WeaponCategory.MARTIAL_MELEE, "1d8", "piercing",
        Set.of(THROWN, VERSATILE), "1d10", new WeaponDefinition.Range(20, 60));
    private static final WeaponDefinition LONGBOW = weapon(WeaponCategory.MARTIAL_RANGED, "1d8", "piercing",
        Set.of(AMMUNITION, HEAVY, TWO_HANDED), null, new WeaponDefinition.Range(150, 600));
    private static final WeaponDefinition DART = weapon(WeaponCategory.SIMPLE_RANGED, "1d4", "piercing",
        Set.of(FINESSE, THROWN), null, new WeaponDefinition.Range(20, 60));
    private static final WeaponDefinition HOE =
        weapon(WeaponCategory.IMPROVISED, "1d4", "slashing", Set.of(), null, null);
    private static final WeaponDefinition UNARMED =
        weapon(WeaponCategory.UNARMED, "1", "bludgeoning", Set.of(), null, null);

    @Test
    void meleeUsesStrengthPlusProficiency() {
        AttackProfile p = WeaponAttacks.forWeapon("Iron Sword", LONGSWORD, 0, STRONG, 2, true, false, false);
        assertEquals("Iron Sword", p.name());
        assertEquals(5, p.attackBonus());
        assertEquals(3, p.damageBonus());
        assertEquals(DiceExpression.parse("1d8"), p.damage());
        assertEquals("slashing", p.damageType());
        assertFalse(p.ranged());
        assertNull(p.normalRangeFeet());
        assertNull(p.longRangeFeet());
    }

    @Test
    void notProficientDropsOnlyProficiency() {
        AttackProfile p = WeaponAttacks.forWeapon("Sword", LONGSWORD, 0, STRONG, 2, false, false, false);
        assertEquals(3, p.attackBonus());
        assertEquals(3, p.damageBonus());
    }

    @Test
    void tierAddsToAttackAndDamage() {
        AttackProfile p = WeaponAttacks.forWeapon("Netherite Sword", LONGSWORD, 4, STRONG, 2, true, false, false);
        assertEquals(9, p.attackBonus());
        assertEquals(7, p.damageBonus());
        AttackProfile bow = WeaponAttacks.forWeapon("Bow", LONGBOW, 2, NIMBLE, 3, true, false, false);
        assertEquals(4 + 3 + 2, bow.attackBonus());
        assertEquals(4 + 2, bow.damageBonus());
    }

    @Test
    void versatileUsesBiggerDieOnlyWithOtherHandFree() {
        assertEquals(DiceExpression.parse("1d10"),
            WeaponAttacks.forWeapon("Sword", LONGSWORD, 0, STRONG, 2, true, true, false).damage());
        assertEquals(DiceExpression.parse("1d8"),
            WeaponAttacks.forWeapon("Sword", LONGSWORD, 0, STRONG, 2, true, false, false).damage());
    }

    @Test
    void nonVersatileIgnoresOtherHandFree() {
        assertEquals(DiceExpression.parse("1d8"),
            WeaponAttacks.forWeapon("Rapier", RAPIER, 0, STRONG, 2, true, true, false).damage());
    }

    @Test
    void finessePicksHigherModifierForBoth() {
        AttackProfile nimble = WeaponAttacks.forWeapon("Rapier", RAPIER, 0, NIMBLE, 2, true, false, false);
        assertEquals(6, nimble.attackBonus());
        assertEquals(4, nimble.damageBonus());
        AttackProfile strong = WeaponAttacks.forWeapon("Rapier", RAPIER, 0, STRONG, 2, true, false, false);
        assertEquals(5, strong.attackBonus());
        assertEquals(3, strong.damageBonus());
    }

    @Test
    void nonFinesseMeleeUsesStrengthEvenIfDexHigher() {
        AttackProfile p = WeaponAttacks.forWeapon("Sword", LONGSWORD, 0, NIMBLE, 2, true, false, false);
        assertEquals(1, p.attackBonus());
        assertEquals(-1, p.damageBonus());
    }

    @Test
    void rangedWeaponUsesDexterityAndRange() {
        AttackProfile p = WeaponAttacks.forWeapon("Bow", LONGBOW, 0, STRONG, 2, true, true, false);
        assertTrue(p.ranged());
        assertEquals(3, p.attackBonus());
        assertEquals(1, p.damageBonus());
        assertEquals(150, p.normalRangeFeet());
        assertEquals(600, p.longRangeFeet());
        assertEquals(DiceExpression.parse("1d8"), p.damage());
    }

    @Test
    void thrownMeleeWeaponKeepsMeleeAbilityAndUsesItsRange() {
        AttackProfile p = WeaponAttacks.forWeapon("Trident", TRIDENT, 2, STRONG, 2, true, true, true);
        assertTrue(p.ranged());
        assertEquals(3 + 2 + 2, p.attackBonus());
        assertEquals(3 + 2, p.damageBonus());
        assertEquals(20, p.normalRangeFeet());
        assertEquals(60, p.longRangeFeet());
        // Versatile die is for melee attacks only.
        assertEquals(DiceExpression.parse("1d8"), p.damage());
    }

    @Test
    void tridentInMeleeIsVersatileMelee() {
        AttackProfile p = WeaponAttacks.forWeapon("Trident", TRIDENT, 2, STRONG, 2, true, true, false);
        assertFalse(p.ranged());
        assertNull(p.normalRangeFeet());
        assertEquals(DiceExpression.parse("1d10"), p.damage());
    }

    @Test
    void thrownFinesseWeaponUsesHigherModifier() {
        AttackProfile p = WeaponAttacks.forWeapon("Dagger", DAGGER, 0, NIMBLE, 2, true, false, true);
        assertTrue(p.ranged());
        assertEquals(6, p.attackBonus());
        assertEquals(4, p.damageBonus());
    }

    @Test
    void dartIsRangedWithOrWithoutThrownFlag() {
        AttackProfile a = WeaponAttacks.forWeapon("Dart", DART, 0, NIMBLE, 2, true, false, false);
        AttackProfile b = WeaponAttacks.forWeapon("Dart", DART, 0, NIMBLE, 2, true, false, true);
        assertEquals(a, b);
        assertTrue(a.ranged());
        assertEquals(6, a.attackBonus());
        assertEquals(20, a.normalRangeFeet());
    }

    @Test
    void throwingMeleeWeaponWithoutThrownIsImprovised() {
        AttackProfile p = WeaponAttacks.forWeapon("Iron Sword", LONGSWORD, 2, STRONG, 2, true, true, true);
        assertTrue(p.ranged());
        assertEquals(3 + 2, p.attackBonus()); // no proficiency, tier still added
        assertEquals(3 + 2, p.damageBonus());
        assertEquals(DiceExpression.parse("1d4"), p.damage());
        assertEquals("slashing", p.damageType());
        assertEquals(20, p.normalRangeFeet());
        assertEquals(60, p.longRangeFeet());
    }

    @Test
    void rangedWeaponIgnoresThrownFlag() {
        AttackProfile shot = WeaponAttacks.forWeapon("Bow", LONGBOW, 1, NIMBLE, 2, true, false, false);
        AttackProfile flagged = WeaponAttacks.forWeapon("Bow", LONGBOW, 1, NIMBLE, 2, true, false, true);
        assertEquals(shot, flagged);
        assertEquals(4 + 2 + 1, flagged.attackBonus());
        assertEquals(DiceExpression.parse("1d8"), flagged.damage());
        assertEquals(150, flagged.normalRangeFeet());
    }

    @Test
    void improvisedCategoryNeverAddsProficiency() {
        AttackProfile p = WeaponAttacks.forWeapon("Iron Hoe", HOE, 0, STRONG, 2, true, true, false);
        assertFalse(p.ranged());
        assertEquals(3, p.attackBonus());
        assertEquals(3, p.damageBonus());
        assertEquals(DiceExpression.parse("1d4"), p.damage());
        assertEquals("slashing", p.damageType());
        AttackProfile thrown = WeaponAttacks.forWeapon("Iron Hoe", HOE, 0, STRONG, 2, true, false, true);
        assertTrue(thrown.ranged());
        assertEquals(20, thrown.normalRangeFeet());
        assertEquals(60, thrown.longRangeFeet());
    }

    @Test
    void unarmedCategoryMatchesUnarmedStrike() {
        AttackProfile fromData = WeaponAttacks.forWeapon("Unarmed Strike", UNARMED, 0, STRONG, 2, false, true, false);
        assertEquals(WeaponAttacks.unarmedStrike(STRONG, 2), fromData);
    }

    @Test
    void unarmedStrike() {
        AttackProfile p = WeaponAttacks.unarmedStrike(STRONG, 3);
        assertEquals("Unarmed Strike", p.name());
        assertEquals(6, p.attackBonus());
        assertTrue(p.damage().dice().isEmpty());
        assertEquals(1, p.damage().modifier());
        assertEquals(3, p.damageBonus());
        assertEquals("bludgeoning", p.damageType());
        assertFalse(p.ranged());
        // Weak creature: 1 + (-1) = 0 (resolver clamps at 0 anyway).
        AttackProfile weak = WeaponAttacks.unarmedStrike(AbilityScores.of(6, 10, 10, 10, 10, 10), 2);
        assertEquals(0, weak.attackBonus());
        assertEquals(-2, weak.damageBonus());
    }

    @Test
    void improvisedBuilder() {
        AttackProfile p = WeaponAttacks.improvised("Stick", "bludgeoning", STRONG, false);
        assertEquals("Stick", p.name());
        assertEquals(3, p.attackBonus());
        assertEquals(3, p.damageBonus());
        assertEquals(DiceExpression.parse("1d4"), p.damage());
        assertFalse(p.ranged());
        assertNull(p.normalRangeFeet());
        AttackProfile t = WeaponAttacks.improvised("Bow", "bludgeoning", NIMBLE, true);
        assertTrue(t.ranged());
        assertEquals(-1, t.attackBonus());
        assertEquals(20, t.normalRangeFeet());
        assertEquals(60, t.longRangeFeet());
    }

    @Test
    void creatureAttackComputedToHit() {
        DiceExpression d = DiceExpression.parse("1d6");
        AttackProfile p = WeaponAttacks.creatureAttack("Slam", false, 3, null, d, "bludgeoning", 2, null, null);
        assertEquals(5, p.attackBonus());
        assertEquals(3, p.damageBonus());
        assertEquals(d, p.damage());
        assertEquals("Slam", p.name());
        assertFalse(p.ranged());
    }

    @Test
    void creatureAttackFixedToHitStillAddsAbilityToDamage() {
        AttackProfile p = WeaponAttacks.creatureAttack("Bite", false, 2, 7, DiceExpression.parse("2d6"), "piercing", 2,
            null, null);
        assertEquals(7, p.attackBonus());
        assertEquals(2, p.damageBonus());
    }

    @Test
    void creatureAttackWithoutAbility() {
        AttackProfile p = WeaponAttacks.creatureAttack("Sting", false, null, null, DiceExpression.parse("1"), "poison", 2,
            null, null);
        assertEquals(2, p.attackBonus());
        assertEquals(0, p.damageBonus());
        AttackProfile fixed = WeaponAttacks.creatureAttack("Sting", false, null, 4, DiceExpression.parse("1d4"), "poison",
            2, null, null);
        assertEquals(4, fixed.attackBonus());
        assertEquals(0, fixed.damageBonus());
    }

    @Test
    void creatureRangedAttackKeepsRanges() {
        AttackProfile p = WeaponAttacks.creatureAttack("Shortbow", true, 2, null, DiceExpression.parse("1d6"), "piercing",
            2, 80, 320);
        assertTrue(p.ranged());
        assertEquals(80, p.normalRangeFeet());
        assertEquals(320, p.longRangeFeet());
        assertEquals(4, p.attackBonus());
    }

    @Test
    void creatureNegativeModifier() {
        AttackProfile p = WeaponAttacks.creatureAttack("Peck", false, -2, null, DiceExpression.parse("1d4"), "piercing",
            2, null, null);
        assertEquals(0, p.attackBonus());
        assertEquals(-2, p.damageBonus());
    }

    @Test
    void endToEndCritWithTieredSword() {
        // Diamond sword (tier 3), STR +3, PB 2, two hands: +8 to hit, 1d10+6; crit rolls 2d10 + 6.
        AttackProfile p = WeaponAttacks.forWeapon("Diamond Sword", LONGSWORD, 3, STRONG, 2, true, true, false);
        ScriptedRng rng = new ScriptedRng(20, 7, 4);
        AttackResult r = AttackResolver.resolve(rng, p, io.github.ew2266.d20.rules.dice.RollMode.NORMAL, 18,
            io.github.ew2266.d20.rules.sheet.DamageModifiers.NONE);
        assertEquals(28, r.roll().total());
        assertEquals(17, r.damageDealt());
        assertEquals(java.util.List.of(20, 10, 10), rng.sidesAsked);
    }

    // ---- two-weapon fighting (SRD 5.2.1 "Light", srd-5.2.1.txt L20340-20349) ---------------------------------------

    private static final WeaponDefinition SHORTSWORD =
        weapon(WeaponCategory.MARTIAL_MELEE, "1d6", "piercing", Set.of(FINESSE, LIGHT), null, null);
    private static final WeaponDefinition HANDAXE = weapon(WeaponCategory.SIMPLE_MELEE, "1d6", "slashing",
        Set.of(LIGHT, THROWN), null, new WeaponDefinition.Range(20, 60));

    @Test
    void offHandAttackNeedsLightInBothHands() {
        assertTrue(WeaponAttacks.canMakeOffHandAttack(SHORTSWORD, DAGGER));
        assertTrue(WeaponAttacks.canMakeOffHandAttack(HANDAXE, SHORTSWORD));
        assertFalse(WeaponAttacks.canMakeOffHandAttack(LONGSWORD, DAGGER), "main hand not Light");
        assertFalse(WeaponAttacks.canMakeOffHandAttack(DAGGER, LONGSWORD), "off hand not Light");
        assertFalse(WeaponAttacks.canMakeOffHandAttack(DAGGER, UNARMED), "unarmed strike is not Light");
        assertFalse(WeaponAttacks.canMakeOffHandAttack(DAGGER, null), "no weapon data");
        assertFalse(WeaponAttacks.canMakeOffHandAttack(null, DAGGER), "no weapon data");
    }

    @Test
    void meleeDamageAbilityMatchesForWeapon() {
        assertEquals(3, WeaponAttacks.meleeDamageAbilityModifier(LONGSWORD, STRONG));
        assertEquals(4, WeaponAttacks.meleeDamageAbilityModifier(SHORTSWORD, NIMBLE), "finesse: higher of STR/DEX");
        assertEquals(-1, WeaponAttacks.meleeDamageAbilityModifier(LONGBOW, NIMBLE), "bow bash: improvised, STR");
        assertEquals(-1, WeaponAttacks.meleeDamageAbilityModifier(DART, NIMBLE), "ranged weapon in melee: STR");
        assertEquals(3, WeaponAttacks.meleeDamageAbilityModifier(HOE, STRONG));
        assertEquals(3, WeaponAttacks.meleeDamageAbilityModifier(UNARMED, STRONG));
        assertEquals(-1, WeaponAttacks.meleeDamageAbilityModifier(null, NIMBLE), "no data: improvised, STR");
        for (WeaponDefinition w : new WeaponDefinition[] {LONGSWORD, SHORTSWORD, DAGGER}) {
            for (AbilityScores s : new AbilityScores[] {STRONG, NIMBLE}) {
                AttackProfile p = WeaponAttacks.forWeapon("W", w, 2, s, 2, true, false, false);
                assertEquals(p.damageBonus() - 2, WeaponAttacks.meleeDamageAbilityModifier(w, s), w.srdName());
            }
        }
    }

    @Test
    void offHandDamageDropsOnlyPositiveModifier() {
        AttackProfile strong = WeaponAttacks.forWeapon("Shortsword", SHORTSWORD, 2, STRONG, 2, true, false, false);
        AttackProfile off = WeaponAttacks.offHandAttack(strong, 3);
        assertEquals(2, off.damageBonus(), "+3 STR dropped, tier 2 kept");
        assertEquals(strong.attackBonus(), off.attackBonus(), "attack roll unchanged");
        assertEquals(strong.damage(), off.damage());

        AttackProfile weak = WeaponAttacks.forWeapon("Club", LONGSWORD, 0, NIMBLE, 2, true, false, false);
        assertEquals(weak, WeaponAttacks.offHandAttack(weak, -1), "a negative modifier still applies");
        assertEquals(weak, WeaponAttacks.offHandAttack(weak, 0));
    }

    @Test
    void heavyNeedsThirteen() {
        AbilityScores base = AbilityScores.of(10, 10, 10, 10, 10, 10);
        Ability dex = Ability.DEX;
        Ability str = Ability.STR;
        assertTrue(WeaponAttacks.heavyDisadvantage(LONGBOW, base.with(dex, 12)), "ranged: DEX 12");
        assertFalse(WeaponAttacks.heavyDisadvantage(LONGBOW, base.with(dex, 13)), "ranged: DEX 13, STR doesn't matter");
        WeaponDefinition greatsword =
            weapon(WeaponCategory.MARTIAL_MELEE, "2d6", "slashing", Set.of(HEAVY, TWO_HANDED), null, null);
        assertTrue(WeaponAttacks.heavyDisadvantage(greatsword, base.with(dex, 18).with(str, 12)), "melee: STR 12");
        assertFalse(WeaponAttacks.heavyDisadvantage(greatsword, base.with(str, 13)), "melee: STR 13");
        assertFalse(WeaponAttacks.heavyDisadvantage(LONGSWORD, base), "not Heavy");
        assertFalse(WeaponAttacks.heavyDisadvantage(null, base), "no data");
    }
}
