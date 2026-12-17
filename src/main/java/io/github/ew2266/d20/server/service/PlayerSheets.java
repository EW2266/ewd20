package io.github.ew2266.d20.server.service;

import io.github.ew2266.d20.rules.combat.AttackProfile;
import io.github.ew2266.d20.rules.combat.WeaponAttacks;
import io.github.ew2266.d20.rules.data.equipment.WeaponDefinition;
import io.github.ew2266.d20.rules.sheet.AbilityScores;
import io.github.ew2266.d20.rules.sheet.CharacterSheet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Player character sheets on the server. Implemented by {@code server.sheet} (persistent ability scores + derived
 * values); used by {@code server.combat} for attack rolls and AC. Lead-owned contract.
 */
public interface PlayerSheets {
    /**
     * A fresh sheet for the player as they are right now: level 1, their ability scores, proficiency bonus, Armor
     * Class from worn armor/shield and DEX ({@code EquipmentRegistry.armorFor}), speed in feet (30 minus any heavy
     * armor Str penalty), max HP = vanilla max health (design.md "HP and levels"), damage modifiers (none for now).
     */
    CharacterSheet sheetFor(ServerPlayer player);

    /**
     * Weapon proficiency. Provisional lead decision 2026-12-16 (no classes yet, to confirm with the user): every
     * player is proficient with all Simple and Martial weapons; improvised weapons never get the proficiency bonus.
     */
    boolean isProficient(ServerPlayer player, WeaponDefinition weapon);

    /**
     * The player's attack with {@code weapon} (an empty stack = Unarmed Strike), as both the sheet's attack lines and
     * the combat resolver use it, so they always agree: {@code EquipmentRegistry.weaponFor} → weapon + tier (improvised
     * when it maps to one), ability scores, proficiency bonus, {@link #isProficient}, versatile when the other hand is
     * empty. {@code thrown}: the weapon is thrown. Enchantment bonuses are NOT included (combat adds them on a hit).
     */
    AttackProfile attackWith(ServerPlayer player, ItemStack weapon, boolean thrown);

    PlayerSheets NO_OP = new PlayerSheets() {
        @Override
        public CharacterSheet sheetFor(ServerPlayer player) {
            return CharacterSheet.builder().level(1).abilities(AbilityScores.AVERAGE).armorClass(10).speedFeet(30)
                .maxHitPoints(Math.max(1, (int) Math.ceil(player.getMaxHealth()))).build();
        }

        @Override
        public boolean isProficient(ServerPlayer player, WeaponDefinition weapon) { return false; }

        @Override
        public AttackProfile attackWith(ServerPlayer player, ItemStack weapon, boolean thrown) {
            return WeaponAttacks.unarmedStrike(AbilityScores.AVERAGE, 2);
        }
    };
}
