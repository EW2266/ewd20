package io.github.ew2266.d20.server.combat;

import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.rules.combat.AttackProfile;
import io.github.ew2266.d20.rules.combat.AttackResolver;
import io.github.ew2266.d20.rules.combat.AttackResult;
import io.github.ew2266.d20.rules.combat.WeaponAttacks;
import io.github.ew2266.d20.rules.data.equipment.WeaponCategory;
import io.github.ew2266.d20.rules.data.equipment.WeaponDefinition;
import io.github.ew2266.d20.rules.data.equipment.WeaponMatch;
import io.github.ew2266.d20.rules.dice.Rng;
import io.github.ew2266.d20.rules.dice.RollMode;
import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.rules.sheet.CharacterSheet;
import io.github.ew2266.d20.rules.sheet.DamageModifiers;
import io.github.ew2266.d20.rules.sheet.StatBlock;
import io.github.ew2266.d20.server.data.creature.AttackDef;
import io.github.ew2266.d20.server.data.creature.CreatureRegistry;
import io.github.ew2266.d20.server.data.creature.StatBlockDef;
import io.github.ew2266.d20.server.data.equipment.EquipmentRegistry;
import io.github.ew2266.d20.server.service.D20Services;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Real-time dice combat (docs/step4-plan.md, user decisions 1-3 and lead decisions): a direct melee or projectile hit
 * between living entities becomes a d20 attack roll against Armor Class; on a hit the damage comes from dice.
 * <p>
 * Runs inside {@code LivingIncomingDamageEvent}, which {@code LivingEntity.hurt} fires (LivingEntity.java:1152-1153)
 * after the invulnerable / client / dead / fire-resistance early returns (L1143-1150) but BEFORE the shield check
 * (L1164), the invulnerability-frame check (L1190-1198) and {@code actuallyHurt}'s armor and enchantment reductions
 * (L1785-1788). Vanilla's crit, charge and difficulty scaling are already folded into the incoming amount
 * (Player.java:1229-1269, Player.java:936), so a hit replaces the amount entirely: those never apply on top of dice.
 */
public final class DiceCombat {
    /** Above this {@code getAttackStrengthScale(0.5F)} a swing is fully charged (vanilla's crit/sweep threshold, Player.java:1241). */
    public static final float FULL_CHARGE = 0.9F;
    /** Attack roll penalty of a partly charged swing or partly drawn bow (user decisions), on top of Disadvantage. */
    public static final int WEAK_SWING_PENALTY = 5;
    public static final double FEET_PER_BLOCK = 5.0;
    /** ThrownTrident.onHitEntity's base damage (ThrownTrident.java:115). */
    private static final float TRIDENT_BASE_DAMAGE = 8.0F;

    /** Melee: the attack sources built with one entity (DamageSources.java:185-199). Thorns/sonic boom are not attacks. */
    private static final List<ResourceKey<DamageType>> MELEE_TYPES = List.of(
        DamageTypes.PLAYER_ATTACK, DamageTypes.MOB_ATTACK, DamageTypes.MOB_ATTACK_NO_AGGRO, DamageTypes.STING);
    /**
     * Projectile direct hits (DamageSources.java:201-235). Not the IS_PROJECTILE tag alone: SPIT is missing from it
     * (DamageTypeTagsProvider.java:65-75); explosions (fireworks, wind charge blast) and potions use other types.
     */
    private static final List<ResourceKey<DamageType>> PROJECTILE_TYPES = List.of(
        DamageTypes.ARROW, DamageTypes.TRIDENT, DamageTypes.MOB_PROJECTILE, DamageTypes.SPIT, DamageTypes.THROWN,
        DamageTypes.FIREBALL, DamageTypes.WITHER_SKULL, DamageTypes.WIND_CHARGE);

    /** {@code LivingEntity.lastHurt} is protected (LivingEntity.java:222); Mojang names at runtime on NeoForge 1.21.1. */
    private static final Field LAST_HURT = ObfuscationReflectionHelper.findField(LivingEntity.class, "lastHurt");
    /** Projectile → the target it missed (weak keys: gone with the projectile). Server thread. */
    private static final Map<Entity, LivingEntity> MISSED = Collections.synchronizedMap(new WeakHashMap<>());

