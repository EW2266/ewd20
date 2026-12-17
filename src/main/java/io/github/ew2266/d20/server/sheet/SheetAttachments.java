package io.github.ew2266.d20.server.sheet;

import net.neoforged.bus.api.IEventBus;

/**
 * Data attachments for player sheets (ability scores, chosen flag), registered from {@code D20Mod}'s constructor.
 * Owned by the sheet worker (W2): put the DeferredRegister here and register it on {@code modBus}.
 */
public final class SheetAttachments {
    private SheetAttachments() { }

    public static void register(IEventBus modBus) {
        // TODO sheet worker (W2)
    }
}
