# Clue Hunter Outfits Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A trusted PureApi Scripter script that buys every item and teleport for the four clue-event sets on the GE, then gets each piece (dig, emotes, talk, vault chests), running the ticked sets in a random order.

**Architecture:** Pure data (`Item`, `Items`, `Req`, `Tele`, `Step`, `OutfitSet`) and pure logic (`Planner`) that a self-test harness runs outside the client; game code (`Shopping`, `Runner`, `Danger`) that does one action per tick; `Main` wires the side panel (`CluePanel`), the set queue and Claude Bridge.

**Tech Stack:** Java 11 (the folder's `.java` files, compiled by the Scripter), PureApi facades on `api`, RuneLite API, Swing for the side panel, Claude Bridge (`claudebridge/`).

Spec: `docs/superpowers/specs/2026-12-23-clue-hunter-outfits-design.md`.

**Spec adjustment:** every set uses members-only teleports (teletabs, jewellery), so the script runs on members worlds only; `Main` refuses to start a run on a free world instead of greying out sets.

**Testing in this project:** the Scripter compiles the folder in the client; nothing runs outside it. Two checks run here:
- `sh tools/compile-check.sh`: compiles every `.java` against the PureApi stubs and RuneLite jars.
- `sh tools/self-test.sh`: compiles the pure classes and runs `tools/SelfTests.jtool` (data sanity, planning, spiral, Wilderness maths). `.jtool` files are not compiled by the Scripter.

Everything else is tested in game, one set at a time, with Claude Bridge incidents.

---

## File structure

| File | Responsibility |
|---|---|
| `Item.java` | An item id plus its exact game name |
| `Items.java` | Every item the sets use (ids from the cache dump) and the `Req` factories for charged jewellery |
| `Req.java` | One requirement: the item to buy, the ids that count, quantity, consumed or not |
| `Tele.java` | A teleport: the item, worn slot or inventory, menu action, dialogue answers |
| `Step.java` | One step's data: kind, tile, search radius, carry/wear/travelWear, exact, tele, exit, pieces, order, variant |
| `OutfitSet.java` | The four sets: title, pieces, steps (the data from the wiki) |
| `Planner.java` | Pure: ready steps, completeness, needs and shortfall, dig spiral, Wilderness level and attack range |
| `Shopping.java` | Walks to the GE, takes coins, places buy offers, raises stale ones, collects to the bank |
| `Danger.java` | Is a player who can attack us nearby (Wilderness) |
| `Runner.java` | Runs one set: picks a ready step and drives its phases one action per tick |
| `CluePanel.java` | Side panel: set tick boxes with owned counts, Start / Pause / Stop / Skip, status |
| `Main.java` | Script: panel, queue in random order, flags, bridge, chat messages |
| `claudebridge/` | Copied from `~/.runelite/pureapi/claude-bridge/plugin/java/claudebridge` |
| `tools/compile-check.sh`, `tools/self-test.sh`, `tools/SelfTests.jtool` | Local checks |
| `.claude/skills/clue-incident/SKILL.md` | How to fix a step from an incident |

---

### Task 1: Tooling and Claude Bridge

**Files:**
- Create: `tools/compile-check.sh` (already written while planning; commit it)
- Create: `tools/self-test.sh`
- Copy: `claudebridge/` from `~/.runelite/pureapi/claude-bridge/plugin/java/claudebridge`

- [ ] **Step 1: Copy the bridge package**

```bash
cd "/c/Users/Lenny/.runelite/pureapi/scripts/Clue Hunter Outfits"
cp -r ~/.runelite/pureapi/claude-bridge/plugin/java/claudebridge .
cat claudebridge/VERSION
```
Expected: `0.1.0` (or newer).

- [ ] **Step 2: Write `tools/self-test.sh`**

```sh
#!/usr/bin/env sh
# Compiles the pure classes (data + Planner) and runs tools/SelfTests.jtool. Needs JDK 11+.
#   sh tools/self-test.sh
set -e
cd "$(dirname "$0")/.."
API=$(ls "$HOME"/.runelite/repository2/runelite-api-1.13.10.jar)
OUT=$(mktemp -d)
CP="$OUT:$API"
command -v cygpath >/dev/null && CP=$(cygpath -wp "$CP") && OUT=$(cygpath -w "$OUT")
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$CP" Item.java Items.java Req.java Tele.java Step.java OutfitSet.java Planner.java
java -cp "$CP" --source 11 tools/SelfTests.jtool
```

- [ ] **Step 3: Run the compile check on the empty script**

Run: `sh tools/compile-check.sh`
Expected: `compile OK`

- [ ] **Step 4: Commit**

```bash
git add tools claudebridge && git commit -m "Tooling: compile check, self-test runner, Claude Bridge 0.1.0" && git push
```

---

### Task 2: Items, requirements and teleports

**Files:**
- Create: `Item.java`, `Req.java`, `Tele.java`, `Items.java`

- [ ] **Step 1: `Item.java`**

```java
/** A game item: its id and its exact game name (the GE search and some menus need the name). */
final class Item {
    final int id;
    final String name;

    Item(int id, String name) {
        this.id = id;
        this.name = name;
    }

    @Override
    public String toString() {
        return name + " (" + id + ")";
    }
}
```

- [ ] **Step 2: `Req.java`**

```java
import java.util.Arrays;

/**
 * An item a step needs. {@code buy} is what the GE buys; {@code ids} are every id that counts as
 * having it (charged jewellery: any charge, lowest first so part-used ones are used up).
 * {@code consumed} items are used up by the step (hand-ins, teletabs), so two steps need two.
 */
final class Req {
    final Item buy;
    final int qty;
    final boolean consumed;
    final int[] ids;

    Req(Item buy, int qty, boolean consumed, int... alsoAccepted) {
        this.buy = buy;
        this.qty = qty;
        this.consumed = consumed;
        this.ids = Arrays.copyOf(alsoAccepted, alsoAccepted.length + 1);
        this.ids[alsoAccepted.length] = buy.id;
    }

    boolean accepts(int id) {
        for (int i : ids) {
            if (i == id) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Req && ((Req) o).buy.id == buy.id;
    }

    @Override
    public int hashCode() {
        return buy.id;
    }

    @Override
    public String toString() {
        return (qty > 1 ? qty + "x " : "") + buy.name;
    }
}
```

- [ ] **Step 3: `Tele.java`**

```java
import net.runelite.api.EquipmentInventorySlot;

/**
 * A teleport a step uses. Worn ({@code slot} set): the equipment slot's menu action, e.g. a ring
 * of wealth's "Grand Exchange". Carried ({@code slot} null): the inventory action, e.g. a tab's
 * "Break". {@code answers} pick options in a dialogue the teleport opens (Wilderness warnings).
 */
final class Tele {
    final Req item;
    final EquipmentInventorySlot slot;
    final String action;
    final String[] answers;

    private Tele(Req item, EquipmentInventorySlot slot, String action, String... answers) {
        this.item = item;
        this.slot = slot;
        this.action = action;
        this.answers = answers;
    }

    /** A teletab or scroll broken from the inventory (used up). */
    static Tele tab(Item tab, String action) {
        return new Tele(new Req(tab, 1, true), null, action);
    }

    static Tele tab(Item tab) {
        return tab(tab, "Break");
    }

    /** Jewellery worn in {@code slot}, teleported with its equipment menu action. */
    static Tele worn(Req item, EquipmentInventorySlot slot, String action, String... answers) {
        return new Tele(item, slot, action, answers);
    }

    boolean isWorn() {
        return slot != null;
    }

    @Override
    public String toString() {
        return item.buy.name + " -> " + action;
    }
}
```

- [ ] **Step 4: `Items.java`** (ids and names from `~/.runelite/pureapi/claude-bridge/data/cache/items.tsv`)

```java
/** Every item the sets use. Ids come from the client's cache dump (claude-bridge data/cache/items.tsv). */
final class Items {
    private Items() {
    }

    // Tools and step items
    static final Item SPADE = new Item(952, "Spade");
    static final Item NATURE_RUNE = new Item(561, "Nature rune");
    static final Item LEATHER_BOOTS = new Item(1061, "Leather boots");
    static final Item SUPERANTIPOISON_1 = new Item(185, "Superantipoison(1)");
    static final Item PIE_DISH = new Item(2313, "Pie dish");
    static final Item RAW_HERRING = new Item(345, "Raw herring");
    static final Item GOBLIN_MAIL = new Item(288, "Goblin mail");
    static final Item PLAIN_PIZZA = new Item(2289, "Plain pizza");
    static final Item WOODEN_SHIELD = new Item(1171, "Wooden shield");
    static final Item CHEESE = new Item(1985, "Cheese");

    // Robes of Ruin dig (exactly these 28)
    static final Item AMULET_OF_DEFENCE = new Item(1729, "Amulet of defence");
    static final Item BLUE_DYE = new Item(1767, "Blue dye");
    static final Item BOWL = new Item(1923, "Bowl");
    static final Item CHAOS_RUNE = new Item(562, "Chaos rune");
    static final Item EMERALD_AMULET = new Item(1696, "Emerald amulet");
    static final Item FEATHER = new Item(314, "Feather");
    static final Item FIRE_TIARA = new Item(5537, "Fire tiara");
    static final Item FISH_FOOD = new Item(272, "Fish food");
    static final Item HAMMER = new Item(2347, "Hammer");
    static final Item IRON_CHAINBODY = new Item(1101, "Iron chainbody");
    static final Item LEATHER_COWL = new Item(1167, "Leather cowl");
    static final Item MIND_TIARA = new Item(5529, "Mind tiara");
    static final Item PIE_SHELL = new Item(2315, "Pie shell");
    static final Item POISONED_FISH_FOOD = new Item(274, "Poisoned fish food");
    static final Item POTATO = new Item(1942, "Potato");
    static final Item PURPLE_DYE = new Item(1773, "Purple dye");
    static final Item RAW_BEEF = new Item(2132, "Raw beef");
    static final Item RAW_RAT_MEAT = new Item(2134, "Raw rat meat");
    static final Item RAW_SARDINE = new Item(327, "Raw sardine");
    static final Item RED_BEAD = new Item(1470, "Red bead");
    static final Item REDBERRIES = new Item(1951, "Redberries");
    static final Item REDBERRY_PIE = new Item(2325, "Redberry pie");
    static final Item SHRIMPS = new Item(315, "Shrimps");
    static final Item STEEL_ARROW = new Item(886, "Steel arrow");
    static final Item STEEL_SCIMITAR = new Item(1325, "Steel scimitar");
    static final Item TIN_ORE = new Item(438, "Tin ore");
    static final Item WATER_RUNE = new Item(555, "Water rune");

    // Corrupted armour hand-ins
    static final Item BOWL_OF_HOT_WATER = new Item(4456, "Bowl of hot water");
    static final Item SOFT_CLAY = new Item(1761, "Soft clay");
    static final Item PESTLE_AND_MORTAR = new Item(233, "Pestle and mortar");
    static final Item AIR_RUNE = new Item(556, "Air rune");
    static final Item ACORN = new Item(5312, "Acorn");
    static final Item BONES = new Item(526, "Bones");
    static final Item VIAL = new Item(229, "Vial");
    static final Item OAK_LOGS = new Item(1521, "Oak logs");

    // Teleports
    static final Item COINS = new Item(995, "Coins");
    static final Item LUMBRIDGE_TAB = new Item(8008, "Lumbridge teleport");
    static final Item VARROCK_TAB = new Item(8007, "Varrock teleport");
    static final Item FALADOR_TAB = new Item(8009, "Falador teleport");
    static final Item CAMELOT_TAB = new Item(8010, "Camelot teleport");
    static final Item ARDOUGNE_TAB = new Item(8011, "Ardougne teleport");
    static final Item WATCHTOWER_TAB = new Item(8012, "Watchtower teleport");
    static final Item RIMMINGTON_TAB = new Item(11741, "Rimmington teleport");
    static final Item KOUREND_TAB = new Item(28790, "Kourend castle teleport");
    static final Item TAI_BWO_WANNAI_SCROLL = new Item(12409, "Tai bwo wannai teleport");
    static final Item GLORY_6 = new Item(11978, "Amulet of glory(6)");
    static final Item BURNING_5 = new Item(21166, "Burning amulet(5)");
    static final Item SKILLS_6 = new Item(11968, "Skills necklace(6)");
    static final Item WEALTH_5 = new Item(11980, "Ring of wealth (5)");

    // Clue hunter outfit
    static final Item HELM_OF_RAEDWALD = new Item(19687, "Helm of Raedwald");
    static final Item CLUE_HUNTER_GARB = new Item(19689, "Clue hunter garb");
    static final Item CLUE_HUNTER_GLOVES = new Item(19691, "Clue hunter gloves");
    static final Item CLUE_HUNTER_TROUSERS = new Item(19693, "Clue hunter trousers");
    static final Item CLUE_HUNTER_BOOTS = new Item(19695, "Clue hunter boots");
    static final Item CLUE_HUNTER_CLOAK = new Item(19697, "Clue hunter cloak");

    // Ornate armour
    static final Item ORNATE_GLOVES = new Item(23091, "Ornate gloves");
    static final Item ORNATE_BOOTS = new Item(23093, "Ornate boots");
    static final Item ORNATE_LEGS = new Item(23095, "Ornate legs");
    static final Item ORNATE_TOP = new Item(23097, "Ornate top");
    static final Item ORNATE_CAPE = new Item(23099, "Ornate cape");
    static final Item ORNATE_HELM = new Item(23101, "Ornate helm");

    // Robes of Ruin
    static final Item HOOD_OF_RUIN = new Item(27428, "Hood of ruin");
    static final Item ROBE_TOP_OF_RUIN = new Item(27430, "Robe top of ruin");
    static final Item ROBE_BOTTOM_OF_RUIN = new Item(27432, "Robe bottom of ruin");
    static final Item GLOVES_OF_RUIN = new Item(27434, "Gloves of ruin");
    static final Item SOCKS_OF_RUIN = new Item(27436, "Socks of ruin");
    static final Item CLOAK_OF_RUIN = new Item(27438, "Cloak of ruin");
    static final Item INFINITE_MONEY_BAG = new Item(27440, "Infinite money bag");

    // Corrupted armour
    static final Item CORRUPTED_HELM = new Item(20838, "Corrupted helm");
    static final Item CORRUPTED_PLATEBODY = new Item(20840, "Corrupted platebody");
    static final Item CORRUPTED_PLATELEGS = new Item(20842, "Corrupted platelegs");
    static final Item CORRUPTED_PLATESKIRT = new Item(20844, "Corrupted plateskirt");
    static final Item CORRUPTED_KITESHIELD = new Item(20846, "Corrupted kiteshield");

    /** Needed, not used up (a spade). */
    static Req one(Item item) {
        return new Req(item, 1, false);
    }

    /** Used up by the step (a hand-in). */
    static Req used(Item item) {
        return new Req(item, 1, true);
    }

    static Req glory() {
        return new Req(GLORY_6, 1, false, 1706, 1708, 1710, 1712, 11976);
    }

    static Req burning() {
        return new Req(BURNING_5, 1, false, 21175, 21173, 21171, 21169);
    }

    static Req skills() {
        return new Req(SKILLS_6, 1, false, 11111, 11109, 11107, 11105, 11970);
    }

    static Req wealth() {
        return new Req(WEALTH_5, 1, false, 11988, 11986, 11984, 11982);
    }
}
```

- [ ] **Step 5: Compile check**

Run: `sh tools/compile-check.sh` — Expected: `compile OK`

- [ ] **Step 6: Commit**

```bash
git add Item.java Req.java Tele.java Items.java && git commit -m "Items, requirements and teleports from the cache dump" && git push
```

---

### Task 3: Steps and the four sets

**Files:**
- Create: `Step.java`, `OutfitSet.java`

- [ ] **Step 1: `Step.java`**

```java
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.runelite.api.coords.WorldPoint;

/**
 * One step of a set, as data. Built once in {@link OutfitSet} with the fluent setters.
 *
 * Kinds: DIG (spade on the tile; on nothing, the next tile of the spiral), EMOTES (in order on
 * the tile), TALK (to an NPC near the tile), VAULT (emotes on the tile, then search every chest
 * in reach). {@code radius} is how far the spiral search goes when the tile is only the wiki's
 * estimate. {@code exact}: the inventory and equipment must hold nothing but carry and wear.
 * {@code travelWear}: worn for the trip to free inventory slots, taken off after the teleport.
 * {@code bankAfterTeleport}: teleport first (with what's already worn), then bank near there.
 * {@code successMessage}: for a step without a piece, the chat or dialogue text that marks it
 * done. {@code failMessage}: text that means the conditions were wrong (try {@code variant}).
 */
final class Step {
    enum Kind { DIG, EMOTES, TALK, VAULT }

    final String id;
    final Kind kind;
    final WorldPoint tile;
    int radius;
    final List<Req> carry = new ArrayList<>();
    final List<Req> wear = new ArrayList<>();
    final List<Req> travelWear = new ArrayList<>();
    boolean exact;
    boolean bankAfterTeleport;
    boolean wilderness;
    Tele tele;
    Tele exit;
    final List<String> emotes = new ArrayList<>();
    int npcId = -1;
    final List<String> answers = new ArrayList<>();
    final List<Item> pieces = new ArrayList<>();
    final List<String> after = new ArrayList<>();
    String successMessage;
    String failMessage;
    Step variant;
    String note = "";

    private Step(String id, Kind kind, WorldPoint tile) {
        this.id = id;
        this.kind = kind;
        this.tile = tile;
    }

    static Step dig(String id, int x, int y, int plane) {
        return new Step(id, Kind.DIG, new WorldPoint(x, y, plane)).carry(Items.one(Items.SPADE));
    }

    static Step emotes(String id, int x, int y, int plane, String... emotes) {
        Step s = new Step(id, Kind.EMOTES, new WorldPoint(x, y, plane));
        s.emotes.addAll(Arrays.asList(emotes));
        return s;
    }

    static Step talk(String id, int npcId, int x, int y, int plane) {
        Step s = new Step(id, Kind.TALK, new WorldPoint(x, y, plane));
        s.npcId = npcId;
        return s;
    }

    static Step vault(String id, int x, int y, int plane, String... emotes) {
        Step s = new Step(id, Kind.VAULT, new WorldPoint(x, y, plane));
        s.emotes.addAll(Arrays.asList(emotes));
        return s;
    }

    Step radius(int r) { radius = r; return this; }
    Step carry(Req... r) { carry.addAll(Arrays.asList(r)); return this; }
    Step carry(Item... items) { for (Item i : items) carry.add(Items.one(i)); return this; }
    Step handIn(Item... items) { for (Item i : items) carry.add(Items.used(i)); return this; }
    Step wear(Req... r) { wear.addAll(Arrays.asList(r)); return this; }
    Step travelWear(Item... items) { for (Item i : items) travelWear.add(Items.one(i)); return this; }
    Step exact() { exact = true; return this; }
    Step bankAfterTeleport() { bankAfterTeleport = true; return this; }
    Step wilderness() { wilderness = true; return this; }
    Step tele(Tele t) { tele = t; return this; }
    Step exit(Tele t) { exit = t; return this; }
    Step answers(String... a) { answers.addAll(Arrays.asList(a)); return this; }
    Step pieces(Item... p) { pieces.addAll(Arrays.asList(p)); return this; }
    Step after(String... ids) { after.addAll(Arrays.asList(ids)); return this; }
    Step success(String text) { successMessage = text; return this; }
    Step fail(String text) { failMessage = text; return this; }
    Step variant(Step v) { variant = v; return this; }
    Step note(String n) { note = n; return this; }

    /** Every requirement the step loads out with: carry, wear, travelWear and the teleports' items. */
    List<Req> allReqs() {
        List<Req> all = new ArrayList<>(carry);
        all.addAll(wear);
        all.addAll(travelWear);
        if (tele != null) all.add(tele.item);
        if (exit != null && (tele == null || !exit.item.equals(tele.item))) all.add(exit.item);
        return Collections.unmodifiableList(all);
    }

    /** The requirements worn for the trip: wear, travelWear and worn teleports. */
    List<Req> wornReqs() {
        List<Req> worn = new ArrayList<>(wear);
        worn.addAll(travelWear);
        if (tele != null && tele.isWorn() && !worn.contains(tele.item)) worn.add(tele.item);
        if (exit != null && exit.isWorn() && !worn.contains(exit.item)) worn.add(exit.item);
        return worn;
    }

    @Override
    public String toString() {
        return id;
    }
}
```

- [ ] **Step 2: `OutfitSet.java`** (data from `guides/*.wiki`; tiles marked "estimate" are wiki map pins searched with a spiral until the first test confirms them)

```java
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.runelite.api.EquipmentInventorySlot;

/** The four sets, from the saved wiki pages in guides/. */
enum OutfitSet {
    CORRUPTED("Corrupted armour", "Corrupted_armour.wiki",
            pieces(Items.CORRUPTED_HELM, Items.CORRUPTED_PLATEBODY, Items.CORRUPTED_PLATELEGS,
                    Items.CORRUPTED_PLATESKIRT, Items.CORRUPTED_KITESHIELD),
            Step.talk("corrupted-helm", 2577, 3059, 3484, 0)
                    .handIn(Items.BOWL_OF_HOT_WATER, Items.SOFT_CLAY, Items.LEATHER_BOOTS)
                    .tele(Tele.worn(Items.glory(), EquipmentInventorySlot.AMULET, "Edgeville"))
                    .pieces(Items.CORRUPTED_HELM)
                    .note("Abbot Langley, Edgeville Monastery"),
            Step.talk("corrupted-body", 2882, 3229, 3437, 0)
                    .handIn(Items.PESTLE_AND_MORTAR, Items.AIR_RUNE)
                    .tele(Tele.tab(Items.VARROCK_TAB))
                    .pieces(Items.CORRUPTED_PLATEBODY)
                    .note("Horvik, Varrock"),
            Step.talk("corrupted-legs", 2876, 3316, 3175, 0)
                    .handIn(Items.ACORN, Items.BONES)
                    .tele(Tele.worn(Items.glory(), EquipmentInventorySlot.AMULET, "Al Kharid"))
                    .pieces(Items.CORRUPTED_PLATELEGS, Items.CORRUPTED_PLATESKIRT)
                    .note("Louie Legs, Al Kharid"),
            Step.talk("corrupted-shield", 1357, 2702, 3473, 0)
                    .handIn(Items.VIAL, Items.OAK_LOGS)
                    .tele(Tele.tab(Items.CAMELOT_TAB))
                    .pieces(Items.CORRUPTED_KITESHIELD)
                    .note("Phantuwti Fanstuwi Farsight, Seers' Village")),

    RUIN("Robes of Ruin", "Robes_of_Ruin.wiki",
            pieces(Items.HOOD_OF_RUIN, Items.ROBE_TOP_OF_RUIN, Items.ROBE_BOTTOM_OF_RUIN, Items.GLOVES_OF_RUIN,
                    Items.SOCKS_OF_RUIN, Items.CLOAK_OF_RUIN, Items.INFINITE_MONEY_BAG),
            Step.dig("ruin-dig", 3186, 3164, 0).radius(2).exact()
                    .carry(Items.AMULET_OF_DEFENCE, Items.BLUE_DYE, Items.BOWL, Items.CHAOS_RUNE,
                            Items.EMERALD_AMULET, Items.FEATHER, Items.FIRE_TIARA, Items.FISH_FOOD, Items.HAMMER,
                            Items.LEATHER_COWL, Items.MIND_TIARA, Items.PIE_SHELL, Items.POISONED_FISH_FOOD,
                            Items.POTATO, Items.PURPLE_DYE, Items.RAW_BEEF, Items.RAW_RAT_MEAT, Items.RAW_SARDINE,
                            Items.RED_BEAD, Items.REDBERRIES, Items.REDBERRY_PIE, Items.SHRIMPS, Items.STEEL_ARROW,
                            Items.STEEL_SCIMITAR, Items.TIN_ORE, Items.WATER_RUNE)
                    .travelWear(Items.IRON_CHAINBODY)
                    .wear(Items.wealth())
                    .tele(Tele.tab(Items.LUMBRIDGE_TAB))
                    .success("You've found a new special clue")
                    .note("Just east of the Water Altar ruins (pin 3184,3164); estimate, spiral r2"),
            Step.vault("ruin-vault", 3190, 9834, 0, "Panic", "No", "Beckon", "Laugh", "Shrug", "Cry", "Spin",
                    "Yes", "Think", "Dance", "Blow Kiss", "Wave", "Bow", "Panic", "Headbang", "Jump for Joy", "Angry")
                    .after("ruin-dig")
                    .bankAfterTeleport()
                    .tele(Tele.worn(Items.wealth(), EquipmentInventorySlot.RING, "Grand Exchange"))
                    .success("It's time to take your reward")
                    .pieces(Items.HOOD_OF_RUIN, Items.ROBE_TOP_OF_RUIN, Items.ROBE_BOTTOM_OF_RUIN, Items.GLOVES_OF_RUIN,
                            Items.SOCKS_OF_RUIN, Items.CLOAK_OF_RUIN, Items.INFINITE_MONEY_BAG)
                    .note("By the vault gates, Varrock west bank basement; tile is an estimate")),

    ORNATE("Ornate armour", "Ornate_armour.wiki",
            pieces(Items.ORNATE_HELM, Items.ORNATE_TOP, Items.ORNATE_LEGS, Items.ORNATE_GLOVES,
                    Items.ORNATE_BOOTS, Items.ORNATE_CAPE),
            Step.dig("ornate-gloves", 2984, 3194, 0).radius(3)
                    .carry(Items.PIE_DISH)
                    .tele(Tele.tab(Items.RIMMINGTON_TAB))
                    .pieces(Items.ORNATE_GLOVES, Items.ORNATE_BOOTS)
                    .note("South-east of Rimmington near Skippy; estimate"),
            Step.dig("ornate-legs", 2989, 3292, 0).radius(3)
                    .carry(Items.RAW_HERRING)
                    .tele(Tele.tab(Items.FALADOR_TAB))
                    .pieces(Items.ORNATE_LEGS)
                    .note("East of the Air Altar ruins, by a blue flower; estimate"),
            Step.emotes("ornate-top", 3035, 3518, 0, "Shrug", "Cheer").radius(1)
                    .tele(Tele.worn(Items.glory(), EquipmentInventorySlot.AMULET, "Edgeville"))
                    .pieces(Items.ORNATE_TOP)
                    .note("East of the Black Knights' Fortress (wiki square 3035,3518 r1.5)"),
            Step.dig("ornate-cape", 3236, 3608, 0).radius(3).wilderness()
                    .carry(Items.GOBLIN_MAIL)
                    .wear(Items.wealth())
                    .tele(Tele.worn(Items.burning(), EquipmentInventorySlot.AMULET, "Chaos Temple", "Okay"))
                    .exit(Tele.worn(Items.wealth(), EquipmentInventorySlot.RING, "Grand Exchange"))
                    .pieces(Items.ORNATE_CAPE)
                    .note("Chaos Temple entrance, Wilderness level 11-12 (temple at 3240,3608); estimate"),
            Step.emotes("ornate-helm", 3254, 3354, 0, "Bow", "Yes", "Clap").radius(2).exact()
                    .carry(Items.PLAIN_PIZZA, Items.CHEESE)
                    .wear(Items.one(Items.WOODEN_SHIELD))
                    .tele(Tele.tab(Items.VARROCK_TAB))
                    .fail("no use to me")
                    .pieces(Items.ORNATE_HELM)
                    .variant(Step.emotes("ornate-helm", 3254, 3354, 0, "Bow", "Yes", "Clap").radius(2).exact()
                            .carry(Items.PLAIN_PIZZA, Items.CHEESE, Items.WOODEN_SHIELD)
                            .tele(Tele.tab(Items.VARROCK_TAB))
                            .fail("no use to me")
                            .pieces(Items.ORNATE_HELM)
                            .note("Variant: shield carried, nothing worn (Crack the Clue II page)"))
                    .note("Between trees south of Varrock, east of the stone circle; shield worn (Ornate armour page); estimate")),

    CLUE_HUNTER("Clue hunter outfit", "Clue_hunter_outfit.wiki",
            pieces(Items.HELM_OF_RAEDWALD, Items.CLUE_HUNTER_GARB, Items.CLUE_HUNTER_TROUSERS,
                    Items.CLUE_HUNTER_GLOVES, Items.CLUE_HUNTER_BOOTS, Items.CLUE_HUNTER_CLOAK),
            Step.dig("ch-gloves", 2579, 3378, 0).radius(2)
                    .tele(Tele.worn(Items.skills(), EquipmentInventorySlot.AMULET, "Fishing Guild"))
                    .pieces(Items.CLUE_HUNTER_GLOVES, Items.CLUE_HUNTER_BOOTS)
                    .note("2 S, 1 W of the oak's SW corner, SW of the Fishing Guild (pin 2579,3378)"),
            Step.dig("ch-garb", 1595, 3628, 0).radius(2)
                    .tele(Tele.tab(Items.KOUREND_TAB))
                    .pieces(Items.CLUE_HUNTER_GARB)
                    .note("NE of Shayzien East minecart station (pin 1595,3628)"),
            Step.dig("ch-trousers", 2819, 3126, 0).radius(2)
                    .tele(Tele.tab(Items.TAI_BWO_WANNAI_SCROLL, "Teleport"))
                    .pieces(Items.CLUE_HUNTER_TROUSERS)
                    .note("Pothole Dungeon entrance, N of Tai Bwo Wannai (pin 2819,3126)"),
            Step.dig("ch-cloak", 2614, 3065, 0).radius(2)
                    .tele(Tele.tab(Items.WATCHTOWER_TAB, "Yanille"))
                    .pieces(Items.CLUE_HUNTER_CLOAK)
                    .note("Daisy by the left willow SE of Yanille (pin 2614,3065)"),
            Step.dig("ch-helm", 2590, 3231, 0).radius(2)
                    .carry(Items.NATURE_RUNE, Items.LEATHER_BOOTS, Items.SUPERANTIPOISON_1)
                    .tele(Tele.tab(Items.ARDOUGNE_TAB))
                    .pieces(Items.HELM_OF_RAEDWALD)
                    .note("Between the iron rocks by the cave E of the Clock Tower (pin 2590,3231)"));

    final String title;
    final String guide;
    final List<Item> pieces;
    final List<Step> steps;

    OutfitSet(String title, String guide, List<Item> pieces, Step... steps) {
        this.title = title;
        this.guide = "guides/" + guide;
        this.pieces = pieces;
        this.steps = Collections.unmodifiableList(Arrays.asList(steps));
    }

    private static List<Item> pieces(Item... items) {
        return Collections.unmodifiableList(Arrays.asList(items));
    }

    Step step(String id) {
        for (Step s : steps) {
            if (s.id.equals(id)) return s;
        }
        return null;
    }
}
```

- [ ] **Step 3: Compile check**

Run: `sh tools/compile-check.sh` — Expected: `compile OK`

- [ ] **Step 4: Commit**

```bash
git add Step.java OutfitSet.java && git commit -m "Step data for the four sets from the saved wiki pages" && git push
```

---

### Task 4: Planner and self-tests

**Files:**
- Create: `Planner.java`, `tools/SelfTests.jtool`

- [ ] **Step 1: Write the failing self-tests `tools/SelfTests.jtool`**

```java
import java.util.*;
import net.runelite.api.coords.WorldPoint;

/** Self-tests for the pure classes. Run: sh tools/self-test.sh */
public class SelfTests {
    static int failures = 0, passed = 0;

    static void check(String name, boolean ok, Object detail) {
        if (ok) passed++; else { failures++; System.out.println("FAIL " + name + ": " + detail); }
    }

    public static void main(String[] args) {
        // spiral: centre first, then ring 1, distinct tiles
        WorldPoint c = new WorldPoint(3000, 3000, 0);
        List<WorldPoint> s0 = Planner.spiral(c, 0);
        check("spiral r0", s0.equals(List.of(c)), s0);
        List<WorldPoint> s1 = Planner.spiral(c, 1);
        check("spiral r1 size", s1.size() == 9 && new HashSet<>(s1).size() == 9, s1);
        check("spiral r1 centre first", s1.get(0).equals(c), s1);
        check("spiral r1 orthogonal before diagonal", s1.get(1).distanceTo(c) == 1
                && Math.abs(s1.get(1).getX() - c.getX()) + Math.abs(s1.get(1).getY() - c.getY()) == 1, s1);
        check("spiral r3 size", Planner.spiral(c, 3).size() == 49, Planner.spiral(c, 3).size());

        // Wilderness maths
        check("wildy chaos temple", Planner.wildernessLevel(new WorldPoint(3240, 3608, 0)) == 12,
                Planner.wildernessLevel(new WorldPoint(3240, 3608, 0)));
        check("wildy ge", Planner.wildernessLevel(new WorldPoint(3164, 3487, 0)) == 0, "");
        check("wildy edge", Planner.wildernessLevel(new WorldPoint(3100, 3520, 0)) == 1, "");
        check("attack in range", Planner.canAttack(50, 60, 12), "");
        check("attack out of range", !Planner.canAttack(50, 63, 12), "");
        check("no attack outside wildy", !Planner.canAttack(50, 50, 0), "");

        // needs: tools counted once, consumed items summed
        Step a = Step.dig("a", 1, 1, 0).tele(Tele.tab(Items.ARDOUGNE_TAB));
        Step b = Step.dig("b", 2, 2, 0).tele(Tele.tab(Items.ARDOUGNE_TAB));
        Map<Req, Integer> n = Planner.needs(List.of(a, b));
        check("needs spade once", n.get(Items.one(Items.SPADE)) == 1, n);
        check("needs two tabs", n.get(Items.used(Items.ARDOUGNE_TAB)) == 2, n);
        Map<Req, Integer> sf = Planner.shortfall(n, r -> r.buy.id == Items.ARDOUGNE_TAB.id ? 1 : 5);
        check("shortfall one tab", sf.size() == 1 && sf.get(Items.used(Items.ARDOUGNE_TAB)) == 1, sf);

        // ready / done
        Set<String> flags = new HashSet<>();
        List<Step> ready = Planner.ready(OutfitSet.RUIN, id -> false, flags, Set.of());
        check("ruin: only the dig is ready", ready.size() == 1 && ready.get(0).id.equals("ruin-dig"), ready);
        flags.add("ruin-dig");
        ready = Planner.ready(OutfitSet.RUIN, id -> false, flags, Set.of());
        check("ruin: vault after the dig", ready.size() == 1 && ready.get(0).id.equals("ruin-vault"), ready);
        check("corrupted: 4 ready", Planner.ready(OutfitSet.CORRUPTED, id -> false, flags, Set.of()).size() == 4, "");
        check("skipped left out", Planner.ready(OutfitSet.CORRUPTED, id -> false, flags,
                Set.of("corrupted-helm")).size() == 3, "");
        check("owned helm step done", Planner.done(OutfitSet.CORRUPTED.step("corrupted-helm"),
                id -> id == Items.CORRUPTED_HELM.id, flags), "");
        check("complete when all owned", Planner.complete(OutfitSet.ORNATE, id -> true), "");
        check("not complete", !Planner.complete(OutfitSet.ORNATE, id -> id != Items.ORNATE_CAPE.id), "");
        check("complete set has no ready steps", Planner.ready(OutfitSet.ORNATE, id -> true, flags, Set.of()).isEmpty(), "");

        // data sanity
        for (OutfitSet set : OutfitSet.values()) {
            Set<String> ids = new HashSet<>();
            Set<Integer> rewarded = new HashSet<>();
            for (Step st : set.steps) {
                check(set + " unique id " + st.id, ids.add(st.id), st.id);
                for (String dep : st.after) check(set + " " + st.id + " after exists", set.step(dep) != null, dep);
                for (Item p : st.pieces) rewarded.add(p.id);
                check(set + " " + st.id + " has a way to finish", !st.pieces.isEmpty() || st.successMessage != null, st.id);
                if (st.kind == Step.Kind.TALK) check(set + " " + st.id + " npc", st.npcId > 0, st.npcId);
                if (st.kind == Step.Kind.EMOTES || st.kind == Step.Kind.VAULT)
                    check(set + " " + st.id + " emotes", !st.emotes.isEmpty(), st.id);
            }
            for (Item p : set.pieces) check(set + " piece " + p + " rewarded by a step", rewarded.contains(p.id), p);
        }
        Step dig = OutfitSet.RUIN.step("ruin-dig");
        Set<Integer> dig28 = new HashSet<>();
        for (Req r : dig.carry) dig28.add(r.buy.id);
        for (Req r : dig.travelWear) dig28.add(r.buy.id);
        check("ruin dig: 28 distinct items", dig28.size() == 28 && dig.carry.size() + dig.travelWear.size() == 28, dig28.size());
        check("ruin dig: room for the tab", dig.carry.size() + 1 == 28, dig.carry.size());

        System.out.println(failures == 0 ? "ALL PASS (" + passed + ")" : failures + " FAILED, " + passed + " passed");
        System.exit(failures == 0 ? 0 : 1);
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `sh tools/self-test.sh`
Expected: javac error `Planner.java` not found (no Planner yet).

- [ ] **Step 3: `Planner.java`**

```java
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.function.ToIntFunction;
import net.runelite.api.coords.WorldPoint;

/** Pure planning helpers: no game calls, so tools/SelfTests.jtool runs them outside the client. */
final class Planner {
    private Planner() {
    }

    /** Every piece of the set owned. */
    static boolean complete(OutfitSet set, IntPredicate owned) {
        for (Item p : set.pieces) {
            if (!owned.test(p.id)) return false;
        }
        return true;
    }

    /** A step with pieces is done once they are all owned; one without, once its flag is set. */
    static boolean done(Step s, IntPredicate owned, Set<String> flags) {
        if (s.pieces.isEmpty()) return flags.contains(s.id);
        for (Item p : s.pieces) {
            if (!owned.test(p.id)) return false;
        }
        return true;
    }

    /** Steps not done, not skipped, whose {@code after} steps are done. Empty once the set is complete. */
    static List<Step> ready(OutfitSet set, IntPredicate owned, Set<String> flags, Set<String> skipped) {
        List<Step> out = new ArrayList<>();
        if (complete(set, owned)) return out;
        for (Step s : set.steps) {
            if (skipped.contains(s.id) || done(s, owned, flags)) continue;
            boolean depsDone = true;
            for (String dep : s.after) {
                Step d = set.step(dep);
                if (d != null && !done(d, owned, flags)) depsDone = false;
            }
            if (depsDone) out.add(s);
        }
        return out;
    }

    /** One step's requirements merged by item (highest quantity), its variant's included. */
    static Map<Req, Integer> stepNeeds(Step s) {
        Map<Req, Integer> m = new LinkedHashMap<>();
        for (Step v = s; v != null; v = v.variant) {
            for (Req r : v.allReqs()) m.merge(r, r.qty, Math::max);
        }
        return m;
    }

    /** What the steps need in all: consumed items add up across steps, the rest are needed once. */
    static Map<Req, Integer> needs(List<Step> steps) {
        Map<Req, Integer> total = new LinkedHashMap<>();
        for (Step s : steps) {
            for (Map.Entry<Req, Integer> e : stepNeeds(s).entrySet()) {
                Req r = e.getKey();
                total.merge(r, e.getValue(), r.consumed ? Integer::sum : Math::max);
            }
        }
        return total;
    }

    /** The part of {@code needs} not covered by what is {@code have} (owned anywhere). */
    static Map<Req, Integer> shortfall(Map<Req, Integer> needs, ToIntFunction<Req> have) {
        Map<Req, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<Req, Integer> e : needs.entrySet()) {
            int missing = e.getValue() - have.applyAsInt(e.getKey());
            if (missing > 0) out.put(e.getKey(), missing);
        }
        return out;
    }

    /** The centre, then each ring outward; within a ring, nearest by steps first. */
    static List<WorldPoint> spiral(WorldPoint centre, int radius) {
        List<WorldPoint> out = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                out.add(centre.dx(dx).dy(dy));
            }
        }
        out.sort(Comparator.<WorldPoint>comparingInt(p -> Math.max(Math.abs(p.getX() - centre.getX()),
                        Math.abs(p.getY() - centre.getY())))
                .thenComparingInt(p -> Math.abs(p.getX() - centre.getX()) + Math.abs(p.getY() - centre.getY()))
                .thenComparingInt(WorldPoint::getX)
                .thenComparingInt(WorldPoint::getY));
        return out;
    }

    /** The overground Wilderness level of a tile, 0 outside it. */
    static int wildernessLevel(WorldPoint p) {
        if (p == null || p.getPlane() != 0 || p.getX() < 2944 || p.getX() > 3391 || p.getY() < 3520 || p.getY() > 3967) {
            return 0;
        }
        return (p.getY() - 3520) / 8 + 1;
    }

    /** Whether a player of {@code theirs} combat can attack one of {@code mine} at this Wilderness level. */
    static boolean canAttack(int mine, int theirs, int level) {
        return level > 0 && Math.abs(mine - theirs) <= level;
    }
}
```

- [ ] **Step 4: Run the self-tests**

Run: `sh tools/self-test.sh`
Expected: `ALL PASS (n)`

- [ ] **Step 5: Commit**

```bash
git add Planner.java tools/SelfTests.jtool tools/self-test.sh && git commit -m "Planner: ready steps, needs, shortfall, dig spiral, Wilderness maths; self-tests" && git push
```

---

### Task 5: Shopping

**Files:**
- Create: `Shopping.java`

- [ ] **Step 1: `Shopping.java`**

```java
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.api.coords.WorldPoint;
import org.pureapps.api.Api;
import org.pureapps.api.GrandExchange;
import org.pureapps.api.util.ItemPrices;

