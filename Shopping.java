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
    private final Map<Integer, Integer> lastBuy = new HashMap<>();
    private final Map<Integer, Integer> buyTries = new HashMap<>();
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
        return problem == null && bankChecked && activeOffers() == 0 && !api.ge.hasCompletedOffers()
                && shortfall.get().isEmpty();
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
            if (bumps.getOrDefault(id, 0) >= MAX_BUMPS) {
                problem = "Offer for item " + id + " won't fill even at a much higher price";
                return;
            }
            if (openGe() && api.ge.abort(stale)) {
                int b = bumps.merge(id, 1, Integer::sum);
                log.accept("Offer for item " + id + " unfilled for a minute, aborted to re-buy higher (raise " + b + ")");
                offerSince.remove(stale);
            }
            return;
        }

        for (Map.Entry<Req, Integer> e : todo.entrySet()) {
            Req r = e.getKey();
            if (hasOffer(r.buy.id)) {
                buyTries.remove(r.buy.id);
                continue;
            }
            if (tick - lastBuy.getOrDefault(r.buy.id, -100) < 8) continue; // the offer may not show yet
            if (api.ge.freeSlots() == 0) break;
            if (!openGe()) return;
            if (buyTries.merge(r.buy.id, 1, Integer::sum) > 3) {
                problem = "No GE offer for " + r.buy.name + " appeared after 3 tries (not tradeable, or wrong name?)";
                return;
            }
            lastBuy.put(r.buy.id, tick);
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
