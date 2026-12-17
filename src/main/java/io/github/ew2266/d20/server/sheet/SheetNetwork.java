package io.github.ew2266.d20.server.sheet;

import io.github.ew2266.d20.D20Mod;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Mod-bus setup: registers the character sheet payloads (main-thread handlers). Lead-owned. */
@EventBusSubscriber(modid = D20Mod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class SheetNetwork {
    private SheetNetwork() { }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(SheetViewPayload.TYPE, SheetViewPayload.STREAM_CODEC,
            (payload, context) -> SyncedSheetState.accept(payload));
        registrar.playToServer(SetAbilityScoresPayload.TYPE, SetAbilityScoresPayload.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer sp) SheetRequests.handleSetScores(sp, payload);
        });
    }
}