    private DiceCombat() { }

    /** The damage of the target's last hit inside its current invulnerability window (vanilla's i-frame threshold). */
    public static float lastHurt(LivingEntity entity) {
        try {
            return LAST_HURT.getFloat(entity);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("cannot read LivingEntity.lastHurt", e);
        }
    }

    public enum Kind { MELEE, PROJECTILE }

    /** Sources of Disadvantage the feedback line names. */
    public enum Penalty {
        /** A player's bow was released before full draw (also −5). */
        HALF_DRAWN,
        /** Ranged attack with an enemy within 5 feet of the shooter. */
        ENEMY_CLOSE,
        /** Heavy weapon with DEX (ranged) or STR (melee) below 13. */
        HEAVY
    }

    public enum Status {
        /** Not a dice attack (not a direct melee/projectile hit, or an attacker/target without stats): vanilla. */
        VANILLA,
        /** A player melee hit on something other than the swing's primary target (a sweep victim): cancelled. */
        SWEEP_CANCELLED,
        /**
         * Inside the target's invulnerability frames with an amount vanilla ignores ({@code <= lastHurt}): not rolled,
         * left to vanilla, which then drops it (LivingEntity.java:1190-1193).
         */
        INVULNERABLE_IGNORED,
        /** A projectile that already missed this target (a bounced arrow hitting again): cancelled, not re-rolled. */
        ALREADY_MISSED,
        /** Ranged attack beyond long range: a miss, cancelled. */
        OUT_OF_RANGE,
        MISS,
        HIT
    }

    /**
     * What happened to one damage event.
     *
     * @param attack           the roll (null unless MISS or HIT)
     * @param profile          the attacker's profile as rolled (null for VANILLA / SWEEP_CANCELLED)
     * @param weakSwing        partly charged player swing (−5 and Disadvantage)
     * @param penalties        why a shot or a Heavy weapon is rolled with Disadvantage (shown to the player)
     * @param distanceFeet     shooter → target distance for projectiles, else -1
     * @param enchantmentBonus enchantment, mace and Strength / Weakness damage added after the dice (0 on a miss)
     * @param amount           the damage the event now carries (0 when cancelled; the original when VANILLA)
     * @param projectile       what hit, for a rolled ranged attack (its name is shown), else null
     */
    public record Resolution(Status status, Kind kind, @Nullable LivingEntity attacker, @Nullable AttackProfile profile,
                             @Nullable AttackResult attack, boolean weakSwing, Set<Penalty> penalties,
                             double distanceFeet, float enchantmentBonus, float amount, @Nullable Projectile projectile) {
        public Resolution {
            penalties = Set.copyOf(penalties);
        }

        /** Without extra penalties. */
        public Resolution(Status status, Kind kind, @Nullable LivingEntity attacker, @Nullable AttackProfile profile,
                          @Nullable AttackResult attack, boolean weakSwing, double distanceFeet,
                          float enchantmentBonus, float amount) {
            this(status, kind, attacker, profile, attack, weakSwing, Set.of(), distanceFeet, enchantmentBonus, amount, null);
        }

        public boolean cancelled() {
            return status == Status.SWEEP_CANCELLED || status == Status.ALREADY_MISSED || status == Status.OUT_OF_RANGE
                || status == Status.MISS;
        }
    }

    /** A dice-eligible hit: who attacks and how. {@code projectile} is null for melee. */
    public record Hit(Kind kind, LivingEntity attacker, @Nullable Projectile projectile) { }

    /** Defender values: AC and damage modifiers. */
    public record Defense(int armorClass, DamageModifiers modifiers) { }

