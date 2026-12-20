# Task board (EW's D20)

Started 2026-12-16 with the items moved from EW's Battle Map's board after the split
(`~/ew-mods/ewbattlemap/docs/tasks.md`; history of the rules work is there, milestones M2–M2c).

## Step 4 (run 13, doing) — plan: docs/step4-plan.md
- [x] Real-time dice attacks: every melee/projectile hit rolls d20 vs AC, damage dice (W4, server/combat, 14 GameTests)
- [x] Joint GameTest: a Battle Map encounter where D20 resolves both sides' attacks; sheet locked for the whole encounter (lead)
- [ ] **User playtest:** docs/playtest-step4.md
- [x] User decisions 2026-12-16: shield +2 AC only, flat Power, difficulty scales mob hits, utility throws (step4-plan.md)
- [x] Mace smash / Density back as a bonus after the dice (2026-12-17)
- [ ] Sweeps are off everywhere (tell the user in the playtest)
- [ ] Step 5 NeoOrigins: research done (docs/research/neoorigins.md); waiting on user decisions there
- [x] Attack and ability-score rules: AttackResolver, WeaponAttacks, AbilityScoreRules, RollMode.combine (W1, 251 rules tests)
- [x] Player sheets: stored scores (attachment, kept on death), AC/speed from worn armor, attackWith, sheet sync (W2)
- [x] Character sheet screen (key K) with standard array / point buy editor (W3) — needs a user playtest
- [x] Battle Map integration: CombatantStatsEvent listener (players: sheet; mobs: stat block), soft dependency (lead)

## Moved from EW's Battle Map (2026-12-16)
- [x] Player AC from worn armor (W2, step 4)
- [x] Use attacks/weapons/AC in combat (step 4, W4)
- [ ] Conditions layer (incapacitated blocks legendary actions & reactions, paralyzed/unconscious auto-crit within
      1 block, exhaustion, knock-out at 1 HP)
- [ ] Per-entity stat block state for mobs (legendary counters, conditions); HP stays vanilla health
- [ ] Legendary action OPTIONS for Ender Dragon, Wither, Warden, Elder Guardian (counts already set: 3/3, 3/3, 2/2,
      1/1). The lead brings a proposal to the user first. Needs engine turn hooks.

## Not modelled yet (from W1, step 4)
- [x] Heavy weapons: Disadvantage below STR (melee) / DEX (ranged) 13 (2026-12-19; SRD L20333-20338)
- [x] Ranged attacks: Disadvantage within 5 ft of an enemy (2026-12-19; SRD L2062-2069; `server/combat/ShotTracker`)
- [x] Half-drawn bow: −5 and Disadvantage, like a weak swing (user decision 2026-12-19)
- [ ] Ammunition, Loading, Light extra attack, weapon masteries, weapon riders (mace fall damage)
- [x] Fly/swim speeds from stat block traits into CombatantStatsEvent (2026-12-17; GameTest)
- [ ] Stealth: set CombatantStatsEvent surprised / initiative advantage from Hide and Stealth checks

## Action bar rules (2026-12-18, engine plan: ewbattlemap/docs/proposals/action-bar-plan.md)
- [x] Off-hand attack only with Light weapons in both hands (SRD L20340-20349); no positive ability modifier on its
      damage; Disadvantage on attacks against a Dodging creature (SRD L33371-33378)
- User decision: no vanilla weapon is Light for now, so off-hand attacks are refused while D20 is installed
- [ ] Not modelled: Dodge's "can see the attacker", losing Dodge when Incapacitated or at Speed 0, Two-Weapon
      Fighting feat (no feats yet)
- [x] Strength / Weakness: +3 / -4 per level on melee damage, after the dice (2026-12-19)
- [x] In a Battle Map fight (2026-12-19): potion = Bonus Action (SRD L36266-36271), off-hand shield = action (L21167), armor
      can't be changed, STR save against a fishing rod's pull. A shield in the main hand gives no AC there (the hotbar is free)
- [x] Firework rockets from a crossbow: DEX save blast, with Advantage while Dodging (2026-12-19, docs/step4-plan.md)
