package io.github.ew2266.d20.compat.battlemap;

import io.github.ew2266.battlemap.api.BattleMapApi;
import io.github.ew2266.battlemap.api.event.CombatantStatsEvent;
import io.github.ew2266.battlemap.api.event.JumpDistanceEvent;
import io.github.ew2266.battlemap.api.event.ItemCostEvent;
import io.github.ew2266.battlemap.api.event.OffHandAttackEvent;
import io.github.ew2266.battlemap.api.event.RangedActionEvent;
import io.github.ew2266.battlemap.api.event.RodPullEvent;
import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.rules.combat.WeaponAttacks;
import io.github.ew2266.d20.rules.data.equipment.WeaponDefinition;
import io.github.ew2266.d20.rules.data.equipment.WeaponMatch;
import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.rules.sheet.CharacterSheet;
import io.github.ew2266.d20.rules.sheet.StatBlock;
import io.github.ew2266.d20.server.combat.CombatRng;
import io.github.ew2266.d20.server.combat.DiceCombat;
import io.github.ew2266.d20.server.combat.UtilityThrows;
import io.github.ew2266.d20.server.data.creature.CreatureRegistry;
import io.github.ew2266.d20.server.data.creature.StatBlockDef;
import io.github.ew2266.d20.server.data.equipment.EquipmentRegistry;
import io.github.ew2266.d20.server.service.D20Services;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Integration with EW's Battle Map through its public API only. Loaded ONLY when that mod is installed
 * ({@link D20Mod} checks the mod list first), so nothing here is touched otherwise; never annotate this class with
 * {@code @EventBusSubscriber} (that would load the absent API classes and crash).
 * <p>
 * Combat itself needs no hook here: D20's real-time resolver handles every hit, and Battle Map cancels off-turn hits
 * before it at a higher priority. The action bar's Dodge and off-hand attack reach the resolver through the
 * {@link D20Services} checks registered in {@link #init}.
 */
public final class BattleMapCompat {
    public static final String MODID = "ewbattlemap";

    private BattleMapCompat() { }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(BattleMapCompat::onCombatantStats);
        NeoForge.EVENT_BUS.addListener(BattleMapCompat::onOffHandAttack);
        NeoForge.EVENT_BUS.addListener(BattleMapCompat::onItemCost);
        NeoForge.EVENT_BUS.addListener(BattleMapCompat::onRodPull);
        NeoForge.EVENT_BUS.addListener(BattleMapCompat::onRangedAction);
        NeoForge.EVENT_BUS.addListener(BattleMapCompat::onJumpDistance);
        // Score changes stay locked for the whole encounter (turns can be much longer than the 10 s hit window).
        D20Services.registerEncounterCheck(p -> BattleMapApi.encounterOf(p).isPresent());
        // Action bar hooks: Dodge gives attacks against the creature Disadvantage, the off-hand attack drops a positive
        // ability modifier from its damage (DiceCombat).
        D20Services.registerDodgeCheck(e -> BattleMapApi.encounterOf(e).map(v -> v.isDodging(e)).orElse(false));
        D20Services.registerOffHandAttackCheck(
            e -> BattleMapApi.encounterOf(e).map(v -> v.isOffHandAttack(e)).orElse(false));
        D20Mod.LOGGER.info("EW's D20: EW's Battle Map found, supplying initiative and speed");
    }

    /**
     * Two-weapon fighting (SRD 5.2.1 Weapons, Properties, "Light", srd-5.2.1.txt L20340-20349): the off-hand attack is
     * allowed only when both hands hold a weapon whose data has the Light property; this replaces the engine's
     * vanilla default (any melee weapon in the off hand).
     */
    static void onOffHandAttack(OffHandAttackEvent event) {
        event.setAllowed(allowsOffHandAttack(event.getMainHand(), event.getOffHand()));
    }

    /**
     * Drinking a potion is a Bonus Action (SRD 5.2.1, srd-5.2.1.txt L36266-36271); a shield takes the Utilize action to don
     * or doff (L21167); armor takes at least a minute (L21012), so it can't be changed in a fight (user decision 2026-12-19).
     */
    static void onItemCost(ItemCostEvent event) {
        switch (event.getUse()) {
            case CONSUME -> { if (event.getStack().is(Items.POTION)) event.setCost(ItemCostEvent.Cost.BONUS_ACTION); }
            case SHIELD -> event.setCost(ItemCostEvent.Cost.ACTION);
            case ARMOR -> event.setCost(ItemCostEvent.Cost.FORBIDDEN);
        }
    }

    /** A creature pulled with a fishing rod may resist with a STR save (user decision 2026-12-19). */
    static void onRodPull(RodPullEvent event) {
        Boolean saved = UtilityThrows.strengthSave(CombatRng.forTarget(event.getTarget()), event.getPuller(), event.getTarget(),
            Items.FISHING_ROD.getDescription().getString());
        if (Boolean.TRUE.equals(saved)) event.setCanceled(true);
    }

    /**
     * No attack beyond long range (SRD 5.2.1, srd-5.2.1.txt L20370-20378) or at a target with Total Cover ("Cover",
     * L2030-2036: can't be targeted directly; arcs over blocks only reach targets that are partly in sight): refused before anything is thrown or spent.
     */
    static void onRangedAction(RangedActionEvent event) {
        if (event.isTargetHidden() || !DiceCombat.inRange(event.getPlayer(), event.getTarget(), event.getStack())) event.setCanceled(true);
    }

    /** Both stacks are weapons with the Light property in D20's weapon data (an empty hand is the unarmed strike). */
    static boolean allowsOffHandAttack(ItemStack mainHand, ItemStack offHand) {
        return WeaponAttacks.canMakeOffHandAttack(weaponOf(mainHand), weaponOf(offHand));
    }

    private static WeaponDefinition weaponOf(ItemStack stack) {
        WeaponMatch match = EquipmentRegistry.weaponFor(stack);
        return match == null ? null : match.weapon();
    }

    /**
     * Without a Swim Speed each foot swum costs 1 extra foot (SRD 5.2.1 "Swimming", srd-5.2.1.txt L34401-34406; user
     * decision 2026-12-20).
     */
    private static final double SWIM_COST = 2;

    /** Players: their sheet; mobs: their stat block file (speed by held item when the file has it; fly/swim traits). */
    static void onCombatantStats(CombatantStatsEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CharacterSheet sheet = D20Services.sheets().sheetFor(player);
            event.setInitiativeBonus(sheet.initiativeBonus());
            event.setTieBreaker(sheet.abilityModifier(Ability.DEX));
            event.setSpeedFeet(sheet.speedFeet());
            event.setSwimCost(SWIM_COST);
            return;
        }
        Optional<StatBlock> block = D20Services.creatures().createStatBlock(event.getEntity());
        if (block.isEmpty()) return;
        StatBlock sb = block.get();
        OptionalInt feet = D20Services.creatures().speedFeet(event.getEntity());
        event.setInitiativeBonus(sb.initiativeBonus());
        event.setTieBreaker(sb.abilityModifier(Ability.DEX));
        event.setSpeedFeet(feet.isPresent() ? feet.getAsInt() : sb.speedFeet());
        // Fly / swim speeds from the stat block's traits; without a fly speed the engine's default stays (60 ft).
        StatBlockDef def = CreatureRegistry.INSTANCE.definitionFor(event.getEntity());
        if (def != null) {
            def.flySpeedFeet().ifPresent(event::setFlySpeedFeet);
            def.swimSpeedFeet().ifPresent(event::setSwimSpeedFeet);
            if (def.swimSpeedFeet().isEmpty() && def.flySpeedFeet().isEmpty()) event.setSwimCost(SWIM_COST);
        }
    }

    /**
     * Long Jump (SRD 5.2.1, srd-5.2.1.txt L33777-33785): the Strength score in feet with a 10 ft run-up, half without.
     * What a jump costs is the engine's rule (user decision 2026-12-19).
     */
    static void onJumpDistance(JumpDistanceEvent event) {
        double feet = D20Services.sheets().sheetFor(event.getPlayer()).abilities().score(Ability.STR);
        event.setBlocks((event.hasRunningStart() ? feet : feet / 2) / 5);
    }
}
