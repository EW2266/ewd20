package io.github.ew2266.d20.server.combat;

import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.rules.dice.D20Resolution;
import io.github.ew2266.d20.rules.dice.D20Result;
import io.github.ew2266.d20.rules.dice.D20Roller;
import io.github.ew2266.d20.rules.dice.Rng;
import io.github.ew2266.d20.rules.dice.RollMode;
import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.rules.sheet.CharacterSheet;
import io.github.ew2266.d20.server.service.D20Services;
import java.util.Collections;
import java.util.Map;
import java.util.OptionalInt;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.entity.projectile.windcharge.WindCharge;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.level.ExplosionKnockbackEvent;

/**
 * A player's snowball, egg and wind charge (user decision 2026-12-16). They make an improvised thrown attack roll
 * (DiceCombat); a hit keeps vanilla's damage (0, 3 to a blaze, 1 for a wind charge), and the push is a STR saving throw
 * against DC 8 + the thrower's proficiency bonus + DEX modifier:
 * <ul>
 *   <li>snowball / egg: on a hit the target saves; success cancels the hit's knockback (LivingKnockBackEvent, fired
 *       inside the same LivingEntity.hurt call).</li>
 *   <li>wind charge: every living creature in the burst saves against the push (ExplosionKnockbackEvent,
 *       EventHooks.java:639-643, from Explosion.java:303). A creature the charge itself missed is not pushed; the
 *       thrower's own push (wind charge jumping) stays vanilla.</li>
 * </ul>
 * Creatures with no sheet or stat block (and other players' non-ServerPlayer bodies) stay vanilla.
 */
@EventBusSubscriber(modid = D20Mod.MODID)
public final class UtilityThrows {
    /** Targets whose next knockback this game tick is cancelled (a successful save against a snowball/egg hit). */
    private static final Map<LivingEntity, Long> NO_KNOCKBACK = Collections.synchronizedMap(new WeakHashMap<>());

    private UtilityThrows() { }

    /** A player's snowball, egg or wind charge (a breeze's wind charge is a different class and is not included). */
    public static boolean isUtilityThrow(@Nullable Entity projectile) {
        return projectile instanceof Snowball || projectile instanceof ThrownEgg || projectile instanceof WindCharge;
    }

    /** DC 8 + proficiency bonus + DEX modifier of the thrower's sheet. */
    public static int saveDc(ServerPlayer thrower) {
        CharacterSheet sheet = D20Services.sheets().sheetFor(thrower);
        return 8 + sheet.proficiencyBonus() + sheet.abilityModifier(Ability.DEX);
    }

    /** The target's saving throw bonus, or empty if it has no sheet or stat block. */
    public static OptionalInt saveBonus(LivingEntity target, Ability ability) {
        if (target instanceof ServerPlayer p) return OptionalInt.of(D20Services.sheets().sheetFor(p).savingThrowBonus(ability));
        if (target instanceof Player) return OptionalInt.empty();
        return D20Services.creatures().createStatBlock(target)
            .map(sb -> OptionalInt.of(sb.savingThrowBonus(ability))).orElse(OptionalInt.empty());
    }

    /**
     * Rolls the target's STR save against the thrower's DC and tells both. Returns true if the target resists the push,
     * false if it is pushed; null if the target can't save (vanilla).
     */
    @Nullable
    public static Boolean strengthSave(Rng rng, ServerPlayer thrower, LivingEntity target, Component what) {
        OptionalInt bonus = saveBonus(target, Ability.STR);
        if (bonus.isEmpty()) return null;
        int dc = saveDc(thrower);
        D20Result roll = D20Roller.roll(rng, bonus.getAsInt(), RollMode.NORMAL);
        boolean saved = D20Resolution.meetsDc(roll, dc);
        int mod = roll.modifier();
        Component line = Component.translatableWithFallback("ewd20.combat.push_save",
            "%1$s: %2$s STR save %3$s %4$s %5$s = %6$s vs DC %7$s — %8$s", what, target.getDisplayName(),
            roll.natural(), mod < 0 ? "-" : "+", Math.abs(mod), roll.total(), dc,
            saved ? Component.translatableWithFallback("ewd20.combat.push_resisted", "holds its ground")
                  : Component.translatableWithFallback("ewd20.combat.pushed", "moved"));
        thrower.displayClientMessage(line, true);
        if (target instanceof ServerPlayer p && p != thrower) p.displayClientMessage(line, true);
        D20Mod.LOGGER.debug("{} push save: {} STR {} vs DC {} -> {}", what.getString(), target.getName().getString(),
            roll.total(), dc, saved ? "resisted" : "pushed");
        return saved;
    }

    /** Snowball / egg hit: the target saves; on a success this hit's knockback (same tick) is cancelled. */
    static void knockbackSave(Rng rng, ServerPlayer thrower, LivingEntity target, Component what) {
        Boolean saved = strengthSave(rng, thrower, target, what);
        if (Boolean.TRUE.equals(saved)) NO_KNOCKBACK.put(target, target.level().getGameTime());
    }

    /** True while a successful save has suppressed this target's knockback for the current tick (tests). */
    public static boolean knockbackSuppressed(LivingEntity target) {
        Long tick = NO_KNOCKBACK.get(target);
        return tick != null && tick == target.level().getGameTime();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onKnockback(LivingKnockBackEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide) return;
        Long tick = NO_KNOCKBACK.remove(target);
        if (tick != null && tick == target.level().getGameTime()) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onExplosionKnockback(ExplosionKnockbackEvent event) {
        if (event.getLevel().isClientSide) return;
        if (!(event.getExplosion().getDirectSourceEntity() instanceof WindCharge charge)) return;
        if (!(charge.getOwner() instanceof ServerPlayer thrower)) return;
        if (!(event.getAffectedEntity() instanceof LivingEntity target) || target == thrower) return;
        if (DiceCombat.missed(charge, target)) {
            event.setKnockbackVelocity(Vec3.ZERO);
            return;
        }
        Boolean saved = strengthSave(CombatRng.forTarget(target), thrower, target, charge.getName());
        if (Boolean.TRUE.equals(saved)) event.setKnockbackVelocity(Vec3.ZERO);
    }
}
