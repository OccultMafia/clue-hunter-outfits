# Clue Hunter Outfits: design

Date: 2026-12-23. Status: design approved in chat, awaiting spec review.

## Goal

A PureApi Scripter script that obtains the cosmetic clue-event sets on a normal (non-speedrun)
account: it buys every item and teleport each set needs on the Grand Exchange, then travels to
each spot and performs the step (dig, emote, search, talk). The user ticks which sets they want;
the ticked sets run in a random order, and pieces already owned are skipped.

Sets:

| Set | Event | Members |
|---|---|---|
| Clue hunter outfit (6 pieces) | Crack the Clue I | yes |
| Ornate armour (6 pieces) | Crack the Clue II | no |
| Robes of Ruin (6 pieces + infinite money bag) | Crack the Clue III | yes |
| Corrupted armour (5 pieces) | Christmas corrupt cluefest | yes |

The script needs **Trusted** mode (Claude Bridge files, the side panel, the GE).

## Decisions (from the brainstorm)

- Teleports: **buy consumables** on the GE (teletabs, jewellery, house tabs). Don't depend on the
  account's spellbook, quests, diaries or POH.
- Selection: tick boxes per set; ticked unfinished sets run in a **random order**; owned pieces
  are skipped. Inside a set, independent steps also run in random order.
- Wilderness: go in carrying only the step's items (and the way in), leave when a player who
  can attack shows up, hop and retry; a death is a failed step that re-buys and retries.
- Architecture: **hand-written step data + one generic runner** (approach 1). No route compiler.
- Process carried over from Quest Speedrunning: wiki pages saved in `guides/` as the source;
  tiles and ids checked against the live scene and the bridge's cache dump; Claude Bridge
  incidents with a `clue-incident` skill; one set at a time while testing.

## Source data

Saved wikitext in `guides/` (OSRS Wiki, CC BY-NC-SA 3.0): `Clue_hunter_outfit.wiki`,
`Ornate_armour.wiki`, `Robes_of_Ruin.wiki`, `Corrupted_armour.wiki`, `Crack_the_Clue.wiki`,
`Crack_the_Clue_II.wiki`. Exact dig tiles, NPC ids, object ids and item ids are confirmed during
implementation with the bridge's `cache_search` and in game with `query_scene`; the wiki's map
pins give the starting coordinates.

### Clue hunter outfit (Crack the Clue I)

| Piece(s) | Carry | Action | Where (wiki pin) |
|---|---|---|---|
| Gloves + boots | spade | dig 2 S, 1 W of the oak's SW corner | SW of Fishing Guild, N of East Ardougne (2579,3378) |
| Garb | spade | dig | NE of Shayzien East minecart station (1595,3628) |
| Trousers | spade | dig | Pothole Dungeon entrance, N of Tai Bwo Wannai (2819,3126) |
| Cloak | spade | dig on the daisy by the left willow | SE of Yanille (2614,3065) |
| Helm of Raedwald | spade, nature rune, leather boots, superantipoison(1) | dig | iron rocks by the cave E of the Clock Tower (2590,3231) |

### Ornate armour (Crack the Clue II)

| Piece(s) | Carry | Action | Where |
|---|---|---|---|
| Gloves + boots | spade, pie dish | dig | SE of Rimmington near Skippy |
| Legs | spade, raw herring | dig | Air Altar entrance, S of Falador |
| Top | none | Shrug then Cheer emotes | E of Black Knights' Fortress |
| Cape | spade, goblin mail, charged ring of wealth (worn) | dig, then ring's GE teleport at once | Chaos Temple entrance, Wilderness level 11-12 (3240,3608) |
| Helm | **only** plain pizza, wooden shield (worn), cheese | Bow, Yes, Clap emotes | between trees S of Varrock, E of the stone circle |

### Robes of Ruin (Crack the Clue III, fast route)