/**
 * Buys a shortfall on the GE, one action per tick: walk to the GE, bank everything but coins,
 * place buy offers (guide price + 10%, 50% more each time an offer sits unfilled for a minute),
 * collect finished offers to the bank. {@code shortfall} is re-read each tick from what is owned
 * (bank cache, inventory, worn, and bought-but-uncollected GE items), so it never over-buys.
 */
final class Shopping {
    static final WorldPoint GE = new WorldPoint(3164, 3487, 0);
    private static final int STALE_TICKS = 100;
    private static final int MAX_BUMPS = 4;

    private final Api api;
    private final Consumer<String> log;
    private final Supplier<Map<Req, Integer>> shortfall;
    private final Map<Integer, Integer> bumps = new HashMap<>();
    private final Map<Integer, Integer> offerSince = new HashMap<>();
    private int tick;
    private boolean coinsTaken;
    private boolean bankChecked;
    private int lastBankCall = -100;
    private String problem;
    private String status = "Shopping";

    Shopping(Api api, Consumer<String> log, Supplier<Map<Req, Integer>> shortfall) {
        this.api = api;
        this.log = log;
        this.shortfall = shortfall;
    }

    String problem() {
        return problem;
    }

    String status() {
        return status;
    }

    /** Nothing left to buy, no offers out, and the bank seen since the last collect. */
    boolean isDone() {
        return problem == null && bankChecked && activeOffers() == 0 && shortfall.get().isEmpty();
    }