    /**
     * Resolves one damage event and applies the outcome to it (cancel, or new amount and no ARMOR reduction).
     *
     * @param rng   the attack's randomness (server: {@link CombatRng}; GameTests pass their own)
     * @param swing the attacking player's melee swing captured this tick ({@link SwingTracker#current}), else null
     */
    public static Resolution handle(LivingIncomingDamageEvent event, Rng rng, @Nullable SwingTracker.Swing swing) {
        LivingEntity target = event.getEntity();
        DamageSource source = event.getSource();
        Hit hit = classify(source);
        if (hit == null) return vanilla(event, null);

        // Sweep backstop (sweeps are already switched off in SweepAttackEvent, CombatEvents): Player.attack hurts sweep
        // victims with the SAME damage source as the primary target (Player.java:1323-1329), so any player melee hit
        // on another entity in the swing's tick is a sweep victim.
        boolean playerMelee = hit.kind() == Kind.MELEE && hit.attacker() instanceof Player;
        if (playerMelee && swing != null && !swing.isPrimaryTarget(target)) {
            event.setCanceled(true);
            log(hit, target, "sweep victim cancelled");
            return new Resolution(Status.SWEEP_CANCELLED, hit.kind(), hit.attacker(), null, null, false, -1, 0, 0);
        }

        AttackProfile profile = attackerProfile(hit);
        if (profile == null) return vanilla(event, hit);
        Defense defense = defenseOf(target);
        if (defense == null) return vanilla(event, hit);

        // Invulnerability frames (LivingEntity.java:1190-1198, checked AFTER this event, L1153): vanilla ignores a hit
        // with invulnerableTime > 10 (and no BYPASSES_COOLDOWN) when amount <= lastHurt; a bigger hit deals only
        // amount - lastHurt. Replicate the ignore case exactly: those hits are not rolled. A bigger hit is rolled, and
        // vanilla then subtracts lastHurt from the dice amount (or drops it if the dice are not above lastHurt).
        if ((float) target.invulnerableTime > 10.0F && !source.is(DamageTypeTags.BYPASSES_COOLDOWN)
            && event.getAmount() <= lastHurt(target)) {
            log(hit, target, "inside invulnerability frames (" + target.invulnerableTime + ", amount " + event.getAmount()
                + " <= lastHurt " + lastHurt(target) + "): not rolled, vanilla ignores it");
            return new Resolution(Status.INVULNERABLE_IGNORED, hit.kind(), hit.attacker(), profile, null, false, -1, 0,
                event.getAmount());
        }

        // A missed arrow bounces back (AbstractArrow.java:432-434) and may touch the same target again: one roll only.
        if (hit.projectile() != null && MISSED.get(hit.projectile()) == target) {
            event.setCanceled(true);
            log(hit, target, "projectile already missed this target: cancelled, not re-rolled");
            return new Resolution(Status.ALREADY_MISSED, hit.kind(), hit.attacker(), profile, null, false, -1, 0, 0);
        }

        boolean weakSwing = playerMelee && swing != null && swing.charge() <= FULL_CHARGE;
        RollMode rangeMode = RollMode.NORMAL;
        double distanceFeet = -1;
        if (hit.kind() == Kind.PROJECTILE) {
            distanceFeet = hit.attacker().distanceTo(target) * FEET_PER_BLOCK;
            if (!Double.isFinite(distanceFeet) || distanceFeet < 0) distanceFeet = 0;
            Optional<RollMode> mode = AttackResolver.rangeMode(profile, distanceFeet);
            if (mode.isEmpty()) {
                event.setCanceled(true);
                MISSED.put(hit.projectile(), target);
                log(hit, target, profile.name() + " beyond long range (" + Math.round(distanceFeet) + " ft): miss");
                return new Resolution(Status.OUT_OF_RANGE, hit.kind(), hit.attacker(), profile, null, false,
                    Set.of(), distanceFeet, 0, 0, hit.projectile());
            }
            rangeMode = mode.get();
        }
        Set<Penalty> penalties = penalties(hit);
        if (weakSwing || penalties.contains(Penalty.HALF_DRAWN)) {
            profile = profile.withAttackBonusDelta(-WEAK_SWING_PENALTY);
        }
        // Dodge (SRD 5.2.1 Rules Glossary "Dodge [Action]", srd-5.2.1.txt L33371-33378): attack rolls against a
        // Dodging creature have Disadvantage. The "can see the attacker" / Incapacitated / Speed 0 conditions are not
        // modelled here (D20 has no conditions yet); the integrating mod decides who is Dodging.
        boolean dodging = D20Services.isDodging(target);
        RollMode mode = RollMode.combine(rangeMode, weakSwing ? RollMode.DISADVANTAGE : RollMode.NORMAL,
            dodging ? RollMode.DISADVANTAGE : RollMode.NORMAL,
            penalties.isEmpty() ? RollMode.NORMAL : RollMode.DISADVANTAGE);

        AttackResult result = AttackResolver.resolve(rng, profile, mode, defense.armorClass(), defense.modifiers());
        if (!result.isHit()) {
            event.setCanceled(true);
            if (hit.projectile() != null) MISSED.put(hit.projectile(), target);
            log(hit, target, describe(result, 0, 0));
            return new Resolution(Status.MISS, hit.kind(), hit.attacker(), profile, result, weakSwing, penalties,
                distanceFeet, 0, 0, hit.projectile());
        }
        if (hit.attacker() instanceof ServerPlayer thrower && UtilityThrows.isUtilityThrow(hit.projectile())) {
            // A hit keeps vanilla's damage (0; 3 to a blaze; 1 for a wind charge). Snowball/egg: the target saves
            // against the knockback now; a wind charge's push is saved against in its burst (UtilityThrows).
            float amount = event.getAmount();
            log(hit, target, describe(result, 0, amount) + " (utility throw, vanilla damage)");
            if (!(hit.projectile() instanceof net.minecraft.world.entity.projectile.windcharge.WindCharge)) {
                UtilityThrows.knockbackSave(rng, thrower, target, hit.projectile().getName());
            }
            return new Resolution(Status.HIT, hit.kind(), hit.attacker(), profile, result, false, penalties,
                distanceFeet, 0, amount, hit.projectile());
        }
        float bonus = defense.modifiers().isImmune(profile.damageType()) ? 0
            : enchantmentBonus(hit, target, source, swing) + itemBonus(hit, target, source) + effectBonus(hit);
        float amount = Math.max(0.0F, result.damageDealt() + bonus);
        // User decision 2026-12-16: difficulty still scales hits on players, with vanilla's own function (Easy
        // min(a/2+1, a), Normal a, Hard a*1.5, Peaceful 0 — per the damage type's scaling; Player.java:936).
        if (target instanceof Player player) {
            amount = Math.max(0.0F, source.type().scaling().getScalingFunction()
                .scaleDamage(source, player, amount, player.level().getDifficulty()));
        }
        event.setAmount(amount);
        ROLLED.put(event.getContainer(), Boolean.TRUE);
        // AC replaces armor points: zero the ARMOR reduction (set in actuallyHurt, LivingEntity.java:1787; modifiers
        // run when vanilla sets it, DamageContainer.java:153-163). ENCHANTMENTS (Protection) and MOB_EFFECTS stay.
        event.addReductionModifier(DamageContainer.Reduction.ARMOR, (container, reduction) -> 0.0F);
        log(hit, target, describe(result, bonus, amount));
        return new Resolution(Status.HIT, hit.kind(), hit.attacker(), profile, result, weakSwing, penalties,
            distanceFeet, bonus, amount, hit.projectile());
    }

