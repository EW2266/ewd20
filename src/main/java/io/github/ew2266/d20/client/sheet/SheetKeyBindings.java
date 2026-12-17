package io.github.ew2266.d20.client.sheet;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.server.sheet.SyncedSheetState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

/**
 * "Character sheet" key binding (default K; vanilla binds no key 75, Options.java:506-541) in the "EW's D20"
 * category. A category not in KeyMapping.CATEGORY_SORT_ORDER (KeyMapping.java:28) sorts after the vanilla ones by
 * its translated name (KeyMapping.java:139-146). Also resets the synced sheet on disconnect.
 */
public final class SheetKeyBindings {
    public static final String CATEGORY = "key.categories.ewd20";

    // NeoForge constructor with a conflict context: KeyMapping.java:222.
    public static final KeyMapping OPEN_SHEET = new KeyMapping("key.ewd20.character_sheet", KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM, InputConstants.KEY_K, CATEGORY);

    private SheetKeyBindings() { }

    @EventBusSubscriber(modid = D20Mod.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() { }

        @SubscribeEvent
        public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
            event.register(OPEN_SHEET); // RegisterKeyMappingsEvent.java:35
        }
    }

    @EventBusSubscriber(modid = D20Mod.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        private GameEvents() { }

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            // Always drain the click queue (KeyMapping.java:110) so presses don't pile up.
            while (OPEN_SHEET.consumeClick()) {
                if (mc.player != null && mc.screen == null) mc.setScreen(new CharacterSheetScreen());
            }
        }

        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            SyncedSheetState.reset();
        }
    }
}