    void tick() {
        tick++;
        if (problem != null) return;
        if (api.actions.isRunning(GrandExchange.BUY_QUEUE)) {
            status = "Placing a GE offer";
            return;
        }
        if (api.ge.isPriceWarningOpen()) {
            api.ge.acceptPriceWarning();
            return;
        }
        WorldPoint here = api.player.realLocation();
        if (here == null) return;
        if (here.distanceTo(GE) > 12) {
            status = "Walking to the GE";
            if (!api.walker.isWalking()) api.walker.walkTo(GE);
            return;
        }
        Map<Req, Integer> todo = shortfall.get();

        // Coins out of the bank (and the bank cache refreshed) before buying.
        if (!coinsTaken || !bankChecked) {
            if (!openBank()) return;
            bankChecked = true;
            if (!coinsTaken) {
                if (api.bank.depositAllExcept(Items.COINS.id)) return;
                long cost = cost(todo);
                int coins = api.bank.quantity(Items.COINS.id) + api.inventory.quantity(Items.COINS.id);
                if (coins < cost) {
                    problem = "Need about " + cost + " coins for " + todo + ", have " + coins;
                    return;
                }
                if (api.bank.quantity(Items.COINS.id) > 0) {
                    api.bank.withdrawAll(Items.COINS.id);
                    return;
                }
                coinsTaken = true;
                log.accept("Shopping list: " + todo + " (about " + cost + " coins)");
            }
            return;
        }

        if (api.ge.hasCompletedOffers()) {
            status = "Collecting GE offers";
            if (openGe()) {
                api.ge.collectAll(true);
                bankChecked = false; // see the bank again before trusting the shortfall
            }
            return;
        }

        int stale = staleSlot();
        if (stale != -1) {
            GrandExchangeOffer o = api.client.getGrandExchangeOffers()[stale];
            int id = o.getItemId();
            int b = bumps.merge(id, 1, Integer::sum);
            if (b > MAX_BUMPS) {
                problem = "Offer for item " + id + " won't fill even at a much higher price";
                return;
            }
            log.accept("Offer for item " + id + " unfilled for a minute, aborting to re-buy higher (raise " + b + ")");
            if (openGe()) api.ge.abort(stale);
            offerSince.remove(stale);
            return;
        }

        for (Map.Entry<Req, Integer> e : todo.entrySet()) {
            Req r = e.getKey();
            if (hasOffer(r.buy.id)) continue;
            if (api.ge.freeSlots() == 0) break;
            if (!openGe()) return;
            int price = price(r.buy.id);
            status = "Buying " + e.getValue() + "x " + r.buy.name;
            log.accept("Buy " + e.getValue() + "x " + r.buy.name + " at " + price);
            api.ge.buy(r.buy.id, r.buy.name, e.getValue(), price);
            return;
        }
        status = activeOffers() > 0 ? "Waiting for GE offers" : "Checking the bank";
        if (activeOffers() == 0 && !todo.isEmpty() && bankChecked) {
            // Nothing out, nothing collected, still short: the bank cache is behind; look again.
            bankChecked = false;
        }
    }

