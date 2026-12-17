package io.github.ew2266.d20.server.service;

import java.util.Objects;

/**
 * Lookup for server subsystems so packages stay decoupled. Implementations register themselves once during
 * mod setup (e.g. in their own {@code FMLCommonSetupEvent} listener); until then the NO_OP versions answer.
 */
public final class D20Services {
    private static volatile CreatureData creatures = CreatureData.NO_OP;
    private static volatile PlayerSheets sheets = PlayerSheets.NO_OP;

    private D20Services() { }

    public static CreatureData creatures() { return creatures; }
    public static PlayerSheets sheets() { return sheets; }

    public static void registerCreatures(CreatureData service) { creatures = Objects.requireNonNull(service); }
    public static void registerSheets(PlayerSheets service) { sheets = Objects.requireNonNull(service); }
}
