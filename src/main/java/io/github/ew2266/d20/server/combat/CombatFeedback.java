package io.github.ew2266.d20.server.combat;

import io.github.ew2266.d20.rules.combat.AttackResult;
import io.github.ew2266.d20.rules.dice.AttackOutcome;
import io.github.ew2266.d20.rules.dice.RollMode;
import java.util.Locale;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * Action bar lines for the players involved in a rolled attack (ServerPlayer.displayClientMessage(msg, true),
 * ServerPlayer.java:1413-1415), e.g. "Iron Sword: 14 + 5 = 19 vs AC 13 — hit, 7 slashing". Keys live in W3's
 * en_us.json; the English fallback is used until then.
 */
public final class CombatFeedback {
    private CombatFeedback() { }

    public static void report(DiceCombat.Resolution r, LivingEntity target) {
        Component line = line(r);
        if (line == null) return;
        LivingEntity attacker = r.attacker();
        if (attacker instanceof ServerPlayer player) player.displayClientMessage(line, true);
        if (target instanceof ServerPlayer player && target != attacker) {
            player.displayClientMessage(Component.translatableWithFallback("ewd20.combat.incoming", "%1$s: %2$s",
                attacker == null ? "?" : attacker.getDisplayName(), line), true);
        }
    }

    /** The feedback line, or null when nothing was rolled worth showing (vanilla, sweep, invulnerability frames, a bounced projectile). */
    public static Component line(DiceCombat.Resolution r) {
        return switch (r.status()) {
            case VANILLA, SWEEP_CANCELLED, INVULNERABLE_IGNORED, ALREADY_MISSED -> null;
            case OUT_OF_RANGE -> Component.translatableWithFallback("ewd20.combat.out_of_range",
                "%1$s: out of range (%2$s ft)", r.profile().name(), Math.round(r.distanceFeet()));
            case MISS, HIT -> attackLine(r);
        };
    }

    private static Component attackLine(DiceCombat.Resolution r) {
        AttackResult a = r.attack();
        int mod = a.roll().modifier();
        Component roll = Component.translatableWithFallback("ewd20.combat.roll", "%1$s %2$s %3$s = %4$s",
            a.roll().natural(), mod < 0 ? "-" : "+", Math.abs(mod), a.roll().total());
        if (a.roll().mode() != RollMode.NORMAL) {
            String key = a.roll().mode() == RollMode.ADVANTAGE ? "advantage" : "disadvantage";
            Component mode = Component.translatableWithFallback("ewd20.combat.mode." + key, key);
            String faces = a.roll().naturals().stream().map(String::valueOf).collect(Collectors.joining(", "));
            roll = Component.translatableWithFallback("ewd20.combat.roll_mode", "%1$s (%2$s: %3$s)", roll, mode, faces);
        }
        Component name = Component.literal(a.profile().name());
        if (r.weakSwing()) {
            name = Component.translatableWithFallback("ewd20.combat.weak_swing", "%1$s (weak swing)", name);
        }
        for (DiceCombat.Penalty penalty : DiceCombat.Penalty.values()) {
            if (!r.penalties().contains(penalty)) continue;
            name = switch (penalty) {
                case HALF_DRAWN -> Component.translatableWithFallback("ewd20.combat.half_drawn", "%1$s (half-drawn)", name);
                case ENEMY_CLOSE -> Component.translatableWithFallback("ewd20.combat.enemy_close", "%1$s (enemy close)", name);
                case HEAVY -> Component.translatableWithFallback("ewd20.combat.heavy", "%1$s (too heavy)", name);
            };
        }
        Component outcome;
        if (a.outcome() == AttackOutcome.MISS) {
            outcome = Component.translatableWithFallback("ewd20.combat.miss", "miss");
        } else {
            String type = a.profile().damageType();
            Component typeName = Component.translatableWithFallback("ewd20.damage_type." + type,
                type.toLowerCase(Locale.ROOT));
            boolean crit = a.outcome() == AttackOutcome.CRITICAL_HIT;
            outcome = Component.translatableWithFallback(crit ? "ewd20.combat.critical_hit" : "ewd20.combat.hit",
                crit ? "critical hit, %1$s %2$s" : "hit, %1$s %2$s", formatAmount(r.amount()), typeName);
        }
        return Component.translatableWithFallback("ewd20.combat.attack", "%1$s: %2$s vs AC %3$s — %4$s", name, roll,
            a.targetArmorClass(), outcome);
    }

    static String formatAmount(float amount) {
        return amount == Math.rint(amount) ? String.valueOf((int) amount) : String.format(Locale.ROOT, "%.1f", amount);
    }
}
