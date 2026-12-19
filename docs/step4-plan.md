# Step 4 plan: real-time dice attacks, character sheet, Battle Map integration

Split step 4 (`~/ew-mods/ewbattlemap/docs/proposals/three-piece-split.md`). Lead-owned. Run 13, 2026-12-16.

## User decisions (2026-12-16)
1. **Dice scope:** every direct melee or projectile hit between living entities uses dice, everywhere (players
   and mobs, mob vs mob too). Explosions, fire, falling, potions, thorns, etc. stay vanilla.
2. **Partly charged swings:** a player's melee swing below full charge still makes an attack roll, but with
   **−5 to hit and Disadvantage**. "Full charge" = `player.getAttackStrengthScale(0.5F) > 0.9F` (the vanilla
   threshold for crits and sweeps; lead choice). Damage dice are not scaled.
3. **Enchantments:** the vanilla bonus is added on top. Damage enchantments (Sharpness, Smite, Bane, Power, Impaling…)
   add their vanilla extra damage after the dice, once, and it is not doubled on a crit. Protection-type enchantments keep
   reducing damage the vanilla way (the ENCHANTMENTS reduction stays). Only the vanilla ARMOR reduction is removed,
   because AC replaces it.
4. **Defaults confirmed:** players start with STR 15, DEX 14, CON 13, INT 10, WIS 12, CHA 8 and can reassign them by
   standard array or 27-point buy on the sheet (not in combat). Every player is proficient with all simple and martial
   weapons; improvised weapons never add proficiency.

## Lead decisions (to report)
- Sweep: the extra targets of a sweep hit are cancelled (no sweep in fifth edition; Cleave mastery comes later). The
  primary target gets the attack roll.
