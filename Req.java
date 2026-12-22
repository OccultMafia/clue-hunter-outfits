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
