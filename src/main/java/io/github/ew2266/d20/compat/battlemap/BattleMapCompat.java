package io.github.ew2266.d20.compat.battlemap;

import io.github.ew2266.battlemap.api.BattleMapApi;
import io.github.ew2266.battlemap.api.event.CombatantStatsEvent;
import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.rules.sheet.CharacterSheet;
import io.github.ew2266.d20.rules.sheet.StatBlock;
import io.github.ew2266.d20.server.data.creature.CreatureRegistry;
import io.github.ew2266.d20.server.data.creature.StatBlockDef;
import io.github.ew2266.d20.server.service.D20Services;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Integration with EW's Battle Map through its public API only. Loaded ONLY when that mod is installed
 * ({@link D20Mod} checks the mod list first), so nothing here is touched otherwise; never annotate this class with
 * {@code @EventBusSubscriber} (that would load the absent API classes and crash).
 * <p>
 * Combat itself needs no hook here: D20's real-time resolver handles every hit, and Battle Map cancels off-turn hits
 * before it at a higher priority.
 */
public final class BattleMapCompat {
    public static final String MODID = "ewbattlemap";

    private BattleMapCompat() { }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(BattleMapCompat::onCombatantStats);
        // Score changes stay locked for the whole encounter (turns can be much longer than the 10 s hit window).
        D20Services.registerEncounterCheck(p -> BattleMapApi.encounterOf(p).isPresent());
        D20Mod.LOGGER.info("EW's D20: EW's Battle Map found, supplying initiative and speed");
    }

    /** Players: their sheet; mobs: their stat block file (speed by held item when the file has it; fly/swim traits). */
    static void onCombatantStats(CombatantStatsEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CharacterSheet sheet = D20Services.sheets().sheetFor(player);
            event.setInitiativeBonus(sheet.initiativeBonus());
            event.setTieBreaker(sheet.abilityModifier(Ability.DEX));
            event.setSpeedFeet(sheet.speedFeet());
            return;
        }
        Optional<StatBlock> block = D20Services.creatures().createStatBlock(event.getEntity());
        if (block.isEmpty()) return;
        StatBlock sb = block.get();
        OptionalInt feet = D20Services.creatures().speedFeet(event.getEntity());
        event.setInitiativeBonus(sb.initiativeBonus());
        event.setTieBreaker(sb.abilityModifier(Ability.DEX));
        event.setSpeedFeet(feet.isPresent() ? feet.getAsInt() : sb.speedFeet());
        // Fly / swim speeds from the stat block's traits; without one the engine's defaults stay (60 / 30 ft).
        StatBlockDef def = CreatureRegistry.INSTANCE.definitionFor(event.getEntity());
        if (def != null) {
            def.flySpeedFeet().ifPresent(event::setFlySpeedFeet);
            def.swimSpeedFeet().ifPresent(event::setSwimSpeedFeet);
        }
    }
}
