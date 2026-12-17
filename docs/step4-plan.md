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
