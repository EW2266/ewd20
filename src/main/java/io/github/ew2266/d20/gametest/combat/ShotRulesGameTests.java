package io.github.ew2266.d20.gametest.combat;

import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.gametest.TestPlayers;
import io.github.ew2266.d20.gametest.combat.CombatGameTests.ScriptedRng;
import io.github.ew2266.d20.rules.combat.AbilityScoreRules;
import io.github.ew2266.d20.rules.dice.RollMode;
import io.github.ew2266.d20.server.combat.DiceCombat;
import io.github.ew2266.d20.server.combat.DiceCombat.Penalty;
import io.github.ew2266.d20.server.combat.DiceCombat.Resolution;
import io.github.ew2266.d20.server.combat.ShotTracker;
import io.github.ew2266.d20.server.service.D20Services;
import io.github.ew2266.d20.server.sheet.SheetRequests;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Half-drawn bows, shooting next to an enemy, and Heavy weapons (user request 2026-12-19). */
@GameTestHolder(D20Mod.MODID)
@PrefixGameTestTemplate(false)
public final class ShotRulesGameTests {
    private static final String ARENA = "arena_9x5x9";
    /** Player at x=1; a target at x=6 is far enough not to be "close". */
    private static final BlockPos FAR = new BlockPos(6, 2, 4);

    private ShotRulesGameTests() { }

    private interface Body { void run(ServerPlayer player, Mob target); }