    /** The shot's and the weapon's own sources of Disadvantage (user request 2026-12-19). */
    private static Set<Penalty> penalties(Hit hit) {
        EnumSet<Penalty> found = EnumSet.noneOf(Penalty.class);
        if (hit.projectile() != null) {
            ShotTracker.Shot shot = ShotTracker.of(hit.projectile());
            if (shot.partlyDrawn()) found.add(Penalty.HALF_DRAWN);
            if (shot.enemyClose()) found.add(Penalty.ENEMY_CLOSE);
        }
        if (heavyDisadvantage(hit)) found.add(Penalty.HEAVY);
        return found;
    }

    /** Heavy property (SRD L20333-20338) of the weapon used. A bow swung in melee is improvised, so it doesn't count. */
    private static boolean heavyDisadvantage(Hit hit) {
        LivingEntity attacker = hit.attacker();
        ItemStack weapon = attacker.getMainHandItem();
        if (hit.projectile() != null) {
            if (!(hit.projectile() instanceof AbstractArrow arrow)) return false;
            ItemStack fired = arrow.getWeaponItem();
            if (fired != null) weapon = fired;
        }
        WeaponMatch match = weapon.isEmpty() ? null : EquipmentRegistry.weaponFor(weapon);
        if (match == null) return false;
        WeaponCategory category = match.weapon().category();
        boolean ranged = category == WeaponCategory.SIMPLE_RANGED || category == WeaponCategory.MARTIAL_RANGED;
        if (ranged && hit.kind() == Kind.MELEE) return false;
        if (attacker instanceof ServerPlayer player) {
            return WeaponAttacks.heavyDisadvantage(match.weapon(), D20Services.sheets().sheetFor(player).abilities());
        }
        // Mob files give modifiers, read as the even score (StatBlockParser: 10 + 2 x mod). +1 may as well be a 13, so
        // a mob gets the odd score: only a modifier of 0 or less is too weak.
        Ability needed = ranged ? Ability.DEX : Ability.STR;
        return D20Services.creatures().createStatBlock(attacker).map(sb -> WeaponAttacks.heavyDisadvantage(
            match.weapon(), sb.abilities().with(needed, Math.min(30, sb.abilities().score(needed) + 1)))).orElse(false);
    }