    private boolean openBank() {
        if (api.bank.isOpen()) return true;
        if (api.ge.isOpen()) {
            api.ge.close();
            return false;
        }
        status = "Opening the bank";
        if (!api.bank.isOpening() && tick - lastBankCall > 10) {
            api.bank.openClosest();
            lastBankCall = tick;
        }
        return false;
    }

    private boolean openGe() {
        if (api.ge.isOpen()) return true;
        if (api.bank.isOpen()) {
            api.bank.close();
            return false;
        }
        api.ge.open();
        return false;
    }

    int price(int id) {
        long p = ItemPrices.price(id);
        long base = p <= 0 ? 200 : p;
        double factor = 1.10 * Math.pow(1.5, bumps.getOrDefault(id, 0));
        return (int) Math.min(Integer.MAX_VALUE, Math.max(base + 5, (long) Math.ceil(base * factor)));
    }

    private long cost(Map<Req, Integer> todo) {
        long c = 0;
        for (Map.Entry<Req, Integer> e : todo.entrySet()) c += (long) price(e.getKey().buy.id) * e.getValue();
        return c;
    }

    private boolean hasOffer(int id) {
        for (GrandExchangeOffer o : api.client.getGrandExchangeOffers()) {
            if (o != null && o.getState() != GrandExchangeOfferState.EMPTY && o.getItemId() == id) return true;
        }
        return false;
    }

