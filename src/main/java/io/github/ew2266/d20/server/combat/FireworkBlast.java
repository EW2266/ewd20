package io.github.ew2266.d20.server.combat;

import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.rules.dice.D20Resolution;
import io.github.ew2266.d20.rules.dice.D20Result;
import io.github.ew2266.d20.rules.dice.D20Roller;
import io.github.ew2266.d20.rules.dice.DiceExpression;
import io.github.ew2266.d20.rules.dice.Rng;
import io.github.ew2266.d20.rules.dice.RollMode;
import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.server.service.D20Services;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.component.Fireworks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Firework rockets shot from a crossbow (user decision 2026-12-19): no attack roll. Every creature in vanilla's blast (5
 * blocks, cover blocks it, the shooter included) makes a DEX save against DC 8 + the shooter's proficiency bonus + DEX
 * modifier, as the SRD's area effects do. Failed: 1d6 + 1d4 per star fire damage, rolled once per shot for everyone,
 * without vanilla's drop with distance; success: half, rounded down. A Multishot volley counts once per creature. AC does
 * not matter and armor points do not reduce it; Blast Protection and a raised shield still work as vanilla.
 * <p>
 * Rockets without a living shooter (dispensers), boosting an elytra or placed by hand stay vanilla, and so do targets
 * without a sheet or stat block.
 */
@EventBusSubscriber(modid = D20Mod.MODID)
public final class FireworkBlast {
    public static final String DAMAGE_TYPE = "fire";

    /** All rockets one shooter fired in one tick (Multishot: three). Server thread. */
    private static final class Volley {
        final long tick;
        final Set<UUID> affected = new HashSet<>();
        final List<Component> results = new ArrayList<>();
        /** The shared damage roll, -1 until the first creature is hit. */
        int damage = -1;

        Volley(long tick) { this.tick = tick; }
    }

    /**
     * One creature's result.
     *
     * @param save    the DEX save, null if this volley already hit the creature (no second save or damage)
     * @param damage  damage after the save, resistances and difficulty; 0 = cancelled
     */
    public record Result(@Nullable D20Result save, int dc, boolean saved, float damage) { }

    private static final Map<LivingEntity, Volley> LAST = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Entity, Volley> VOLLEYS = Collections.synchronizedMap(new WeakHashMap<>());

