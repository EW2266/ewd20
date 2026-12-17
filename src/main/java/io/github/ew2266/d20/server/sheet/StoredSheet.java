package io.github.ew2266.d20.server.sheet;

import io.github.ew2266.d20.rules.combat.AbilityScoreRules;
import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.rules.sheet.AbilityScores;
import java.util.Objects;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;

/**
 * What a player's sheet stores (the rest is derived): the six ability scores and whether the player has chosen them.
 * Immutable: change it with {@code setData}, never in place ({@code getData} stores the default instance in the holder,
 * IAttachmentHolder.java:37-46).
 */
public record StoredSheet(AbilityScores scores, boolean chosen) {
    public static final StoredSheet DEFAULT = new StoredSheet(AbilityScoreRules.DEFAULT, false);

    private static final String SCORES = "scores";
    private static final String CHOSEN = "chosen";

    public StoredSheet {
        Objects.requireNonNull(scores, "scores");
    }

    /**
     * NBT form: {@code {scores: [I; 6 ints in Ability order], chosen: byte}}. A damaged tag (wrong length, a score
     * outside 1..30) loads as the defaults instead of failing the player load.
     */
    static final IAttachmentSerializer<CompoundTag, StoredSheet> SERIALIZER = new IAttachmentSerializer<>() {
        @Override
        public StoredSheet read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider provider) {
            int[] s = tag.getIntArray(SCORES); // CompoundTag.java:422, empty array when missing
            if (s.length != Ability.values().length) return DEFAULT;
            try {
                return new StoredSheet(AbilityScores.of(s[0], s[1], s[2], s[3], s[4], s[5]), tag.getBoolean(CHOSEN));
            } catch (IllegalArgumentException e) {
                return DEFAULT;
            }
        }

        @Override
        public CompoundTag write(StoredSheet sheet, HolderLookup.Provider provider) {
            CompoundTag tag = new CompoundTag();
            int[] s = new int[Ability.values().length];
            for (Ability a : Ability.values()) s[a.ordinal()] = sheet.scores().score(a);
            tag.putIntArray(SCORES, s);
            tag.putBoolean(CHOSEN, sheet.chosen());
            return tag;
        }
    };
}
