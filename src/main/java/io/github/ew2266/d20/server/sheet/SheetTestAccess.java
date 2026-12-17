package io.github.ew2266.d20.server.sheet;

import net.minecraft.server.level.ServerPlayer;

/** Package internals for the sheet GameTests ({@code gametest.sheet}). Not for gameplay code. */
public final class SheetTestAccess {
    private SheetTestAccess() { }

    public static SheetViewPayload lastPushed(ServerPlayer player) { return SheetSync.lastPushed(player); }

    public static void markInCombat(ServerPlayer player) { SheetCombatTracker.markInCombat(player); }

    /** Writes the player's stored sheet to NBT and reads it back. */
    public static StoredSheet roundTrip(ServerPlayer player) {
        var provider = player.registryAccess();
        return StoredSheet.SERIALIZER.read(player, StoredSheet.SERIALIZER.write(PlayerSheetService.stored(player), provider),
            provider);
    }
}