    private FireworkBlast() { }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof FireworkRocketEntity rocket)
            || !(rocket.getOwner() instanceof LivingEntity shooter)) return;
        long now = event.getLevel().getGameTime();
        Volley volley = LAST.get(shooter);
        if (volley == null || volley.tick != now) {
            volley = new Volley(now);
            LAST.put(shooter, volley);
        }
        VOLLEYS.put(rocket, volley);
    }

    /** 1d6 + 1d4 per star: close to vanilla's 5 + 2 per star (1 star 6 / 7, 3 stars 11 / 11, 7 stars 21 / 19). */
    public static DiceExpression damage(int stars) {
        return DiceExpression.of(List.of(new DiceExpression.Dice(1, 6), new DiceExpression.Dice(stars, 4)), 0);
    }

    /** DC 8 + proficiency bonus + DEX modifier of the shooter, empty without a sheet or stat block. */
    public static OptionalInt saveDc(LivingEntity shooter) {
        if (shooter instanceof ServerPlayer player) return OptionalInt.of(UtilityThrows.saveDc(player));
        return D20Services.creatures().createStatBlock(shooter)
            .map(sb -> OptionalInt.of(8 + sb.proficiencyBonus() + sb.abilityModifier(Ability.DEX))).orElse(OptionalInt.empty());
    }

    /** Resolves a rocket blast and applies it to the event; null if this damage isn't one (or stays vanilla). */
    @Nullable
    public static Result handle(LivingIncomingDamageEvent event, Rng rng) {
        DamageSource source = event.getSource();
        LivingEntity target = event.getEntity();
        if (!source.is(DamageTypes.FIREWORKS) || !(source.getDirectEntity() instanceof FireworkRocketEntity rocket)
            || !rocket.isShotAtAngle() || !(source.getEntity() instanceof LivingEntity shooter)) return null;
        Fireworks fireworks = rocket.getItem().get(DataComponents.FIREWORKS);
        int stars = fireworks == null ? 0 : fireworks.explosions().size();
        DiceCombat.Defense defense = DiceCombat.defenseOf(target);
        OptionalInt dc = saveDc(shooter);
        OptionalInt bonus = UtilityThrows.saveBonus(target, Ability.DEX);
        if (stars == 0 || defense == null || dc.isEmpty() || bonus.isEmpty()) return null;

        Volley volley = VOLLEYS.computeIfAbsent(rocket, r -> new Volley(target.level().getGameTime()));
        if (!volley.affected.add(target.getUUID())) {
            event.setCanceled(true); // another rocket of the same Multishot volley
            return new Result(null, dc.getAsInt(), false, 0);
        }
        if (volley.damage < 0) volley.damage = damage(Math.min(stars, DiceExpression.MAX_DICE - 1)).roll(rng).total();

        // Dodge: Advantage on DEX saves (SRD 5.2.1 "Dodge [Action]", srd-5.2.1.txt L33371-33378).
        RollMode mode = D20Services.isDodging(target) ? RollMode.ADVANTAGE : RollMode.NORMAL;
        D20Result save = D20Roller.roll(rng, bonus.getAsInt(), mode);
        boolean saved = D20Resolution.meetsDc(save, dc.getAsInt());
        float amount = defense.modifiers().adjust(saved ? volley.damage / 2 : volley.damage, DAMAGE_TYPE);
        if (target instanceof Player player) { // difficulty, as for dice hits (DiceCombat.handle)
            amount = Math.max(0.0F, source.type().scaling().getScalingFunction()
                .scaleDamage(source, player, amount, player.level().getDifficulty()));
        }
        if (amount <= 0) {
            event.setCanceled(true);
        } else {
            event.setAmount(amount);
            event.addReductionModifier(DamageContainer.Reduction.ARMOR, (container, reduction) -> 0.0F);
        }
        Result result = new Result(save, dc.getAsInt(), saved, amount);
        report(volley, rocket, shooter, target, result);
        return result;
    }

    /** The target sees its own save; the shooter sees everyone's result in one line. */
    private static void report(Volley volley, FireworkRocketEntity rocket, LivingEntity shooter, LivingEntity target, Result r) {
        Component name = rocket.getItem().getHoverName();
        String damage = CombatFeedback.formatAmount(r.damage());
        int mod = r.save().modifier();
        Component line = Component.translatableWithFallback("ewd20.combat.blast_save",
            "%1$s: %2$s DEX save %3$s %4$s %5$s = %6$s vs DC %7$s — %8$s, %9$s fire", name, target.getDisplayName(),
            r.save().natural(), mod < 0 ? "-" : "+", Math.abs(mod), r.save().total(), r.dc(),
            r.saved() ? Component.translatableWithFallback("ewd20.combat.blast_half", "half")
                : Component.translatableWithFallback("ewd20.combat.blast_full", "failed"), damage);
        if (target instanceof ServerPlayer player && target != shooter) player.displayClientMessage(line, true);
        volley.results.add(Component.translatableWithFallback(r.saved() ? "ewd20.combat.blast_result_saved" : "ewd20.combat.blast_result",
            r.saved() ? "%1$s %2$s (saved)" : "%1$s %2$s", target.getDisplayName(), damage));
        if (shooter instanceof ServerPlayer player) {
            player.displayClientMessage(volley.results.size() == 1 ? line
                : Component.translatableWithFallback("ewd20.combat.blast_summary", "%1$s: %2$s fire", name,
                    ComponentUtils.formatList(volley.results, Component.literal(", "))), true);
        }
        D20Mod.LOGGER.debug("[dice combat] {} blast: {} DEX {} vs DC {} -> {}, {} fire", shooter.getName().getString(),
            target.getName().getString(), r.save().total(), r.dc(), r.saved() ? "saved" : "failed", damage);
    }
}