    private int activeOffers() {
        int n = 0;
        for (GrandExchangeOffer o : api.client.getGrandExchangeOffers()) {
            if (o != null && o.getState() == GrandExchangeOfferState.BUYING) n++;
        }
        return n;
    }

    private int staleSlot() {
        GrandExchangeOffer[] offers = api.client.getGrandExchangeOffers();
        for (int slot = 0; slot < offers.length; slot++) {
            GrandExchangeOffer o = offers[slot];
            if (o != null && o.getState() == GrandExchangeOfferState.BUYING) {
                int since = offerSince.computeIfAbsent(slot, k -> tick);
                if (tick - since > STALE_TICKS) return slot;
            } else {
                offerSince.remove(slot);
            }
        }
        return -1;
    }
}
```

- [ ] **Step 2: Compile check**

Run: `sh tools/compile-check.sh` — Expected: `compile OK`. Fix any signature mismatch against the stubs (for example `depositAllExcept` / `withdrawAll` return types) before going on.

- [ ] **Step 3: Commit**

```bash
git add Shopping.java && git commit -m "Shopping: GE buy offers with price raises, collect to bank" && git push
```

---

### Task 6: Danger check

**Files:**
- Create: `Danger.java`

- [ ] **Step 1: `Danger.java`**

```java
import java.util.List;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import org.pureapps.api.Api;

/** Players who could attack us at our Wilderness level, within 15 tiles. */
final class Danger {
    private Danger() {
    }

    static Player threat(Api api) {
        WorldPoint here = api.player.realLocation();
        int level = Planner.wildernessLevel(here);
        if (level == 0) return null;
        int mine = api.player.getCombatLevel();
        List<Player> others = api.players.search().notLocalPlayer().withinDistance(15).list();
        for (Player p : others) {
            if (Planner.canAttack(mine, p.getCombatLevel(), level)) return p;
        }
        return null;
    }
}
```

- [ ] **Step 2: Compile check, commit**

Run: `sh tools/compile-check.sh` — Expected: `compile OK`

```bash
git add Danger.java && git commit -m "Danger: attackable players in the Wilderness" && git push
```

---

### Task 7: Runner

**Files:**
- Create: `Runner.java`

- [ ] **Step 1: `Runner.java`**

```java
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.NPC;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;
import org.pureapps.api.Api;
import org.pureapps.api.Tabs;
import org.pureapps.api.Walker;
import org.pureapps.api.models.Loadout;

/**
 * Runs one set: picks a ready step at random and drives it through its phases, one action per
 * tick. Normal order: BANK, WEAR, TELEPORT, UNWEAR, WALK, ACT, EXIT. With bankAfterTeleport:
 * TELEPORT, BANK, WEAR, WALK, ACT, EXIT. A failed step retries from the start (its variant first,
 * if it has one); after MAX_ATTEMPTS the run pauses with a "failed" incident.
 */
final class Runner {
    interface Reporter {
        void say(String line);

        void incident(String trigger, String summary, Map<String, Object> extra);

        void progress();

        /** A step without a piece succeeded (e.g. the Robes of Ruin dig): remember it. */
        void flag(String stepId);
    }

    enum Phase { PICK, SHOP, BANK, WEAR, TELEPORT, UNWEAR, WALK, ACT, EXIT, ESCAPE, PAUSED, DONE }

    private static final int MAX_ATTEMPTS = 3;
    private static final int MAX_ESCAPES = 5;
    private static final List<Phase> NORMAL = Arrays.asList(Phase.BANK, Phase.WEAR, Phase.TELEPORT,
            Phase.UNWEAR, Phase.WALK, Phase.ACT, Phase.EXIT);
    private static final List<Phase> TELE_FIRST = Arrays.asList(Phase.TELEPORT, Phase.BANK, Phase.WEAR,
            Phase.WALK, Phase.ACT, Phase.EXIT);

    private final Api api;
    final OutfitSet set;
    private final Set<String> flags;
    private final Reporter out;
    private final Random random;
    private final Set<String> skipped = new HashSet<>();
    private Shopping shopping;
    private boolean shopped;

    private Phase phase = Phase.PICK;
    private Phase pausedFrom;
    private Step step;
    private List<Phase> plan = NORMAL;
    private int planIndex;
    private int attempt;
    private int escapes;
    private int tick;
    private int phaseTick;
    private List<WorldPoint> tiles = new ArrayList<>();
    private int tileIndex;

    // per-phase state
    private boolean sent;
    private int sentTick;
    private WorldPoint teleFrom;
    private int tries;
    private int walkCalls;
    private int lastClick = -100;
    private int lastBankCall = -100;
    private int emoteIndex;
    private boolean animSeen;
    private int lastDialogueTick;
    private boolean messageSeen;
    private boolean failSeen;
    private boolean recovering;
    private boolean hopped;
    private final Set<WorldPoint> searched = new HashSet<>();
    private String status = "Starting";
    private String problem;

    Runner(Api api, OutfitSet set, Set<String> flags, Reporter out, Random random) {
        this.api = api;
        this.set = set;
        this.flags = flags;
        this.out = out;
        this.random = random;
    }

    Phase phase() { return phase; }
    Step step() { return step; }
    String status() { return status; }
    String problem() { return problem; }
    boolean isDone() { return phase == Phase.DONE; }
    boolean isPaused() { return phase == Phase.PAUSED; }

    // ------------------------------------------------------------------ controls

    void pause() {
        if (phase != Phase.PAUSED && phase != Phase.DONE) {
            pausedFrom = phase;
            phase = Phase.PAUSED;
            api.walker.cancel();
            status = "Paused";
        }
    }

    /** Resume after a pause or a failure: the current step starts again from its first phase. */
    void resume() {
        if (phase != Phase.PAUSED) return;
        problem = null;
        attempt = 0;
        if (step == null || pausedFrom == Phase.PICK || pausedFrom == Phase.SHOP) {
            toPhase(pausedFrom == null ? Phase.PICK : pausedFrom);
        } else {
            restartStep();
        }
    }

    void skipStep() {
        if (step != null) {
            out.say("Skipping step " + step.id + " for this run");
            skipped.add(step.id);
            step = null;
        }
        problem = null;
        api.walker.cancel();
        toPhase(Phase.PICK);
    }

    /** Chat and dialogue text, from Main's ChatMessage subscriber and this runner's dialogue reads. */
    void onMessage(String text) {
        if (step == null || text == null) return;
        if (step.successMessage != null && text.contains(step.successMessage)) messageSeen = true;
        if (step.failMessage != null && text.contains(step.failMessage)) failSeen = true;
    }

    // ------------------------------------------------------------------ tick

    void tick() {
        tick++;
        if (phase == Phase.PAUSED || phase == Phase.DONE) return;

        if (api.graves.needsRecovery()) {
            status = "Getting items back after a death";
            if (!recovering) out.say("Died; recovering items");
            recovering = true;
            api.graves.tick();
            return;
        }
        if (recovering) {
            recovering = false;
            out.say("Recovered after a death; the step starts again");
            shopped = false;
            if (step != null) attempt++;
            toPhase(Phase.PICK);
            return;
        }

        if (step != null && step.wilderness && phase != Phase.ESCAPE && phase != Phase.EXIT
                && Planner.wildernessLevel(api.player.realLocation()) > 0) {
            net.runelite.api.Player threat = Danger.threat(api);
            if (threat != null) {
                out.say("Wilderness: " + threat.getName() + " (level " + threat.getCombatLevel()
                        + ") can attack; leaving");
                toPhase(Phase.ESCAPE);
            }
        }

        switch (phase) {
            case PICK: pick(); break;
            case SHOP: shop(); break;
            case BANK: bank(); break;
            case WEAR: wear(); break;
            case TELEPORT: teleport(step.tele, false); break;
            case UNWEAR: unwear(); break;
            case WALK: walk(); break;
            case ACT: act(); break;
            case EXIT: exit(); break;
            case ESCAPE: escape(); break;
            default: break;
        }
    }

