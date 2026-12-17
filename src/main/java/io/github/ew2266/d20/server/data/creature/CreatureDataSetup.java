package io.github.ew2266.d20.server.data.creature;

import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.server.service.D20Services;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

/** Mod-bus setup: registers the stat block registry as the {@code CreatureData} service. */
@EventBusSubscriber(modid = D20Mod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class CreatureDataSetup {
    private CreatureDataSetup() { }

    @SubscribeEvent
    public static void onCommonSetup(FMLCommonSetupEvent event) {
        D20Services.registerCreatures(CreatureRegistry.INSTANCE);
    }
}