    private static Resolution vanilla(LivingIncomingDamageEvent event, @Nullable Hit hit) {
        return new Resolution(Status.VANILLA, hit == null ? null : hit.kind(), hit == null ? null : hit.attacker(), null,
            null, false, -1, 0, event.getAmount());
    }

    /**
     * A direct melee hit (direct entity == causing entity, a living attacker, an attack damage type) or a projectile
     * hit (a {@link Projectile} owned by a living entity, a projectile damage type); else null. A player's projectile
     * counts only for arrows, bolts and tridents ({@link AbstractArrow}).
     */
    @Nullable
    public static Hit classify(DamageSource source) {
        Entity direct = source.getDirectEntity();
        Entity cause = source.getEntity();
        if (direct == null || !(cause instanceof LivingEntity attacker)) return null;
        if (direct == cause) {
            return isAny(source, MELEE_TYPES) ? new Hit(Kind.MELEE, attacker, null) : null;
        }
        if (direct instanceof Projectile projectile && isAny(source, PROJECTILE_TYPES)) {
            if (attacker instanceof Player && !(projectile instanceof AbstractArrow)
                && !UtilityThrows.isUtilityThrow(projectile)) return null;
            return new Hit(Kind.PROJECTILE, attacker, projectile);
        }
        return null;
    }

    private static boolean isAny(DamageSource source, List<ResourceKey<DamageType>> types) {
        for (ResourceKey<DamageType> type : types) {
            if (source.is(type)) return true;
        }
        return false;
    }

    // ---- attacker -------------------------------------------------------------------------------------------------

    /** The attack the hit is rolled with, or null to leave it vanilla. */
    @Nullable
    public static AttackProfile attackerProfile(Hit hit) {
        LivingEntity attacker = hit.attacker();
        if (attacker instanceof ServerPlayer player) return playerProfile(player, hit);
        return creatureProfile(attacker, hit);
    }

    @Nullable
    private static AttackProfile playerProfile(ServerPlayer player, Hit hit) {
        if (hit.kind() == Kind.MELEE) {
            // Player.attack swings with getWeaponItem() = the main hand (Player.java:1227, LivingEntity.java:2032).
            ItemStack weapon = player.getMainHandItem();
            AttackProfile profile = D20Services.sheets().attackWith(player, weapon, false);
            if (profile.ranged()) {
                // A bow or crossbow swung in melee: an improvised weapon (lead, step 4 W1 note 5).
                profile = WeaponAttacks.improvised(profile.name(), "bludgeoning",
                    D20Services.sheets().sheetFor(player).abilities(), false);
            }
            if (D20Services.isOffHandAttack(player)) {
                // The integrating mod swaps the hands for the off-hand hit, so the main hand is the off-hand weapon.
                WeaponMatch match = EquipmentRegistry.weaponFor(weapon);
                profile = WeaponAttacks.offHandAttack(profile, WeaponAttacks.meleeDamageAbilityModifier(
                    match == null ? null : match.weapon(), D20Services.sheets().sheetFor(player).abilities()));
            }
            return profile;
        }
        if (UtilityThrows.isUtilityThrow(hit.projectile())) {
            // Snowball, egg, wind charge: an improvised thrown attack (user decision 2026-12-16; UtilityThrows).
            return WeaponAttacks.improvised(hit.projectile().getName().getString(), "bludgeoning",
                D20Services.sheets().sheetFor(player).abilities(), true);
        }
        if (!(hit.projectile() instanceof AbstractArrow arrow)) return null;
        // AbstractArrow remembers the launcher in firedFromWeapon (AbstractArrow.java:73, 97-102; getWeaponItem L499-500);
        // a thrown trident's weapon is its own item (ThrownTrident.java:158-161).
        ItemStack weapon = arrow.getWeaponItem();
        if (weapon == null || weapon.isEmpty()) return null; // no launcher recorded (e.g. a summoned arrow)
        return D20Services.sheets().attackWith(player, weapon, arrow instanceof ThrownTrident);
    }

