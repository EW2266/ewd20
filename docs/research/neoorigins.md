# Research: NeoOrigins integration for EW's D20 (split plan, step 5)

Status: **research only, nothing decided**, 2026-12-16. Every point marked **[DECIDE]** needs the user.

Method (ground rule 1): only public pages were read: the NeoOrigins documentation site, the Modrinth and CurseForge
project pages, the Modrinth public version API, and the GitHub landing page (README and sidebar only). No source
files were opened, and no jar was downloaded or decompiled. The facts below come through a summarising web fetcher,
so method names are reliable but **exact signatures are not quoted**. Check each one against the docs page before
coding. Wherever a fact is only visible in code, this note says **"not documented"**.

Note: the docs site documents the **26.x** builds. It flags some 1.21.1 differences in "1.21.1 vs 26.x" notes
([home](https://cyberday1.github.io/NeoOrigins/)), and the docs themselves say "if a prose doc disagrees with the code,
the code wins" ([COMPATIBILITY](https://cyberday1.github.io/NeoOrigins/COMPATIBILITY)). We cannot check the code, so
doc drift is a standing risk.

---

## 1. What NeoOrigins is

| Fact | Value | Source |
|---|---|---|
| What it is | A "modern, ground-up reimplementation of the Origins experience for NeoForge". It is a port and rewrite, not Apace's code. Credits "Origins by Apace" as the original. | [Modrinth](https://modrinth.com/mod/neo-origins), [CurseForge](https://www.curseforge.com/minecraft/mc-mods/neoorigins) |
| Relation to Origins/Apoli | It reads Fabric Origins/Apoli datapacks natively from `config/originpacks/` and translates power types, some with reduced fidelity. Unsupported types become logged no-ops. "Origins-NeoForge addons" (a different layout) are **not** supported. | [COMPATIBILITY](https://cyberday1.github.io/NeoOrigins/COMPATIBILITY), [PACK_FORMAT](https://cyberday1.github.io/NeoOrigins/PACK_FORMAT) |
| Mod id | `neoorigins` | [JAVA_API](https://cyberday1.github.io/NeoOrigins/JAVA_API) |
| Author | CyberDay (GitHub `CyberDay1`), the only listed owner ("NeoOrigins Team" on CurseForge) | [CurseForge](https://www.curseforge.com/minecraft/mc-mods/neoorigins), [GitHub](https://github.com/CyberDay1/NeoOrigins) |
| Licence | MIT | [Modrinth](https://modrinth.com/mod/neo-origins), [CurseForge](https://www.curseforge.com/minecraft/mc-mods/neoorigins), [GitHub](https://github.com/CyberDay1/NeoOrigins) |
| Current 1.21.1 version | **v2.2.48+1.21.1**, published 2026-12-16 (release). Earlier: v2.2.47 on 12-13, v2.2.46 on 12-11, v2.2.45 on 12-08, v2.2.44 on 12-01. | [Modrinth version API](https://api.modrinth.com/v2/project/neo-origins/version?loaders=["neoforge"]&game_versions=["1.21.1"]) |
| Other game versions | 26.1.x, 26.2, 26.3, 26.4, all from the same version line | [Modrinth](https://modrinth.com/mod/neo-origins) |
| Downloads / activity | Modrinth: 142.3K downloads, 68 followers, published about 8 months ago. CurseForge: 268,295 downloads. GitHub: 1,046 commits, 9 stars, 4 forks, 3 open issues. | [Modrinth](https://modrinth.com/mod/neo-origins), [CurseForge](https://www.curseforge.com/minecraft/mc-mods/neoorigins), [GitHub](https://github.com/CyberDay1/NeoOrigins) |
| Maintenance | Very active, with a release every 2 to 3 days. Single maintainer (bus factor 1). | version API above |
| Content | README: 58 origins, 22 classes, 126 power types. The Modrinth text gives older counts. | [GitHub README](https://github.com/CyberDay1/NeoOrigins) |
| Dependencies | The 1.21.1 versions declare only 3 optional dependencies, no required ones. | version API above |
| Docs | https://cyberday1.github.io/NeoOrigins/, with Java API, DSL reference, KubeJS page, and a web editor | [docs home](https://cyberday1.github.io/NeoOrigins/) |

**Name confusion. Other NeoForge 1.21.1 "Origins" mods exist and are NOT the target:**
- **Origins (NeoForge)**, `modrinth.com/mod/origins-neoforge`, by IAFEnvoy. LGPL-3.0-only, 43.2K downloads, last
  updated about 5 months ago, "still under construction". [Modrinth](https://modrinth.com/mod/origins-neoforge)
- **Origins Legacy: NeoForged**, by Azuban. An unofficial port of BluSpring's "Origins: Legacy" fork, MIT, about
  4K downloads. [CurseForge](https://www.curseforge.com/minecraft/mc-mods/origins-legacy-neoforged)
- **Neo Origins: Exalted** is a content addon that *requires* NeoOrigins; it is not a separate engine.
  [CurseForge](https://www.curseforge.com/minecraft/mc-mods/neo-origins-exalted)
- No official NeoForge 1.21.1 build of Apace's Origins was found.

In this project, "NeoOrigins" therefore means **modid `neoorigins`, slug `neo-origins`, by CyberDay1**. The mods.toml
dependency must name `neoorigins` so the other ports never match.

## 2. Extension model

### 2a. Datapack format ([PACK_FORMAT](https://cyberday1.github.io/NeoOrigins/PACK_FORMAT))
- Origins: `data/<ns>/origins/origins/<id>.json`. Powers: `data/<ns>/origins/powers/<id>.json`. Layers:
  `data/<ns>/origins/origin_layers/<id>.json`. These load from world datapacks, from `config/originpacks/`, and
  (presumably) from a mod jar's `data/`.
- Origin fields: `name`, `description` (required), plus `icon`, `impact`, `order`, `powers`, `upgrades`,
  `unchoosable`, `required_mods`, and others.
- Power common fields: `type` (required), `name`, `description`, `required_mods`.
  - `required_mods` gates a file on the mods present. ewd20's power files could use `"required_mods": ["ewd20"]`.
- Layers merge additively. A layer file whose path is `origin` or `class` folds into `neoorigins:origin` or
  `neoorigins:class`; `"replace": true` overrides the built-in list.
- **Classes are ordinary origins on layer `neoorigins:class`** (order 2). Origin and class powers stack.
  [CLASSES](https://cyberday1.github.io/NeoOrigins/CLASSES)
- 1.21.1 data pack format is 48 ([PACK_FORMAT](https://cyberday1.github.io/NeoOrigins/PACK_FORMAT)).

### 2b. Built-in power types relevant to us
- `neoorigins:attribute_modifier`: `attribute`, `amount`, `operation` (`add_value`, `add_multiplied_base`,
  `add_multiplied_total`), `condition`, and others. **Modded attributes resolve from the game registry.**
  [powers/core](https://cyberday1.github.io/NeoOrigins/powers/core),
  [COMPATIBILITY](https://cyberday1.github.io/NeoOrigins/COMPATIBILITY)
- `neoorigins:modify_damage`: `direction`, `multiplier`, `damage_type`, and others.
  [powers/core](https://cyberday1.github.io/NeoOrigins/powers/core)
- `neoorigins:simple`: a display-only marker that documents "effects implemented elsewhere".
  [powers/core](https://cyberday1.github.io/NeoOrigins/powers/core)
- Combat powers: `invulnerability`, `dodge_chance`, `prevent_death`, `projectile_immunity`, and others.
  [powers/combat](https://cyberday1.github.io/NeoOrigins/powers/combat)
- `neoorigins:execute_command` (alias `command`) runs a command at permission level 2.
  [actions/effects](https://cyberday1.github.io/NeoOrigins/actions/effects)

### 2c. Java extension API ([JAVA_API](https://cyberday1.github.io/NeoOrigins/JAVA_API))

**Supported surface.** Only `com.cyberday1.neoorigins.api.**` is supported. It follows semver: 2.x minor releases are
additive only, and 3.0 may break things after a one-minor deprecation. `service/`, `event/`, `power/builtin/`,
`compat/`, `mixin/` and `network/` are internal and may change in any patch.

**Custom power types.**
- Extend `com.cyberday1.neoorigins.api.power.PowerType<C>`. The config is a record implementing
  `PowerConfiguration` with a `Codec`, and the type overrides `codec()`.
- Register into registry `neoorigins:power_type`. No constant is published; build the key with
  `ResourceKey.createRegistryKey(...)`. Use a `DeferredRegister` or a mod-bus `RegisterEvent`.
- Pack authors then write `"type": "ewd20:<name>"`.
- Hooks: `onGranted`, `onRevoked`, `onTick`, `onLogin`, `onRespawn`, `onActivated`, `onHit`, `onKill`.
- The docs warn that `onGranted` must be idempotent, because it can run more than once.

**Custom conditions and actions.**
- `NeoOriginsAPI.registerEntityCondition(id, codec, predicate)` and
  `NeoOriginsAPI.registerEntityAction(id, codec, handler)`.
- Call them in the mod constructor or common setup on **both** sides. They survive `/reload`.
- They are player-only (no mob, block, item or bientity handlers).
- The web editor cannot discover mod-provided fields.

**Other.**
- `registerPower` / `registerPowerFromJson` define powers in code. Datapack powers with the same id override them.
- `grantPower(player, power, source)` / `revokePower` give persistent grants keyed by a source id.
- There are resource APIs and `parseCondition` / `parseAction` / `conditionCodec()` for embedding NeoOrigins
  conditions in our own JSON.

**Published artifact.**
- No separate API jar. The documented route is the **full mod jar** from Modrinth Maven:
  repo `https://api.modrinth.com/maven`, coordinate `maven.modrinth:neo-origins:<VERSION>+1.21.1` (for example
  `v2.2.48+1.21.1`), as `compileOnly`.
- Optional dependency in `neoforge.mods.toml`: `modId="neoorigins"`, `type="optional"`,
  `versionRange="[2.0.0,3.0.0)"`, `ordering="AFTER"`, `side="BOTH"`.
- Guard calls with `ModList.get().isLoaded("neoorigins")`.

**Not documented for 1.21.1.**
- The examples use `Identifier` (26.x naming). On 1.21.1 the vanilla type is `ResourceLocation`. Whether the 1.21.1
  API takes `ResourceLocation` is not documented.
- There are no "since" markers, so the minimum NeoOrigins version that has `NeoOriginsAPI`, the events and
  `registerEntityCondition` is not documented.
- Whether `PowerType` is abstract or needs a particular constructor is not documented.
- Jar-in-jar is not mentioned.

## 3. KubeJS ([KUBEJS](https://cyberday1.github.io/NeoOrigins/KUBEJS))
- Soft dependency. On 1.21.1 it ships since NeoOrigins **2.1.2** and builds against **KubeJS 7.x**. 26.2 to 26.4
  have no KubeJS support at all.
- Events (`NeoOriginsEvents.*`): `originChosen`, `originChanged` (`player`, `layerId`, `oldOriginId`,
  `newOriginId`), `powerGranted`, `powerRevoked`, `powerActivated`, `powerTick`, evolution, mob and mount events.
- Global `NeoOrigins`:
  - `registerCallback(id, fn)`, called from JSON action `neoorigins:kubejs_callback`.
  - `registerPower(id, {onGranted,onTick,onRevoked})` for type `neoorigins:js_custom`, and `registerActivePower` for
    `js_active`.
  - Read-only `getResource` / `hasResource`.
- **1.21.1 bug:** `registerPower` needs Rhino `2101.2.8-build.91`+.
- Scripts **cannot** register new power, condition or action types. They also cannot query a player's origin or power
  list; neither is documented. They can only react to events and back `js_custom` powers.
- Gaps: `/neoorigins reset` fires neither `originChanged` nor `powerRevoked`. `powerGranted` / `powerRevoked` do not
  fire on login, for global powers, on tier swaps, or on a full reset.

## 4. Querying a player's origin and powers ([JAVA_API](https://cyberday1.github.io/NeoOrigins/JAVA_API))

**Query methods.** All on `NeoOriginsAPI`, server-side, taking a `ServerPlayer`:
- `getOrigin(player, layer)` returns an `Optional`. `getOrigins(player)` returns a layer-to-origin map.
- `powers(player)` returns all active power holders.
- `hasPower(player, power)`.
- `forEachOfType(player, PowerClass, visitor)` iterates the configs of one power type. This is the one we would use.
- `has(player, PowerClass, filter)` and `hasCapability(player, tag)`.

**Events.** Posted on `NeoForge.EVENT_BUS`:
- `OriginChangedEvent`: cancellable, with `getLayer`, `getOldOrigin`, `getNewOrigin`.
- `OriginsLoadedEvent`.
- `PowerGrantedEvent` and `PowerRevokedEvent`, with `getPowerType` and `getConfig`.

**Contradiction in the docs.** The events table says `OriginChangedEvent` is not posted for `/neoorigins set`,
resets, upgrades or random assignment. The "changing a player's origin" section says it is. Evolution-tier changes
and full teardown call `onGranted` / `onRevoked` without posting the events.

**Not documented:**
- Any public capability, attachment or data component. The docs say to use the API methods instead.
- Whether `forEachOfType` / `powers()` honour a power's `condition` or toggle state.
- Whether the queries work client-side. They are documented as server-side only, so our client sheet screen must
  keep getting values from our own sheet sync, which it already does.

## 5. Licence implications
- NeoOrigins is MIT ([GitHub](https://github.com/CyberDay1/NeoOrigins)). ewd20 is MIT for code and CC-BY-4.0 for SRD
  material (`LICENSE`, `gradle.properties` `mod_license`).
- Compiling against NeoOrigins' API as a soft dependency redistributes nothing of theirs, so MIT puts no obligation
  on us. Notice and attribution would only apply if we bundled their jar, which we should not do.
- Origin and power JSON shipped in our jar is our own work.
- No licence obstacle. **The real constraint is our ground rule 1, not the licence (see 6.1).**

## 6. Proposal sketch for ewd20

### 6.1 The route question **[DECIDE first]**

Compiling against the API means putting the NeoOrigins jar on our classpath. The only documented artifact is the
full mod jar. An IDE or the Gradle cache would then hold their compiled classes, and a GameTest run with NeoOrigins
present loads them. We would not *read* it, but the user must say whether that is compatible with rule 1 ("no
reading or decompiling them"). These routes need no jar at all:

| Route | Needs their jar? | What it covers | What it cannot cover |
|---|---|---|---|
| **A. Own attributes** | No | Numeric bonuses: each ability score, AC bonus, speed, maybe initiative. Pack authors use stock `neoorigins:attribute_modifier` with `ewd20:...` attributes (modded attributes resolve from the registry, [COMPATIBILITY](https://cyberday1.github.io/NeoOrigins/COMPATIBILITY)). Also works with any other mod that grants attributes, so it is not NeoOrigins-specific. | Sets and flags: resistances, proficiencies, advantage |
| **B. Commands** | No | Pack JSON uses `neoorigins:execute_command` with an ewd20 command (for example `/ewd20 grant ...`) on grant | No clean revoke. `onRevoked` is not an action hook, `/neoorigins reset` posts nothing, and power state drifts. Not recommended except for one-shot things. |
| **C. KubeJS glue in the modpack** | No (for us) | `js_custom` power that calls an ewd20 KubeJS binding or command in `onGranted` / `onRevoked` | Needs us to expose a KubeJS plugin (KubeJS is another optional dependency), and has the Rhino bug on 1.21.1. Same reset and teardown gaps as B. |
| **D. Java API (`compileOnly` full jar)** | Yes | Everything: custom power types with typed JSON, and entity conditions such as "ability score ≥ 13" | Rule-1 question; API surface on 1.21.1 not documented (section 2c) |

A sensible combination: **A now** (it covers most of the list and is generic), and **D later only if the user okays
it**, for the non-numeric types. **[DECIDE]** A only, A + D, or D only.

### 6.2 Candidate power types and wiring

Wiring principle for D (pull, not push):
- `PlayerSheetService.sheetFor` already rebuilds the sheet from stored scores and armor. Add a contributor step that,
  when NeoOrigins is loaded, calls `NeoOriginsAPI.forEachOfType(player, <ewd20 type>, ...)` and folds the configs in.
- No state is stored, so double `onGranted`, missing revoke events and the `OriginChangedEvent` contradiction do not
  matter.
- Sheet sync must still re-send when powers change. We could listen to `PowerGranted/RevokedEvent` as a hint, plus a
  periodic or login re-sync for the cases that post no event.

| # | Power (proposed id) | JSON fields (sketch) | Route | Wiring | Risks / **[DECIDE]** |
|---|---|---|---|---|---|
| 1 | Ability score bonus `ewd20:ability_score` | `ability` (str..cha), `amount`, `max` (default 20) | A: attribute `ewd20:strength_bonus` ×6, or D | Score = base (standard array / point buy) + bonus, capped. | **[DECIDE]** whether origins add to the base (like background bonuses, +2/+1) or set a minimum; cap 20 or uncapped; whether the point-buy screen shows the bonus separately. |
| 2 | Proficiency `ewd20:proficiency` | `kind` (weapon / weapon_category / armor / skill / saving_throw), `id` | D (a set, not a number) | Unions into the sheet's proficiency sets. `PlayerSheetService.isProficient` checks it. | **[DECIDE]** whether expertise (double PB) is allowed. Needs weapon-category data (Simple / Martial), which we have in weapon JSON. |
| 3 | Speed `ewd20:speed` | `feet` (add) or `set` | A: attribute, or D | Adds to `DEFAULT_SPEED_FEET` before the armor penalty. Affects Battle Map movement only. | **[DECIDE]** interaction with stock `attribute_modifier` on `minecraft:movement_speed`. That changes real-time walking speed, not the sheet. Leave the two independent? |
| 4 | AC bonus / AC formula `ewd20:armor_class` | `bonus`, or `formula` {`base`, `abilities`[], `shield_allowed`} for unarmored-defence style | A for `bonus`; D for `formula` | Feeds `ArmorClassRule` as an extra candidate formula; the highest applies. | Stock `attribute_modifier` on `minecraft:armor` **does nothing under ewd20**: `DiceCombat` zeroes the ARMOR reduction (DiceCombat.java:222-224). **[DECIDE]** ignore vanilla armor attributes, or translate N armor points to +N AC? |
| 5 | Damage resistance `ewd20:damage_modifiers` | `resistances`[], `vulnerabilities`[], `immunities`[] (damage type ids as in `DamageModifiers`) | D | Unions into `CharacterSheet.damageModifiers()`. The SRD rule (no stacking, immunity first) is already in `DamageModifiers.adjust`. | **[DECIDE]** mapping vanilla damage types to fifth-edition types; it probably already exists for stat blocks, so reuse it. |
| 6 | Advantage `ewd20:advantage` | `on` (attack / saving_throw / skill / ability_check / initiative), `ability` or `skill` filter, `against` (optional condition), `disadvantage` bool | D | Consulted by `AttackResolver` / `D20Roller`, where advantage exists. Saving throws and skill checks are only used if ewd20 rolls them in real time. | **[DECIDE]** which roll kinds exist outside Battle Map today. A NeoOrigins condition inside our JSON (`conditionCodec()`) would allow "advantage while in water" etc., but it is player-only. |
| 7 | HP bonus per level `ewd20:hit_points` | `per_level`, `flat` | A or D | HP = vanilla health (README). Stock `attribute_modifier` on `minecraft:max_health` already works. | Maybe skip: stock power suffices. **[DECIDE]** |
| 8 | Condition `ewd20:ability_score` (entity condition) | `ability`, `min`, `max` | D (`registerEntityCondition`) | Lets pack authors gate any NeoOrigins power or origin upgrade on our scores. | Cheap and useful. Must be registered on both sides. |
| 9 | Display | n/a | none | `neoorigins:simple` markers give flavour text; real effects come from 1 to 8 | n/a |

### 6.3 Damage pipeline risks (the main technical unknown)
- NeoOrigins' own damage modifiers run at **HIGH** priority, and `hit_dealt` runs on a **LOW**
  `LivingIncomingDamageEvent` listener ([EVENTS](https://cyberday1.github.io/NeoOrigins/EVENTS)). `hit_taken` also uses
  `LivingIncomingDamageEvent`; its priority is not documented.
- ewd20 resolves dice at **LOW** (`CombatEvents.java:34-39`) and **overwrites** the amount with `event.setAmount`
  (`DiceCombat.java:220`).
- **Consequence (inferred from documentation plus our own code):** a NeoOrigins `modify_damage` multiplier applied at
  HIGH is overwritten by our dice damage, so it is lost. Effects that cancel at HIGH (`dodge_chance`,
  `invulnerability`) still win.
- Our listener and theirs share LOW priority, so their relative order is undefined.
- `attribute_modifier` on `minecraft:attack_damage` is read by us at DiceCombat.java:371, so check whether it
  double-counts.
- **[DECIDE]** For each stock NeoOrigins combat power, choose: honour it (for example, apply `modify_damage` multipliers
  after the dice), ignore it, or document it as unsupported with ewd20. This needs an in-game test with NeoOrigins
  installed, which is the only way to check without reading their code.

### 6.4 Other unknowns and risks
- The 1.21.1 API types (`ResourceLocation` vs `Identifier`), the minimum version, and whether `forEachOfType` honours
  conditions are **not documented**. Ask upstream (GitHub issue or Discord), as the docs themselves invite.
- Releases come every 2 to 3 days from a single maintainer. Pin a minimum such as `[2.2.x,3.0.0)` after testing.
  Semver promises stability only inside `api/`.
- Origins/Apoli packs translated by NeoOrigins know nothing about ewd20. Their armor and damage powers will hit the
  conflicts in 6.3.
- Server-only API. The client sheet keeps using our own sync, and the sheet locked in a Battle Map encounter must also
  freeze power-derived values (rebuilt only at encounter start).
- Testing needs the NeoOrigins jar at runtime (GameTests or manual play). That is the same rule-1 question as
  route D. **[DECIDE]**

## 7. Open questions for the user
1. **Rule 1 and jar:** may the NeoOrigins jar sit on the compile/runtime classpath (Modrinth Maven, `compileOnly`,
   never opened), or must the integration be jar-free (routes A to C)?
2. **Route:** A only (own attributes, generic), A + D, or D only?
3. **Ability bonus semantics:** add to the base or set a minimum; cap at 20?
4. **Vanilla armor attribute** under AC: ignore, or translate to an AC bonus?
5. **Stock NeoOrigins combat powers** (`modify_damage`, `dodge_chance`, ...): honour, ignore, or document as
   unsupported?
6. **Speed:** keep the sheet speed separate from vanilla `movement_speed` modifiers?
7. **Advantage / proficiency / expertise:** which roll kinds are in scope now?
8. **Ship content?** Should ewd20 ship any example origins or classes (JSON gated by `required_mods`), or only the
   power types? (Rule 2 forbids D&D names, so any class names must be generic.)
9. **Ask upstream** about the 1.21.1 API types and the minimum version, rather than guessing?

## User decisions (2026-12-17)
1. **KubeJS** (user, 2026-12-17): the integration goes through KubeJS, not Java against NeoOrigins. No NeoOrigins jar
   on the classpath and no reading its source; ground rule 1 stays as it is. NeoOrigins' documented KubeJS support
   (events such as `originChanged`, script-backed `js_custom` powers) calls into EW's D20 bindings (a D20 KubeJS plugin:
   add ability bonuses, proficiencies, advantage, ... to a player or mob). Known limit from the research: scripts can't
   register new power types or query a player's origin; `registerPower` has a Rhino bug on 1.21.1.
2. Route D (custom power types) was the preference, A (own attributes) the fallback. With decision 1, D's role is taken
   by D20's KubeJS bindings behind `js_custom` powers; A (attributes for the stock `attribute_modifier`) stays useful
   for plain numbers and needs no KubeJS.
3. Ability score bonuses add to the score; no cap of 20 when the bonus comes from a power.
4. The vanilla armor attribute is ignored; AC is ours.
5. D20 dice override NeoOrigins combat powers (`modify_damage`, `dodge_chance`, ...).
6. Sheet speed stays separate from vanilla `movement_speed` modifiers.
7. Scope follows SRD 5.2.1: Advantage/Disadvantage on any D20 Test (ability checks incl. skills and initiative,
   attack rolls, saving throws; srd-5.2.1.txt L33123-33130); proficiency in skills, saving throws, weapons, armor
   (and tools later); Expertise only on skill proficiencies (L33434-33442). Confirmed by the user.
8. No example origins/classes. Ship: the player as a Humanoid with stats and power types, plus a way to inject stats
   and powers into mobs (confirmed by the user).
9. Find out the 1.21.1 API details by testing first, not by asking the maintainer.
