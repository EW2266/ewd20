package io.github.ew2266.d20.server.sheet;

import io.github.ew2266.d20.rules.combat.AttackProfile;
import io.github.ew2266.d20.rules.combat.WeaponAttacks;
import io.github.ew2266.d20.rules.data.equipment.ArmorResult;
import io.github.ew2266.d20.rules.data.equipment.WeaponCategory;
import io.github.ew2266.d20.rules.data.equipment.WeaponDefinition;
import io.github.ew2266.d20.rules.data.equipment.WeaponMatch;
import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.rules.sheet.AbilityScores;
import io.github.ew2266.d20.rules.sheet.CharacterSheet;
import io.github.ew2266.d20.rules.sheet.ProficiencyBonus;
import io.github.ew2266.d20.server.data.equipment.EquipmentRegistry;
import io.github.ew2266.d20.server.service.PlayerSheets;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * The {@link PlayerSheets} service: ability scores from the {@link SheetAttachments#SHEET} attachment, everything else
 * derived from the player's current state. Registered in {@link SheetSetup}.
 */
public final class PlayerSheetService implements PlayerSheets {
    public static final PlayerSheetService INSTANCE = new PlayerSheetService();

    /** No classes or levelling yet: every player is level 1. */
    public static final int LEVEL = 1;
    /** Fallback damage type for an improvised attack when the weapon data is missing. */
    private static final String IMPROVISED_FALLBACK_TYPE = "bludgeoning";
    private static final Set<String> IMPROVISED_IDS = Set.of(EquipmentRegistry.IMPROVISED_SHOVEL,
        EquipmentRegistry.IMPROVISED_HOE, EquipmentRegistry.IMPROVISED_OTHER);

    private PlayerSheetService() { }

    // ---- stored data ----

    public static StoredSheet stored(ServerPlayer player) {
        return player.getData(SheetAttachments.SHEET);
    }

    public static AbilityScores scores(ServerPlayer player) {
        return stored(player).scores();
    }

    /** Stores a (validated) assignment and marks the scores as chosen. */
    static void store(ServerPlayer player, AbilityScores scores) {
        player.setData(SheetAttachments.SHEET, new StoredSheet(scores, true));
    }

    public static int proficiencyBonus() {
        return ProficiencyBonus.forLevel(LEVEL);
    }

    /** The armor rule for what the player wears and holds now. */
    public static ArmorResult armor(ServerPlayer player, AbilityScores scores) {
        return EquipmentRegistry.armorFor(player, scores.modifier(Ability.DEX), scores.score(Ability.STR));
    }

    // ---- PlayerSheets ----

    @Override
    public CharacterSheet sheetFor(ServerPlayer player) {
        AbilityScores scores = scores(player);
        ArmorResult armor = armor(player, scores);
        int maxHp = Math.max(1, (int) Math.ceil(player.getMaxHealth()));
        CharacterSheet sheet = CharacterSheet.builder()
            .level(LEVEL)
            .abilities(scores)
            .armorClass(armor.armorClass())
            .speedFeet(Math.max(0, CharacterSheet.DEFAULT_SPEED_FEET - armor.speedPenaltyFt()))
            .maxHitPoints(maxHp)
            .build();
        // The builder starts at full HP; vanilla health (rounded up) is the current HP (design.md "HP and levels").
        int current = Math.max(0, Math.min(maxHp, (int) Math.ceil(player.getHealth())));
        if (current < maxHp) sheet.applyDamage(maxHp - current, "none");
        return sheet;
    }

    /**
     * User decision 2026-12-16: every player is proficient with all Simple and Martial weapons; improvised weapons
     * never. Unarmed Strike counts as proficient too (everyone adds the proficiency bonus to it, SRD L34496-34509;
     * {@code WeaponAttacks.unarmedStrike} adds it itself).
     */
    @Override
    public boolean isProficient(ServerPlayer player, WeaponDefinition weapon) {
        if (weapon == null) return false;
        return switch (weapon.category()) {
            case SIMPLE_MELEE, SIMPLE_RANGED, MARTIAL_MELEE, MARTIAL_RANGED, UNARMED -> true;
            case IMPROVISED -> false;
        };
    }

    @Override
    public AttackProfile attackWith(ServerPlayer player, ItemStack weapon, boolean thrown) {
        AbilityScores scores = scores(player);
        int pb = proficiencyBonus();
        ItemStack stack = weapon == null ? ItemStack.EMPTY : weapon;
        if (stack.isEmpty()) return WeaponAttacks.unarmedStrike(scores, pb);
        String name = stack.getHoverName().getString();
        WeaponMatch match = EquipmentRegistry.weaponFor(stack);
        if (match == null) {
            // The fallback weapon file is missing from the loaded data: treat the item as improvised.
            return WeaponAttacks.improvised(name, IMPROVISED_FALLBACK_TYPE, scores, thrown);
        }
        WeaponDefinition def = match.weapon();
        if (def.category() == WeaponCategory.UNARMED || EquipmentRegistry.UNARMED_STRIKE.equals(def.id())) {
            return WeaponAttacks.unarmedStrike(scores, pb);
        }
        if (def.category() == WeaponCategory.IMPROVISED || IMPROVISED_IDS.contains(def.id())) {
            return WeaponAttacks.improvised(name, def.damageType(), scores, thrown);
        }
        boolean rangedCategory = def.category() == WeaponCategory.SIMPLE_RANGED
            || def.category() == WeaponCategory.MARTIAL_RANGED;
        if (rangedCategory && thrown) {
            // Lead rule 2026-12-16: hurling a bow/crossbow is an improvised bludgeoning throw. Without {@code thrown}
            // a ranged weapon gives its normal shot (also for the sheet line); combat (W4) turns a melee swing with a
            // ranged weapon into an improvised attack itself.
            return WeaponAttacks.improvised(name, IMPROVISED_FALLBACK_TYPE, scores, true);
        }
        return WeaponAttacks.forWeapon(name, def, match.tier(), scores, pb, isProficient(player, def),
            otherHandFree(player, stack), thrown);
    }

    /** The hand not holding {@code stack} is empty (the off hand, unless the stack is the off-hand item itself). */
    private static boolean otherHandFree(ServerPlayer player, ItemStack stack) {
        ItemStack other = stack == player.getOffhandItem() ? player.getMainHandItem() : player.getOffhandItem();
        return other.isEmpty();
    }
}
