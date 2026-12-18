package io.github.ew2266.d20.compat.battlemap;

import io.github.ew2266.battlemap.api.BattleMapApi;
import io.github.ew2266.battlemap.api.event.EncounterEvent;
import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.gametest.TestPlayers;
import io.github.ew2266.d20.rules.dice.Rng;
import io.github.ew2266.d20.server.combat.CombatRng;
import io.github.ew2266.d20.server.service.D20Services;
import io.github.ew2266.d20.server.sheet.SheetCombatTracker;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Both mods in one real fight: a Battle Map encounter (entities tagged with the engine's GameTest group prefix
 * {@code ewbattlemap.enctest.}) where D20's dice resolve the hits. Player's turn: a scripted hit deals dice damage and
 * spends the action. Zombie's turn (either may go first): a scripted miss still ends the zombie's turn early (attack observed → grace →
 * turn over), well before the mob turn tick limit.
 */
@GameTestHolder(D20Mod.MODID)
@PrefixGameTestTemplate(false)
public final class JointEncounterGameTests {
    /** Engine GameTest group tag: opts entities into encounters on a GameTest server (EncounterManager.TEST_TAG_PREFIX). */
    private static final String GROUP = "ewbattlemap.enctest.d20.joint";
    private static final Set<UUID> ACTION_SPENT = ConcurrentHashMap.newKeySet();
    private static boolean listening;

    private JointEncounterGameTests() { }

    private static synchronized void listen() {
        if (listening) return;
        listening = true;
        NeoForge.EVENT_BUS.addListener((EncounterEvent.ActionSpent e) -> ACTION_SPENT.add(e.getEntity().getUUID()));
    }

    /** Every d20 shows {@code face}; other dice show 1. Counts d20 rolls. */
    private static Rng d20s(int face, AtomicInteger count) {
        return sides -> {
            if (sides == 20) { count.incrementAndGet(); return face; }
            return 1;
        };
    }

