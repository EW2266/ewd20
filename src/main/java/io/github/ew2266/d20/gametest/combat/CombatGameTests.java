package io.github.ew2266.d20.gametest.combat;

import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.gametest.TestPlayers;
import io.github.ew2266.d20.rules.combat.AttackProfile;
import io.github.ew2266.d20.rules.dice.AttackOutcome;
import io.github.ew2266.d20.rules.dice.DiceExpression;
import io.github.ew2266.d20.rules.dice.Rng;
import io.github.ew2266.d20.rules.dice.RollMode;
import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.rules.sheet.StatBlock;
import io.github.ew2266.d20.server.combat.CombatRng;
import io.github.ew2266.d20.server.combat.DiceCombat;
import io.github.ew2266.d20.server.combat.DiceCombat.Resolution;
import io.github.ew2266.d20.server.combat.DiceCombat.Status;
import io.github.ew2266.d20.server.combat.SwingTracker;
import io.github.ew2266.d20.server.service.D20Services;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.SweepAttackEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Real-time dice combat ({@code server.combat}). The core ({@link DiceCombat#handle}) runs on hand-built
 * {@link LivingIncomingDamageEvent}s with scripted Rngs (never the server Rng: GameTests run in parallel). Player
 * numbers are read from {@code D20Services.sheets()}, never hard-coded. Mobs are spawned without AI and discarded,
 * players removed from the player list, at the end of each test.
 */
@GameTestHolder(D20Mod.MODID)
@PrefixGameTestTemplate(false)
public final class CombatGameTests {
    private static final String ARENA = "arena_9x5x9";
    private static final BlockPos POS = new BlockPos(4, 2, 4);
    private static final float VANILLA_AMOUNT = 9.0F;

    /** d20 faces from a script (in order), every other die rolls {@code otherDice} (clamped to its sides). */
    static final class ScriptedRng implements Rng {
        private final Deque<Integer> d20s = new ArrayDeque<>();
        private final int otherDice;
        final List<Integer> rolledSides = new ArrayList<>();

        ScriptedRng(int otherDice, int... d20Faces) {
            this.otherDice = otherDice;
            for (int f : d20Faces) d20s.add(f);
        }

        @Override
        public int roll(int sides) {
            rolledSides.add(sides);
            if (sides == 20) {
                Integer f = d20s.poll();
                if (f == null) throw new IllegalStateException("scripted Rng ran out of d20 faces");
                return f;
            }
            return Math.min(otherDice, sides);
        }
    }

    // ---- helpers --------------------------------------------------------------------------------------------------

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

    private static LivingIncomingDamageEvent event(LivingEntity target, DamageSource source) {
        return new LivingIncomingDamageEvent(target, new DamageContainer(source, VANILLA_AMOUNT));
    }

    /** Dice damage on a player after vanilla's difficulty scaling (user decision 2026-12-16). */
    private static float scaled(ServerPlayer player, LivingIncomingDamageEvent e, float raw) {
        DamageSource source = e.getSource();
        return Math.max(0.0F, source.type().scaling().getScalingFunction()
            .scaleDamage(source, player, raw, player.level().getDifficulty()));
    }

    private static SwingTracker.Swing swing(Entity target, float charge) {
        return new SwingTracker.Swing(target, charge, 0);
    }

    private static StatBlock statBlock(GameTestHelper helper, LivingEntity mob) {
        StatBlock sb = D20Services.creatures().createStatBlock(mob).orElse(null);
        helper.assertTrue(sb != null, "no stat block for " + mob.getType());
        return sb;
    }

    private static int diceCount(DiceExpression e) {
        return e.dice().stream().mapToInt(DiceExpression.Dice::count).sum();
    }

    /** Damage with every die showing {@code face}: dice + expression modifier + damage bonus, at least 0. */
    private static int fixedDamage(AttackProfile p, int face, boolean critical) {
        int dice = diceCount(p.damage()) * (critical ? 2 : 1);
        return Math.max(0, dice * face + p.damage().modifier() + p.damageBonus());
    }

    private static void equipSword(ServerPlayer player) {
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
    }

    private static void check(GameTestHelper helper, boolean ok, String message) {
        helper.assertTrue(ok, message);
    }

    // ---- player vs zombie -----------------------------------------------------------------------------------------

    @GameTest(template = ARENA)
    public static void playerHitsZombie(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            equipSword(player);
            AttackProfile expected = D20Services.sheets().attackWith(player, player.getMainHandItem(), false);
            int ac = statBlock(helper, zombie).armorClass();
            LivingIncomingDamageEvent e = event(zombie, player.damageSources().playerAttack(player));
            Resolution r = DiceCombat.handle(e, new ScriptedRng(1, 19), swing(zombie, 1.0F));
            check(helper, r.status() == Status.HIT, "19 + bonus vs AC " + ac + " should hit, got " + r.status());
            helper.assertValueEqual(r.attack().profile(), expected, "profile = sheets().attackWith");
            helper.assertValueEqual(r.attack().roll().total(), 19 + expected.attackBonus(), "attack total");
            helper.assertValueEqual(r.attack().targetArmorClass(), ac, "zombie AC from its stat block");
            helper.assertValueEqual(r.attack().outcome(), AttackOutcome.HIT, "outcome");
            int dmg = fixedDamage(expected, 1, false);
            helper.assertValueEqual(r.attack().damageDealt(), dmg, "damage with every die = 1");
            helper.assertValueEqual(e.getAmount(), (float) dmg, "event amount = dice damage (no enchantments)");
            check(helper, !e.isCanceled(), "a hit is not cancelled");
            // AC replaces armor points: the ARMOR reduction is forced to 0.
            e.getContainer().setReduction(DamageContainer.Reduction.ARMOR, 4.0F);
            helper.assertValueEqual(e.getContainer().getNewDamage(), (float) dmg, "armor reduction removed");
        });
    }

    @GameTest(template = ARENA)
    public static void playerMissesZombie(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            equipSword(player);
            LivingIncomingDamageEvent e = event(zombie, player.damageSources().playerAttack(player));
            Resolution r = DiceCombat.handle(e, new ScriptedRng(1, 1), swing(zombie, 1.0F));
            check(helper, r.status() == Status.MISS, "natural 1 misses, got " + r.status());
            check(helper, e.isCanceled(), "a miss cancels the damage event (no damage, no knockback)");
            check(helper, r.attack().damageRoll() == null, "no damage roll on a miss");
        });
    }

    @GameTest(template = ARENA)
    public static void playerCritsZombie(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            equipSword(player);
            AttackProfile expected = D20Services.sheets().attackWith(player, player.getMainHandItem(), false);
            LivingIncomingDamageEvent e = event(zombie, player.damageSources().playerAttack(player));
            Resolution r = DiceCombat.handle(e, new ScriptedRng(2, 20), swing(zombie, 1.0F));
            helper.assertValueEqual(r.attack().outcome(), AttackOutcome.CRITICAL_HIT, "natural 20");
            int dmg = fixedDamage(expected, 2, true);
            helper.assertValueEqual(e.getAmount(), (float) dmg, "crit: dice twice, bonus once (vanilla crit x1.5 gone)");
        });
    }

    // ---- zombie vs player -----------------------------------------------------------------------------------------

    @GameTest(template = ARENA)
    public static void zombieHitsAndMissesPlayer(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            StatBlock sb = statBlock(helper, zombie);
            int slamBonus = sb.proficiencyBonus() + sb.abilityModifier(Ability.STR); // zombie.json Slam: STR, no to_hit
            int ac = D20Services.sheets().sheetFor(player).armorClass();

            LivingIncomingDamageEvent hit = event(player, zombie.damageSources().mobAttack(zombie));
            Resolution r = DiceCombat.handle(hit, new ScriptedRng(3, 19), null);
            check(helper, r.status() == Status.HIT, "19 + " + slamBonus + " vs AC " + ac + ": " + r.status());
            helper.assertValueEqual(r.attack().profile().name(), "Slam", "first melee stat block attack");
            helper.assertValueEqual(r.attack().roll().total(), 19 + slamBonus, "Slam total");
            helper.assertValueEqual(r.attack().targetArmorClass(), ac, "player AC from the sheet");
            // Slam 1d4 + STR, every die 3.
            helper.assertValueEqual(hit.getAmount(), scaled(player, hit, Math.max(0, 3 + sb.abilityModifier(Ability.STR))),
                "Slam damage");

            LivingIncomingDamageEvent crit = event(player, zombie.damageSources().mobAttack(zombie));
            Resolution c = DiceCombat.handle(crit, new ScriptedRng(3, 20), null);
            helper.assertValueEqual(c.attack().outcome(), AttackOutcome.CRITICAL_HIT, "natural 20 crits the player");
            helper.assertValueEqual(crit.getAmount(), scaled(player, crit, Math.max(0, 2 * 3 + sb.abilityModifier(Ability.STR))),
                "crit Slam: 1d4 twice + STR once");

            LivingIncomingDamageEvent miss = event(player, zombie.damageSources().mobAttack(zombie));
            Resolution m = DiceCombat.handle(miss, new ScriptedRng(3, 1), null);
            check(helper, m.status() == Status.MISS && miss.isCanceled(), "natural 1 misses the player");
        });
    }

    @GameTest(template = ARENA)
    public static void playerArmorRaisesAc(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            int bare = DiceCombat.defenseOf(player).armorClass();
            helper.assertValueEqual(bare, D20Services.sheets().sheetFor(player).armorClass(), "bare AC = sheet AC");
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            int armored = DiceCombat.defenseOf(player).armorClass();
            helper.assertValueEqual(armored, D20Services.sheets().sheetFor(player).armorClass(), "armored AC = sheet AC");
            check(helper, armored > bare, "iron chestplate raises AC (" + bare + " → " + armored + ")");

            // The roll uses that AC: a total exactly at it hits, one below misses.
            StatBlock sb = statBlock(helper, zombie);
            int bonus = sb.proficiencyBonus() + sb.abilityModifier(Ability.STR);
            int needed = armored - bonus;
            if (needed >= 2 && needed <= 19) {
                Resolution at = DiceCombat.handle(event(player, zombie.damageSources().mobAttack(zombie)),
                    new ScriptedRng(1, needed), null);
                check(helper, at.status() == Status.HIT, "total = AC hits");
                Resolution below = DiceCombat.handle(event(player, zombie.damageSources().mobAttack(zombie)),
                    new ScriptedRng(1, needed - 1), null);
                check(helper, below.status() == Status.MISS, "total = AC - 1 misses");
            }
        });
    }

    // ---- charge, sweep, i-frames ----------------------------------------------------------------------------------

    @GameTest(template = ARENA)
    public static void partlyChargedSwing(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            equipSword(player);
            AttackProfile expected = D20Services.sheets().attackWith(player, player.getMainHandItem(), false);
            Resolution weak = DiceCombat.handle(event(zombie, player.damageSources().playerAttack(player)),
                new ScriptedRng(1, 15, 4), swing(zombie, 0.5F));
            check(helper, weak.weakSwing(), "charge 0.5 is a weak swing");
            helper.assertValueEqual(weak.attack().roll().mode(), RollMode.DISADVANTAGE, "weak swing: disadvantage");
            helper.assertValueEqual(weak.attack().roll().natural(), 4, "disadvantage keeps the lower d20");
            helper.assertValueEqual(weak.attack().roll().modifier(), expected.attackBonus() - 5, "weak swing: -5");

            Resolution edge = DiceCombat.handle(event(zombie, player.damageSources().playerAttack(player)),
                new ScriptedRng(1, 15, 4), swing(zombie, 0.9F));
            check(helper, edge.weakSwing(), "charge exactly 0.9 is still partly charged");

            Resolution full = DiceCombat.handle(event(zombie, player.damageSources().playerAttack(player)),
                new ScriptedRng(1, 15), swing(zombie, 0.95F));
            check(helper, !full.weakSwing(), "charge 0.95 is full");
            helper.assertValueEqual(full.attack().roll().mode(), RollMode.NORMAL, "full swing: normal roll");
            helper.assertValueEqual(full.attack().roll().modifier(), expected.attackBonus(), "full swing: no penalty");
        });
    }

    @GameTest(template = ARENA)
    public static void sweepVictimCancelled(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, primary) -> {
            equipSword(player);
            Zombie victim = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, POS.east());
            try {
                LivingIncomingDamageEvent e = event(victim, player.damageSources().playerAttack(player));
                Resolution r = DiceCombat.handle(e, new ScriptedRng(1, 20), swing(primary, 1.0F));
                check(helper, r.status() == Status.SWEEP_CANCELLED && e.isCanceled(), "sweep victim cancelled");
                // The primary target of the same swing is rolled.
                Resolution p = DiceCombat.handle(event(primary, player.damageSources().playerAttack(player)),
                    new ScriptedRng(1, 20), swing(primary, 1.0F));
                check(helper, p.status() == Status.HIT, "primary target rolled");
                // And sweeps are switched off at the source (CombatEvents.onSweep).
                SweepAttackEvent sweep = NeoForge.EVENT_BUS.post(new SweepAttackEvent(player, primary, true));
                check(helper, !sweep.isSweeping(), "SweepAttackEvent: no sweep");
            } finally {
                victim.discard();
            }
        });
    }

    @GameTest(template = ARENA)
    public static void invulnerabilityFrames(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            equipSword(player);
            // Non-dice damage starts the i-frames: fire for 1 (lastHurt 1, invulnerableTime 20).
            zombie.hurt(zombie.damageSources().onFire(), 1.0F);
            check(helper, zombie.invulnerableTime > 10, "fire started invulnerability frames");
            helper.assertValueEqual(DiceCombat.lastHurt(zombie), 1.0F, "lastHurt after fire");

            // An attack vanilla would ignore (amount <= lastHurt) is not rolled and stays vanilla.
            ScriptedRng rng = new ScriptedRng(1, 20);
            LivingIncomingDamageEvent small = new LivingIncomingDamageEvent(zombie,
                new DamageContainer(player.damageSources().playerAttack(player), 0.5F));
            Resolution r = DiceCombat.handle(small, rng, swing(zombie, 1.0F));
            helper.assertValueEqual(r.status(), Status.INVULNERABLE_IGNORED, "amount 0.5 <= lastHurt 1");
            check(helper, !small.isCanceled() && rng.rolledSides.isEmpty(), "not rolled, left to vanilla");

            // A bigger attack inside the same frames is rolled (vanilla would let it through).
            Resolution big = DiceCombat.handle(event(zombie, player.damageSources().playerAttack(player)),
                new ScriptedRng(1, 20), swing(zombie, 1.0F));
            helper.assertValueEqual(big.status(), Status.HIT, "amount 9 > lastHurt 1: rolled");

            zombie.invulnerableTime = 10; // LivingEntity.hurt: only > 10 counts
            Resolution after = DiceCombat.handle(small = new LivingIncomingDamageEvent(zombie,
                new DamageContainer(player.damageSources().playerAttack(player), 0.5F)), new ScriptedRng(1, 20),
                swing(zombie, 1.0F));
            helper.assertValueEqual(after.status(), Status.HIT, "invulnerableTime 10: rolled");
        });
    }

    /** The real path: Player.attack → AttackEntityEvent (swing + charge) → hurt → LivingIncomingDamageEvent. */
    @GameTest(template = ARENA)
    public static void realPlayerAttackUsesCapturedSwing(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            equipSword(player);
            player.resetAttackStrengthTicker(); // charge ~0: a partly charged swing
            check(helper, player.getAttackStrengthScale(0.5F) <= DiceCombat.FULL_CHARGE, "swing is partly charged");
            AttackProfile expected = D20Services.sheets().attackWith(player, player.getMainHandItem(), false);
            float before = zombie.getHealth();
            ScriptedRng rng = new ScriptedRng(2, 19, 19);
            CombatRng.overrideForTarget(zombie, rng);
            try {
                player.attack(zombie);
            } finally {
                CombatRng.clearOverride(zombie);
            }
            long d20s = rng.rolledSides.stream().filter(s -> s == 20).count();
            helper.assertValueEqual(d20s, 2L, "weak swing from the captured charge: disadvantage (two d20)");
            check(helper, SwingTracker.current(player) != null && SwingTracker.current(player).isPrimaryTarget(zombie),
                "AttackEntityEvent captured the swing this tick");
            // 19 - 5 + bonus still hits AC 8; damage = dice, not scaled by the low charge.
            helper.assertValueEqual(before - zombie.getHealth(), (float) fixedDamage(expected, 2, false),
                "health lost = dice damage");
        });
    }

    // ---- projectiles ----------------------------------------------------------------------------------------------

    @GameTest(template = ARENA)
    public static void projectileRangeModes(GameTestHelper helper) {
        SnowGolem golem = helper.spawnWithNoFreeWill(EntityType.SNOW_GOLEM, POS);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, POS);
        try {
            Vec3 base = helper.absoluteVec(Vec3.atBottomCenterOf(POS));
            golem.moveTo(base.x, base.y, base.z);
            // snow_golem.json Snowball: range 30/90 ft = 6/18 blocks.
            Status[] expected = {Status.HIT, Status.HIT, Status.OUT_OF_RANGE};
            RollMode[] modes = {RollMode.NORMAL, RollMode.DISADVANTAGE, null};
            double[] blocks = {4, 12, 25};
            for (int i = 0; i < blocks.length; i++) {
                zombie.moveTo(base.x + blocks[i], base.y, base.z);
                Snowball ball = new Snowball(helper.getLevel(), golem);
                try {
                    LivingIncomingDamageEvent e = event(zombie, ball.damageSources().thrown(ball, golem));
                    Resolution r = DiceCombat.handle(e, new ScriptedRng(1, 19, 19), null);
                    helper.assertValueEqual(r.status(), expected[i], "snowball at " + blocks[i] + " blocks");
                    helper.assertValueEqual(r.distanceFeet(), blocks[i] * 5, "distance in feet");
                    if (modes[i] != null) {
                        helper.assertValueEqual(r.attack().roll().mode(), modes[i], "mode at " + blocks[i] + " blocks");
                        helper.assertValueEqual(r.attack().profile().name(), "Snowball", "first ranged attack");
                    } else {
                        check(helper, e.isCanceled(), "beyond long range: cancelled");
                        // The same (bounced) projectile touching the target again is not re-rolled.
                        ScriptedRng again = new ScriptedRng(1, 20);
                        LivingIncomingDamageEvent e2 = event(zombie, ball.damageSources().thrown(ball, golem));
                        helper.assertValueEqual(DiceCombat.handle(e2, again, null).status(), Status.ALREADY_MISSED,
                            "second touch of a missed projectile");
                        check(helper, e2.isCanceled() && again.rolledSides.isEmpty(), "cancelled, not rolled");
                    }
                } finally {
                    ball.discard();
                }
            }
            helper.succeed();
        } finally {
            golem.discard();
            zombie.discard();
        }
    }

    @GameTest(template = ARENA)
    public static void playerArrowUsesBow(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            Vec3 at = zombie.position();
            player.moveTo(at.x - 4, at.y, at.z);
            ItemStack bow = new ItemStack(Items.BOW);
            AttackProfile expected = D20Services.sheets().attackWith(player, bow, false);
            Arrow arrow = new Arrow(helper.getLevel(), player, new ItemStack(Items.ARROW), bow);
            try {
                LivingIncomingDamageEvent e = event(zombie, arrow.damageSources().arrow(arrow, player));
                Resolution r = DiceCombat.handle(e, new ScriptedRng(1, 19), null);
                helper.assertValueEqual(r.kind(), DiceCombat.Kind.PROJECTILE, "arrow is a projectile hit");
                helper.assertValueEqual(r.attack().profile(), expected, "profile = attackWith(player, bow)");
                check(helper, expected.ranged(), "bow profile is ranged");
                helper.assertValueEqual(r.attack().roll().mode(), RollMode.NORMAL, "20 ft: normal range");
            } finally {
                arrow.discard();
            }
        });
    }

    // ---- enchantments ---------------------------------------------------------------------------------------------

    @GameTest(template = ARENA)
    public static void enchantmentBonusAddedOnce(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            ItemStack sword = new ItemStack(Items.IRON_SWORD);
            sword.enchant(helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.SHARPNESS), 5);
            player.setItemSlot(EquipmentSlot.MAINHAND, sword);
            AttackProfile expected = D20Services.sheets().attackWith(player, sword, false);
            LivingIncomingDamageEvent e = event(zombie, player.damageSources().playerAttack(player));
            Resolution r = DiceCombat.handle(e, new ScriptedRng(1, 20), swing(zombie, 1.0F));
            helper.assertValueEqual(r.attack().outcome(), AttackOutcome.CRITICAL_HIT, "natural 20");
            // Sharpness V: +0.5 per level + 0.5 (vanilla data, Enchantments.java) = 3.
            helper.assertValueEqual(r.enchantmentBonus(), 3.0F, "Sharpness V bonus");
            helper.assertValueEqual(e.getAmount(), fixedDamage(expected, 1, true) + 3.0F,
                "dice (crit) + Sharpness once, not doubled");

            // Plain sword: no bonus.
            Zombie other = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, POS.east());
            try {
                player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
                Resolution plain = DiceCombat.handle(event(other, player.damageSources().playerAttack(player)),
                    new ScriptedRng(1, 20), swing(other, 1.0F));
                helper.assertValueEqual(plain.enchantmentBonus(), 0.0F, "no enchantment, no bonus");
            } finally {
                other.discard();
            }
        });
    }

    /** Strength +3 and Weakness -4 per level on melee damage, once (not doubled on a crit), never below 0. */
    @GameTest(template = ARENA)
    public static void strengthAndWeaknessChangeMeleeDamage(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            ItemStack sword = new ItemStack(Items.IRON_SWORD);
            player.setItemSlot(EquipmentSlot.MAINHAND, sword);
            AttackProfile expected = D20Services.sheets().attackWith(player, sword, false);
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 1));
            LivingIncomingDamageEvent e = event(zombie, player.damageSources().playerAttack(player));
            DiceCombat.handle(e, new ScriptedRng(1, 20), swing(zombie, 1.0F));
            helper.assertValueEqual(e.getAmount(), fixedDamage(expected, 1, true) + 6.0F, "crit + Strength II once");

            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 0));
            e = event(zombie, player.damageSources().playerAttack(player));
            DiceCombat.handle(e, new ScriptedRng(1, 19), swing(zombie, 1.0F));
            helper.assertValueEqual(e.getAmount(), fixedDamage(expected, 1, false) + 2.0F, "Strength II and Weakness I");

            player.removeAllEffects();
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 9));
            e = event(zombie, player.damageSources().playerAttack(player));
            DiceCombat.handle(e, new ScriptedRng(1, 19), swing(zombie, 1.0F));
            helper.assertValueEqual(e.getAmount(), 0.0F, "never below 0");

            // Mobs too.
            zombie.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 0));
            helper.assertValueEqual(DiceCombat.effectBonus(new DiceCombat.Hit(DiceCombat.Kind.MELEE, zombie, null)), 3.0F,
                "zombie with Strength I");
        });
    }

    // ---- not attacks ----------------------------------------------------------------------------------------------

    @GameTest(template = ARENA)
    public static void nonAttackDamageStaysVanilla(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            List<DamageSource> sources = List.of(
                zombie.damageSources().fall(),
                zombie.damageSources().magic(),
                zombie.damageSources().onFire(),
                zombie.damageSources().thorns(player),       // direct == causing, but not an attack type
                zombie.damageSources().explosion(player, player),
                zombie.damageSources().indirectMagic(player, player));
            for (DamageSource source : sources) {
                ScriptedRng rng = new ScriptedRng(1, 20);
                LivingIncomingDamageEvent e = event(zombie, source);
                Resolution r = DiceCombat.handle(e, rng, null);
                helper.assertValueEqual(r.status(), Status.VANILLA, source.getMsgId() + " stays vanilla");
                check(helper, !e.isCanceled() && e.getAmount() == VANILLA_AMOUNT, source.getMsgId() + " untouched");
                check(helper, rng.rolledSides.isEmpty(), source.getMsgId() + " rolls nothing");
            }
            // A target without a stat block file (armor stand): vanilla.
            LivingEntity stand = helper.spawn(EntityType.ARMOR_STAND, POS.east());
            try {
                Resolution r = DiceCombat.handle(event(stand, player.damageSources().playerAttack(player)),
                    new ScriptedRng(1, 20), swing(stand, 1.0F));
                helper.assertValueEqual(r.status(), Status.VANILLA, "target without a stat block stays vanilla");
            } finally {
                stand.discard();
            }
        });
    }

    // ---- end to end through LivingEntity.hurt ---------------------------------------------------------------------

    @GameTest(template = ARENA)
    public static void endToEndHurtUsesDice(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            equipSword(player);
            // Vanilla armor on the zombie would reduce damage; with dice it must not.
            zombie.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
            AttackProfile expected = D20Services.sheets().attackWith(player, player.getMainHandItem(), false);
            float before = zombie.getHealth();
            CombatRng.overrideForTarget(zombie, new ScriptedRng(2, 19));
            try {
                zombie.hurt(player.damageSources().playerAttack(player), VANILLA_AMOUNT);
            } finally {
                CombatRng.clearOverride(zombie);
            }
            helper.assertValueEqual(before - zombie.getHealth(), (float) fixedDamage(expected, 2, false),
                "health lost = dice damage, no armor reduction");

            Zombie other = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, POS.east());
            try {
                float otherBefore = other.getHealth();
                CombatRng.overrideForTarget(other, new ScriptedRng(2, 1));
                boolean hurt;
                try {
                    hurt = other.hurt(player.damageSources().playerAttack(player), VANILLA_AMOUNT);
                } finally {
                    CombatRng.clearOverride(other);
                }
                check(helper, !hurt, "a miss: hurt returns false");
                helper.assertValueEqual(other.getHealth(), otherBefore, "a miss deals no damage");
            } finally {
                other.discard();
            }
        });
    }

    // ---- user decisions 2026-12-16: shield, Power, difficulty ---------------------------------------------------

    /** Difficulty scales a mob's dice damage on a player with vanilla's function; a player's hit on a mob is unscaled. */
    @GameTest(template = ARENA)
    public static void difficultyScalesMobHitsOnPlayers(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            StatBlock sb = statBlock(helper, zombie);
            float raw = Math.max(0, 4 + sb.abilityModifier(Ability.STR)); // Slam 1d4 + STR, every die 4
            LivingIncomingDamageEvent hit = event(player, zombie.damageSources().mobAttack(zombie));
            DiceCombat.handle(hit, new ScriptedRng(4, 19), null);
            float expected = switch (player.level().getDifficulty()) {
                case PEACEFUL -> 0.0F;
                case EASY -> Math.min(raw / 2.0F + 1.0F, raw);
                case NORMAL -> raw;
                case HARD -> raw * 1.5F;
            };
            helper.assertValueEqual(hit.getAmount(), expected, "Slam on " + player.level().getDifficulty());
        });
    }

    /** Power is flat (0.5 per level), however fast the arrow flies. */
    @GameTest(template = ARENA)
    public static void powerIsFlat(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            Vec3 at = zombie.position();
            player.moveTo(at.x - 4, at.y, at.z);
            ItemStack bow = new ItemStack(Items.BOW);
            bow.enchant(helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.POWER), 5);
            for (double speed : new double[] {0.5, 3.0}) {
                Arrow arrow = new Arrow(helper.getLevel(), player, new ItemStack(Items.ARROW), bow);
                arrow.setDeltaMovement(speed, 0, 0);
                try {
                    Resolution r = DiceCombat.handle(event(zombie, arrow.damageSources().arrow(arrow, player)),
                        new ScriptedRng(1, 19), null);
                    helper.assertValueEqual(r.enchantmentBonus(), 2.5F, "Power V at speed " + speed);
                } finally {
                    arrow.discard();
                }
            }
        });
    }

    /** A raised shield does not block a hit the dice resolved (the shield's +2 is in AC). Real hurt path. */
    @GameTest(template = ARENA)
    public static void raisedShieldDoesNotBlockRolledHits(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            // Mock players never tick: clear spawn protection (ServerPlayer.java:195, :794).
            net.neoforged.fml.util.ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0,
                "spawnInvulnerableTime");
            Vec3 at = zombie.position();
            player.moveTo(at.x - 1.5, at.y, at.z, -90.0F, 0.0F); // facing +x, toward the zombie
            player.setYHeadRot(-90.0F);
            player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            player.startUsingItem(net.minecraft.world.InteractionHand.OFF_HAND);
            // Blocking needs 5 ticks of use (LivingEntity.java:3335); the mock player never ticks.
            net.neoforged.fml.util.ObfuscationReflectionHelper.setPrivateValue(LivingEntity.class, player,
                player.getUseItemRemainingTicks() - 10, "useItemRemaining");
            DamageSource source = zombie.damageSources().mobAttack(zombie);
            check(helper, player.isBlocking() && player.isDamageSourceBlocked(source),
                "setup: vanilla would block this hit");
            CombatRng.overrideForTarget(player, new ScriptedRng(3, 19));
            try {
                float before = player.getHealth();
                boolean hurt = player.hurt(source, 5.0F);
                check(helper, hurt && player.getHealth() < before,
                    "a rolled hit goes through the raised shield (health " + before + " -> " + player.getHealth() + ")");
            } finally {
                CombatRng.clearOverride(player);
            }
        });
    }

    // ---- utility throws (user decision 2026-12-16) --------------------------------------------------------------

    /** Snowball: attack roll; a hit keeps 0 damage and the target saves (STR) against the knockback; a miss cancels. */
    @GameTest(template = ARENA)
    public static void snowballRollsThenSaves(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            Vec3 at = zombie.position();
            player.moveTo(at.x - 3, at.y, at.z);
            int dc = io.github.ew2266.d20.server.combat.UtilityThrows.saveDc(player);
            int strSave = statBlock(helper, zombie).savingThrowBonus(Ability.STR);
            check(helper, 20 + strSave >= dc && 1 + strSave < dc, "setup: a natural 20 saves, a 1 fails (DC " + dc + ")");
            Snowball ball = new Snowball(helper.getLevel(), player);
            try {
                // Hit (19), save fails (1): 0 damage, knockback stays.
                LivingIncomingDamageEvent e = new LivingIncomingDamageEvent(zombie,
                    new DamageContainer(ball.damageSources().thrown(ball, player), 0.0F));
                Resolution r = DiceCombat.handle(e, new ScriptedRng(1, 19, 1), null);
                helper.assertValueEqual(r.status(), Status.HIT, "snowball hits");
                helper.assertValueEqual(r.attack().profile().name(), "Snowball", "improvised thrown attack");
                check(helper, !e.isCanceled() && e.getAmount() == 0.0F, "a hit keeps vanilla's 0 damage");
                check(helper, !io.github.ew2266.d20.server.combat.UtilityThrows.knockbackSuppressed(zombie),
                    "failed save: pushed");

                // Hit (19), save succeeds (20): knockback suppressed this tick.
                Snowball ball2 = new Snowball(helper.getLevel(), player);
                try {
                    DiceCombat.handle(new LivingIncomingDamageEvent(zombie,
                        new DamageContainer(ball2.damageSources().thrown(ball2, player), 0.0F)), new ScriptedRng(1, 19, 20), null);
                    check(helper, io.github.ew2266.d20.server.combat.UtilityThrows.knockbackSuppressed(zombie),
                        "successful save: no knockback");
                } finally {
                    ball2.discard();
                }

                // Miss (1): cancelled, so no knockback at all.
                Snowball ball3 = new Snowball(helper.getLevel(), player);
                try {
                    LivingIncomingDamageEvent miss = new LivingIncomingDamageEvent(zombie,
                        new DamageContainer(ball3.damageSources().thrown(ball3, player), 0.0F));
                    Resolution m = DiceCombat.handle(miss, new ScriptedRng(1, 1), null);
                    check(helper, m.status() == Status.MISS && miss.isCanceled(), "natural 1 misses");
                } finally {
                    ball3.discard();
                }
            } finally {
                ball.discard();
            }
        });
    }

    /** A snowball hit on a blaze keeps vanilla's 3 damage. */
    @GameTest(template = ARENA)
    public static void snowballStillHurtsBlazes(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            var blaze = helper.spawnWithNoFreeWill(EntityType.BLAZE, POS.east());
            Vec3 b = blaze.position();
            player.moveTo(b.x - 3, b.y, b.z);
            Snowball ball = new Snowball(helper.getLevel(), player);
            try {
                LivingIncomingDamageEvent e = new LivingIncomingDamageEvent(blaze,
                    new DamageContainer(ball.damageSources().thrown(ball, player), 3.0F));
                Resolution r = DiceCombat.handle(e, new ScriptedRng(1, 19, 1), null);
                helper.assertValueEqual(r.status(), Status.HIT, "snowball hits the blaze");
                helper.assertValueEqual(e.getAmount(), 3.0F, "vanilla 3 damage to a blaze");
            } finally {
                ball.discard();
                blaze.discard();
            }
        });
    }

    /** Wind charge burst: a failed STR save keeps the push, a success cancels it; a missed target and the thrower. */
    @GameTest(template = ARENA)
    public static void windChargePushIsASave(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            Vec3 at = zombie.position();
            player.moveTo(at.x - 3, at.y, at.z);
            net.minecraft.world.entity.projectile.windcharge.WindCharge charge =
                new net.minecraft.world.entity.projectile.windcharge.WindCharge(player, helper.getLevel(), at.x, at.y, at.z);
            net.minecraft.world.level.Explosion burst = new net.minecraft.world.level.Explosion(helper.getLevel(), charge,
                at.x, at.y, at.z, 1.2F, false, net.minecraft.world.level.Explosion.BlockInteraction.KEEP);
            Vec3 push = new Vec3(0, 1, 0);
            try {
                CombatRng.overrideForTarget(zombie, new ScriptedRng(1, 1));
                var fail = new net.neoforged.neoforge.event.level.ExplosionKnockbackEvent(helper.getLevel(), burst, zombie, push);
                NeoForge.EVENT_BUS.post(fail);
                helper.assertValueEqual(fail.getKnockbackVelocity(), push, "failed save: pushed");

                CombatRng.overrideForTarget(zombie, new ScriptedRng(1, 20));
                var saved = new net.neoforged.neoforge.event.level.ExplosionKnockbackEvent(helper.getLevel(), burst, zombie, push);
                NeoForge.EVENT_BUS.post(saved);
                helper.assertValueEqual(saved.getKnockbackVelocity(), Vec3.ZERO, "successful save: not pushed");

                var self = new net.neoforged.neoforge.event.level.ExplosionKnockbackEvent(helper.getLevel(), burst, player, push);
                NeoForge.EVENT_BUS.post(self);
                helper.assertValueEqual(self.getKnockbackVelocity(), push, "the thrower's own push stays vanilla");

                // The charge's attack roll missed the zombie: no push, no save.
                CombatRng.overrideForTarget(zombie, new ScriptedRng(1, 1));
                Resolution m = DiceCombat.handle(new LivingIncomingDamageEvent(zombie,
                    new DamageContainer(charge.damageSources().windCharge(charge, player), 1.0F)), CombatRng.forTarget(zombie), null);
                helper.assertValueEqual(m.status(), Status.MISS, "charge misses the zombie");
                CombatRng.overrideForTarget(zombie, new ScriptedRng(1, 1));
                var missed = new net.neoforged.neoforge.event.level.ExplosionKnockbackEvent(helper.getLevel(), burst, zombie, push);
                NeoForge.EVENT_BUS.post(missed);
                helper.assertValueEqual(missed.getKnockbackVelocity(), Vec3.ZERO, "missed target: not pushed");
            } finally {
                CombatRng.clearOverride(zombie);
                charge.discard();
            }
        });
    }

    /** Mace smash (fall distance) and Density come back as a bonus after the dice (user decision 2026-12-16). */
    @GameTest(template = ARENA)
    public static void maceSmashAndDensityBonus(GameTestHelper helper) {
        withPlayerAndZombie(helper, (player, zombie) -> {
            player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.MACE));
            player.fallDistance = 0.0F;
            Resolution ground = DiceCombat.handle(event(zombie, player.damageSources().playerAttack(player)),
                new ScriptedRng(1, 19), swing(zombie, 1.0F));
            helper.assertValueEqual(ground.enchantmentBonus(), 0.0F, "no fall: no smash bonus");

            // Fall 2 blocks: smash 4 per block = 8 (MaceItem.java:128-129).
            player.fallDistance = 2.0F;
            Resolution smash = DiceCombat.handle(event(zombie, player.damageSources().playerAttack(player)),
                new ScriptedRng(1, 19), swing(zombie, 1.0F));
            helper.assertValueEqual(smash.enchantmentBonus(), 8.0F, "smash bonus after a 2-block fall");

            // Density V: +0.5 per level per block fallen = 2.5 x 2 = 5 more.
            ItemStack dense = new ItemStack(Items.MACE);
            dense.enchant(helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.DENSITY), 5);
            player.setItemSlot(EquipmentSlot.MAINHAND, dense);
            Resolution withDensity = DiceCombat.handle(event(zombie, player.damageSources().playerAttack(player)),
                new ScriptedRng(1, 19), swing(zombie, 1.0F));
            helper.assertValueEqual(withDensity.enchantmentBonus(), 13.0F, "smash 8 + Density V 5");
            player.fallDistance = 0.0F;
        });
    }
}