    // ------------------------------------------------------------------ phases

    private void pick() {
        if (!api.bank.isCached()) {
            status = "Opening a bank to see what is owned";
            if (api.bank.isOpen()) return;
            callBank();
            return;
        }
        if (Planner.complete(set, this::owns)) {
            out.say(set.title + " complete");
            status = set.title + " complete";
            phase = Phase.DONE;
            return;
        }
        List<Step> ready = Planner.ready(set, this::owns, flags, skipped);
        if (ready.isEmpty()) {
            pauseWith("stuck", "No step of " + set.title + " is ready (skipped: " + skipped + ")");
            return;
        }
        if (!shopped) {
            startShopping();
            return;
        }
        Step s = ready.get(random.nextInt(ready.size()));
        out.say("Step " + s.id + ": " + s.note);
        beginStep(s);
    }

    private void startShopping() {
        List<Step> remaining = Planner.ready(set, this::owns, flags, skipped);
        for (Step s : set.steps) {
            if (!remaining.contains(s) && !skipped.contains(s.id) && !Planner.done(s, this::owns, flags)) remaining.add(s);
        }
        shopping = new Shopping(api, out::say, () -> Planner.shortfall(Planner.needs(remaining), this::have));
        toPhase(Phase.SHOP);
    }

    private void shop() {
        shopping.tick();
        status = shopping.status();
        if (shopping.problem() != null) {
            pauseWith("shopping", shopping.problem());
            return;
        }
        if (shopping.isDone()) {
            out.say("Shopping done");
            shopped = true;
            if (step != null) restartStep(); else toPhase(Phase.PICK);
        }
    }

    private void beginStep(Step s) {
        step = s;
        attempt = 0;
        escapes = 0;
        restartStep();
    }

    private void restartStep() {
        plan = step.bankAfterTeleport ? TELE_FIRST : NORMAL;
        tiles = Planner.spiral(step.tile, step.radius);
        tileIndex = 0;
        searched.clear();
        goTo(0);
    }

    private void bank() {
        status = "Banking for " + step.id;
        if (!api.bank.isOpen()) {
            callBank();
            return;
        }
        Map<Integer, Integer> amounts = new LinkedHashMap<>();
        List<Req> worn = step.wornReqs();
        for (Map.Entry<Req, Integer> e : Planner.stepNeeds(stepOnly()).entrySet()) {
            Req r = e.getKey();
            if (!step.exact && worn.contains(r) && equippedId(r) != -1) continue; // already worn
            amounts.put(chooseId(r), e.getValue());
        }
        Loadout l = Loadout.carrying(amounts);
        if (step.exact) l = l.strippingWorn();
        if (api.bank.reconcile(l)) return;
        List<Req> missing = new ArrayList<>();
        for (Map.Entry<Req, Integer> e : Planner.stepNeeds(stepOnly()).entrySet()) {
            Req r = e.getKey();
            int have = carried(r) + (worn.contains(r) && equippedId(r) != -1 ? 1 : 0);
            if (have < e.getValue()) missing.add(r);
        }
        if (!missing.isEmpty()) {
            out.say("Bank lacks " + missing + " for " + step.id + "; shopping again");
            shopped = false;
            startShopping();
            return;
        }
        next();
    }

    private void wear() {
        status = "Wearing for " + step.id;
        for (Req r : step.wornReqs()) {
            if (equippedId(r) != -1) continue;
            int id = carriedId(r);
            if (id == -1) {
                fail("nothing to wear for " + r);
                return;
            }
            if (tick - lastClick < 2) return;
            boolean ok = api.bank.isOpen() ? api.bank.equip(id) : api.inventory.equip(id);
            lastClick = tick;
            if (!ok && tick - phaseTick > 10) fail("couldn't wear " + r);
            return;
        }
        if (api.bank.isOpen()) {
            api.bank.close();
            return;
        }
        next();
    }

    /** Uses {@code t}; the phase moves on once the player has moved far from where it started. */
    private void teleport(Tele t, boolean isExit) {
        if (t == null) {
            next();
            return;
        }
        status = (isExit ? "Leaving: " : "Teleport: ") + t;
        WorldPoint here = api.player.realLocation();
        if (here == null) return;
        if (!sent) {
            if (api.bank.isOpen()) {
                api.bank.close();
                return;
            }
            teleFrom = here;
            boolean ok;
            if (t.isWorn()) {
                ok = api.equipment.interact(t.slot, t.action);
            } else {
                int id = carriedId(t.item);
                ok = id != -1 && api.inventory.interact(id, t.action);
            }
            if (ok) {
                sent = true;
                sentTick = tick;
            } else if (tick - phaseTick > 5) {
                fail("couldn't use " + t);
            }
            return;
        }
        if (api.dialogue.isOpen()) {
            api.dialogue.handle(t.answers);
            return;
        }
        if (here.distanceTo(teleFrom) > 15 || here.getPlane() != teleFrom.getPlane()) {
            out.say("Teleported to " + here);
            next();
            return;
        }
        if (tick - sentTick > 12) {
            sent = false;
            if (++tries > 2) fail(t + " didn't move the player");
        }
    }

    private void unwear() {
        status = "Taking off travel items";
        for (Req r : step.travelWear) {
            if (equippedId(r) == -1) continue;
            if (api.inventory.emptySlots() == 0) {
                fail("no room to take off " + r);
                return;
            }
            if (tick - lastClick >= 2) {
                api.equipment.unequip(r.buy.name);
                lastClick = tick;
            }
            if (tick - phaseTick > 10) fail("couldn't take off " + r);
            return;
        }
        next();
    }

    private void walk() {
        WorldPoint target = tiles.get(tileIndex);
        WorldPoint here = api.player.realLocation();
        if (here == null) return;
        status = "Walking to " + target + " for " + step.id;
        boolean arrived = step.kind == Step.Kind.TALK
                ? here.getPlane() == target.getPlane() && here.distanceTo(target) <= 6
                : here.equals(target);
        if (arrived) {
            if (api.walker.isWalking()) api.walker.cancel();
            next();
            return;
        }
        if (here.getPlane() != target.getPlane() || here.distanceTo(target) > 4) {
            if (!api.walker.isWalking()) {
                Walker.WalkState st = api.walker.getState();
                if (walkCalls > 0 && (st == Walker.WalkState.NO_PATH || st == Walker.WalkState.STUCK)) {
                    fail("walker " + st + " to " + target);
                    return;
                }
                if (walkCalls > 20) {
                    fail("walked 20 times without reaching " + target);
                    return;
                }
                api.walker.walkTo(target);
                walkCalls++;
            }
            return;
        }
        if (api.walker.isWalking()) api.walker.cancel();
        if (!api.player.isMoving() && tick - lastClick > 2) {
            api.movement.walk(target);
            lastClick = tick;
            if (++tries > 8) fail("can't stand on " + target);
        }
    }

    private void act() {
        readDialogue();
        if (step.exact) {
            String extra = notExact();
            if (extra != null) {
                fail("carrying or wearing more than the step allows: " + extra);
                return;
            }
        }
        switch (step.kind) {
            case DIG: dig(); break;
            case EMOTES: emotes(); break;
            case TALK: talk(); break;
            case VAULT: vault(); break;
            default: break;
        }
    }

    private void dig() {
        status = "Digging at " + tiles.get(tileIndex) + " (" + (tileIndex + 1) + "/" + tiles.size() + ")";
        if (!sent) {
            if (api.player.isMoving()) return;
            messageSeen = false;
            if (api.inventory.interact(Items.SPADE.id, "Dig")) {
                sent = true;
                sentTick = tick;
            } else if (tick - phaseTick > 5) {
                fail("couldn't dig (no spade?)");
            }
            return;
        }
        if (api.dialogue.isOpen()) {
            api.dialogue.handle();
            lastDialogueTick = tick;
            return;
        }
        if (succeeded()) {
            foundAt();
            next();
            return;
        }
        if (tick - Math.max(sentTick, lastDialogueTick) >= 6) nextTile("nothing at " + tiles.get(tileIndex));
    }

    private void emotes() {
        if (emoteIndex < step.emotes.size()) {
            performNextEmote();
            return;
        }
        status = "Waiting for a response to the emotes";
        if (failSeen) {
            fail("the game said the conditions are wrong (" + step.failMessage + ")");
            return;
        }
        if (api.dialogue.isOpen()) {
            api.dialogue.handle();
            lastDialogueTick = tick;
            return;
        }
        if (succeeded()) {
            foundAt();
            next();
            return;
        }
        if (tick - Math.max(sentTick, lastDialogueTick) > 12) nextTile("no response to the emotes at " + tiles.get(tileIndex));
    }

    private void performNextEmote() {
        String name = step.emotes.get(emoteIndex);
        status = "Emote " + (emoteIndex + 1) + "/" + step.emotes.size() + ": " + name;
        if (sent) {
            if (api.player.isAnimating()) {
                animSeen = true;
                return;
            }
            if (!animSeen && tick - sentTick < 4) return;
            sent = false;
            emoteIndex++;
            return;
        }
        if (!api.tabs.isOpen(Tabs.Tab.EMOTES)) {
            api.tabs.open(Tabs.Tab.EMOTES);
            return;
        }
        if (api.widgets.interact(name, "Perform")) {
            sent = true;
            sentTick = tick;
            animSeen = false;
        } else if (tick - sentTick > 10 && tick - phaseTick > 10) {
            fail("emote button '" + name + "' not found");
        }
    }

    private void talk() {
        status = "Talking for " + step.id;
        if (succeeded()) {
            if (api.dialogue.isOpen()) {
                api.dialogue.handle();
                return;
            }
            next();
            return;
        }
        if (api.dialogue.isOpen()) {
            lastDialogueTick = tick;
            if (api.dialogue.hasOptions() && !hasAnswer()) {
                Map<String, Object> extra = new HashMap<>();
                extra.put("options", api.dialogue.getOptions());
                pauseWith("no_answer", "No answer for options " + api.dialogue.getOptions() + " in " + step.id, extra);
                return;
            }
            api.dialogue.handle(step.answers.toArray(new String[0]));
            return;
        }
        if (!sent || tick - Math.max(sentTick, lastDialogueTick) > 8) {
            if (sent && ++tries > 2) {
                fail("talked to NPC " + step.npcId + " 3 times, no piece");
                return;
            }
            Optional<NPC> npc = api.npcs.search().withId(step.npcId).nearestReachable();
            if (!npc.isPresent()) {
                if (tick - phaseTick > 10) fail("NPC " + step.npcId + " not found near " + step.tile);
                return;
            }
            if (api.npcs.interact(npc.get(), "Talk-to")) {
                sent = true;
                sentTick = tick;
            }
        }
    }

