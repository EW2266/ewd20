package io.github.ew2266.d20.server.data.equipment;

import io.github.ew2266.d20.D20Mod;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/** Registers the weapon and armor reload listeners (AddReloadListenerEvent is on the game bus). */
@EventBusSubscriber(modid = D20Mod.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class EquipmentEvents {
    private EquipmentEvents() { }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(EquipmentReloadListener.weapons());
        event.addListener(EquipmentReloadListener.armor());
    }
}
