package io.github.ew2266.d20.server.sheet;

import io.github.ew2266.d20.D20Mod;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * "In combat" for the sheet editor: a player who was hurt by, or hurt, a living entity in the last
 * {@link #COMBAT_TICKS} server ticks may not reassign ability scores. D20 cannot see Battle Map encounters, so this
 * stands in for "not in combat".
 * <p>
 * Our own timestamps on purpose, not vanilla's {@code lastHurtByMobTimestamp} / {@code lastHurtMobTimestamp}: both are
 * {@code tickCount}-based and start at 0 on a new entity (a fresh or respawned player would read as in combat),
 * {@code HurtByTimestamp} is loaded from NBT while {@code tickCount} restarts (LivingEntity.java:719, 771), and
 * {@code setLastHurtByMob(null)} rewrites the timestamp when it clears the attacker (LivingEntity.java:494-499, 634-637).
 * <p>
 * Listens with {@code receiveCanceled = true} at LOWEST priority so attacks the dice resolver cancels (misses) still
 * count as combat.
 */
@EventBusSubscriber(modid = D20Mod.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class SheetCombatTracker {
    /** 10 seconds. */
    public static final int COMBAT_TICKS = 200;

    private static final Map<UUID, Integer> LAST_COMBAT_TICK = new ConcurrentHashMap<>();

    private SheetCombatTracker() { }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide()) return;
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker == target) return;
        MinecraftServer server = target.getServer();
        if (server == null) return;
        int now = server.getTickCount();
        if (target instanceof ServerPlayer p) LAST_COMBAT_TICK.put(p.getUUID(), now);
        if (attacker instanceof ServerPlayer p) LAST_COMBAT_TICK.put(p.getUUID(), now);
    }

    /**
     * In a turn-based encounter (EW's Battle Map, through {@code D20Services.inEncounter}), or hurt by or hurt a living
     * entity within the last {@link #COMBAT_TICKS} ticks.
     */
    public static boolean inCombat(ServerPlayer player) {
        if (io.github.ew2266.d20.server.service.D20Services.inEncounter(player)) return true;
        Integer last = LAST_COMBAT_TICK.get(player.getUUID());
        if (last == null) return false;
        int elapsed = player.server.getTickCount() - last;
        return elapsed >= 0 && elapsed < COMBAT_TICKS;
    }

    /** Marks the player as in combat now (tests). */
    static void markInCombat(ServerPlayer player) {
        LAST_COMBAT_TICK.put(player.getUUID(), player.server.getTickCount());
    }

    static void forget(ServerPlayer player) {
        LAST_COMBAT_TICK.remove(player.getUUID());
    }
}
