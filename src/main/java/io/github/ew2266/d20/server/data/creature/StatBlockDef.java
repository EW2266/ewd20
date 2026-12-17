package io.github.ew2266.d20.server.data.creature;

import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.rules.sheet.AbilityScores;
import io.github.ew2266.d20.rules.sheet.DamageModifiers;
import io.github.ew2266.d20.rules.sheet.Skill;
import io.github.ew2266.d20.rules.sheet.StatBlock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable definition read from one {@code stat_block/*.json} file (contract: docs/data-format.md). Values the
 * {@link StatBlock} can hold are mapped by {@link #toStatBlock}; the rest (attacks, traits, condition immunities,
 * tags, creature type, notes, source) stay here as opaque data. Plain Java, no Minecraft types.
 * <p>
 * Nullable: {@code variant} (base file), {@code srdCreature}, {@code speedByHeld}, {@code legendary},
 * {@code notes}, {@code source}.
 */
public record StatBlockDef(
    String entityId,
    String variant,
    String srdCreature,
    int level,
    String maxHpLevel1,
    String creatureType,
    List<String> tags,
    int armorClass,
    int speedFeet,
    SpeedByHeld speedByHeld,
    Map<Ability, Integer> abilityModifiers,
    AbilityScores abilityScores,
    int proficiencyBonus,
    String challengeRatingText,
    double challengeRating,
    int initiativeBonus,
    Set<Ability> saveProficiencies,
    Map<Skill, Integer> skills,
    int passivePerception,
    DamageModifiers damageModifiers,
    List<String> conditionImmunities,
    int attacksPerAction,
    List<AttackDef> attacks,
    List<TraitDef> traits,
    LegendaryDef legendary,
    String notes,
    String source) {

    /** The only {@code max_hp_level1} value supported: level 1 max HP = the entity's vanilla max health. */
    public static final String MAX_HP_VANILLA = "vanilla";

    public StatBlockDef {
        Objects.requireNonNull(entityId, "entityId");
        Objects.requireNonNull(maxHpLevel1, "maxHpLevel1");
        Objects.requireNonNull(creatureType, "creatureType");
        Objects.requireNonNull(abilityScores, "abilityScores");
        Objects.requireNonNull(challengeRatingText, "challengeRatingText");
        Objects.requireNonNull(damageModifiers, "damageModifiers");
        if (attacksPerAction < 0 || (attacksPerAction == 0 && !attacks.isEmpty())) {
            throw new IllegalArgumentException("attacks_per_action must be >= 1, or 0 with no attacks; got " + attacksPerAction);
        }
        tags = List.copyOf(tags);
        abilityModifiers = Map.copyOf(abilityModifiers);
        saveProficiencies = Set.copyOf(saveProficiencies);
        skills = Map.copyOf(skills);
        conditionImmunities = List.copyOf(conditionImmunities);
        attacks = List.copyOf(attacks);
        traits = List.copyOf(traits);
    }

    public CreatureKey key() {
        return new CreatureKey(entityId, variant);
    }

    /** Fly speed in feet from the {@code fly} trait ("Fly 60 ft."), if the file has one. */
    public java.util.OptionalInt flySpeedFeet() {
        return traitSpeed("fly");
    }

    /** Swim speed in feet from the {@code swim} trait ("Swim 40 ft."), if the file has one. */
    public java.util.OptionalInt swimSpeedFeet() {
        return traitSpeed("swim");
    }

    private static final java.util.regex.Pattern FEET = java.util.regex.Pattern.compile("(\\d+)\\s*ft");

    /** The first "N ft" in the summary of the trait with this id (docs/data-format.md: fly/swim speeds are traits). */
    private java.util.OptionalInt traitSpeed(String id) {
        for (TraitDef t : traits) {
            if (!id.equals(t.id()) || t.summary() == null) continue;
            java.util.regex.Matcher m = FEET.matcher(t.summary());
            if (m.find()) return java.util.OptionalInt.of(Integer.parseInt(m.group(1)));
        }
        return java.util.OptionalInt.empty();
    }

    /** Walking speed for the held item: {@code speed_by_held} when the file has it, else {@code speed_ft}. */
    public int speedFeetFor(boolean rangedWeaponHeld) {
        return speedByHeld != null ? speedByHeld.forHeld(rangedWeaponHeld) : speedFeet;
    }

    /** A NEW stat block with {@code speed_ft} as its speed. */
    public StatBlock toStatBlock(int maxHitPoints) {
        return toStatBlock(maxHitPoints, speedFeet);
    }

    /**
     * Builds a NEW mutable stat block from this definition.
     *
     * @param maxHitPoints level 1 max HP (the caller passes the vanilla max health), >= 1
     * @param speedFeet    walking speed in feet (the caller resolves {@code speed_by_held})
     */
    public StatBlock toStatBlock(int maxHitPoints, int speedFeet) {
        StatBlock.Builder b = StatBlock.builder()
            .level(level)
            .maxHitPoints(maxHitPoints)
            .armorClass(armorClass)
            .speedFeet(speedFeet)
            .abilities(abilityScores)
            .proficiencyBonus(proficiencyBonus) // from the file; never challengeRating(), it would overwrite PB
            .initiativeBonus(initiativeBonus)
            .passivePerception(passivePerception)
            .damageModifiers(damageModifiers)
            // StatBlock requires >= 1; the no-attack files (villager, wandering trader) give 0 with attacks [] (open question).
            .attacksPerAction(Math.max(1, attacksPerAction));
        for (Ability a : saveProficiencies) b.saveProficiency(a);
        skills.forEach(b::skillBonus);
        if (legendary != null) {
            b.legendaryActionsPerRound(legendary.actionsPerRound());
            b.legendaryResistancesPerDay(legendary.resistancesPerDay());
        }
        return b.build();
    }
}
