package io.github.ew2266.d20.gametest.combat;

import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.gametest.TestPlayers;
import io.github.ew2266.d20.gametest.combat.CombatGameTests.ScriptedRng;
import io.github.ew2266.d20.rules.dice.RollMode;
import io.github.ew2266.d20.server.combat.CombatRng;
import io.github.ew2266.d20.server.combat.FireworkBlast;
import io.github.ew2266.d20.server.combat.FireworkBlast.Result;
import io.github.ew2266.d20.server.service.D20Services;
import java.util.Collections;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Firework rockets from a crossbow: DEX save, half on a success (user decision 2026-12-19). Default player: DC 12. */
@GameTestHolder(D20Mod.MODID)
@PrefixGameTestTemplate(false)
public final class FireworkBlastGameTests {
    private static final String ARENA = "arena_9x5x9";
    private static final BlockPos POS = new BlockPos(6, 2, 4);

    private FireworkBlastGameTests() { }

    private interface Body { void run(ServerPlayer player, Mob target); }

    private static void withPlayer(GameTestHelper helper, EntityType<? extends Mob> type, Body body) {
        ServerPlayer player = TestPlayers.survival(helper);
        Mob target = helper.spawnWithNoFreeWill(type, POS);
        try {
            place(helper, player);
            body.run(player, target);
        } finally {
            target.discard();
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static void place(GameTestHelper helper, ServerPlayer player) {
        Vec3 at = helper.absoluteVec(Vec3.atBottomCenterOf(new BlockPos(1, 2, 4)));
        player.moveTo(at.x, at.y, at.z, -90, 0);
        player.setYHeadRot(-90);
    }

    private static ItemStack rocket(int stars) {
        ItemStack stack = new ItemStack(Items.FIREWORK_ROCKET);
        stack.set(DataComponents.FIREWORKS, new Fireworks(1, Collections.nCopies(stars, FireworkExplosion.DEFAULT)));
        return stack;
    }

    private static FireworkRocketEntity shot(GameTestHelper helper, LivingEntity shooter, int stars, boolean angled) {
        return new FireworkRocketEntity(helper.getLevel(), rocket(stars), shooter, shooter.getX(), shooter.getEyeY(),
            shooter.getZ(), angled);
    }

    private static LivingIncomingDamageEvent event(FireworkRocketEntity rocket, LivingEntity target) {
        return new LivingIncomingDamageEvent(target,
            new DamageContainer(rocket.damageSources().fireworks(rocket, rocket.getOwner()), 7.0F));
    }

    /** Full damage on a failed save, half (rounded down) on a success; dice grow with the stars; armor is ignored. */
    @GameTest(template = ARENA)
    public static void saveHalvesTheBlast(GameTestHelper helper) {
        withPlayer(helper, EntityType.ZOMBIE, (player, zombie) -> {
            LivingIncomingDamageEvent e = event(shot(helper, player, 1, true), zombie);
            Result failed = FireworkBlast.handle(e, new ScriptedRng(3, 2));
            helper.assertValueEqual(failed.dc(), 12, "DC 8 + 2 + DEX 2");
            helper.assertFalse(failed.saved(), "a 2 fails");
            helper.assertValueEqual(e.getAmount(), 6.0F, "1d6 + 1d4, every die 3");
            e.getContainer().setReduction(DamageContainer.Reduction.ARMOR, 4.0F);
            helper.assertValueEqual(e.getContainer().getNewDamage(), 6.0F, "armor points don't reduce it");

            e = event(shot(helper, player, 2, true), zombie);
            Result saved = FireworkBlast.handle(e, new ScriptedRng(3, 19));
            helper.assertTrue(saved.saved(), "a 19 saves");
            helper.assertValueEqual(e.getAmount(), 4.0F, "half of 1d6 + 2d4 = 9, rounded down");
        });
    }

    /** Fire damage: a blaze is immune. */
    @GameTest(template = ARENA)
    public static void blazeIsImmune(GameTestHelper helper) {
        withPlayer(helper, EntityType.BLAZE, (player, blaze) -> {
            LivingIncomingDamageEvent e = event(shot(helper, player, 7, true), blaze);
            FireworkBlast.handle(e, new ScriptedRng(4, 1));
            helper.assertTrue(e.isCanceled(), "fire does nothing to a blaze");
        });
    }

    /** Dodge gives Advantage on the DEX save. */
    @GameTest(template = ARENA)
    public static void dodgeHelpsTheSave(GameTestHelper helper) {
        withPlayer(helper, EntityType.ZOMBIE, (player, zombie) -> {
            Predicate<Entity> previous = D20Services.registerDodgeCheck(e -> e == zombie);
            try {
                Result r = FireworkBlast.handle(event(shot(helper, player, 1, true), zombie), new ScriptedRng(3, 2, 19));
                helper.assertValueEqual(r.save().mode(), RollMode.ADVANTAGE, "save mode");
                helper.assertTrue(r.saved(), "the 19 counts");
            } finally {
                D20Services.registerDodgeCheck(previous);
            }
        });
    }

    /** Rockets that weren't shot from a crossbow stay vanilla. */
    @GameTest(template = ARENA)
    public static void placedRocketStaysVanilla(GameTestHelper helper) {
        withPlayer(helper, EntityType.ZOMBIE, (player, zombie) -> {
            LivingIncomingDamageEvent e = event(shot(helper, player, 1, false), zombie);
            helper.assertTrue(FireworkBlast.handle(e, new ScriptedRng(1)) == null, "not a crossbow rocket");
            helper.assertValueEqual(e.getAmount(), 7.0F, "vanilla amount kept");
        });
    }

    /** Real Multishot crossbow, real flight: three rockets, but the zombie saves and is hurt once. */
    @GameTest(template = ARENA, timeoutTicks = 100)
    public static void multishotVolleyHitsOnce(GameTestHelper helper) {
        ServerPlayer player = TestPlayers.survival(helper);
        place(helper, player);
        Mob zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, POS);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET)); // no burning in daylight
        ScriptedRng rng = new ScriptedRng(3, 2); // one failed save; a second d20 would throw
        CombatRng.overrideForTarget(zombie, rng);
        ItemStack crossbow = new ItemStack(Items.CROSSBOW);
        crossbow.enchant(helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
            .getHolderOrThrow(Enchantments.MULTISHOT), 1);
        crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(Collections.nCopies(3, rocket(1))));
        player.setItemInHand(InteractionHand.MAIN_HAND, crossbow);
        float before = zombie.getHealth();
        ((CrossbowItem) Items.CROSSBOW).performShooting(helper.getLevel(), player, InteractionHand.MAIN_HAND, crossbow,
            1.6F, 0.0F, null);
        helper.assertValueEqual(rockets(helper, player), 3, "rockets fired");
        helper.onEachTick(() -> {
            if (rockets(helper, player) > 0) return;
            try {
                helper.assertValueEqual(Collections.frequency(rng.rolledSides, 20), 1, "one save for the volley");
                // The damage roll is shared: the player, also in range, may have rolled it with other dice.
                float lost = before - zombie.getHealth();
                helper.assertTrue(lost >= 2 && lost <= 10, "one blast of 1d6 + 1d4, lost " + lost);
            } finally {
                CombatRng.clearOverride(zombie);
                zombie.discard();
                helper.getLevel().getServer().getPlayerList().remove(player);
            }
            helper.succeed();
        });
    }

    private static int rockets(GameTestHelper helper, ServerPlayer owner) {
        return helper.getLevel().getEntitiesOfClass(FireworkRocketEntity.class, owner.getBoundingBox().inflate(64),
            r -> r.getOwner() == owner && r.isAlive()).size();
    }
}
