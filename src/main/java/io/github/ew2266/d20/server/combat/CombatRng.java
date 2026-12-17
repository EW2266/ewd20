package io.github.ew2266.d20.server.combat;

import io.github.ew2266.d20.rules.dice.Rng;
import io.github.ew2266.d20.rules.dice.SeededRng;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.Entity;

/**
 * Randomness for real-time attack rolls (lead decision: one server-wide Rng seeded from {@link SecureRandom}).
 * GameTests run in parallel on one server, so they never replace this Rng: a test either calls
 * {@link DiceCombat#handle} with its own Rng, or scripts the rolls for one target entity it owns
 * ({@link #overrideForTarget}).
 */
public final class CombatRng {
    private static final Rng SERVER = synchronizedRng(new SeededRng(new SecureRandom().nextLong()));
    private static final Map<Entity, Rng> OVERRIDES = Collections.synchronizedMap(new WeakHashMap<>());

    private CombatRng() { }

    /** The Rng for attacks against {@code target}: the server Rng unless a GameTest scripted this target. */
    public static Rng forTarget(Entity target) {
        Rng override = OVERRIDES.get(target);
        return override != null ? override : SERVER;
    }

    /** GameTests only: every attack roll against {@code target} uses {@code rng} until {@link #clearOverride}. */
    public static void overrideForTarget(Entity target, Rng rng) {
        OVERRIDES.put(target, rng);
    }

    public static void clearOverride(Entity target) {
        OVERRIDES.remove(target);
    }

    private static Rng synchronizedRng(Rng rng) {
        return sides -> {
            synchronized (rng) {
                return rng.roll(sides);
            }
        };
    }
}
