package io.github.ew2266.d20.server.combat;

import io.github.ew2266.d20.D20Mod;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.SweepAttackEvent;

/**
 * Game-bus listeners for real-time dice combat. Cancelled events are not received (the default): EW's Battle Map
 * cancels off-turn hits at HIGH, and those must never be rolled, so the damage listener runs at LOW.
 */
@EventBusSubscriber(modid = D20Mod.MODID)
public final class CombatEvents {
    private CombatEvents() { }

    /** Fired first thing in Player.attack (Player.java:1223, CommonHooks.java:770-771): remember target and charge. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onAttackEntity(AttackEntityEvent event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide) SwingTracker.record(player, event.getTarget());
    }

    /**
     * No sweep attacks (lead decision; no sweep in fifth edition). SweepAttackEvent (NeoForge 21.1.268,
     * SweepAttackEvent.java) fires in Player.attack before the hit (Player.java:1279-1281); with sweeping off, the
     * victims get neither the knockback (applied BEFORE their hurt, Player.java:1324-1328) nor the damage, sound and
     * particles. Both sides, so the client shows no sweep either.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onSweep(SweepAttackEvent event) {
        event.setSweeping(false);
    }

    /**
     * User decision 2026-12-16: a shield is +2 AC only. A hit the dice already resolved against that AC is not blocked
     * again by vanilla's raised shield (LivingShieldBlockEvent fires right after in LivingEntity.hurt,
     * LivingEntity.java:1164; CommonHooks.java:1144). Damage the dice don't handle (explosions etc.) blocks as vanilla.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onShieldBlock(net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent event) {
        if (event.getBlocked() && DiceCombat.wasRolled(event.getDamageContainer())) event.setBlocked(false);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide) return;
        if (FireworkBlast.handle(event, CombatRng.forTarget(target)) != null) return;
        SwingTracker.Swing swing = event.getSource().getEntity() instanceof Player player
            ? SwingTracker.current(player) : null;
        DiceCombat.Resolution r = DiceCombat.handle(event, CombatRng.forTarget(target), swing);
        CombatFeedback.report(r, target);
    }
}