    /**
     * Whether the player can attack the target with this held bow, crossbow or thrown weapon at all: not beyond long range
     * (same profile and distance as the hit itself). True for items that make no attack roll (potions).
     */
    public static boolean inRange(ServerPlayer player, LivingEntity target, ItemStack stack) {
        AttackProfile profile;
        if (stack.is(Items.SNOWBALL) || stack.is(Items.EGG) || stack.is(Items.WIND_CHARGE)) {
            profile = WeaponAttacks.improvised(stack.getHoverName().getString(), "bludgeoning",
                D20Services.sheets().sheetFor(player).abilities(), true);
        } else if (stack.is(Items.TRIDENT) || stack.getItem() instanceof ProjectileWeaponItem) {
            profile = D20Services.sheets().attackWith(player, stack, stack.is(Items.TRIDENT));
        } else {
            return true;
        }
        return AttackResolver.rangeMode(profile, player.distanceTo(target) * FEET_PER_BLOCK).isPresent();
    }

    /**
     * A mob: a held real (non-improvised, non-unarmed) weapon with its stat block's ability scores and proficiency
     * bonus, else the first stat block attack of the matching kind (MELEE / RANGED; SAVE attacks stay vanilla).
     */
    @Nullable
    private static AttackProfile creatureProfile(LivingEntity attacker, Hit hit) {
        StatBlockDef def = CreatureRegistry.INSTANCE.definitionFor(attacker);
        if (def == null) return null;
        StatBlock statBlock = D20Services.creatures().createStatBlock(attacker).orElse(null);
        if (statBlock == null) return null;
        boolean melee = hit.kind() == Kind.MELEE;

        ItemStack weapon = ItemStack.EMPTY;
        boolean thrown = false;
        if (melee) {
            weapon = attacker.getMainHandItem(); // Mob.doHurtTarget uses getWeaponItem() = main hand (Mob.java:1496)
        } else if (hit.projectile() instanceof AbstractArrow arrow) {
            ItemStack fired = arrow.getWeaponItem();
            weapon = fired != null ? fired : attacker.getMainHandItem();
            thrown = arrow instanceof ThrownTrident;
        }
        WeaponMatch match = weapon.isEmpty() ? null : EquipmentRegistry.weaponFor(weapon);
        if (match != null && isRealWeapon(match.weapon())) {
            WeaponDefinition w = match.weapon();
            String name = weapon.getHoverName().getString();
            boolean otherHandFree = (weapon == attacker.getOffhandItem() ? attacker.getMainHandItem()
                : attacker.getOffhandItem()).isEmpty();
            AttackProfile profile = WeaponAttacks.forWeapon(name, w, match.tier(), statBlock.abilities(),
                statBlock.proficiencyBonus(), true, otherHandFree, thrown);
            if (melee && profile.ranged()) {
                return offHand(attacker, WeaponAttacks.improvised(name, "bludgeoning", statBlock.abilities(), false),
                    WeaponAttacks.meleeDamageAbilityModifier(null, statBlock.abilities()));
            }
            if (melee) {
                return offHand(attacker, profile, WeaponAttacks.meleeDamageAbilityModifier(w, statBlock.abilities()));
            }
            if (profile.ranged()) return profile;
            // A projectile from a weapon that gives no ranged profile: use the stat block's ranged attack.
        }
        AttackDef.Kind wanted = melee ? AttackDef.Kind.MELEE : AttackDef.Kind.RANGED;
        for (AttackDef attack : def.attacks()) {
            if (attack.kind() != wanted) continue;
            Integer mod = attack.ability() == null ? null : statBlock.abilityModifier(attack.ability());
            Integer normal = attack.range() == null ? null : attack.range().normalFeet();
            Integer longRange = attack.range() == null ? null : attack.range().longFeet();
            String type = attack.damageType() != null ? attack.damageType() : "bludgeoning";
            AttackProfile profile = WeaponAttacks.creatureAttack(attack.name(), !melee, mod, attack.toHit(),
                attack.damage(), type, statBlock.proficiencyBonus(), normal, longRange);
            return melee ? offHand(attacker, profile, mod == null ? 0 : mod) : profile;
        }
        return null;
    }

