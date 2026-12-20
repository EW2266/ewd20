package io.github.ew2266.d20.compat.battlemap;

import io.github.ew2266.battlemap.api.event.CombatantStatsEvent;
import io.github.ew2266.battlemap.api.event.JumpDistanceEvent;
import io.github.ew2266.battlemap.api.event.OffHandAttackEvent;
import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.gametest.TestPlayers;
import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.rules.sheet.CharacterSheet;
import io.github.ew2266.d20.server.service.D20Services;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Battle Map integration through its public {@link CombatantStatsEvent} (replaces the engine's old
 * StatBlockWiringGameTests). Compiled only when the engine jar is present (build.gradle excludes compat/ otherwise).
 */
@GameTestHolder(D20Mod.MODID)
@PrefixGameTestTemplate(false)
public final class BattleMapCompatGameTests {
    private BattleMapCompatGameTests() { }

    private static CombatantStatsEvent post(net.minecraft.world.entity.LivingEntity e) {
        // Same defaults the engine starts from don't matter here: D20's listener overwrites all three values.
        return NeoForge.EVENT_BUS.post(new CombatantStatsEvent(e, -99, -99, 999));
    }

    /** Skeleton stat block: initiative +3, DEX +3 tie-breaker, speed by held item (bow 20 ft, sword 25 ft). */
    @GameTest(template = "arena_9x5x9")
    public static void skeletonStatsFromStatBlock(GameTestHelper helper) {
        Skeleton skeleton = helper.spawnWithNoFreeWill(EntityType.SKELETON, new BlockPos(4, 2, 4));
        skeleton.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
        CombatantStatsEvent bow = post(skeleton);
        helper.assertTrue(bow.getInitiativeBonus() == 3, "initiative bonus 3, got " + bow.getInitiativeBonus());
        helper.assertTrue(bow.getTieBreaker() == 3, "DEX tie-breaker 3, got " + bow.getTieBreaker());
        helper.assertTrue(bow.getSpeedFeet() == 20, "bow: 20 ft, got " + bow.getSpeedFeet());
        skeleton.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        helper.assertTrue(post(skeleton).getSpeedFeet() == 25, "sword: 25 ft, got " + post(skeleton).getSpeedFeet());
        helper.succeed();
    }

    /** No stat block file: the engine's values are left alone. */
    @GameTest(template = "arena_9x5x9")
    public static void entityWithoutStatBlockUntouched(GameTestHelper helper) {
        ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(4, 2, 4));
        CombatantStatsEvent e = post(stand);
        helper.assertTrue(e.getInitiativeBonus() == -99 && e.getTieBreaker() == -99 && e.getSpeedFeet() == 999,
            "no stat block: event values unchanged");
        helper.succeed();
    }

    /** Players: values from their character sheet (whatever PlayerSheets implementation is registered). */
    @GameTest(template = "empty")
    public static void playerStatsFromSheet(GameTestHelper helper) {
        ServerPlayer player = TestPlayers.survival(helper);
        try {
            CharacterSheet sheet = D20Services.sheets().sheetFor(player);
            CombatantStatsEvent e = post(player);
            helper.assertTrue(e.getInitiativeBonus() == sheet.initiativeBonus(), "initiative from the sheet");
            helper.assertTrue(e.getTieBreaker() == sheet.abilityModifier(Ability.DEX), "tie-breaker = DEX modifier");
            helper.assertTrue(e.getSpeedFeet() == sheet.speedFeet(), "speed from the sheet");
        } finally {
            player.getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** Long Jump: the Strength score in feet with a run-up, half standing. */
    @GameTest(template = "empty")
    public static void jumpDistanceFromStrength(GameTestHelper helper) {
        ServerPlayer player = TestPlayers.survival(helper);
        try {
            double feet = D20Services.sheets().sheetFor(player).abilities().score(Ability.STR);
            JumpDistanceEvent running = new JumpDistanceEvent(null, player, true, 4);
            JumpDistanceEvent still = new JumpDistanceEvent(null, player, false, 4);
            BattleMapCompat.onJumpDistance(running);
            BattleMapCompat.onJumpDistance(still);
            double run = running.getBlocks(), standing = still.getBlocks();
            helper.assertTrue(Math.abs(run - feet / 5) < 1.0E-6 && Math.abs(standing - feet / 10) < 1.0E-6, "STR " + feet + ", got " + run + " / " + standing);
        } finally {
            player.getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** Fly / swim speeds come from the stat block's traits; without one the engine defaults stay. */
    @GameTest(template = "arena_9x5x9")
    public static void flyAndSwimSpeedsFromStatBlocks(GameTestHelper helper) {
        var vex = helper.spawnWithNoFreeWill(EntityType.VEX, new BlockPos(2, 2, 2));
        var cod = helper.spawnWithNoFreeWill(EntityType.COD, new BlockPos(6, 2, 6));
        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(4, 2, 4));
        try {
            CombatantStatsEvent v = NeoForge.EVENT_BUS.post(new CombatantStatsEvent(vex, 0, 0, 30, 60, 30, false, false));
            helper.assertValueEqual(v.getFlySpeedFeet(), 30, "vex.json: Fly 30 ft");
            helper.assertValueEqual(v.getSwimSpeedFeet(), 30, "vex has no swim trait: engine default stays");
            CombatantStatsEvent c = NeoForge.EVENT_BUS.post(new CombatantStatsEvent(cod, 0, 0, 30, 60, 30, false, false));
            helper.assertValueEqual(c.getSwimSpeedFeet(), 10, "cod.json: Swim 10 ft");
            CombatantStatsEvent z = NeoForge.EVENT_BUS.post(new CombatantStatsEvent(zombie, 0, 0, 30, 60, 30, false, false));
            helper.assertValueEqual(z.getFlySpeedFeet(), 60, "zombie: no fly trait");
            helper.assertValueEqual(z.getSwimCost(), 2.0, "zombie: no swim trait, swimming costs double");
            helper.assertTrue(c.getSwimCost() == 1 && v.getSwimCost() == 1, "not for a swim or fly speed");
        } finally {
            vex.discard();
            cod.discard();
            zombie.discard();
        }
        helper.succeed();
    }

    /**
     * Two-weapon fighting (SRD 5.2.1 "Light", srd-5.2.1.txt L20340-20349): D20 overwrites the engine's default with
     * "both hands hold a Light weapon". No built-in weapon file has Light (swords are Longswords, axes Battleaxes, the
     * mace a Warhammer), so every vanilla pair is refused; the positive case is covered by WeaponAttacksTest.
     */
    @GameTest(template = "empty")
    public static void offHandAttackNeedsLightWeapons(GameTestHelper helper) {
        ServerPlayer player = TestPlayers.survival(helper);
        try {
            ItemStack[][] pairs = {
                {new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD)},
                {new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_AXE)},
                {new ItemStack(Items.MACE), new ItemStack(Items.TRIDENT)},
                {ItemStack.EMPTY, new ItemStack(Items.IRON_SWORD)},
                {new ItemStack(Items.IRON_SWORD), new ItemStack(Items.STICK)},
            };
            for (ItemStack[] pair : pairs) {
                OffHandAttackEvent e = NeoForge.EVENT_BUS.post(new OffHandAttackEvent(player, pair[0], pair[1], true));
                helper.assertFalse(e.isAllowed(), "not both Light: " + pair[0] + " + " + pair[1] + " refused");
                helper.assertTrue(e.isAllowed() == BattleMapCompat.allowsOffHandAttack(pair[0], pair[1]),
                    "event result = D20's Light check");
            }
        } finally {
            player.getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }
}