The whole outfit (and the infinite money bag) sits in chests in the Varrock west bank basement.

1. **Lumbridge Swamp dig.** Exactly these 28 items in the inventory, nothing else; dig on the tile
   just east of the Water Altar entrance, then click Continue (the step only counts after it).
   Success message: "You've found a new special clue! However, a magical force prevents you from
   putting this item in your inventory!"
   Spade, Amulet of defence, Blue dye, Bowl, Chaos rune, Emerald amulet, Feather, Fire tiara,
   Fish food, Hammer, Iron chainbody, Leather cowl, Mind tiara, Pie shell, Poisoned fish food,
   Potato, Purple dye, Raw beef, Raw rat meat, Raw sardine, Red bead, Redberries, Redberry pie,
   Shrimps, Steel arrow (1), Steel scimitar, Tin ore, Water rune.
   Look-alikes to never use: pie dish, uncooked berry pie, raw shrimps, coif, baked potato.
2. **Vault emotes.** By the vault gates in the Varrock west bank basement (inventory doesn't
   matter): Panic, No, Beckon, Laugh, Shrug, Cry, Spin, Yes, Think, Dance, Blow Kiss, Wave, Bow,
   Panic, Headbang, Jump for Joy, Angry. The Mysterious Old Man says "Well done! It's time to take
   your reward!" and moves the player past the gates.
3. **Chests.** Search each chest for its piece; leave by teleport (or repeat the emotes).

Getting there (one trip, no drops):

1. At the bank: wear one equippable required item (e.g. the iron chainbody) to free a slot, wear a
   charged ring of wealth, and carry the other 27 items plus a Lumbridge teletab.
2. Break the teletab (it's used up), unequip the chainbody into the freed slot: the inventory is
   now exactly the 28 items. Walk to the dig tile and dig.
3. Ring of wealth's Grand Exchange teleport, walk into the Varrock west bank basement.

The wiki says it doesn't matter what is worn for the dig, so the ring stays on. If the dig ever
fails with it on, the fallback is to take the ring off before digging (to the inventory isn't
possible, so it would be dropped and the exit becomes a walk); the incident will show it.

### Corrupted armour

| Piece | Hand in (consumed) | NPC | Where |
|---|---|---|---|
| Helm | bowl of hot water, soft clay, leather boots | Abbot Langley | Edgeville Monastery |
| Platebody | pestle and mortar, air rune | Horvik | Varrock |
| Platelegs + plateskirt | acorn, bones | Louie Legs | Al Kharid |
| Kiteshield | vial, oak logs | Phantuwti Fanstuwi Farsight | Seers' Village |

## Architecture

```
Main.java            Script: panel wiring, set order, runner tick, bridge, onStop cleanup
OutfitSet.java       enum CLUE_HUNTER, ORNATE, RUIN, CORRUPTED: pieces (item ids), members flag,
                     steps, guide file
Step.java            one step: id, kind, tile/target, carry list, wear list, exactCarry flag,
                     teleport, dependsOn, done-check, wilderness flag
Runner.java          drives one set: picks the next ready step, runs its phases one action per tick
Shopping.java        needed items -> cached bank -> GE buy list -> buys -> collect
Wilderness.java      danger check (attackable player in range), leave, hop
CluePanel.java       side panel (PluginPanel + NavigationButton)
ClueConfig.java      @ConfigGroup: GE price margin, retry counts, Wilderness on/off default on
claudebridge/        installed with /bridge-install
guides/              saved wiki sources
.claude/skills/clue-incident/SKILL.md
```

Each file has one job; `OutfitSet` and `Step` are pure data and hold no game calls, so a step's
data can be fixed from an incident without touching the runner.

### Step kinds

`DIG` (the spade's Dig, then continue any dialogue), `EMOTES` (a list, clicked in the emote tab
one per tick, waiting for each animation), `SEARCH` (object by id), `TALK` (NPC by id, with
dialogue answers), `WALK`. A step can also list `travelWear` items: worn at the bank to free
inventory slots for the trip's teleport, then unequipped after the teleport (Robes of Ruin dig).
Every step has a tile, an optional teleport item to get there, a `carry` list and a `wear` list.
`exactCarry` means the inventory and equipment must hold nothing else (Robes of Ruin dig, Ornate
helm).

### Runner phases (per step, one action per tick)

1. **Load out** at a bank: `api.bank.reconcile(Loadout)` to exactly the step's carry + teleport;
   wear the wear list; for `exactCarry` also strip worn items.
2. **Travel:** use the teleport item if the step has one, then `api.walker.walkTo(tile)`.
3. **Act:** the step's action; for `exactCarry` drop or bank anything extra first (never the
   required items).