    /**
     * Two-weapon fighting (SRD 5.2.1 Weapons, "Light", srd-5.2.1.txt L20340-20349): during the attacker's off-hand
     * attack ({@link D20Services#isOffHandAttack}) a positive ability modifier is not added to damage.
     */
    private static AttackProfile offHand(LivingEntity attacker, AttackProfile profile, int abilityModifier) {
        return D20Services.isOffHandAttack(attacker) ? WeaponAttacks.offHandAttack(profile, abilityModifier) : profile;
    }

    private static boolean isRealWeapon(WeaponDefinition weapon) {
        return weapon.category() != WeaponCategory.UNARMED && weapon.category() != WeaponCategory.IMPROVISED
            && !EquipmentRegistry.UNARMED_STRIKE.equals(weapon.id());
    }

    // ---- target ---------------------------------------------------------------------------------------------------

    /** The target's AC and damage modifiers: a player's sheet or a mob's stat block; null (vanilla) without a file. */
    @Nullable
    public static Defense defenseOf(LivingEntity target) {
        if (target instanceof ServerPlayer player) {
            CharacterSheet sheet = D20Services.sheets().sheetFor(player);
            return new Defense(sheet.armorClass(), sheet.damageModifiers());
        }
        if (target instanceof Player) return null;
        return D20Services.creatures().createStatBlock(target)
            .map(sb -> new Defense(sb.armorClass(), sb.damageModifiers())).orElse(null);
    }

    /** Damage containers of hits resolved by dice (HIT), so the shield listener can tell them apart. */
    private static final java.util.Map<DamageContainer, Boolean> ROLLED =
        java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** True if {@code projectile} already missed {@code target} (its attack roll failed or it was out of range). */
    public static boolean missed(Projectile projectile, Entity target) {
        return MISSED.get(projectile) == target;
    }

    /** True if this hit was resolved by dice (a shield's +2 AC already counted). */
    public static boolean wasRolled(DamageContainer container) {
        return ROLLED.containsKey(container);
    }

    /**
     * The weapon item's own bonus on a player's melee hit (user decision 2026-12-16): vanilla adds
     * {@code Item.getAttackDamageBonus} unscaled by the swing charge (Player.java:1251). For the mace that is the smash
     * bonus from fall distance plus Density (MaceItem.java:119-139); fallDistance is still set during hurt (it is reset
     * afterwards in postHurtEnemy). Added once after the dice, not doubled on a crit. Mobs never get it (Mob.doHurtTarget
     * does not call it).
     */
    public static float itemBonus(Hit hit, LivingEntity target, DamageSource source) {
        if (hit.kind() != Kind.MELEE || !(hit.attacker() instanceof Player player)) return 0;
        ItemStack weapon = player.getWeaponItem();
        if (weapon.isEmpty()) return 0;
        return Math.max(0.0F, weapon.getItem().getAttackDamageBonus(target, 0.0F, source));
    }

    // ---- enchantments ---------------------------------------------------------------------------------------------