- HP stays vanilla health 1:1 (design.md). Damage dice deal that many health points.
- Real-time rolls use a server-wide secure-seeded `Rng`; encounter fights may later use the encounter seed.
- A hit inside vanilla invulnerability frames (target `invulnerableTime > 10` and the source doesn't bypass cooldown)
  is not rolled; vanilla would ignore it anyway (LivingEntity.hurt checks i-frames after LivingIncomingDamageEvent).
- Crits: only a natural 20 (vanilla jump crits don't count). Vanilla knockback stays on a hit; a miss has none.

## Workers and file ownership (one package each; never edit another worker's files)
| Worker | Owns | Builds |
|---|---|---|
| W1 rules | `rules/**` (main + test) | `AbilityScoreRules`, `AttackResolver`, `WeaponAttacks` (TODO stubs), RollMode combination, JUnit tests |
| W2 sheet (server) | `server/sheet/**` except the payload records, `gametest/sheet/**` | ability-score storage (data attachment, survives death), `PlayerSheets` implementation registered in `D20Services`, `SheetRequests`, pushing `SheetViewPayload` when it changes |
| W3 sheet screen (client) | `client/**`, `src/main/resources/assets/ewd20/**` | sheet screen (view + standard array / point buy editor), key binding (default K), lang file |
| W4 combat (server) | `server/combat/**`, `gametest/combat/**` | the real-time dice resolver on `LivingIncomingDamageEvent` (decisions above), attacker/target profiles, feedback messages |
| Lead | `build.gradle`, `D20Mod`, `server/service/**`, `compat/**`, docs | engine soft dependency, `CombatantStatsEvent` listener, integration, Gradle runs |

Contracts that are frozen for workers: `rules/combat/AttackProfile`, `AttackResult`, the method signatures of the
three stubs, `server/sheet/SheetViewPayload`, `SetAbilityScoresPayload`, `SheetNetwork`, `SyncedSheetState`,
`server/service/*`, `server/data/**` (read-only for everyone). Need a change? Ask the lead.
Text shown to players: W3 owns `en_us.json`; others use `Component.translatableWithFallback(key, english)`.

## Checks
- Only one Gradle process at a time, across both repos: always use `tools/gradle.sh` (shared lock). Workers may run
  `tools/gradle.sh compileJava` and `tools/gradle.sh test`. Only W2 and W4 run `tools/gradle.sh runGameTestServer`,
  and only for their own GameTests, at most a few times. A compile error in a package you don't own: wait and retry,
  never edit it.
- W1 can use `tools/rules-test.sh` (plain javac, no Gradle, no lock).
- A GameTest run counts only if the output has `All N required tests passed`; Gradle's BUILD SUCCESSFUL is not enough.
- Verify Minecraft/NeoForge APIs in `~/ew-mods/ewbattlemap/build/mcsrc/` (decompiled 1.21.1 sources); cite file:line.
- Rules come from `docs/reference/srd-5.2.1.txt`; cite section and line.

## Results (2026-12-16, run 13)
- Checks: 270 JUnit (251 rules); GameTests 38/38 with EW's Battle Map, 34/34 without (`-Pno_battlemap`); the client
  reaches the title screen with both mods and no errors. Screen and feel: user playtest, `docs/playtest-step4.md`.
- Lead integration after the workers: `ScoreDraft` uses `AbilityScoreRules` (no duplicate cost table); lang keys from
  W2/W4 added; `D20Services.inEncounter` hook (filled by compat from `BattleMapApi.encounterOf`) so the sheet stays
  locked for a whole encounter, not just 10 s after a hit; `JointEncounterGameTests` (player hit with dice + action
  spent; zombie's scripted miss still ends its turn early). Mock players never tick, so the joint test clears vanilla's
  60-tick spawn protection by reflection.
- D20 hooks `LivingIncomingDamageEvent` at LOW, not the engine's `EncounterAttackEvent`, because it must work without
  the engine. The engine's own cancels (off-turn attacks) are not received, so they are never rolled.
- GameTest classes in `compat/` ship in the jar but are inert in production (`GameTestHooks.isGametestEnabled` is false
  when `FMLLoader.isProduction()`, GameTestHooks.java:32-33).

## User decisions (2026-12-16, after step 4)
- Shield: +2 AC only. A raised shield no longer blocks a hit the dice resolved; other damage (explosions etc.) still
  blocks as vanilla.
- Power: flat like Sharpness (0.5 per level, Power V = +2.5), not scaled by arrow speed.
- Difficulty: mob dice damage on players is scaled by vanilla's own function (Easy min(a/2+1, a), Hard ×1.5,
  Peaceful 0).
- Player snowballs, eggs, wind charges (`server/combat/UtilityThrows`): an improvised thrown attack roll (20/60 ft). A hit
  keeps vanilla damage (0; 3 to a blaze; 1 for a wind charge). The push is a STR save vs DC 8 + thrower's PB + DEX:
  snowball/egg on a hit (success = no knockback); wind charge for every creature in the burst (success = no push; a
  creature the charge missed is not pushed; the thrower's own push, wind charge jumping, stays vanilla).

- Mace smash and Density (2026-12-17): back as a bonus after the dice for players' melee hits, like vanilla
  (`Item.getAttackDamageBonus`, unscaled by charge, not doubled on a crit).
- Shots (2026-12-19): a player's bow released before full draw rolls at −5 with Disadvantage (dice damage unchanged).
  Any ranged attack, mobs' too, has Disadvantage if an enemy that can see the shooter is within 5 ft (one block between
  hitboxes). Both are captured when the projectile is fired (`ShotTracker`), not on impact. Heavy weapons need DEX 13
  (ranged) or STR 13 (melee); mob files only hold modifiers, so a mob needs +1.
- Strength and Weakness (2026-12-19): vanilla's flat +3 / -4 per level on melee hits, players and mobs, after the dice, not
  doubled on a crit, never below 0 damage.
- Firework rockets from a crossbow (2026-12-19, `FireworkBlast`): no attack roll. Everyone in vanilla's blast, the shooter
  too, makes a DEX save vs DC 8 + PB + DEX. Failed: 1d6 + 1d4 per star fire damage, rolled once per shot, no drop with
  distance; saved: half. A Multishot volley counts once per creature. AC and armor points don't matter; Blast Protection
  and a raised shield work as vanilla. The SRD has no such weapon: the damage is ours, set close to vanilla's. Rockets from
  dispensers, elytra boosts and rockets placed by hand stay vanilla.

## Open decisions for the user (from the workers; first three answered above)
- Shields count twice: AC includes +2, and a vanilla shield block still cancels a "hit" afterwards.
- Enchantment bonus follows vanilla: Power scales with arrow speed (full-draw Power V ≈ +9 vs Sharpness V +3); melee
  enchant bonus scales with charge (dice don't).
- Difficulty no longer scales mob damage to players; mace smash and Density are lost; sweeps are off everywhere.
- Not rolled (stay vanilla): player snowballs/eggs/wind charges, SAVE attacks (ghast fireball), mobs without a stat
  block. A drowned's thrown trident misses beyond 60 ft; skeleton `sharpshooter_instinct` not applied.
- Weak swing inside Battle Map turns: an off-turn click could reset the charge so the player's one attack rolls at −5
  with disadvantage (needs playtest).