    private void vault() {
        if (!messageSeen && emoteIndex < step.emotes.size()) {
            performNextEmote();
            return;
        }
        if (api.dialogue.isOpen()) {
            api.dialogue.handle();
            lastDialogueTick = tick;
            return;
        }
        if (!messageSeen) {
            status = "Waiting for the Mysterious Old Man";
            if (tick - Math.max(sentTick, lastDialogueTick) > 12) nextTile("no response to the vault emotes at " + tiles.get(tileIndex));
            return;
        }
        if (Planner.done(step, this::owns, flags)) {
            next();
            return;
        }
        status = "Searching the vault chests";
        if (api.player.isMoving() || api.player.isAnimating() || tick - sentTick < 3) return;
        if (api.inventory.emptySlots() == 0) {
            fail("inventory full in the vault");
            return;
        }
        Optional<TileObject> chest = api.objects.searchAll().withName("Chest").withAction("Search")
                .withinDistance(15).filter(o -> !searched.contains(o.getWorldLocation())).nearestReachable();
        if (!chest.isPresent()) {
            fail("searched every chest; still missing " + missingPieces());
            return;
        }
        searched.add(chest.get().getWorldLocation());
        api.objects.interact(chest.get(), "Search");
        sentTick = tick;
    }

    private void exit() {
        if (step.exit != null && Planner.wildernessLevel(api.player.realLocation()) > 0) {
            teleport(step.exit, true); // moves on via next() once the player has left
            return;
        }
        finishStep();
    }

    /** next() past the last phase lands here. */
    private void finishStep() {
        out.say("Step " + step.id + " done");
        if (step.pieces.isEmpty()) {
            flags.add(step.id);
            out.flag(step.id);
        }
        out.progress();
        step = null;
        toPhase(Phase.PICK);
    }

    private void escape() {
        status = "Escaping the Wilderness";
        WorldPoint here = api.player.realLocation();
        if (Planner.wildernessLevel(here) > 0) {
            Tele t = step.exit != null ? step.exit : step.tele;
            if (!sent) {
                teleFrom = here;
                if (t != null && t.isWorn() && api.equipment.interact(t.slot, t.action)) {
                    sent = true;
                    sentTick = tick;
                } else if (!api.walker.isWalking()) {
                    api.walker.walkTo(Shopping.GE); // no teleport: run south
                }
            } else if (tick - sentTick > 8) {
                sent = false;
            }
            return;
        }
        if (!hopped) {
            if (api.player.isInCombat() || tick - phaseTick < 2) return;
            out.say("Out of the Wilderness; hopping");
            api.login.hopSameType();
            hopped = true;
            sentTick = tick;
            return;
        }
        if (tick - sentTick < 8) return;
        hopped = false;
        if (++escapes > MAX_ESCAPES) {
            pauseWith("failed", "Left the Wilderness " + MAX_ESCAPES + " times for " + step.id);
            return;
        }
        restartStep();
    }

    // ------------------------------------------------------------------ helpers

    private void next() {
        if (planIndex + 1 >= plan.size()) {
            finishStep();
            return;
        }
        goTo(planIndex + 1);
    }

    private void goTo(int index) {
        planIndex = index;
        toPhase(plan.get(index));
    }

    private void toPhase(Phase p) {
        phase = p;
        phaseTick = tick;
        sent = false;
        tries = 0;
        walkCalls = 0;
        emoteIndex = 0;
        failSeen = false;
        if (p != Phase.ACT && p != Phase.EXIT) messageSeen = false;
        out.progress();
    }

    private void nextTile(String why) {
        tileIndex++;
        if (tileIndex >= tiles.size()) {
            fail(why + "; tried all " + tiles.size() + " tiles within " + step.radius + " of " + step.tile);
            return;
        }
        out.say(why + "; trying " + tiles.get(tileIndex));
        goTo(plan.indexOf(Phase.WALK));
    }

    private void foundAt() {
        WorldPoint t = tiles.get(tileIndex);
        if (!t.equals(step.tile)) {
            Map<String, Object> extra = new HashMap<>();
            extra.put("step", step.id);
            extra.put("tile", t.getX() + "," + t.getY() + "," + t.getPlane());
            out.incident("tile_found", step.id + " worked at " + t + ", not the listed " + step.tile, extra);
        }
    }

    private boolean succeeded() {
        if (!step.pieces.isEmpty()) return Planner.done(step, this::owns, flags);
        return messageSeen && !api.dialogue.isOpen();
    }

    private void readDialogue() {
        if (api.dialogue.isOpen()) onMessage(api.dialogue.getText());
    }

    private boolean hasAnswer() {
        for (String a : step.answers) {
            if (api.dialogue.findOption(a) >= 0) return true;
        }
        return false;
    }

    private void fail(String why) {
        attempt++;
        out.say("Step " + step.id + " failed (attempt " + attempt + "): " + why);
        api.walker.cancel();
        if (step.variant != null) {
            out.say("Trying the variant: " + step.variant.note);
            step = step.variant;
            restartStep();
            return;
        }
        if (attempt >= MAX_ATTEMPTS) {
            pauseWith("failed", "Step " + step.id + " failed " + attempt + " times: " + why);
            return;
        }
        restartStep();
    }

    private void pauseWith(String trigger, String summary) {
        pauseWith(trigger, summary, new HashMap<>());
    }

    private void pauseWith(String trigger, String summary, Map<String, Object> extra) {
        problem = summary;
        extra.put("set", set.name());
        extra.put("guide", set.guide);
        if (step != null) {
            extra.put("step", step.id);
            extra.put("stepNote", step.note);
            extra.put("stepTile", step.tile.toString());
            extra.put("tileIndex", tileIndex);
            extra.put("attempt", attempt);
        }
        extra.put("phase", phase.name());
        out.say("Paused: " + summary);
        out.incident(trigger, summary, extra);
        pausedFrom = phase;
        phase = Phase.PAUSED;
        status = "Paused: " + summary;
    }

    private void callBank() {
        if (api.bank.isOpening() || tick - lastBankCall < 15) return;
        api.bank.openClosest();
        lastBankCall = tick;
    }

    /** The step alone (variants are only for shopping). */
    private Step stepOnly() {
        return step;
    }

    String missingPieces() {
        List<String> m = new ArrayList<>();
        for (Item p : step.pieces) if (!owns(p.id)) m.add(p.name);
        return m.toString();
    }

    /** Inventory or equipment holds anything but the step's carry and wear items; null if not. */
    private String notExact() {
        List<String> extra = new ArrayList<>();
        int expected = step.carry.size() + step.travelWear.size();
        if (api.inventory.usedSlots() != expected) extra.add(api.inventory.usedSlots() + " slots used, want " + expected);
        for (EquipmentInventorySlot slot : EquipmentInventorySlot.values()) {
            Optional<?> worn = api.equipment.get(slot);
            if (!worn.isPresent()) continue;
            boolean allowed = false;
            for (Req r : step.wear) if (api.equipment.isEquipped(r.buy.id) || equippedId(r) != -1) allowed = true;
            if (!allowed) extra.add(slot.name() + " worn");
        }
        return extra.isEmpty() ? null : extra.toString();
    }

    boolean owns(int id) {
        return api.inventory.contains(id) || api.equipment.isEquipped(id) || api.bank.cachedQuantity(id) > 0;
    }

    /** How many of r are owned anywhere, GE offers' bought items included. */
    int have(Req r) {
        int n = 0;
        for (int id : r.ids) {
            n += api.inventory.quantity(id) + api.bank.cachedQuantity(id) + (api.equipment.isEquipped(id) ? 1 : 0);
        }
        n += (int) Math.min(Integer.MAX_VALUE, api.ge.pendingQuantity(r.buy.name));
        return n;
    }

    private int carried(Req r) {
        int n = 0;
        for (int id : r.ids) n += api.inventory.quantity(id);
        return n;
    }

    private int carriedId(Req r) {
        for (int id : r.ids) if (api.inventory.contains(id)) return id;
        return -1;
    }

    private int equippedId(Req r) {
        for (int id : r.ids) if (api.equipment.isEquipped(id)) return id;
        return -1;
    }

    /** The id of r to load out with: one carried, else one the bank has, else the one to buy. */
    private int chooseId(Req r) {
        int c = carriedId(r);
        if (c != -1) return c;
        for (int id : r.ids) if (api.bank.cachedQuantity(id) > 0) return id;
        return r.buy.id;
    }
}
```

Known gap, handled in testing: `notExact()` treats every worn item as allowed when any wear item is worn; refine with the stub's `EquippedItem` accessor once the compile check shows it (Step 2).

- [ ] **Step 2: Compile check and fix against the stubs**

Run: `sh tools/compile-check.sh`
Expected: `compile OK`. If `api.equipment.get(slot)` returns `Optional<EquippedItem>`, replace the allowed check in `notExact()` with the item's id accessor:

```java
            Optional<org.pureapps.api.models.EquippedItem> worn = api.equipment.get(slot);
            if (!worn.isPresent()) continue;
            int id = worn.get().getId();
            boolean allowed = false;
            for (Req r : step.wear) if (r.accepts(id)) allowed = true;
            if (!allowed) extra.add(slot.name() + " worn (" + id + ")");
```
(Use the package and accessor names the compiler reports.)

- [ ] **Step 3: Commit**

```bash
git add Runner.java && git commit -m "Runner: one action per tick through bank, wear, teleport, walk, act, exit" && git push
```

---

### Task 8: Side panel

**Files:**
- Create: `CluePanel.java`

- [ ] **Step 1: `CluePanel.java`**

```java
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.PluginPanel;

/** Side panel: tick the sets, Start runs them in a random order. Swing thread only. */
final class CluePanel extends PluginPanel {
    interface Controller {
        void start(Set<OutfitSet> sets);

        void pauseOrResume();

        void stopRun();

        void skipStep();
    }

    /** What the client thread publishes. */
    static final class View {
        final Map<OutfitSet, String> owned;
        final String status;
        final boolean running;
        final boolean paused;

        View(Map<OutfitSet, String> owned, String status, boolean running, boolean paused) {
            this.owned = owned;
            this.status = status;
            this.running = running;
            this.paused = paused;
        }
    }

    private final Map<OutfitSet, JCheckBox> boxes = new EnumMap<>(OutfitSet.class);
    private final JTextArea status = new JTextArea(10, 20);
    private final JButton start = new JButton("Start");
    private final JButton pause = new JButton("Pause");
    private final JButton stop = new JButton("Stop");
    private final JButton skip = new JButton("Skip step");

    CluePanel(Controller controller, Set<OutfitSet> selected) {
        super(false);
        setLayout(new BorderLayout(0, 8));
        setBorder(new EmptyBorder(8, 8, 8, 8));

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Clue Hunter Outfits");
        title.setForeground(Color.WHITE);
        top.add(title);
        for (OutfitSet s : OutfitSet.values()) {
            JCheckBox b = new JCheckBox(s.title, selected.contains(s));
            boxes.put(s, b);
            top.add(b);
        }
        add(top, BorderLayout.NORTH);

        status.setEditable(false);
        status.setLineWrap(true);
        status.setWrapStyleWord(true);
        add(status, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new GridLayout(2, 2, 4, 4));
        buttons.add(start);
        buttons.add(pause);
        buttons.add(skip);
        buttons.add(stop);
        add(buttons, BorderLayout.SOUTH);

        start.addActionListener(e -> controller.start(selected()));
        pause.addActionListener(e -> controller.pauseOrResume());
        stop.addActionListener(e -> controller.stopRun());
        skip.addActionListener(e -> controller.skipStep());
        update(new View(new EnumMap<>(OutfitSet.class), "Idle", false, false));
    }

