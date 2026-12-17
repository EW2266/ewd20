# EW's D20 (modid `ewd20`)

The fifth-edition rules mod, split out of EW's Battle Map (`~/ew-mods/ewbattlemap`, the turn-based / top-down
engine). Two separate repos under `~/ew-mods/`, folder = modid (user decision 2026-12-16). Plan:
`~/ew-mods/ewbattlemap/docs/proposals/three-piece-split.md`. Step 2 (2026-12-16): rules code, data and tests copied
from the engine (commit a1db04d), package `io.github.ew2266.d20`, data under `data/ewd20/ewd20/`.

## Ground rules (same as EW's Battle Map)
0. Built-in content is vanilla Minecraft only. Other mods (e.g. NeoForge NeoOrigins) only as optional integrations
   through their public APIs, datapacks or KubeJS. (User decision 2026-12-16; EW's Battle Map keeps its stricter
   vanilla-only rule.)
1. From scratch: no code from other mods, and no reading or decompiling them.
2. No D&D / Baldur's Gate branding, names, UI or art; only "compatible with fifth edition" wording; never
   "d20 System". Rules content only from the SRD 5.2.1 under CC-BY-4.0 with the attribution in README.md.
3. Verify Minecraft/NeoForge APIs against sources, never from memory; cite file:line.
4. Rules questions are answered from the SRD 5.2.1 text (`docs/reference/srd-5.2.1.txt`),
   citing section and line; ambiguous "GM decides" points go to the user.
5. Commits are authored as EW2266 only; no Claude co-author/attribution lines. Don't push or publish without asking.

## Machine constraints
WSL, ~11 GB RAM, 4 cores. One Gradle process at a time across both repos, 2 GB heap, no daemon.
Never leave a game or server running.

## Layout and checks
- `src/main/java/io/github/ew2266/d20/`: `rules/` (pure Java, no game imports, enforced by `RulesPurityTest`: dice,
  sheet, combat, data/equipment), `server/data` (stat block + equipment datapack loaders), `server/sheet` (stored
  scores, `PlayerSheetService`, sheet sync), `server/combat` (real-time dice resolver on `LivingIncomingDamageEvent`),
  `server/service` (`D20Services`), `client/sheet` (sheet screen, key K), `compat/battlemap` (EW's Battle Map
  integration, loaded reflectively; excluded from the build when the engine jar is missing or with `-Pno_battlemap`),
  `gametest/` (data, sheet, combat GameTests).
- Data: `src/main/resources/data/ewd20/ewd20/{stat_block,weapon,armor}/` (format: `docs/data-format.md`).
- Checks: `tools/gradle.sh build` (compile + JUnit) and `tools/gradle.sh runGameTestServer`; the lock is shared with
  the engine. A mod-loading crash still prints BUILD SUCCESSFUL: look for `All N required tests passed`.
- Orchestration log: `~/ew-mods/orchestration-log.md` (shared, outside git).
