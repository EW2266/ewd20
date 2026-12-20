# Playtest: step 4 (character sheet + dice combat)

Run with both mods (EW's Battle Map + EW's D20) unless a line says otherwise. Machine checks already pass
(270 JUnit, 38 GameTests, client reaches the title screen); this covers what only a person can see.

## Character sheet (key K)
1. **Open and close:** press K. The sheet opens and the game does not pause. K or Esc closes it. The binding is under
   "EW's D20" in Controls.
2. **Loading:** right after joining, before the server sends the sheet, it says "Loading…" and fills in by itself.
3. **Values:** defaults 15/14/13/10/12/8 show +2 +2 +1 +0 +1 -1; level, Proficiency Bonus, AC and armor text (put
   armor on and off while it is open), speed, HP, Initiative, attacks.
4. **Attack lines:** sword, bow (shows "(ranged)"), empty hand. At GUI scale 2 in the default window the bow line
   should use the two-line fallback.
5. **Standard array:** "Change scores" → "Standard array"; make a duplicate with -/+: Confirm greys out and the status
   shows "Not used yet: …". Fix it and Confirm: scores update, the "Default scores" hint disappears.
6. **Point buy:** starts at 8s, "Points left: 27"; + stops at 15 or when unaffordable; Confirm sends the scores.
7. **Confirm defaults:** Confirm without changes marks the scores as chosen.
8. **Edits survive updates:** take damage or regenerate while editing; unsaved changes stay.
9. **Combat:** start a fight with the editor open: it drops to read-only and "Change scores" is disabled with the
   reason. With EW's Battle Map it stays locked for the whole encounter, not just 10 s after a hit.
10. **Focus:** click a method button, then Enter or Space: nothing happens twice.
11. **Holding K:** no flicker.
12. **Disconnect and rejoin:** "Loading…" until the new data arrives.

## Dice combat
13. **Hits and misses:** hit a zombie with a sword. The action bar shows the roll vs AC and "hit"/"miss"; misses do no
    damage and no knockback.
14. **Weak swing:** spam-click: the line shows "(weak swing)" with −5 and two dice.
15. **Mob attacks:** let a zombie and a skeleton attack you; you see their rolls vs your AC. Armor raises AC.
16. **Range:** shoot a mob far away (bow: Disadvantage beyond 150 ft = 30 blocks, out of range beyond 600 ft = 120).
    - Release the bow early: "(half-drawn)", −5 and two dice. A full draw (arrow with a particle trail) is normal.
    - Shoot with a zombie right next to you: "(enemy close)" and two dice.
    - With DEX below 13 on the sheet, a bow or crossbow shows "(too heavy)" and two dice.
    - Firework rocket with stars in the off hand, crossbow in the main hand: each creature in the blast makes a DEX save
      (half damage on a success). In Battle Map's top-down view, Shoot can target the ground and shows the blast circle.
    - Battle Map: throw an ender pearl and eat chorus fruit on your turn (teleport, no movement used). Drink Speed: more
      movement at once. Get poisoned: no damage while you wait, about 5 when your turn starts; the timer stands still.
    - In a fight: a potion is a Bonus Action (aqua strip), armor can't be changed, a shield into or out of the off hand costs
      the action, and a creature you Pull with a fishing rod rolls a STR save.
    - Jump (Battle Map bar): the circle shows half your Strength in feet; after walking 2 blocks it doubles (STR 15: 1.5, then
      3 blocks).
    - Strength adds 3 per level to your melee damage, Weakness takes 4.
17. **Sweep:** a sword swing hits only the mob you clicked.
18. **Without EW's Battle Map:** remove its jar; the dice and the sheet still work in real time.

## Calls for you (not bugs; see step4-plan.md "Open decisions")
Shield counted twice, Power scaling, difficulty no longer scales mob damage, mace smash/Density lost, player snowballs
stay vanilla.
