package io.github.ew2266.d20.server.service;

import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Lookup for server subsystems so packages stay decoupled. Implementations register themselves once during
 * mod setup (e.g. in their own {@code FMLCommonSetupEvent} listener); until then the NO_OP versions answer.
 */
public final class D20Services {
    private static volatile CreatureData creatures = CreatureData.NO_OP;
    private static volatile PlayerSheets sheets = PlayerSheets.NO_OP;
    private static volatile Predicate<ServerPlayer> inEncounter = p -> false;
    private static volatile Predicate<Entity> dodging = e -> false;
    private static volatile Predicate<Entity> offHandAttack = e -> false;

    private D20Services() { }

    public static CreatureData creatures() { return creatures; }
    public static PlayerSheets sheets() { return sheets; }

    public static void registerCreatures(CreatureData service) { creatures = Objects.requireNonNull(service); }
    public static void registerSheets(PlayerSheets service) { sheets = Objects.requireNonNull(service); }

    /** True while the player is in a turn-based encounter of an integrated mod (EW's Battle Map); false otherwise. */
    public static boolean inEncounter(ServerPlayer player) { return inEncounter.test(player); }
    public static void registerEncounterCheck(Predicate<ServerPlayer> check) { inEncounter = Objects.requireNonNull(check); }

    /**
     * True while the creature is Dodging (an integrated mod's Dodge action, EW's Battle Map); attacks against it have
     * Disadvantage (SRD 5.2.1 Rules Glossary "Dodge [Action]"). False by default.
     */
    public static boolean isDodging(Entity entity) { return dodging.test(entity); }

    /** Installs the Dodge check; returns the previous one (GameTests put it back afterwards). */
    public static Predicate<Entity> registerDodgeCheck(Predicate<Entity> check) {
        Predicate<Entity> previous = dodging;
        dodging = Objects.requireNonNull(check);
        return previous;
    }

    /**
     * True while {@code attacker} is making its off-hand (two-weapon fighting) attack; the attack then adds no positive
     * ability modifier to damage (SRD 5.2.1 Weapons, "Light" property). False by default.
     */
    public static boolean isOffHandAttack(Entity attacker) { return offHandAttack.test(attacker); }

    /** Installs the off-hand attack check; returns the previous one (GameTests put it back afterwards). */
    public static Predicate<Entity> registerOffHandAttackCheck(Predicate<Entity> check) {
        Predicate<Entity> previous = offHandAttack;
        offHandAttack = Objects.requireNonNull(check);
        return previous;
    }
}