    private static void withPlayer(GameTestHelper helper, EntityType<? extends Mob> type, Body body) {
        ServerPlayer player = TestPlayers.survival(helper);
        Mob target = helper.spawnWithNoFreeWill(type, FAR);
        try {
            Vec3 at = helper.absoluteVec(Vec3.atBottomCenterOf(new BlockPos(1, 2, 4)));
            player.moveTo(at.x, at.y, at.z, -90, 0);
            body.run(player, target);
        } finally {
            target.discard();
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** Spawns an arrow of {@code shooter} in the level (so it is captured as a shot) and resolves its hit. */
    private static Resolution shoot(GameTestHelper helper, LivingEntity shooter, LivingEntity target, ItemStack weapon) {
        Arrow arrow = new Arrow(helper.getLevel(), shooter, new ItemStack(Items.ARROW), weapon);
        arrow.setCritArrow(true);
        helper.getLevel().addFreshEntity(arrow);
        return resolve(arrow, shooter, target);
    }

    private static Resolution resolve(AbstractArrow arrow, LivingEntity shooter, LivingEntity target) {
        try {
            return DiceCombat.handle(new LivingIncomingDamageEvent(target,
                new DamageContainer(arrow.damageSources().arrow(arrow, shooter), 9.0F)), new ScriptedRng(1, 19, 19), null);
        } finally {
            arrow.discard();
        }
    }

    private static void expect(GameTestHelper helper, Resolution r, Set<Penalty> penalties, String what) {
        helper.assertValueEqual(r.penalties(), penalties, what + ": penalties");
        helper.assertValueEqual(r.attack().roll().mode(),
            penalties.isEmpty() ? RollMode.NORMAL : RollMode.DISADVANTAGE, what + ": mode");
    }

    /** Vanilla's real bow release: 10 ticks is half-drawn (-5 and Disadvantage), 20 ticks is a normal shot. */
    @GameTest(template = ARENA)
    public static void halfDrawnBowIsPenalised(GameTestHelper helper) {
        withPlayer(helper, EntityType.ZOMBIE, (player, zombie) -> {
            ItemStack bow = new ItemStack(Items.BOW);
            player.setItemInHand(InteractionHand.MAIN_HAND, bow);
            player.getInventory().add(new ItemStack(Items.ARROW, 8));
            int bonus = D20Services.sheets().attackWith(player, bow, false).attackBonus();
            for (int ticks : new int[] {10, 20}) {
                player.startUsingItem(InteractionHand.MAIN_HAND);
                bow.getItem().releaseUsing(bow, helper.getLevel(), player, bow.getUseDuration(player) - ticks);
                player.stopUsingItem();
                List<AbstractArrow> arrows = helper.getLevel().getEntitiesOfClass(AbstractArrow.class,
                    player.getBoundingBox().inflate(3), a -> a.getOwner() == player);
                helper.assertValueEqual(arrows.size(), 1, "arrows fired at " + ticks + " ticks");
                Resolution r = resolve(arrows.get(0), player, zombie);
                boolean half = ticks < 20;
                expect(helper, r, half ? Set.of(Penalty.HALF_DRAWN) : Set.of(), ticks + " ticks");
                helper.assertValueEqual(r.profile().attackBonus(), half ? bonus - 5 : bonus, "to hit at " + ticks);
            }
        });
    }

    /** A hostile mob within 5 ft of the shooter: Disadvantage, whatever the target. Two blocks away: none. */
    @GameTest(template = ARENA)
    public static void enemyNextToShooter(GameTestHelper helper) {
        withPlayer(helper, EntityType.ZOMBIE, (player, zombie) -> {
            ItemStack bow = new ItemStack(Items.BOW);
            expect(helper, shoot(helper, player, zombie, bow), Set.of(), "zombie 5 blocks away");
            Vec3 at = player.position();
            zombie.moveTo(at.x + 1, at.y, at.z + 1);
            expect(helper, shoot(helper, player, zombie, bow), Set.of(Penalty.ENEMY_CLOSE), "zombie diagonal");
            zombie.moveTo(at.x + 2, at.y, at.z);
            expect(helper, shoot(helper, player, zombie, bow), Set.of(), "zombie two blocks away");
        });
    }

    /** A cow is not an enemy. */
    @GameTest(template = ARENA)
    public static void harmlessMobNextToShooter(GameTestHelper helper) {
        withPlayer(helper, EntityType.COW, (player, cow) -> {
            Vec3 at = player.position();
            cow.moveTo(at.x + 1, at.y, at.z);
            helper.assertFalse(ShotTracker.enemyClose(player), "a cow next to the player is not an enemy");
        });
    }

    /** A mob archer is penalised too when the player it fights is next to it. */
    @GameTest(template = ARENA)
    public static void mobArcherNextToItsTarget(GameTestHelper helper) {
        withPlayer(helper, EntityType.SKELETON, (player, skeleton) -> {
            skeleton.setTarget(player);
            ItemStack bow = new ItemStack(Items.BOW);
            expect(helper, shoot(helper, skeleton, player, bow), Set.of(), "skeleton 5 blocks away");
            Vec3 at = player.position();
            skeleton.moveTo(at.x + 1, at.y, at.z);
            expect(helper, shoot(helper, skeleton, player, bow), Set.of(Penalty.ENEMY_CLOSE), "skeleton adjacent");
        });
    }

    /** Heavy: a bow needs DEX 13. A piglin's crossbow (+1 DEX) is fine. */
    @GameTest(template = ARENA)
    public static void heavyBowNeedsDexterity(GameTestHelper helper) {
        withPlayer(helper, EntityType.PIGLIN, (player, piglin) -> {
            var array = AbilityScoreRules.Method.STANDARD_ARRAY;
            ItemStack bow = new ItemStack(Items.BOW);
            helper.assertTrue(SheetRequests.trySetScores(player, array, List.of(15, 12, 13, 14, 10, 8))
                == SheetRequests.Result.ACCEPTED, "DEX 12 stored");
            expect(helper, shoot(helper, player, piglin, bow), Set.of(Penalty.HEAVY), "DEX 12");
            helper.assertTrue(SheetRequests.trySetScores(player, array, List.of(15, 13, 12, 14, 10, 8))
                == SheetRequests.Result.ACCEPTED, "DEX 13 stored");
            expect(helper, shoot(helper, player, piglin, bow), Set.of(), "DEX 13");
            expect(helper, shoot(helper, piglin, player, new ItemStack(Items.CROSSBOW)), Set.of(), "piglin crossbow");
        });
    }
}