4. **Verify:** the done-check holds (piece in inventory/bank/worn, a game message seen, or the
   player moved past the vault gates). A step that doesn't take effect is retried up to 2 times,
   then the run pauses with a `failed` incident.

Steps whose `dependsOn` are done are "ready"; the runner picks one at random. A set is finished
when every piece is owned (inventory, worn or cached bank), and then the next ticked set starts.

### Shopping

Before a set's first step: collect every item its remaining steps need, plus each step's teleport.
Withdraw what the bank already has; buy the rest on the GE at guide price + the configured margin
(default 10%), raising the price on a later tick if an offer doesn't fill; collect to the bank.
Every item in the source data is bought on the GE (bowl of hot water included). Should a buy
ever fail as untradeable, that is an incident and a `MAKE` step is added for that item then.
Leftover purchases are banked, never sold.

Candidate teleports (finalised during implementation, picked by walk time from the landing tile):
Ardougne / Varrock / Camelot / Falador / Lumbridge teletabs, house tabs for rimmington/yanille
portals where they help, amulet of glory (Edgeville, Al Kharid), ring of dueling, games or skills
necklace, burning amulet (Chaos Temple). Kourend and Karamja legs depend on the walker's transports
and are settled when those sets are tested.

### Wilderness

Steps with `wilderness=true` (Ornate cape) carry only the step's items and wear a charged ring of
wealth (the way in is a walk from Edgeville, or a burning amulet if it lands closer). The moment
the cape is in the inventory, the ring's Grand Exchange teleport (works up to level 30; the temple
is at 11-12). Every tick in the Wilderness, `Wilderness` checks for another player whose combat
level can attack at the current Wilderness level. On sight before the dig: ring teleport out, hop
worlds, retry. A death: `api.graves.tick()` until recovered, then the step is re-bought and
retried.

### Side panel

Four rows, each a tick box plus "owned x/n" from the cached bank, inventory and worn items. Members
sets are disabled on a free world. Buttons: Start (shuffles the ticked unfinished sets), Pause /
Resume, Stop, Skip step. A status area shows the current set, step and phase.

## Claude Bridge

Script id `clue-hunter-outfits`. Triggers: `failed` (step retries used up), `stuck` (built-in
no-progress watchdog), `no_answer` (a dialogue with options the step doesn't answer), `crash`.
`extra`: set, step data, phase, attempt, guide file, the runner's last log lines. Fix flow (the
`clue-incident` skill): check names, ids and tiles with `query_scene` and `cache_search`, fix the
step data in `OutfitSet.java`, bump the `@ScriptManifest` version, commit, push, resolve the
incident, tell the user to press Resume (or Start after a hot reload).

## Testing

You can't build the script outside the client, so testing happens in game, one set at a time, in
this order: Corrupted armour, Robes of Ruin, Ornate armour, Clue hunter outfit. Claude runs the
bridge watcher and fixes incidents as they arrive. A separate reviewer agent checks each change
before the user tests it.

## Out of scope

- Crack the Clue III's per-piece chains (the fast vault route replaces them).
- Selling leftovers, Ironman accounts, POH costume storage.
