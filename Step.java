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

    /**
     * What the step wears: its own wear list, plus a charged ring of wealth on every step that
     * may wear something extra (not an exact step, whose wear list is all it may wear).
     */
    List<Req> wearing() {
        List<Req> w = new ArrayList<>(wear);
        if (!exact && !w.contains(Items.wealth())) w.add(Items.wealth());
        return w;
    }

    /**
     * Food and a stamina potion, carried on every step that may carry extras (not an exact step,
     * nor the vault, which is entered with an empty inventory).
     * Not required to start a step: one eaten on the way is topped up at the next bank visit (shopping buys a load per step).
     */
    List<Req> supplies() {
        List<Req> s = new ArrayList<>();
        if (!exact && kind != Kind.VAULT) {
            s.add(Items.food());
            s.add(Items.stamina());
        }
        return s;
    }

    /** Every requirement the step loads out with: carry, wear, travelWear and the teleports' items. */
    List<Req> allReqs() {
        List<Req> all = new ArrayList<>(carry);
        for (Req r : wearing()) if (!all.contains(r)) all.add(r);
        all.addAll(travelWear);
        for (Req r : supplies()) if (!all.contains(r)) all.add(r);
        if (tele != null) all.add(tele.item);
        if (exit != null && (tele == null || !exit.item.equals(tele.item))) all.add(exit.item);
        return Collections.unmodifiableList(all);
    }

    /** The requirements worn for the trip: wear, travelWear and worn teleports. */
    List<Req> wornReqs() {
        List<Req> worn = new ArrayList<>(wearing());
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
