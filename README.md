# EW's D20 (modid `ewd20`)

A NeoForge 1.21.1 mod that brings rules compatible with fifth edition to Minecraft combat: ability scores, a
character sheet, Armor Class, proficiency, stat blocks for vanilla mobs, and dice attack rolls — in real time.

- Works on its own (real-time dice combat).
- With **EW's Battle Map** (`~/ew-mods/ewbattlemap`) installed, it resolves attacks inside turn-based encounters.
- With **NeoOrigins** installed (optional), origins and classes can change the character sheet through power types.
- Languages: English, Simplified Chinese, Traditional Chinese (Taiwan) and Japanese.
  The Chinese and Japanese texts are our own translations, not official ones (the SRD 5.2.1 has none in these languages).

Status (2026-12-16, pre-release): split out of EW's Battle Map (plan:
`~/ew-mods/ewbattlemap/docs/proposals/three-piece-split.md`). Working: 97 stat blocks, 11 weapons, 9 armors; every
melee and projectile hit between living creatures rolls a d20 against Armor Class with damage dice, in real time;
player ability scores (standard array or point buy) with a character sheet screen (key K); and, when EW's Battle Map
is installed, initiative and speed from sheets and stat blocks plus a sheet locked for the whole encounter. Needs a
playtest: `docs/playtest-step4.md`.

This work includes material from the System Reference Document 5.2.1 ("SRD 5.2.1") by Wizards of the Coast LLC,
available at https://www.dndbeyond.com/srd. The SRD 5.2.1 is licensed under the Creative Commons Attribution 4.0
International License, available at https://creativecommons.org/licenses/by/4.0/legalcode.

## Building
`./gradlew build` works on a fresh clone and builds D20 on its own. The optional EW's Battle Map integration
(`compat/battlemap`) is compiled only when the engine jar is found: by default
`../ewbattlemap/build/libs/ewbattlemap-0.1.0.jar` (clone https://github.com/EW2266/ewbattlemap next to this repo and
build it first), or pass `-Pbattlemap_jar=/path/to/jar`. `-Pno_battlemap` forces a standalone build.
