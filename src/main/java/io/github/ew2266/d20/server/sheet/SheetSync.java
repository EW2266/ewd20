package io.github.ew2266.d20.server.sheet;

import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.rules.combat.AttackProfile;
import io.github.ew2266.d20.rules.data.equipment.ArmorCategory;
import io.github.ew2266.d20.rules.data.equipment.ArmorDefinition;
import io.github.ew2266.d20.rules.data.equipment.ArmorResult;
import io.github.ew2266.d20.rules.data.equipment.WeaponMatch;
import io.github.ew2266.d20.rules.data.equipment.WeaponProperty;
import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.rules.sheet.AbilityScores;
import io.github.ew2266.d20.rules.sheet.CharacterSheet;
import io.github.ew2266.d20.server.data.equipment.EquipmentRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Builds the {@link SheetViewPayload} for a player and pushes it: on login, respawn and dimension change, and whenever
 * the computed payload differs from the last one pushed (polled every {@link #POLL_TICKS} server ticks).
 * <p>
 * The payload is only sent when the client has the channel ({@code ICommonPacketListener.hasChannel},
 * ICommonPacketListener.java:65): {@code NetworkRegistry.checkPacket} (NetworkRegistry.java:440-452, called from
 * ServerCommonPacketListenerImpl.java:178) throws for a connection without it (a vanilla client, a GameTest mock
 * player). The last computed payload is remembered either way.
 */
@EventBusSubscriber(modid = D20Mod.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class SheetSync {
    public static final int POLL_TICKS = 10;

    private static final Map<UUID, SheetViewPayload> LAST_PUSHED = new ConcurrentHashMap<>();
    private static volatile boolean failureLogged;

    private SheetSync() { }

    // ---- building ----

    /** The player's sheet as the client shows it. */
    public static SheetViewPayload build(ServerPlayer player) {
        PlayerSheetService service = PlayerSheetService.INSTANCE;
        StoredSheet stored = PlayerSheetService.stored(player);
        AbilityScores scores = stored.scores();
        CharacterSheet sheet = service.sheetFor(player);
        ArmorResult armor = PlayerSheetService.armor(player, scores);
        List<Integer> scoreList = new ArrayList<>(6);
        for (Ability a : Ability.values()) scoreList.add(scores.score(a));
        return new SheetViewPayload(scoreList, stored.chosen(), canEdit(player), sheet.level(),
            sheet.proficiencyBonus(), sheet.armorClass(), armorText(armor), sheet.speedFeet(),
            sheet.currentHitPoints(), sheet.maxHitPoints(), sheet.initiativeBonus(), attackLines(player));
    }

    /** The server would accept a new score assignment now: not in combat ({@link SheetCombatTracker}). */
    public static boolean canEdit(ServerPlayer player) {
        return !SheetCombatTracker.inCombat(player);
    }

    /** "No armor", "Chain Mail", "Chain Mail + Shield", "Chain Mail (shield lowered)" (bow drawn). */
    static Component armorText(ArmorResult armor) {
        ArmorDefinition body = armor.armorUsed();
        Component bodyText;
        if (body == null || body.category() == ArmorCategory.NONE) {
            bodyText = Component.translatableWithFallback("ewd20.sheet.armor.none", "No armor");
        } else {
            String path = body.id().substring(body.id().indexOf(':') + 1);
            bodyText = Component.translatableWithFallback("ewd20.armor." + path,
                body.srdName() != null ? body.srdName() : path);
        }
        if (armor.shieldBonus() > 0) {
            return Component.translatableWithFallback("ewd20.sheet.armor.with_shield", "%s + Shield", bodyText);
        }
        if (armor.shieldHeld()) {
            return Component.translatableWithFallback("ewd20.sheet.armor.shield_lowered", "%s (shield lowered)", bodyText);
        }
        return bodyText;
    }

    /** Main-hand attack (plus its throw for a Thrown melee weapon), then Unarmed Strike. */
    static List<SheetViewPayload.AttackLine> attackLines(ServerPlayer player) {
        PlayerSheetService service = PlayerSheetService.INSTANCE;
        List<SheetViewPayload.AttackLine> lines = new ArrayList<>();
        ItemStack main = player.getMainHandItem();
        if (!main.isEmpty()) {
            AttackProfile melee = service.attackWith(player, main, false);
            lines.add(line(main.getHoverName(), melee));
            WeaponMatch match = EquipmentRegistry.weaponFor(main);
            if (!melee.ranged() && match != null && match.weapon().has(WeaponProperty.THROWN)) {
                lines.add(line(Component.translatableWithFallback("ewd20.sheet.attack.thrown", "%s (thrown)",
                    main.getHoverName()), service.attackWith(player, main, true)));
            }
        }
        lines.add(line(Component.translatableWithFallback("ewd20.sheet.attack.unarmed_strike", "Unarmed Strike"),
            service.attackWith(player, ItemStack.EMPTY, false)));
        return lines;
    }

    static SheetViewPayload.AttackLine line(Component name, AttackProfile p) {
        return new SheetViewPayload.AttackLine(name, p.attackBonus(), damageText(p), p.damageType(), p.ranged());
    }

    /** Damage dice and the flat bonus as shown: "1d8+3", "1d4-1", "1+2" (unarmed), "1d6". */
    public static String damageText(AttackProfile p) {
        String dice = p.damage().toString();
        int bonus = p.damageBonus();
        if (bonus == 0) return dice;
        return dice + (bonus > 0 ? "+" + bonus : String.valueOf(bonus));
    }

    // ---- pushing ----

    /** Sends the sheet if it differs from the last one pushed to this player. Returns whether it was pushed. */
    public static boolean pushIfChanged(ServerPlayer player) {
        SheetViewPayload payload = build(player);
        if (payload.equals(LAST_PUSHED.get(player.getUUID()))) return false;
        LAST_PUSHED.put(player.getUUID(), payload);
        send(player, payload);
        return true;
    }

    /** Sends the sheet now, changed or not. */
    public static void push(ServerPlayer player) {
        SheetViewPayload payload = build(player);
        LAST_PUSHED.put(player.getUUID(), payload);
        send(player, payload);
    }

    /** The last payload pushed (or computed for a client without the channel); null if none. */
    static SheetViewPayload lastPushed(ServerPlayer player) {
        return LAST_PUSHED.get(player.getUUID());
    }

    private static void send(ServerPlayer player, SheetViewPayload payload) {
        if (player.connection != null && player.connection.hasChannel(SheetViewPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    /** Push from an event: a failure is logged once and never breaks the caller (login, tick, packet handler). */
    static void pushSafely(ServerPlayer player, boolean force) {
        try {
            if (force) push(player);
            else pushIfChanged(player);
        } catch (RuntimeException e) {
            if (!failureLogged) {
                failureLogged = true;
                D20Mod.LOGGER.error("EW's D20: could not build the character sheet for {} (logged once)",
                    player.getGameProfile().getName(), e);
            }
        }
    }

    // ---- events (game bus) ----

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) pushSafely(p, true);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) pushSafely(p, true);
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) pushSafely(p, true);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            LAST_PUSHED.remove(p.getUUID());
            SheetCombatTracker.forget(p);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % POLL_TICKS != 0) return;
        for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) pushSafely(p, false);
    }
}
