package io.github.ew2266.d20.gametest.combat;

import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.gametest.TestPlayers;
import io.github.ew2266.d20.gametest.combat.CombatGameTests.ScriptedRng;
import io.github.ew2266.d20.rules.combat.AbilityScoreRules;
import io.github.ew2266.d20.rules.combat.AttackProfile;
import io.github.ew2266.d20.rules.dice.AttackOutcome;
import io.github.ew2266.d20.rules.dice.DiceExpression;
import io.github.ew2266.d20.rules.dice.RollMode;
import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.server.combat.DiceCombat;
import io.github.ew2266.d20.server.combat.DiceCombat.Resolution;
import io.github.ew2266.d20.server.combat.DiceCombat.Status;
import io.github.ew2266.d20.server.combat.SwingTracker;
import io.github.ew2266.d20.server.service.D20Services;
import io.github.ew2266.d20.server.sheet.SheetRequests;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Action bar rules in the dice resolver, through the {@link D20Services} seams with fake predicates (no engine):
 * Disadvantage against a Dodging target (SRD 5.2.1 "Dodge [Action]") and the off-hand attack's damage without a positive
 * ability modifier (SRD 5.2.1 Weapons, "Light"). GameTests run in parallel, so each fake predicate only matches this
 * test's own entity, and the previous predicate (the engine's, when it is installed) is put back afterwards.
 */
@GameTestHolder(D20Mod.MODID)
@PrefixGameTestTemplate(false)
public final class ActionBarRulesGameTests {
    private static final String ARENA = "arena_9x5x9";
    private static final BlockPos POS = new BlockPos(4, 2, 4);

    private ActionBarRulesGameTests() { }

    private static void withPlayerAndZombie(GameTestHelper helper, BiConsumer<ServerPlayer, Zombie> body) {
        ServerPlayer player = TestPlayers.survival(helper);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, POS);
        try {
            body.accept(player, zombie);
        } finally {
            zombie.discard();
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static Resolution swingAt(ServerPlayer player, Zombie zombie, ScriptedRng rng) {
        LivingIncomingDamageEvent e = new LivingIncomingDamageEvent(zombie,
            new DamageContainer(player.damageSources().playerAttack(player), 9.0F));
        return DiceCombat.handle(e, rng, new SwingTracker.Swing(zombie, 1.0F, 0));
    }

    private static int damageWithOnes(AttackProfile p) {
        int dice = p.damage().dice().stream().mapToInt(DiceExpression.Dice::count).sum();
        return Math.max(0, dice + p.damage().modifier() + p.damageBonus());
    }

    // ---- Dodge ----------------------------------------------------------------------------------------------------

    /** A Dodging target: the attack is rolled with Disadvantage (two d20s, the lower counts: 19 and 1 = a miss). */
    @GameTest(template = ARENA)
    public static void attackAgainstDodgingTargetHasDisadvantage(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            Predicate<Entity> previous = D20Services.registerDodgeCheck(e -> e == zombie);
            Resolution dodged;
            try {
                dodged = swingAt(player, zombie, new ScriptedRng(1, 19, 1));
            } finally {
                D20Services.registerDodgeCheck(previous);
            }
            helper.assertValueEqual(dodged.attack().roll().mode(), RollMode.DISADVANTAGE, "mode vs a Dodging target");
            helper.assertValueEqual(dodged.attack().roll().naturals(), List.of(19, 1), "two d20s rolled");
            helper.assertValueEqual(dodged.attack().roll().natural(), 1, "the lower die counts");
            helper.assertTrue(dodged.status() == Status.MISS, "19/1 with Disadvantage misses, got " + dodged.status());

            // Not Dodging (the predicate is back): the same 19 is a normal roll and hits.
            Resolution normal = swingAt(player, zombie, new ScriptedRng(1, 19));
            helper.assertValueEqual(normal.attack().roll().mode(), RollMode.NORMAL, "mode without Dodge");
            helper.assertTrue(normal.status() == Status.HIT, "19 hits a zombie, got " + normal.status());
        });
    }

    /** Dodge protects the dodger only: a Dodging attacker rolls its own attacks normally. */
    @GameTest(template = ARENA)
    public static void dodgingAttackerRollsNormally(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            Predicate<Entity> previous = D20Services.registerDodgeCheck(e -> e == player);
            try {
                Resolution r = swingAt(player, zombie, new ScriptedRng(1, 19));
                helper.assertValueEqual(r.attack().roll().mode(), RollMode.NORMAL, "the attacker's Dodge changes nothing");
            } finally {
                D20Services.registerDodgeCheck(previous);
            }
        });
    }

    // ---- off-hand attack ------------------------------------------------------------------------------------------

    /**
     * Off-hand attack with an iron sword (tier 2): a positive STR modifier is not added to damage, the tier still is,
     * and the attack roll is unchanged. A negative STR modifier is still applied.
     */
    @GameTest(template = ARENA)
    public static void offHandAttackDropsPositiveAbilityModifier(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            var array = AbilityScoreRules.Method.STANDARD_ARRAY;

            // STR 15 (+2).
            helper.assertTrue(SheetRequests.trySetScores(player, array, List.of(15, 14, 13, 12, 10, 8))
                == SheetRequests.Result.ACCEPTED, "scores STR 15 stored");
            int str = D20Services.sheets().sheetFor(player).abilityModifier(Ability.STR);
            helper.assertValueEqual(str, 2, "STR 15 modifier");
            AttackProfile normal = D20Services.sheets().attackWith(player, player.getMainHandItem(), false);
            Predicate<Entity> previous = D20Services.registerOffHandAttackCheck(e -> e == player);
            Resolution off;
            try {
                off = swingAt(player, zombie, new ScriptedRng(1, 19));
            } finally {
                D20Services.registerOffHandAttackCheck(previous);
            }
            helper.assertTrue(off.status() == Status.HIT, "19 hits, got " + off.status());
            helper.assertValueEqual(off.attack().profile().damageBonus(), normal.damageBonus() - str,
                "damage bonus without the +2 STR (tier kept)");
            helper.assertValueEqual(off.attack().profile().attackBonus(), normal.attackBonus(), "attack bonus unchanged");
            helper.assertValueEqual(off.attack().outcome(), AttackOutcome.HIT, "outcome");
            helper.assertValueEqual(off.attack().damageDealt(),
                damageWithOnes(normal.withDamageBonusDelta(-str)), "damage with every die = 1");

            // Not an off-hand attack (the predicate is back): the modifier is added again.
            Resolution main = swingAt(player, zombie, new ScriptedRng(1, 19));
            helper.assertValueEqual(main.attack().profile(), normal, "main-hand attack keeps the modifier");

            // STR 8 (-1): a negative modifier still applies to the off-hand attack.
            helper.assertTrue(SheetRequests.trySetScores(player, array, List.of(8, 10, 12, 13, 14, 15))
                == SheetRequests.Result.ACCEPTED, "scores STR 8 stored");
            AttackProfile weak = D20Services.sheets().attackWith(player, player.getMainHandItem(), false);
            previous = D20Services.registerOffHandAttackCheck(e -> e == player);
            Resolution weakOff;
            try {
                weakOff = swingAt(player, zombie, new ScriptedRng(1, 19));
            } finally {
                D20Services.registerOffHandAttackCheck(previous);
            }
            helper.assertValueEqual(weakOff.attack().profile(), weak, "negative STR modifier kept off-hand");
        });
    }
}
