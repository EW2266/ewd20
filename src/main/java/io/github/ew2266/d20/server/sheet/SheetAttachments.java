package io.github.ew2266.d20.server.sheet;

import io.github.ew2266.d20.D20Mod;
import java.util.function.Supplier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Data attachments for player sheets (ability scores, chosen flag), registered from {@code D20Mod}'s constructor.
 * <ul>
 *   <li>Registry: {@code NeoForgeRegistries.ATTACHMENT_TYPES} (NeoForgeRegistries.java:43).</li>
 *   <li>{@code AttachmentType.builder(Supplier)} (AttachmentType.java:95) + {@code serialize(IAttachmentSerializer)}
 *       (L168): saved with the entity.</li>
 *   <li>{@code copyOnDeath()} (L224; needs the serializer first, L225-226): NeoForge copies it to the respawned player
 *       in {@code AttachmentInternals.onPlayerClone} → {@code copyEntityAttachments(from, to, isDeath)}
 *       (AttachmentInternals.java:52-58).</li>
 * </ul>
 */
public final class SheetAttachments {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
        DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, D20Mod.MODID);

    public static final Supplier<AttachmentType<StoredSheet>> SHEET = TYPES.register("sheet",
        () -> AttachmentType.builder(() -> StoredSheet.DEFAULT).serialize(StoredSheet.SERIALIZER).copyOnDeath().build());

    private SheetAttachments() { }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }
}
