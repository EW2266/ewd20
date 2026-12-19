package io.github.ew2266.d20.server.combat;

import io.github.ew2266.d20.D20Mod;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BowItem;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * Facts about a shot that are only true when it is fired, captured as the projectile joins the level; the attack roll
 * itself happens later, on impact ({@link DiceCombat}). A projectile that was not captured (reloaded from disk) has
 * neither penalty.
 */
@EventBusSubscriber(modid = D20Mod.MODID)
public final class ShotTracker {
    /** "Within 5 feet" = one block between the two hitboxes, so it also covers diagonals and big mobs. */
    private static final double CLOSE_BLOCKS = 1.0;

    /**
     * @param partlyDrawn a player's bow was not fully drawn
     * @param enemyClose  an enemy that can see the shooter was within 5 feet
     */
    public record Shot(boolean partlyDrawn, boolean enemyClose) { }

    private static final Shot NONE = new Shot(false, false);
    /** Weak keys: gone with the projectile. Server thread. */
    private static final Map<Entity, Shot> SHOTS = Collections.synchronizedMap(new WeakHashMap<>());

    private ShotTracker() { }

    public static Shot of(Projectile projectile) {
        return SHOTS.getOrDefault(projectile, NONE);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()) return;
        if (!(event.getEntity() instanceof Projectile projectile)
            || !(projectile.getOwner() instanceof LivingEntity shooter)) return;
        SHOTS.put(projectile, new Shot(partlyDrawn(projectile, shooter), enemyClose(shooter)));
    }

    /**
     * Vanilla marks an arrow "crit" only at full draw (BowItem.java:40, ProjectileWeaponItem.java:121-122); that is also
     * the arrow with the particle trail, so players can see it. Mobs never set the mark and are not affected.
     */
    private static boolean partlyDrawn(Projectile projectile, LivingEntity shooter) {
        return shooter instanceof ServerPlayer && projectile instanceof AbstractArrow arrow
            && arrow.getWeaponItem() != null && arrow.getWeaponItem().getItem() instanceof BowItem
            && !arrow.isCritArrow();
    }

    /**
     * SRD 5.2.1 "Ranged Attacks in Close Combat" (srd-5.2.1.txt L2062-2069): within 5 feet of an enemy who can see the
     * shooter and isn't Incapacitated (here: asleep; D20 has no conditions yet).
     */
    public static boolean enemyClose(LivingEntity shooter) {
        return !shooter.level().getEntitiesOfClass(LivingEntity.class, shooter.getBoundingBox().inflate(CLOSE_BLOCKS),
            e -> e != shooter && e.isAlive() && !e.isSpectator() && !e.isSleeping() && isEnemy(e, shooter)
                && !shooter.isInvisible() && e.hasLineOfSight(shooter)).isEmpty();
    }

    /**
     * Who counts as an enemy: a mob fighting the shooter, whoever the shooter (a mob) is fighting, whoever hurt the
     * shooter recently (PvP), and for players any hostile mob that isn't merely neutral. Allies never count.
     */
    private static boolean isEnemy(LivingEntity other, LivingEntity shooter) {
        if (shooter.isAlliedTo(other)) return false;
        if (other instanceof Mob mob && mob.getTarget() == shooter) return true;
        if (shooter instanceof Mob mob && mob.getTarget() == other) return true;
        if (shooter.getLastHurtByMob() == other) return true;
        return shooter instanceof Player && other instanceof Enemy && !(other instanceof NeutralMob);
    }
}