    /**
     * The vanilla enchantment damage of this hit (user decision 3), added once after the dice:
     * {@code EnchantmentHelper.modifyDamage(level, weapon, target, source, base) - base} (EnchantmentHelper.java:199-205;
     * Sharpness, Smite, Bane, Impaling and Power are additive DAMAGE effects, e.g. Power: Enchantments.java:851-857).
     * Scaled the vanilla way: a player's melee bonus by the swing charge ({@code f1 *= f2}, Player.java:1229-1232, the
     * weapon being getWeaponItem(), ServerPlayer.java:2162-2163); an arrow's by its speed (AbstractArrow.java:355-363);
     * a mob's melee (Mob.java:1493-1496) and a trident (ThrownTrident.java:115-120) unscaled.
     */
    public static float enchantmentBonus(Hit hit, LivingEntity target, DamageSource source,
                                         @Nullable SwingTracker.Swing swing) {
        if (!(target.level() instanceof ServerLevel level)) return 0;
        LivingEntity attacker = hit.attacker();
        ItemStack weapon;
        float base;
        float scale = 1.0F;
        if (hit.kind() == Kind.MELEE) {
            weapon = attacker.getWeaponItem();
            AttributeInstance damage = attacker.getAttribute(Attributes.ATTACK_DAMAGE);
            base = damage != null ? (float) damage.getValue() : 1.0F;
            if (attacker instanceof Player player) {
                scale = swing != null ? swing.charge() : player.getAttackStrengthScale(0.5F);
            }
        } else if (hit.projectile() instanceof ThrownTrident trident) {
            weapon = trident.getWeaponItem();
            base = TRIDENT_BASE_DAMAGE;
        } else if (hit.projectile() instanceof AbstractArrow arrow) {
            weapon = arrow.getWeaponItem();
            base = (float) arrow.getBaseDamage();
            // User decision 2026-12-16: Power is flat like Sharpness (0.5 per level, Enchantments.java:851-857), not
            // scaled by arrow speed as vanilla does (AbstractArrow.java:355-363).
        } else {
            return 0;
        }
        if (weapon == null || weapon.isEmpty()) return 0;
        float bonus = (EnchantmentHelper.modifyDamage(level, weapon, target, source, base) - base) * scale;
        return Math.max(0.0F, bonus);
    }

    /**
     * Strength and Weakness on a melee hit (user decision 2026-12-19): vanilla's flat amounts, +3 per Strength level and
     * -4 per Weakness level (MobEffects L49-53, L74-78), after the dice, not doubled on a crit. Projectiles: none, as
     * vanilla. The hit never goes below 0 damage.
     */
    public static float effectBonus(Hit hit) {
        if (hit.kind() != Kind.MELEE) return 0;
        MobEffectInstance strength = hit.attacker().getEffect(MobEffects.DAMAGE_BOOST);
        MobEffectInstance weakness = hit.attacker().getEffect(MobEffects.WEAKNESS);
        return (strength == null ? 0 : 3.0F * (strength.getAmplifier() + 1))
            - (weakness == null ? 0 : 4.0F * (weakness.getAmplifier() + 1));
    }

    // ---- logging --------------------------------------------------------------------------------------------------

    static String describe(AttackResult r, float bonus, float amount) {
        StringBuilder sb = new StringBuilder();
        sb.append(r.profile().name()).append(": d20 ").append(r.roll().naturals()).append(' ').append(r.roll().mode())
            .append(" → ").append(r.roll().natural()).append(r.roll().modifier() >= 0 ? " + " : " - ")
            .append(Math.abs(r.roll().modifier())).append(" = ").append(r.roll().total())
            .append(" vs AC ").append(r.targetArmorClass()).append(": ").append(r.outcome());
        if (r.isHit()) {
            sb.append(", damage ").append(r.damageRoll()).append(" → ").append(r.damageDealt()).append(' ')
                .append(r.profile().damageType()).append(" + enchantments/item ").append(bonus).append(" = ").append(amount);
        }
        return sb.toString();
    }

    private static void log(Hit hit, LivingEntity target, String message) {
        D20Mod.LOGGER.debug("[dice combat] {} {} → {}: {}", hit.kind(), hit.attacker(), target, message);
    }
}
