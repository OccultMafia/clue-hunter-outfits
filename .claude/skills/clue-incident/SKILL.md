---
name: clue-incident
description: Fix a Clue Hunter Outfits step after a Claude Bridge incident (failed, no_answer, stuck, shopping, tile_found). Used by bridge-incident for the clue-hunter-outfits script.
---

# Fixing a step from an incident

The incident's `extra` has `set`, `step`, `stepNote`, `stepTile`, `tileIndex`, `attempt`,
`phase` and `guide` (the saved wiki source). The step's data is in `OutfitSet.java`.

1. Read the step in `OutfitSet.java` and its section in `guides/<file>.wiki`.
2. By trigger:
   - **tile_found:** the dig or emotes worked on another tile of the spiral. Put `tile` from
     `extra` in the step (`Step.dig("id", x, y, plane)`), set `radius(0)` or 1, note "confirmed".
   - **failed:** read the log lines. Walker `NO_PATH`/`STUCK`: check the tile with
     `query_scene` and the teleport's landing. "couldn't use": check the item's menu action
     (`cache_get` items, or `query_widget` for equipment). Emote button not found: check the emote
     widget's name and action with `query_widget` (group 216). Talk with no piece: check the
     NPC id with `query_scene(kind=npc)` and the dialogue in the incident.
   - **no_answer:** add the option text from `extra.options` with `.answers("...")` in order.
   - **shopping:** coins short (tell the user) or an item the GE won't fill (raise or swap it).
   - **stuck:** the no-progress watchdog: read the log for a loop.
3. Run `sh tools/compile-check.sh` and `sh tools/self-test.sh`.
4. Bump `version` in `@ScriptManifest` (patch), commit `"<Set>: <what changed>"`, push,
   `resolve_incident` with the cause.
5. Tell the user the cause, the fix and what to press: **Resume** (retries the step) or
   **Skip step**; after a hot reload, tick the set and press **Start**.
