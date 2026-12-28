package io.github.ew2266.d20.server.combat;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;

/**
 * An attack's name in the reader's language. {@code AttackProfile.name()} is plain text made on the server (its
 * language), so the item or projectile it came from is looked up again and sent as a component; a stat block's attack
 * and Unarmed Strike use the key {@code ewd20.attack.<slug>}, falling back to the name in the data file.
 */
public final class AttackNames {
    private AttackNames() { }

    static Component of(DiceCombat.Resolution r) {
        String name = r.profile().name();
        Projectile projectile = r.projectile();
        if (projectile instanceof AbstractArrow arrow && arrow.getWeaponItem() != null
            && matches(arrow.getWeaponItem(), name)) return arrow.getWeaponItem().getHoverName();
        if (projectile != null && projectile.getName().getString().equals(name)) return projectile.getName();
        LivingEntity attacker = r.attacker();
        if (attacker != null) {
            if (matches(attacker.getMainHandItem(), name)) return attacker.getMainHandItem().getHoverName();
            if (matches(attacker.getOffhandItem(), name)) return attacker.getOffhandItem().getHoverName();
        }
        return named(name);
    }

    private static boolean matches(ItemStack stack, String name) {
        return !stack.isEmpty() && stack.getHoverName().getString().equals(name);
    }

    /** A stat block attack's name ("Bite / Claw" uses {@code ewd20.attack.bite_claw}). */
    public static Component named(String name) {
        return Component.translatableWithFallback("ewd20.attack." + slug(name), name);
    }

    static String slug(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
    }
}