    Set<OutfitSet> selected() {
        Set<OutfitSet> out = EnumSet.noneOf(OutfitSet.class);
        for (Map.Entry<OutfitSet, JCheckBox> e : boxes.entrySet()) {
            if (e.getValue().isSelected()) out.add(e.getKey());
        }
        return out;
    }

    void update(View v) {
        for (Map.Entry<OutfitSet, JCheckBox> e : boxes.entrySet()) {
            String owned = v.owned.get(e.getKey());
            e.getValue().setText(e.getKey().title + (owned == null ? "" : "  (" + owned + ")"));
            e.getValue().setEnabled(!v.running);
        }
        status.setText(v.status);
        start.setEnabled(!v.running);
        pause.setEnabled(v.running);
        pause.setText(v.paused ? "Resume" : "Pause");
        skip.setEnabled(v.running);
        stop.setEnabled(v.running);
    }

    static BufferedImage icon() {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(222, 196, 140));
        g.fillRoundRect(2, 2, 12, 12, 3, 3);
        g.setColor(new Color(120, 70, 30));
        g.drawLine(5, 5, 11, 5);
        g.drawLine(5, 8, 11, 8);
        g.drawLine(5, 11, 9, 11);
        g.dispose();
        return img;
    }
}
```

- [ ] **Step 2: Compile check, commit**

Run: `sh tools/compile-check.sh` — Expected: `compile OK`

```bash
git add CluePanel.java && git commit -m "Side panel: set tick boxes, owned counts, controls" && git push
```

---

### Task 9: Main

**Files:**
- Modify: `Main.java` (replace the template)

- [ ] **Step 1: `Main.java`**

```java
import claudebridge.ClaudeBridge;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.GameState;
import net.runelite.api.WorldType;
import net.runelite.api.events.ChatMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import org.pureapps.api.scripts.Script;
import org.pureapps.api.scripts.ScriptManifest;

@ScriptManifest(name = "Clue Hunter Outfits", version = "0.1.0",
        description = "Buys the items and teleports for the clue event sets (Clue hunter, Ornate, Robes of Ruin, "
                + "Corrupted) and gets every piece. Needs Trusted mode and a members world.")
public class Main extends Script implements CluePanel.Controller, Runner.Reporter {
    private static final String GROUP = "clue-hunter-outfits";

    @Inject
    private ClientToolbar clientToolbar;
    @Inject
    private ConfigManager configManager;

    private ClaudeBridge bridge;
    private CluePanel panel;
    private NavigationButton navButton;
    private final Random random = new Random();
    private final Deque<OutfitSet> queue = new ArrayDeque<>();
    private final Set<String> flags = new HashSet<>();
    private boolean flagsLoaded;
    private Runner runner;
    private boolean running;
    private int tick;

    @Override
    public void onStart() {
        bridge = new ClaudeBridge(GROUP, client, msg -> log("{}", msg))
                .noProgressTicks(300)
                .dialogue(() -> {
                    if (!api.dialogue.isOpen()) return null;
                    Map<String, Object> d = new LinkedHashMap<>();
                    d.put("speaker", api.dialogue.getSpeaker());
                    d.put("text", api.dialogue.getText());
                    d.put("options", api.dialogue.getOptions());
                    return d;
                })
                .state(this::state);
        Set<OutfitSet> selected = loadSelection();
        SwingUtilities.invokeLater(() -> {
            panel = new CluePanel(this, selected);
            navButton = NavigationButton.builder()
                    .tooltip("Clue Hunter Outfits")
                    .icon(CluePanel.icon())
                    .priority(7)
                    .panel(panel)
                    .build();
            clientToolbar.addNavigation(navButton);
            clientToolbar.openPanel(navButton);
        });
        log("Started. Tick the sets in the side panel and press Start.");
    }

    @Override
    public void onLoop() {
        tick++;
        bridge.tick();
        if (!flagsLoaded && client.getGameState() == GameState.LOGGED_IN && client.getAccountHash() != -1) {
            loadFlags();
        }
        if (tick % 3 == 0) publish();
        if (!running) {
            status("Idle");
            return;
        }
        if (runner == null) {
            OutfitSet next = queue.poll();
            if (next == null) {
                log("All chosen sets done");
                running = false;
                status("Done");
                publish();
                return;
            }
            log("Next set: {}", next.title);
            runner = new Runner(api, next, flags, this, random);
        }
        runner.tick();
        status(runner.set.title + ": " + runner.status());
        if (runner.isDone()) {
            runner = null;
        }
    }

    @Override
    public void onStop() {
        if (api.walker.isWalking()) api.walker.cancel();
        bridge.close();
        NavigationButton nb = navButton;
        SwingUtilities.invokeLater(() -> {
            if (nb != null) clientToolbar.removeNavigation(nb);
        });
        log("Stopped");
    }

    @Subscribe
    public void onChatMessage(ChatMessage e) {
        if (runner != null) runner.onMessage(e.getMessage());
    }

    // ------------------------------------------------------------------ controller (Swing thread)

    @Override
    public void start(Set<OutfitSet> sets) {
        clientThread.invokeLater(() -> {
            if (running) return;
            if (!client.getWorldType().contains(WorldType.MEMBERS)) {
                log("This script needs a members world (every set uses members teleports)");
                return;
            }
            if (sets.isEmpty()) {
                log("Tick at least one set");
                return;
            }
            saveSelection(sets);
            List<OutfitSet> order = new ArrayList<>(sets);
            Collections.shuffle(order, random);
            queue.clear();
            queue.addAll(order);
            log("Order: {}", order);
            runner = null;
            running = true;
            bridge.progress();
            publish();
        });
    }

    @Override
    public void pauseOrResume() {
        clientThread.invokeLater(() -> {
            if (runner == null) return;
            if (runner.isPaused()) {
                log("Resumed");
                runner.resume();
            } else {
                log("Paused by the user");
                runner.pause();
            }
            publish();
        });
    }

    @Override
    public void stopRun() {
        clientThread.invokeLater(() -> {
            running = false;
            runner = null;
            queue.clear();
            api.walker.cancel();
            log("Run stopped");
            publish();
        });
    }

    @Override
    public void skipStep() {
        clientThread.invokeLater(() -> {
            if (runner != null) runner.skipStep();
            publish();
        });
    }

    // ------------------------------------------------------------------ reporter (client thread)

    @Override
    public void say(String line) {
        log("{}", line);
        bridge.log(line);
    }

    @Override
    public void incident(String trigger, String summary, Map<String, Object> extra) {
        bridge.incident(trigger, summary, extra);
    }

    @Override
    public void progress() {
        bridge.progress();
    }

    @Override
    public void flag(String stepId) {
        flags.add(stepId);
        saveFlags();
    }

    // ------------------------------------------------------------------ state

    private void publish() {
        Map<OutfitSet, String> owned = new EnumMap<>(OutfitSet.class);
        for (OutfitSet s : OutfitSet.values()) {
            int n = 0;
            for (Item p : s.pieces) {
                if (api.inventory.contains(p.id) || api.equipment.isEquipped(p.id) || api.bank.cachedQuantity(p.id) > 0) n++;
            }
            owned.put(s, api.bank.isCached() ? n + "/" + s.pieces.size() : "?/" + s.pieces.size());
        }
        StringBuilder sb = new StringBuilder();
        if (runner != null) {
            sb.append(runner.set.title).append('\n');
            if (runner.step() != null) sb.append("Step: ").append(runner.step().id).append('\n');
            sb.append(runner.status());
            if (runner.problem() != null) sb.append("\n\nProblem: ").append(runner.problem());
        } else {
            sb.append(running ? "Starting" : "Idle");
        }
        if (!queue.isEmpty()) sb.append("\n\nThen: ").append(queue);
        CluePanel.View v = new CluePanel.View(owned, sb.toString(), running, runner != null && runner.isPaused());
        SwingUtilities.invokeLater(() -> {
            if (panel != null) panel.update(v);
        });
    }

    private Map<String, Object> state() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("running", running);
        m.put("queue", queue.toString());
        m.put("flags", flags.toString());
        if (runner != null) {
            m.put("set", runner.set.name());
            m.put("phase", runner.phase().name());
            m.put("step", runner.step() == null ? null : runner.step().id);
            m.put("status", runner.status());
            m.put("problem", runner.problem());
        }
        return m;
    }

    private Set<OutfitSet> loadSelection() {
        Set<OutfitSet> out = EnumSet.noneOf(OutfitSet.class);
        String v = configManager.getConfiguration(GROUP, "selected");
        if (v != null) {
            for (String s : v.split(",")) {
                try {
                    out.add(OutfitSet.valueOf(s.trim()));
                } catch (IllegalArgumentException ignored) {
                    // a set renamed since it was saved
                }
            }
        }
        return out;
    }

    private void saveSelection(Set<OutfitSet> sets) {
        List<String> names = new ArrayList<>();
        for (OutfitSet s : sets) names.add(s.name());
        configManager.setConfiguration(GROUP, "selected", String.join(",", names));
    }

    private void loadFlags() {
        flagsLoaded = true;
        String v = configManager.getConfiguration(GROUP, "flags-" + client.getAccountHash());
        if (v != null && !v.isEmpty()) flags.addAll(Arrays.asList(v.split(",")));
        if (!flags.isEmpty()) log("Remembered steps: {}", flags);
    }

    private void saveFlags() {
        if (client.getAccountHash() == -1) return;
        configManager.setConfiguration(GROUP, "flags-" + client.getAccountHash(), String.join(",", flags));
    }
}
```

Note: `log(String line)` from `Runner.Reporter` overloads `Script.log(String, Object...)`. If the compiler reports the call `log("{}", msg)` as ambiguous or the override clashes, rename the reporter method to `say(String)` in both `Runner.Reporter` and every `out.say(` call in `Runner.java`.

- [ ] **Step 2: Compile check**

Run: `sh tools/compile-check.sh` — Expected: `compile OK`. Run `sh tools/self-test.sh` — Expected: `ALL PASS`.

- [ ] **Step 3: Commit**

```bash
git add Main.java && git commit -m "Main: side panel, random set order, flags, Claude Bridge" && git push
```

---

### Task 10: Incident skill

**Files:**
- Create: `.claude/skills/clue-incident/SKILL.md`

- [ ] **Step 1: Write the skill**

```markdown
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
```

- [ ] **Step 2: Commit**

```bash
git add .claude && git commit -m "clue-incident skill for the bridge watcher" && git push
```

---

### Task 11: Review and first in-game test

- [ ] **Step 1: Independent review**

Spawn a reviewer agent with: the spec, this plan, and every `.java` file. Ask for concrete bugs
with file:line (one-action-per-tick violations, client-thread blocking, phase loops, wrong API
use against the stubs in `~/.runelite/pureapi/ide`). Fix confirmed findings, re-run both checks,
commit.

- [ ] **Step 2: Start the bridge watcher**

Run `/bridge-watch` (or the watch.py Monitor) for `clue-hunter-outfits`.

- [ ] **Step 3: Hand over to the user**

Ask the user to mark the script **Trusted**, open its side panel, tick **Corrupted armour** only
and press **Start**, with coins in the bank. Fix incidents with the clue-incident skill.
Then Robes of Ruin, Ornate armour, Clue hunter outfit, one at a time.
