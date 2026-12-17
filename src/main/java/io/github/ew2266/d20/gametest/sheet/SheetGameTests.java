package io.github.ew2266.d20.gametest.sheet;

import io.github.ew2266.d20.D20Mod;
import io.github.ew2266.d20.gametest.TestPlayers;
import io.github.ew2266.d20.rules.combat.AbilityScoreRules;
import io.github.ew2266.d20.rules.combat.AttackProfile;
import io.github.ew2266.d20.rules.sheet.Ability;
import io.github.ew2266.d20.rules.sheet.AbilityScores;
import io.github.ew2266.d20.rules.sheet.CharacterSheet;
import io.github.ew2266.d20.server.data.equipment.EquipmentRegistry;
import io.github.ew2266.d20.server.service.D20Services;
import io.github.ew2266.d20.server.service.PlayerSheets;
import io.github.ew2266.d20.server.sheet.SheetTestAccess;
import io.github.ew2266.d20.server.sheet.SheetRequests;
import io.github.ew2266.d20.server.sheet.SheetSync;
import io.github.ew2266.d20.server.sheet.SheetViewPayload;
import io.github.ew2266.d20.server.sheet.SetAbilityScoresPayload;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Player sheets on a real survival mock player: defaults, AC from armor, storing ability scores, the attack profiles
 * and the equality-driven sheet push. Defaults STR 15 / DEX 14 give STR +2, DEX +2; proficiency bonus +2.
 */
@GameTestHolder(D20Mod.MODID)
@PrefixGameTestTemplate(false)
public final class SheetGameTests {
    private SheetGameTests() { }

