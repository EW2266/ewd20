package io.github.ew2266.d20;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import io.github.ew2266.d20.server.sheet.SheetAttachments;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

/**
 * EW's D20: rules compatible with fifth edition (SRD 5.2.1, CC-BY-4.0) for Minecraft combat. Works on its own;
 * integrates with EW's Battle Map through that mod's public API when it is installed ({@code compat.battlemap}).
 */
@Mod(D20Mod.MODID)
public final class D20Mod {
    public static final String MODID = "ewd20";
    public static final Logger LOGGER = LogUtils.getLogger();

    public D20Mod(IEventBus modBus, ModContainer container) {
        LOGGER.info("EW's D20 loading");
        SheetAttachments.register(modBus);
        // Soft dependency: the compat class (and the engine's API classes it uses) load only when the engine is present.
        // By name, so D20 also compiles without the engine jar (build.gradle then leaves compat/ out).
        if (ModList.get().isLoaded("ewbattlemap")) {
            try {
                Class.forName("io.github.ew2266.d20.compat.battlemap.BattleMapCompat").getMethod("init").invoke(null);
            } catch (ReflectiveOperationException e) {
                LOGGER.error("EW's D20: EW's Battle Map is installed but the integration is missing from this build", e);
            }
        }
    }
}
