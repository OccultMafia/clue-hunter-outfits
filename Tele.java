import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.coords.WorldPoint;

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
    /** Skip this teleport when the player is already within 25 tiles of here (e.g. the GE for a ring of wealth). */
    WorldPoint near;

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

    Tele near(WorldPoint p) {
        near = p;
        return this;
    }

    boolean isWorn() {
        return slot != null;
    }

    @Override
    public String toString() {
        return item.buy.name + " -> " + action;
    }
}