    /** Runs {@code body} with a fresh survival player and always removes the player from the player list. */
    private static void withPlayer(GameTestHelper helper, Consumer<ServerPlayer> body) {
        ServerPlayer player = TestPlayers.survival(helper);
        try {
            body.accept(player);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static PlayerSheets sheets() { return D20Services.sheets(); }

    private static void check(GameTestHelper helper, boolean ok, String message) {
        helper.assertTrue(ok, message);
    }

    @GameTest(template = "empty")
    public static void defaultSheet(GameTestHelper helper) {
        withPlayer(helper, player -> {
            check(helper, sheets() != PlayerSheets.NO_OP, "PlayerSheets service not registered");
            CharacterSheet sheet = sheets().sheetFor(player);
            check(helper, sheet.abilities().equals(AbilityScoreRules.DEFAULT), "default scores: " + sheet.abilities());
            check(helper, sheet.level() == 1 && sheet.proficiencyBonus() == 2, "level 1, pb 2");
            check(helper, sheet.armorClass() == 12, "unarmored 10 + DEX 2, got " + sheet.armorClass());
            check(helper, sheet.speedFeet() == 30, "speed 30, got " + sheet.speedFeet());
            check(helper, sheet.maxHitPoints() == 20 && sheet.currentHitPoints() == 20,
                "HP 20/20, got " + sheet.currentHitPoints() + "/" + sheet.maxHitPoints());
            player.setHealth(13.5F);
            check(helper, sheets().sheetFor(player).currentHitPoints() == 14, "health 13.5 rounds up to 14");

            SheetViewPayload view = SheetSync.build(player);
            check(helper, view.scores().equals(List.of(15, 14, 13, 10, 12, 8)), "payload scores " + view.scores());
            check(helper, !view.chosen() && view.canEdit(), "not chosen, editable");
            check(helper, view.armorClass() == 12 && view.speedFeet() == 30 && view.initiativeBonus() == 2,
                "payload AC/speed/init: " + view);
            check(helper, view.hp() == 14 && view.maxHp() == 20, "payload HP " + view.hp() + "/" + view.maxHp());
            check(helper, view.armorText().getString().equals("No armor"), "armor text " + view.armorText().getString());
            check(helper, view.attacks().size() == 1, "empty hand: only Unarmed Strike, got " + view.attacks());
            SheetViewPayload.AttackLine unarmed = view.attacks().get(0);
            check(helper, unarmed.attackBonus() == 4 && unarmed.damageText().equals("1+2")
                && unarmed.damageType().equals("bludgeoning") && !unarmed.ranged(), "unarmed line " + unarmed);
        });
    }

    @GameTest(template = "empty")
    public static void armorChangesAc(GameTestHelper helper) {
        withPlayer(helper, player -> {
            wear(player, Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS);
            CharacterSheet iron = sheets().sheetFor(player);
            check(helper, iron.armorClass() == 16 && iron.speedFeet() == 30, "iron: AC 16, speed 30, got "
                + iron.armorClass() + ", " + iron.speedFeet());
            player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            check(helper, sheets().sheetFor(player).armorClass() == 18, "iron + shield: AC 18");
            check(helper, SheetSync.build(player).armorText().getString().equals("Chain Mail + Shield"),
                "armor text " + SheetSync.build(player).armorText().getString());
            player.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);

            wear(player, Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS);
            check(helper, sheets().sheetFor(player).armorClass() == 17, "diamond: AC 17");
            check(helper, sheets().sheetFor(player).speedFeet() == 30, "STR 15 meets diamond's STR 15");
            // STR 8 (point buy) is below diamond's requirement: -10 ft.
            check(helper, SheetRequests.trySetScores(player, AbilityScoreRules.Method.POINT_BUY,
                List.of(8, 15, 15, 15, 8, 8)) == SheetRequests.Result.ACCEPTED, "point buy 8/15/15/15/8/8");
            check(helper, sheets().sheetFor(player).speedFeet() == 20, "STR 8 in diamond: speed 20, got "
                + sheets().sheetFor(player).speedFeet());

            wear(player, Items.AIR, Items.AIR, Items.AIR, Items.AIR);
            check(helper, sheets().sheetFor(player).armorClass() == 12, "unarmored again: 10 + DEX 2");
        });
    }

    @GameTest(template = "empty")
    public static void storeScores(GameTestHelper helper) {
        withPlayer(helper, player -> {
            var method = AbilityScoreRules.Method.STANDARD_ARRAY;
            check(helper, SheetRequests.trySetScores(player, method, List.of(15, 15, 15, 15, 15, 15))
                == SheetRequests.Result.INVALID, "not a permutation of the array");
            check(helper, SheetRequests.trySetScores(player, method, List.of(0, 14, 13, 12, 10, 8))
                == SheetRequests.Result.INVALID, "score 0 is illegal");
            check(helper, SheetRequests.trySetScores(player, AbilityScoreRules.Method.POINT_BUY,
                List.of(15, 15, 15, 15, 8, 8)) == SheetRequests.Result.INVALID, "point buy over 27");
            check(helper, sheets().sheetFor(player).abilities().equals(AbilityScoreRules.DEFAULT),
                "invalid assignments change nothing");
            check(helper, !SheetSync.build(player).chosen(), "still not chosen");

            check(helper, SheetRequests.trySetScores(player, method, List.of(8, 10, 12, 13, 14, 15))
                == SheetRequests.Result.ACCEPTED, "standard array permutation");
            AbilityScores stored = sheets().sheetFor(player).abilities();
            check(helper, stored.equals(AbilityScores.of(8, 10, 12, 13, 14, 15)), "stored " + stored);
            check(helper, sheets().sheetFor(player).armorClass() == 10, "DEX 10: AC 10");

            // Through the packet handler: always answers with a fresh sheet.
            SheetRequests.handleSetScores(player, new SetAbilityScoresPayload(method, List.of(15, 14, 13, 12, 10, 8)));
            SheetViewPayload pushed = SheetTestAccess.lastPushed(player);
            check(helper, pushed != null && pushed.chosen() && pushed.scores().equals(List.of(15, 14, 13, 12, 10, 8)),
                "pushed after handleSetScores: " + pushed);

            // In combat: refused, and the sheet says it can't be edited.
            SheetTestAccess.markInCombat(player);
            check(helper, SheetRequests.trySetScores(player, method, List.of(8, 10, 12, 13, 14, 15))
                == SheetRequests.Result.IN_COMBAT, "refused in combat");
            check(helper, !SheetSync.build(player).canEdit(), "canEdit false in combat");
            check(helper, sheets().sheetFor(player).abilities().score(Ability.STR) == 15, "unchanged in combat");

            // Persistence: the attachment survives a save/load and is copied to the respawned player on death.
            AbilityScores before = sheets().sheetFor(player).abilities();
            check(helper, SheetTestAccess.roundTrip(player).scores().equals(before), "NBT round trip");
            ServerPlayer clone = TestPlayers.survival(helper);
            try {
                clone.copyAttachmentsFrom(player, true);
                check(helper, sheets().sheetFor(clone).abilities().equals(before) && SheetSync.build(clone).chosen(),
                    "copyOnDeath");
            } finally {
                helper.getLevel().getServer().getPlayerList().remove(clone);
            }
        });
    }

    @GameTest(template = "empty")
    public static void attackProfiles(GameTestHelper helper) {
        withPlayer(helper, player -> {
            // Iron sword = longsword tier 2, versatile 1d10 with the off hand empty: +2 STR +2 pb +2 tier.
            ItemStack sword = new ItemStack(Items.IRON_SWORD);
            player.setItemSlot(EquipmentSlot.MAINHAND, sword);
            AttackProfile s = sheets().attackWith(player, sword, false);
            check(helper, s.attackBonus() == 6 && s.damage().toString().equals("1d10") && s.damageBonus() == 4
                && s.damageType().equals("slashing") && !s.ranged(), "iron sword two-handed: " + s);
            player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            AttackProfile s1 = sheets().attackWith(player, sword, false);
            check(helper, s1.damage().toString().equals("1d8") && SheetSync.damageText(s1).equals("1d8+4"),
                "iron sword with a shield: " + s1);
            player.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            check(helper, sheets().isProficient(player, EquipmentRegistry.weaponFor(sword).weapon()), "proficient");

            // Bow = longbow: DEX +2 + pb 2, 1d8+2 piercing, 150/600.
            AttackProfile b = sheets().attackWith(player, new ItemStack(Items.BOW), false);
            check(helper, b.attackBonus() == 4 && b.damage().toString().equals("1d8") && b.damageBonus() == 2
                && b.ranged() && Integer.valueOf(150).equals(b.normalRangeFeet())
                && Integer.valueOf(600).equals(b.longRangeFeet()), "bow: " + b);

            // Throwing the bow itself: improvised bludgeoning throw, 1d4 + STR, 20/60, no proficiency.
            AttackProfile bt = sheets().attackWith(player, new ItemStack(Items.BOW), true);
            check(helper, bt.attackBonus() == 2 && bt.damage().toString().equals("1d4") && bt.damageBonus() == 2
                && bt.damageType().equals("bludgeoning") && bt.ranged()
                && Integer.valueOf(20).equals(bt.normalRangeFeet()), "thrown bow: " + bt);

            // Empty hand = Unarmed Strike: STR +2 + pb 2, damage 1 + 2.
            AttackProfile u = sheets().attackWith(player, ItemStack.EMPTY, false);
            check(helper, u.attackBonus() == 4 && u.damage().toString().equals("1") && u.damageBonus() == 2
                && u.damageType().equals("bludgeoning") && u.name().equals("Unarmed Strike"), "unarmed: " + u);

            // Stick = improvised: no proficiency, 1d4 + STR bludgeoning; thrown 20/60.
            ItemStack stick = new ItemStack(Items.STICK);
            AttackProfile st = sheets().attackWith(player, stick, false);
            check(helper, st.attackBonus() == 2 && st.damage().toString().equals("1d4") && st.damageBonus() == 2
                && st.damageType().equals("bludgeoning") && !st.ranged(), "stick: " + st);
            check(helper, !sheets().isProficient(player, EquipmentRegistry.weaponFor(stick).weapon()),
                "improvised: not proficient");
            AttackProfile stThrown = sheets().attackWith(player, stick, true);
            check(helper, stThrown.ranged() && Integer.valueOf(20).equals(stThrown.normalRangeFeet()),
                "thrown stick: " + stThrown);

            // Sheet lines: main hand + Unarmed Strike.
            SheetViewPayload view = SheetSync.build(player);
            check(helper, view.attacks().size() == 2, "sword + unarmed lines: " + view.attacks());
            SheetViewPayload.AttackLine first = view.attacks().get(0);
            check(helper, first.attackBonus() == 6 && first.damageText().equals("1d10+4"), "sword line " + first);
        });
    }

    @GameTest(template = "empty")
    public static void pushOnlyWhenChanged(GameTestHelper helper) {
        withPlayer(helper, player -> {
            SheetViewPayload atLogin = SheetTestAccess.lastPushed(player);
            check(helper, atLogin != null && atLogin.equals(SheetSync.build(player)), "pushed on login: " + atLogin);
            check(helper, !SheetSync.pushIfChanged(player), "nothing changed: no push");
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            check(helper, SheetSync.pushIfChanged(player), "armor changed: push");
            check(helper, SheetTestAccess.lastPushed(player).armorClass() == 16, "new AC pushed");
            check(helper, !SheetSync.pushIfChanged(player), "same again: no push");
            player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
            check(helper, SheetSync.pushIfChanged(player), "held item changed: push");
            player.setHealth(10.0F);
            check(helper, SheetSync.pushIfChanged(player), "health changed: push");
            check(helper, !SheetSync.pushIfChanged(player), "stable: no push");
        });
    }

    /** The real combat trigger: hurting a mob (LivingIncomingDamageEvent, also when the dice resolver cancels it). */
    @GameTest(template = "empty")
    public static void hittingAMobBlocksEditing(GameTestHelper helper) {
        withPlayer(helper, player -> {
            check(helper, SheetSync.build(player).canEdit(), "editable before the fight");
            LivingEntity zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 1, 1));
            zombie.hurt(player.damageSources().playerAttack(player), 1.0F);
            check(helper, !SheetSync.build(player).canEdit(), "canEdit false after hitting a mob");
            check(helper, SheetRequests.trySetScores(player, AbilityScoreRules.Method.STANDARD_ARRAY,
                List.of(8, 10, 12, 13, 14, 15)) == SheetRequests.Result.IN_COMBAT, "refused after hitting a mob");
        });
    }

    private static void wear(ServerPlayer p, net.minecraft.world.item.Item head, net.minecraft.world.item.Item chest,
                             net.minecraft.world.item.Item legs, net.minecraft.world.item.Item feet) {
        p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(head));
        p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(chest));
        p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(legs));
        p.setItemSlot(EquipmentSlot.FEET, new ItemStack(feet));
    }
}
