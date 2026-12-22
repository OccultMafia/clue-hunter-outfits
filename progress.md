# Progress Checkpoint

**Date:** 2026-12-23 07:45
**Project:** Clue Hunter Outfits: a trusted PureApi Scripter script that buys every item and teleport on the GE and gets the clue-event sets (Corrupted, Robes of Ruin, Ornate, Clue hunter), ticked sets in a random order. Claude Bridge reports incidents to Claude Code.

## What We Accomplished
- [x] Spec `docs/superpowers/specs/2026-12-23-clue-hunter-outfits-design.md` and plan `docs/superpowers/plans/2026-12-23-clue-hunter-outfits.md`.
- [x] Script built (v0.1.18), two reviewer passes fixed. `sh tools/compile-check.sh` (stubs) and `sh tools/self-test.sh` (95 tests) pass.
- [x] **Corrupted armour WORKS** in game.
- [x] **Robes of Ruin WORKS** (fast route: 28-item dig, then vault emotes and chests).
- [x] **Ornate armour WORKS**.
- [x] Fixes found in testing, all in the code now:
  - Skip a teleport within 40 tiles of the step, and count a used charge or tab as a teleport.
  - Walk to NPCs behind doors.
  - One bank trip loads the whole set's ordinary steps.
  - Poisoned fish food is made from poison and fish food (it's untradeable).
  - Vault chests are "Closed chest": Open, then Search, with crates last.
  - Pieces seen are remembered per account in ConfigManager `pieces-<hash>`; step flags are in `flags-<hash>`.
  - A charged ring of wealth is worn on every non-exact step.
  - A dig only counts after the dig animation plays.
  - No Rimmington tab on the GE: the glory's Draynor Village teleport is used instead.

## Where We Are
Starting the last set: **Clue hunter outfit** (`OutfitSet.CLUE_HUNTER` in `OutfitSet.java`). Its tiles are still wiki pins, searched in a spiral of radius 2:
- ch-gloves 2579,3378 (skills necklace, Fishing Guild)
- ch-garb 1595,3628 (Kourend castle teletab 28790: may not work without Client of Kourend)
- ch-trousers 2819,3126 (Tai bwo wannai scroll, "Teleport")
- ch-cloak 2614,3065 (Watchtower tab, "Yanille")
- ch-helm 2590,3231 (Ardougne tab; carry nature rune, leather boots, superantipoison(1))

## Current State
**Status:** Working for three sets. Clue hunter is untested. Everything is committed and pushed (latest a5880de); the tree is clean apart from this file.

Tiles confirmed (user or game), already in OutfitSet:
- Ruin dig 3190,3165 (then Continue); vault gates 3191,9825.
- Ornate gloves 2977,3194, legs 2991,3295, top 3034,3518, cape 3235,3631, helm 3246,3362 (shield carried, nothing worn).

## Blockers / Issues
- The bridge watcher Monitor expires every 30 min. Re-arm it with `python "C:/Users/Lenny/.runelite/pureapi/claude-bridge/plugin/watch.py"` (Monitor, 1800000 ms).
- Hot Reload restarts the live run on every save. While a run is going, hold data-only fixes (tile_found) until a pause.
- `resolve_incident` and Agent calls sometimes need re-issuing alone (auto-mode classifier).

## Next Steps
1. Re-arm the bridge watcher. The user ticks **Clue hunter outfit** and presses Start.
2. Fix incidents with the `clue-incident` skill (`.claude/skills/clue-incident/SKILL.md`). Put tiles from `tile_found` incidents, or from the user, into OutfitSet with radius 0. Watch whether the Kourend tab and the Tai Bwo Wannai scroll work.
3. Once Clue hunter works, run a final reviewer pass over the whole script and update the memory status.

## Key Decisions
- Teleports are bought consumables (GE). Sets run in a random order, and each set is tested one at a time.
- Wilderness steps: carry only the step's items, wear a ring of wealth, and teleport out as soon as the piece is in.
- Robes of Ruin travel trick: wear the iron chainbody to free a slot for the Lumbridge tab, then take it off at the swamp.
- The user's tiles win over ones the spiral found.
- Every code change patch-bumps `version` in `@ScriptManifest` (Main.java).

## Resume Prompt
```
Read progress.md and continue testing the Clue hunter outfit set (re-arm the bridge watcher first).
```
