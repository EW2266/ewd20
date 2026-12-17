package io.github.ew2266.d20.server.combat;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.entity.PartEntity;

/**
 * The player's latest melee swing, captured from NeoForge's {@code AttackEntityEvent}, which fires first thing in
 * {@code Player.attack} (Player.java:1223 → CommonHooks.java:770-771), before any damage is dealt.
 * <p>
 * Charge: {@code Player.attack} reads {@code getAttackStrengthScale(0.5F)} at Player.java:1230 and resets the ticker
 * only at Player.java:1414 ("FORGE: Moved from beginning of attack()"), after {@code target.hurt} (Player.java:1287),
 * so the value is still valid during the damage event. Capturing it here anyway keeps one value for the whole swing
 * (ServerPlayer.swing also resets it, ServerPlayer.java:1789-1792, on the swing packet that follows the attack).
 * Server thread only.
 */
public final class SwingTracker {
    /** One melee swing: its primary target, the charge {@code getAttackStrengthScale(0.5F)}, the server tick. */
    public record Swing(Entity target, float charge, long tick) {
        /** The primary target is {@code entity} (a multipart target counts as its parent, as in Player.java:1373-1376). */
        public boolean isPrimaryTarget(LivingEntity entity) {
            Entity t = target instanceof PartEntity<?> part ? part.getParent() : target;
            return t == entity;
        }
    }

    private static final Map<Player, Swing> SWINGS = new WeakHashMap<>();

    private SwingTracker() { }

    static void record(Player player, Entity target) {
        SWINGS.put(player, new Swing(target, player.getAttackStrengthScale(0.5F), tick(player)));
    }

    /** The player's swing captured in the current server tick, else null. */
    public static Swing current(Player player) {
        Swing swing = SWINGS.get(player);
        return swing != null && swing.tick() == tick(player) ? swing : null;
    }

    private static long tick(Player player) {
        MinecraftServer server = player.getServer();
        return server != null ? server.getTickCount() : Long.MIN_VALUE;
    }
}