    @GameTest(template = "arena_9x5x9", timeoutTicks = 900)
    public static void diceInsideBattleMapTurns(GameTestHelper helper) {
        listen();
        ServerPlayer player = TestPlayers.survival(helper);
        player.addTag(GROUP);
        // Mock players are never ticked, so vanilla's 60-tick spawn protection (ServerPlayer.java:195, checked at :794
        // before the damage event) would never run out and the zombie's hits would be dropped before D20 sees them.
        net.neoforged.fml.util.ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "spawnInvulnerableTime");
        Vec3 p = helper.absoluteVec(Vec3.atBottomCenterOf(new BlockPos(3, 2, 4)));
        player.moveTo(p.x, p.y, p.z, -90, 0); // facing the zombie (+x): not surprised
        player.setYHeadRot(-90);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(4, 2, 4));
        zombie.addTag(GROUP);
        zombie.setTarget(player);

        AtomicInteger hitRolls = new AtomicInteger();
        AtomicInteger zombieRolls = new AtomicInteger();
        CombatRng.overrideForTarget(zombie, d20s(19, hitRolls)); // the player's swing at the zombie hits
        CombatRng.overrideForTarget(player, d20s(1, zombieRolls)); // the zombie's attacks on the player miss
        // Either side may act first (initiative). Each side's FIRST turn is checked once; done when both were.
        boolean[] playerChecked = {false};
        boolean[] zombieChecked = {false};
        boolean[] finished = {false};
        float[] zombieHealth = {0};
        long[] zombieTurnStart = {-1};
        int[] rollsBefore = {0};
        helper.onEachTick(() -> {
            if (finished[0]) return;
            try {
                if (zombieTurnStart[0] < 0 && !BattleMapApi.isActing(zombie)) rollsBefore[0] = zombieRolls.get();
                if (!playerChecked[0] && BattleMapApi.isActing(player)) {
                    helper.assertTrue(D20Services.inEncounter(player) && SheetCombatTracker.inCombat(player),
                        "in an encounter: the sheet must be locked");
                    zombieHealth[0] = zombie.getHealth();
                    player.attack(zombie);
                    float lost = zombieHealth[0] - zombie.getHealth();
                    // Unarmed Strike: 1 + STR modifier, no dice (sheet value, not hard-coded).
                    int expected = 1 + D20Services.sheets().sheetFor(player)
                        .abilityModifier(io.github.ew2266.d20.rules.sheet.Ability.STR);
                    helper.assertTrue(hitRolls.get() >= 1, "the player's attack should be rolled by D20");
                    helper.assertTrue(lost == expected, "unarmed hit should deal " + expected + ", lost " + lost);
                    helper.assertTrue(ACTION_SPENT.contains(player.getUUID()), "the attack should spend the action");
                    player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), "ewbattlemap endturn");
                    playerChecked[0] = true;
                } else if (!zombieChecked[0] && zombieTurnStart[0] < 0 && BattleMapApi.isActing(zombie)) {
                    zombieTurnStart[0] = helper.getTick(); // rollsBefore is from the previous tick: the zombie may
                                                           // attack in the same tick its turn starts
                } else if (!zombieChecked[0] && zombieTurnStart[0] >= 0 && !BattleMapApi.isActing(zombie)) {
                    long took = helper.getTick() - zombieTurnStart[0];
                    helper.assertTrue(zombieRolls.get() > rollsBefore[0], "the zombie should have attacked (and been rolled) on its turn");
                    helper.assertTrue(player.getHealth() == player.getMaxHealth(), "a natural 1 misses: no damage");
                    helper.assertTrue(took < 50, "a missed attack still ends the mob's turn early, took " + took + " ticks");
                    zombieChecked[0] = true;
                }
                if (playerChecked[0] && zombieChecked[0]) {
                    finished[0] = true;
                    cleanup(player, zombie);
                    helper.succeed();
                }
            } catch (RuntimeException e) {
                finished[0] = true;
                cleanup(player, zombie);
                throw e;
            }
        });
    }

    /**
     * Joint: the engine's Dodge (action bar, shield) reaches D20's dice through BattleMapCompat. The player Dodges on
     * its turn; on the zombie's next turn every attack on the player rolls two d20s (Disadvantage).
     */
    @GameTest(template = "arena_9x5x9", timeoutTicks = 900)
    public static void engineDodgeGivesDisadvantage(GameTestHelper helper) {
        ServerPlayer player = TestPlayers.survival(helper);
        player.addTag(GROUP);
        net.neoforged.fml.util.ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "spawnInvulnerableTime");
        Vec3 p = helper.absoluteVec(Vec3.atBottomCenterOf(new BlockPos(3, 2, 4)));
        player.moveTo(p.x, p.y, p.z, -90, 0);
        player.setYHeadRot(-90);
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND,
            new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(4, 2, 4));
        zombie.addTag(GROUP);
        zombie.setTarget(player);
        AtomicInteger zombieRolls = new AtomicInteger();
        CombatRng.overrideForTarget(player, d20s(1, zombieRolls)); // the zombie's attacks miss

        boolean[] dodged = {false};
        boolean[] finished = {false};
        int[] rollsBefore = {0};
        long[] zombieTurnStart = {-1};
        helper.onEachTick(() -> {
            if (finished[0]) return;
            try {
                if (!dodged[0]) {
                    if (!BattleMapApi.isActing(player)) return; // wait for the player's first turn
                    boolean ok = io.github.ew2266.battlemap.server.action.ActionHandler.handle(player,
                        new io.github.ew2266.battlemap.server.action.UseActionPayload(
                            io.github.ew2266.battlemap.server.action.ActionKind.DODGE, true,
                            io.github.ew2266.battlemap.server.action.UseActionPayload.NO_ENTITY, java.util.Optional.empty()));
                    helper.assertTrue(ok, "Dodge from the action bar should succeed with a shield");
                    helper.assertTrue(D20Services.isDodging(player), "D20 should see the engine's Dodge");
                    // Baseline now: the zombie may have acted first (round 1), and its next turn can start in the
                    // same tick as the end-turn command below.
                    rollsBefore[0] = zombieRolls.get();
                    player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), "ewbattlemap endturn");
                    dodged[0] = true;
                    return;
                }
                if (zombieTurnStart[0] < 0) {
                    if (BattleMapApi.isActing(zombie)) zombieTurnStart[0] = helper.getTick();
                    return;
                }
                if (!BattleMapApi.isActing(zombie)) {
                    int rolled = zombieRolls.get() - rollsBefore[0];
                    helper.assertTrue(rolled >= 2 && rolled % 2 == 0,
                        "each attack on a Dodging player rolls two d20s, rolled " + rolled);
                    finished[0] = true;
                    cleanup(player, zombie);
                    helper.succeed();
                }
            } catch (RuntimeException e) {
                finished[0] = true;
                cleanup(player, zombie);
                throw e;
            }
        });
    }

    private static void cleanup(ServerPlayer player, Zombie zombie) {
        CombatRng.clearOverride(zombie);
        CombatRng.clearOverride(player);
        var players = player.getServer().getPlayerList();
        if (players.getPlayer(player.getUUID()) == player) players.remove(player);
        zombie.discard();
    }
}
