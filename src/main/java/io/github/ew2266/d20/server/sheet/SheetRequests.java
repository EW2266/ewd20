package io.github.ew2266.d20.server.sheet;

import io.github.ew2266.d20.rules.combat.AbilityScoreRules;
import io.github.ew2266.d20.rules.sheet.AbilityScores;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Server side of {@link SetAbilityScoresPayload}. Owned by the sheet worker. */
public final class SheetRequests {
    public enum Result { ACCEPTED, INVALID, IN_COMBAT }

    private SheetRequests() { }

    /** Validate and store a score assignment, then send the player a fresh sheet (accepted or not). */
    public static void handleSetScores(ServerPlayer player, SetAbilityScoresPayload payload) {
        Result result = trySetScores(player, payload.method(), payload.scores());
        switch (result) {
            case INVALID -> player.displayClientMessage(Component.translatableWithFallback(
                "ewd20.sheet.scores.invalid", "Those scores aren't a valid standard array or point buy."), true);
            case IN_COMBAT -> player.displayClientMessage(Component.translatableWithFallback(
                "ewd20.sheet.scores.in_combat", "You can't change your scores during a fight."), true);
            case ACCEPTED -> { }
        }
        SheetSync.pushSafely(player, true);
    }

    /**
     * The checks and the store, without the reply: refused while {@link SheetCombatTracker#inCombat}; scores must be
     * 6 legal scores (1..30) that {@link AbilityScoreRules#isValid} accepts for the method.
     */
    public static Result trySetScores(ServerPlayer player, AbilityScoreRules.Method method, List<Integer> raw) {
        if (SheetCombatTracker.inCombat(player)) return Result.IN_COMBAT;
        if (method == null || raw == null || raw.size() != 6) return Result.INVALID;
        AbilityScores scores;
        try {
            scores = AbilityScores.of(raw.get(0), raw.get(1), raw.get(2), raw.get(3), raw.get(4), raw.get(5));
        } catch (IllegalArgumentException | NullPointerException e) {
            return Result.INVALID;
        }
        if (!AbilityScoreRules.isValid(method, scores)) return Result.INVALID;
        PlayerSheetService.store(player, scores);
        return Result.ACCEPTED;
    }
}
