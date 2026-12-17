package io.github.ew2266.d20;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

/**
 * EW's D20: rules compatible with fifth edition (SRD 5.2.1, CC-BY-4.0) for Minecraft combat. Works on its own;
 * integrates with EW's Battle Map through that mod's public API when it is installed (not wired yet).
 */
@Mod(D20Mod.MODID)
public final class D20Mod {
    public static final String MODID = "ewd20";
    public static final Logger LOGGER = LogUtils.getLogger();

    public D20Mod(IEventBus modBus, ModContainer container) {
        LOGGER.info("EW's D20 loading");
    }
}
