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
