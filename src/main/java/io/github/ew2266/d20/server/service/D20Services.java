package io.github.ew2266.d20.server.service;

import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;

/**
 * Lookup for server subsystems so packages stay decoupled. Implementations register themselves once during
 * mod setup (e.g. in their own {@code FMLCommonSetupEvent} listener); until then the NO_OP versions answer.
 */
public final class D20Services {
    private static volatile CreatureData creatures = CreatureData.NO_OP;
    private static volatile PlayerSheets sheets = PlayerSheets.NO_OP;
    private static volatile Predicate<ServerPlayer> inEncounter = p -> false;

    private D20Services() { }

    public static CreatureData creatures() { return creatures; }
    public static PlayerSheets sheets() { return sheets; }

    public static void registerCreatures(CreatureData service) { creatures = Objects.requireNonNull(service); }
    public static void registerSheets(PlayerSheets service) { sheets = Objects.requireNonNull(service); }

    /** True while the player is in a turn-based encounter of an integrated mod (EW's Battle Map); false otherwise. */
    public static boolean inEncounter(ServerPlayer player) { return inEncounter.test(player); }
    public static void registerEncounterCheck(Predicate<ServerPlayer> check) { inEncounter = Objects.requireNonNull(check); }
}
