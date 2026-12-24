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
import net.runelite.api.Skill;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.AnimationID;
import org.pureapps.api.Api;
import org.pureapps.api.Tabs;
import org.pureapps.api.Walker;
import org.pureapps.api.models.EquippedItem;
import org.pureapps.api.models.Loadout;
import org.pureapps.api.util.Reachability;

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
    /** Ticks with the bank open before banking fails: a 28-item load takes about 60 by itself. */
    private static final int BANK_TICKS = 150;
    /** Ticks of moving during a death recovery that count as progress; past it the watchdog may report. */
    private static final int RECOVERY_TICKS = 1500;
    private static final List<Phase> NORMAL = Arrays.asList(Phase.BANK, Phase.WEAR, Phase.TELEPORT,
            Phase.UNWEAR, Phase.WALK, Phase.ACT, Phase.EXIT);
    private static final List<Phase> TELE_FIRST = Arrays.asList(Phase.TELEPORT, Phase.BANK, Phase.WEAR,
            Phase.WALK, Phase.ACT, Phase.EXIT);

    private final Api api;
    final OutfitSet set;
    private final Set<String> flags;
    private final Set<Integer> seen;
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
    private int lastEatTick = -100;
    private int lastDrinkTick = -100;
    private boolean stripped;
    private int reshops;
    private int digClicks;
    private int digRepeats;
    private int digWalks;
    private int bankOpenTick = -1;
    private int recoverTick;
    private int vaultExits;
    private int vaultExitTick = -100;
    private long teleSignature;
    private int emoteTries;
    private int emoteIndex;
    private boolean animSeen;
    private int lastDialogueTick;
    private boolean messageSeen;
    private boolean failSeen;
    private boolean recovering;
    private boolean hopped;
    private final Set<WorldPoint> searched = new HashSet<>();
    private final Map<WorldPoint, Integer> opens = new HashMap<>();
    private String status = "Starting";
    private String problem;

    Runner(Api api, OutfitSet set, Set<String> flags, Set<Integer> seen, Reporter out, Random random) {
        this.api = api;
        this.set = set;
        this.flags = flags;
        this.seen = seen;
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
            api.bank.cancelActions();
            status = "Paused";
        }
    }

    /** Resume after a pause or a failure: the current step starts again from its first phase. */
    void resume() {
        if (phase != Phase.PAUSED) return;
        problem = null;
        attempt = 0;
        vaultExits = 0;
        if (pausedFrom == Phase.SHOP) {
            shopped = false;
            startShopping();
        } else if (step == null || pausedFrom == Phase.PICK) {
            toPhase(Phase.PICK);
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
            if (!recovering) {
                out.say("Died; recovering items");
                recoverTick = tick;
            }
            recovering = true;
            if (api.player.isMoving() && tick - recoverTick < RECOVERY_TICKS) out.progress(); // a long walk to the grave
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

        if (step != null && step.wilderness && phase != Phase.ESCAPE
                && Planner.wildernessLevel(api.player.realLocation()) > 0) {
            net.runelite.api.Player threat = Danger.threat(api);
            if (threat != null) {
                out.say("Wilderness: " + threat.getName() + " (level " + threat.getCombatLevel()
                        + ") can attack; leaving");
                toPhase(Phase.ESCAPE);
            } else if (phase != Phase.EXIT && api.skills.boosted(Skill.HITPOINTS) * 3 <= api.skills.level(Skill.HITPOINTS)
                    && !api.inventory.contains(Items.LOBSTER.id)) {
                out.say("Wilderness: low Hitpoints and no food left; leaving");
                toPhase(Phase.ESCAPE);
            }
        }

        // The piece can arrive after its step gave up (a slow dig in combat): don't do the step again.
        if (step != null && pieceArrived() && (phase == Phase.BANK || phase == Phase.WEAR || phase == Phase.TELEPORT
                || phase == Phase.UNWEAR || phase == Phase.WALK)) {
            out.say("The piece of " + step.id + " is here already");
            api.walker.cancel();
            goTo(plan.indexOf(Phase.EXIT));
        }
        if ((phase == Phase.PICK || phase == Phase.SHOP || phase == Phase.BANK) && leaveVault()) return;

        // Not while banking (the bank's inventory panel) or acting (an eat's animation would pass for a dig or emote).
        if (step != null && !api.bank.isOpen()
                && (phase == Phase.TELEPORT || phase == Phase.UNWEAR || phase == Phase.WALK
                    || phase == Phase.EXIT || phase == Phase.ESCAPE)) {
            sustain();
            // Heal up before going into the Wilderness, not on arrival.
            if (phase == Phase.TELEPORT && step.wilderness && !sent && lowHitpoints()) {
                status = "Eating before the Wilderness";
                if (!api.inventory.contains(Items.LOBSTER.id)) goTo(plan.indexOf(Phase.BANK));
                return;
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

    /** Eats a lobster below half Hitpoints, and drinks a stamina potion below 30% run energy. */
    private boolean sustain() {
        boolean used = false;
        int hp = api.skills.boosted(Skill.HITPOINTS);
        int max = api.skills.level(Skill.HITPOINTS);
        if (lowHitpoints() && tick - lastEatTick > 2 && api.inventory.canEat()
                && api.inventory.contains(Items.LOBSTER.id)) {
            out.say("Hitpoints " + hp + "/" + max + "; eating a lobster");
            api.inventory.eat(Items.LOBSTER.id);
            lastEatTick = tick;
            used = true;
        }
        if (tick - lastDrinkTick > 4 && api.run.drinkStaminaIfBelow(30)) {
            out.say("Run energy low; drinking a stamina potion");
            lastDrinkTick = tick;
            used = true;
        }
        return used;
    }

    private boolean lowHitpoints() {
        return api.skills.boosted(Skill.HITPOINTS) * 2 <= api.skills.level(Skill.HITPOINTS);
    }

    private boolean pieceArrived() {
        return !step.pieces.isEmpty() && Planner.done(step, this::owns, flags);
    }

    /**
     * The vault has no way out on foot: only a teleport or the emotes again. Uses the worn ring of
     * wealth, unless the vault step can go on searching from here. True while it is leaving.
     */
    private boolean leaveVault() {
        if (!inVault(api.player.realLocation())) {
            vaultExits = 0;
            vaultExitTick = -100;
            return false;
        }
        if (phase == Phase.BANK && step.kind == Step.Kind.VAULT && carriesStep(step)) return false;
        if (tick - vaultExitTick <= 12) return true;
        if (vaultExits >= 3) {
            pauseWith("stuck", "The ring of wealth didn't leave the vault after 3 tries");
            return true;
        }
        status = "Leaving the vault";
        if (equippedId(Items.wealth()) == -1) {
            int ring = carriedId(Items.wealth());
            if (ring == -1) {
                pauseWith("stuck", "In the vault without a charged ring of wealth: teleport out, then Resume");
            } else if (tick - lastClick >= 2) {
                api.inventory.equip(ring);
                lastClick = tick;
            }
            return true;
        }
        if (api.bank.isOpen()) {
            api.bank.close();
            return true;
        }
        if (api.equipment.interact(EquipmentInventorySlot.RING, "Grand Exchange")) {
            vaultExits++;
            out.say("Leaving the vault with the ring of wealth");
            vaultExitTick = tick;
        }
        return true;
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
        shopping = new Shopping(api, out::say,
                () -> Planner.shortfall(withSpares(Planner.buyable(Planner.needs(remaining), this::have), remaining),
                        this::have));
        toPhase(Phase.SHOP);
    }

    /**
     * Supplies are loaded once per trip but eaten and drunk on the way: buy one load per
     * remaining step that carries them, so the bank can top the inventory up after each.
     */
    private static Map<Req, Integer> withSpares(Map<Req, Integer> needs, List<Step> steps) {
        Map<Req, Integer> out = new LinkedHashMap<>(needs);
        for (Req r : Arrays.asList(Items.food(), Items.stamina())) {
            int n = 0;
            for (Step s : steps) if (s.supplies().contains(r)) n++;
            if (n > 0) out.merge(r, r.qty * n, Math::max);
        }
        return out;
    }

    private void shop() {
        shopping.tick();
        if (!shopping.status().equals(status)) out.progress(); // each buy or collect is progress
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
        reshops = 0;
        tiles = new ArrayList<>();
        escapes = 0;
        restartStep();
    }

    private void restartStep() {
        boolean teleWorn = step.tele == null || !step.tele.isWorn() || equippedId(step.tele.item) != -1;
        plan = step.bankAfterTeleport && teleWorn ? TELE_FIRST : NORMAL;
        stripped = false;
        List<WorldPoint> spiral = Planner.spiral(step.tile, step.radius);
        if (!spiral.equals(tiles) || tileIndex >= spiral.size()) {
            tiles = spiral;
            tileIndex = 0;
        }
        searched.clear();
        opens.clear();
        resetDig();
        goTo(0);
    }

    private void bank() {
        status = "Banking for " + step.id;
        if (batchable(step) && carriesStep(step)) {
            out.say("Already carrying everything for " + step.id + "; no bank visit");
            next();
            return;
        }
        if (tick - lastClick >= 2 && makeItems()) return; // needs the bank closed part of the time
        if (!api.bank.isOpen()) {
            callBank();
            return;
        }
        if (bankOpenTick == -1) bankOpenTick = tick; // the walk to the bank doesn't count
        if (tick - bankOpenTick > BANK_TICKS) {
            fail("banking took over " + BANK_TICKS + " ticks");
            return;
        }
        if (tick - lastClick < 2) return;
        List<Req> worn = step.wornReqs();
        // 1. Exact and Wilderness steps start from nothing worn (exact: nothing extra; Wilderness: nothing at risk).
        if ((step.exact || step.wilderness) && !stripped) {
            if (wearsOtherThan(worn)) {
                api.bank.depositEquipment();
                lastClick = tick;
                return;
            }
            stripped = true;
        }
        // 2. Worn items first, one at a time through the inventory, so they never crowd a full loadout.
        for (Req r : worn) {
            if (equippedId(r) != -1) continue;
            int id = carriedId(r);
            if (id != -1) {
                api.bank.equip(id);
            } else {
                int bankId = bankedId(r);
                if (bankId == -1) {
                    reshop(r + " to wear");
                    return;
                }
                if (api.inventory.emptySlots() == 0) {
                    api.bank.depositInventory();
                } else {
                    api.bank.withdraw(bankId, 1);
                }
            }
            lastClick = tick;
            return;
        }
        // 3. Then exactly the carried items (and an inventory teleport).
        Map<Req, Integer> load = loadFor(step);
        Map<Integer, Integer> amounts = new LinkedHashMap<>();
        for (Map.Entry<Req, Integer> e : load.entrySet()) amounts.merge(chooseId(e.getKey()), e.getValue(), Math::max);
        if (api.bank.reconcile(amounts.isEmpty() ? Loadout.nothing() : Loadout.carrying(amounts))) {
            lastClick = tick;
            return;
        }
        if (step.kind == Step.Kind.VAULT) {
            int left = api.inventory.usedSlots();
            if (left > 0) {
                if (tick - lastClick < 6) return; // a deposit may still be on its way
                fail("the bank left " + left + " items in the inventory; the vault needs it empty");
                return;
            }
            out.say("Inventory banked; going to the vault empty");
        }
        List<Req> missing = new ArrayList<>();
        List<Req> missingOwn = new ArrayList<>();
        List<Req> ownReqs = new ArrayList<>(step.carry);
        if (step.tele != null && !step.tele.isWorn()) ownReqs.add(step.tele.item);
        if (step.wilderness) ownReqs.add(Items.food()); // never go in without it
        for (Map.Entry<Req, Integer> e : load.entrySet()) {
            if (carried(e.getKey()) >= e.getValue()) continue;
            missing.add(e.getKey());
            if (ownReqs.contains(e.getKey())) missingOwn.add(e.getKey());
        }
        if (!missingOwn.isEmpty()) {
            reshop(missingOwn.toString());
            return;
        }
        if (!missing.isEmpty()) {
            out.say("Bank lacks " + missing + " for later steps; they will bank for themselves");
        }
        next();
    }

    /**
     * Makes a step item the GE doesn't sell (Items.recipe): takes the inputs out, closes the bank,
     * uses one on the other. True while it is busy; the bank opens again afterwards.
     */
    private boolean makeItems() {
        for (Req r : step.allReqs()) {
            Item[] in = Items.recipe(r.buy);
            if (in == null || have(r) > 0) continue;
            status = "Making " + r.buy.name;
            if (api.inventory.contains(in[0].id) && api.inventory.contains(in[1].id)) {
                if (api.bank.isOpen()) {
                    api.bank.close();
                } else if (tick - sentTick > 3) {
                    out.say("Using " + in[0].name + " on " + in[1].name + " to make " + r.buy.name);
                    api.inventory.useOnItem(in[0].id, in[1].id);
                    sentTick = tick;
                }
                lastClick = tick;
                return true;
            }
            if (!api.bank.isOpen()) {
                callBank();
                return true;
            }
            if (api.bank.cachedQuantity(in[0].id) + api.inventory.quantity(in[0].id) == 0
                    || api.bank.cachedQuantity(in[1].id) + api.inventory.quantity(in[1].id) == 0) {
                reshop(in[0].name + " and " + in[1].name + " to make " + r.buy.name);
                return true;
            }
            Map<Integer, Integer> inputs = new LinkedHashMap<>();
            inputs.put(in[0].id, 1);
            inputs.put(in[1].id, 1);
            api.bank.reconcile(Loadout.carrying(inputs));
            lastClick = tick;
            return true;
        }
        return false;
    }

    /** Ordinary steps share one trip; exact and Wilderness steps load only their own items. */
    private boolean batchable(Step s) {
        return !s.exact && !s.wilderness;
    }

    /** The step's carry items and inventory teleport are carried, its worn items worn or carried, and the vault's pieces fit. */
    private boolean carriesStep(Step s) {
        if (s.kind == Step.Kind.VAULT) {
            int missing = 0;
            for (Item p : s.pieces) if (!owns(p.id)) missing++;
            // Outside: everything is banked before the emotes. Inside (a retry): the missing pieces only have to fit.
            if (inVault(api.player.realLocation()) ? api.inventory.emptySlots() < missing : api.inventory.usedSlots() > 0) return false;
        }
        for (Req r : s.carry) if (carried(r) < r.qty) return false;
        if (s.tele != null && !s.tele.isWorn() && carried(s.tele.item) < 1) return false;
        for (Req r : s.wornReqs()) if (equippedId(r) == -1 && carried(r) < 1) return false;
        return true;
    }

    /**
     * What to take from the bank into the inventory. A batchable step loads every remaining
     * batchable step of the set (their worn items carried, put on at their step), unless that
     * would not fit; otherwise just its own carry items and inventory teleport.
     */
    private Map<Req, Integer> loadFor(Step s) {
        Map<Req, Integer> own = new LinkedHashMap<>();
        for (Req r : s.carry) own.merge(r, r.qty, Math::max);
        for (Req r : s.supplies()) own.merge(r, r.qty, Math::max);
        if (s.tele != null && !s.tele.isWorn()) own.merge(s.tele.item, 1, Math::max);
        if (!batchable(s) || s.kind == Step.Kind.VAULT) return own;
        List<Step> batch = new ArrayList<>();
        for (Step o : set.steps) {
            if (batchable(o) && !skipped.contains(o.id) && !Planner.done(o, this::owns, flags)) batch.add(o);
        }
        Map<Req, Integer> all = Planner.needs(batch);
        for (Req r : s.wornReqs()) all.remove(r); // worn now
        all.keySet().removeIf(r -> equippedId(r) != -1); // already worn from an earlier step
        int slots = 0;
        for (Map.Entry<Req, Integer> e : all.entrySet()) slots += stackable(e.getKey()) ? 1 : e.getValue();
        if (slots > 28) {
            out.say("The whole set's items need " + slots + " slots; loading " + s.id + " only");
            return own;
        }
        return all;
    }

    private static boolean stackable(Req r) {
        String n = r.buy.name.toLowerCase();
        return n.endsWith(" rune") || n.endsWith(" teleport") || n.equals("coins");
    }

    /** The bank is short of something: count it as an attempt and shop again. */
    private void reshop(String what) {
        reshops++;
        if (reshops > MAX_ATTEMPTS) {
            pauseWith("shopping", "Bank still lacks " + what + " for " + step.id + " after shopping " + MAX_ATTEMPTS + " times");
            return;
        }
        out.say("Bank lacks " + what + " for " + step.id + "; shopping again");
        shopped = false;
        startShopping();
    }

    private boolean wearsOtherThan(List<Req> allowed) {
        for (EquipmentInventorySlot slot : EquipmentInventorySlot.values()) {
            Optional<EquippedItem> w = api.equipment.get(slot);
            if (!w.isPresent()) continue;
            boolean ok = false;
            for (Req r : allowed) if (r.accepts(w.get().getId())) ok = true;
            if (!ok) return true;
        }
        return false;
    }

    /** Changes when a teleport uses a charge (jewellery id changes) or a tab (count drops). */
    private long teleSignature(Tele t) {
        return t.isWorn() ? equippedId(t.item) : carried(t.item);
    }

    private int bankedId(Req r) {
        for (int id : r.ids) if (api.bank.cachedQuantity(id) > 0) return id;
        return -1;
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
            if (tick - phaseTick > 15) {
                fail("couldn't wear " + r);
                return;
            }
            if (api.bank.isOpen()) api.bank.equip(id); else api.inventory.equip(id);
            lastClick = tick;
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
            if (!isExit && t.near != null && here.getPlane() == t.near.getPlane() && here.distanceTo(t.near) <= 25) {
                out.say("Already near " + t.near + "; no need for " + t);
                next();
                return;
            }
            if (!isExit && here.getPlane() == step.tile.getPlane() && here.distanceTo(step.tile) <= 40) {
                out.say("Already " + here.distanceTo(step.tile) + " tiles from " + step.tile + "; walking instead of " + t);
                next();
                return;
            }
            teleSignature = teleSignature(t);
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
        if (tick - sentTick > 4 && !api.player.isAnimating() && teleSignature(t) != teleSignature) {
            // A charge or tab was used up but the player barely moved: it landed close to where it started.
            out.say("Teleport used (" + t + ") and landed near the start, at " + here);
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
        if (step.kind == Step.Kind.VAULT && inVault(here)) {
            out.say("Already inside the vault; searching");
            messageSeen = true;
            goTo(plan.indexOf(Phase.ACT));
            return;
        }
        if (step.kind == Step.Kind.VAULT && (api.inventory.usedSlots() > 0 || equippedId(Items.wealth()) == -1)) {
            // The way out is the ring (its last charge may have gone on the trip here), and nothing is carried in.
            out.say("Not ready for the vault (" + api.inventory.usedSlots() + " items carried, ring of wealth "
                    + (equippedId(Items.wealth()) == -1 ? "not worn" : "worn") + "); banking again");
            api.walker.cancel();
            goTo(plan.indexOf(Phase.BANK));
            return;
        }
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
        if (Reachability.isBlocked(target)) {
            nextTile(target + " is blocked");
            return;
        }
        if (!api.player.isMoving() && tick - lastClick > 2) {
            api.movement.walk(target);
            lastClick = tick;
            if (++tries > 8) nextTile("can't stand on " + target);
        }
    }

    private void act() {
        readDialogue();
        if (step.exact && !sent && emoteIndex == 0 && !succeeded()) {
            for (Req r : step.travelWear) {
                if (equippedId(r) != -1) {
                    out.say(r + " is worn at the dig; taking it off again");
                    goTo(plan.indexOf(Phase.UNWEAR));
                    return;
                }
            }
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
            if (api.player.isMoving() || sustain()) return;
            WorldPoint at = api.player.realLocation();
            if (at == null) return;
            if (!at.equals(tiles.get(tileIndex))) { // auto-retaliate moved the player
                if (++digWalks > 5) {
                    fail("kept being moved off " + tiles.get(tileIndex));
                    return;
                }
                out.say("At " + at + ", not on the dig tile; walking back");
                goTo(plan.indexOf(Phase.WALK));
                return;
            }
            messageSeen = false;
            if (api.inventory.interact(Items.SPADE.id, "Dig")) {
                sent = true;
                sentTick = tick;
                animSeen = false;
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
        // Only the dig itself: in combat a block or an eat animates too.
        if (api.player.getAnimation() == AnimationID.HUMAN_DIG) animSeen = true;
        if (!animSeen && lastDialogueTick < sentTick && tick - sentTick >= 4) {
            // The Dig click didn't land (no dig animation): dig again on the same tile.
            if (++digClicks >= 5) {
                fail("the spade's Dig didn't play after 5 clicks at " + tiles.get(tileIndex));
                return;
            }
            out.say("No dig animation at " + tiles.get(tileIndex) + "; digging again");
            sent = false;
            return;
        }
        if (tick - Math.max(sentTick, lastDialogueTick) >= 6) {
            if (tiles.size() == 1 && ++digRepeats < 3) { // a confirmed tile: an attacker can interrupt the dig
                out.say("Nothing at " + tiles.get(tileIndex) + " yet; digging again");
                sent = false;
                return;
            }
            nextTile("nothing at " + tiles.get(tileIndex));
        }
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
            if (!animSeen) {
                if (++emoteTries >= 3) {
                    fail("emote '" + name + "' didn't play after 3 clicks");
                    return;
                }
                out.say("Emote " + name + " didn't play; clicking it again");
                return;
            }
            emoteTries = 0;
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
            if (!Reachability.canReach(npc.get())) {
                // nearestReachable falls back to one behind a closed door: walk to it (the walker opens doors).
                status = "Walking to " + npc.get().getName() + " (door or gate in the way)";
                sent = false; // a timed-out Talk-to isn't a failed talk while we walk
                if (!api.walker.isWalking()) {
                    Walker.WalkState st = api.walker.getState();
                    if (walkCalls > 0 && (st == Walker.WalkState.NO_PATH || st == Walker.WalkState.STUCK)) {
                        fail("walker " + st + " to " + npc.get().getName() + " at " + npc.get().getWorldLocation());
                        return;
                    }
                    if (++walkCalls > 10) {
                        fail("walked 10 times and still can't reach " + npc.get().getName());
                        return;
                    }
                    out.say(npc.get().getName() + " can't be reached from " + api.player.realLocation()
                            + " (walker " + api.walker.getState() + "); walking to it");
                    api.walker.walkTo(npc.get().getWorldLocation());
                }
                return;
            }
            if (api.walker.isWalking()) api.walker.cancel();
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
        // Chests are "Closed chest" (Open) until opened, then searchable; crates last, if pieces are still missing.
        Optional<TileObject> target = vaultObject("*chest*", "Search");
        String action = "Search";
        if (!target.isPresent()) {
            target = vaultObject("*chest*", "Open").filter(o -> opens.getOrDefault(o.getWorldLocation(), 0) < 3);
            action = "Open";
        }
        if (!target.isPresent()) {
            target = vaultObject("Crate", "Search");
            action = "Search";
        }
        if (!target.isPresent()) {
            fail("searched every chest and crate; still missing " + missingPieces());
            return;
        }
        WorldPoint at = target.get().getWorldLocation();
        if (action.equals("Search")) searched.add(at); else opens.merge(at, 1, Integer::sum);
        out.say(action + " " + at);
        api.objects.interact(target.get(), action);
        sentTick = tick;
    }

    /** The nearest object in the vault matching the name (wildcards) with the action, not yet searched. */
    private Optional<TileObject> vaultObject(String name, String action) {
        return api.objects.searchAll().withNameWildcard(name).withAction(action).withinDistance(12)
                .filter(o -> !searched.contains(o.getWorldLocation()) && inVault(o.getWorldLocation())).nearestReachable();
    }

    /** Inside the Varrock west bank basement vault, past the gates (the room south of 3191,9825). */
    private static boolean inVault(WorldPoint p) {
        return p != null && p.getPlane() == 0 && p.getX() >= 3186 && p.getX() <= 3197 && p.getY() >= 9817 && p.getY() <= 9824;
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
                if (tries < 2 && t != null && t.isWorn() && api.equipment.interact(t.slot, t.action)) {
                    sent = true;
                    sentTick = tick;
                } else if (!api.walker.isWalking()) {
                    api.walker.walkTo(Shopping.GE); // no teleport: run south
                }
            } else if (tick - sentTick > 8) {
                sent = false;
                tries++; // after two, walk out
            }
            return;
        }
        if (!hopped) {
            if (api.walker.isWalking()) api.walker.cancel();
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
        emoteTries = 0;
        bankOpenTick = -1;
        failSeen = false;
        if (p != Phase.ACT && p != Phase.EXIT) messageSeen = false;
        out.progress();
    }

    /** The dig counters last for one tile, walks back to it included. */
    private void resetDig() {
        digClicks = 0;
        digRepeats = 0;
        digWalks = 0;
    }

    private void nextTile(String why) {
        tileIndex++;
        resetDig();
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
        if (phase != Phase.EXIT && pieceArrived()) {
            out.say("Step " + step.id + ": " + why + ", but its piece is here");
            api.walker.cancel();
            goTo(plan.indexOf(Phase.EXIT));
            return;
        }
        if (phase == Phase.EXIT && Planner.wildernessLevel(api.player.realLocation()) > 0) {
            out.say("Couldn't leave the Wilderness (" + why + "); escaping");
            toPhase(Phase.ESCAPE);
            return;
        }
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
            Optional<EquippedItem> worn = api.equipment.get(slot);
            if (!worn.isPresent()) continue;
            int id = worn.get().getId();
            boolean allowed = false;
            for (Req r : step.wear) if (r.accepts(id)) allowed = true;
            if (!allowed) extra.add(slot.name() + " worn (" + id + ")");
        }
        return extra.isEmpty() ? null : extra.toString();
    }

    /**
     * A piece seen anywhere (inventory, worn, bank) is remembered in {@code seen}: the bank cache
     * can miss a piece deposited while the bank was already open, and a step must never be redone
     * for a piece the account already has.
     */
    boolean owns(int id) {
        boolean live = api.inventory.contains(id) || api.equipment.isEquipped(id) || api.bank.cachedQuantity(id) > 0
                || (api.bank.isOpen() && api.bank.contains(id));
        if (live) seen.add(id);
        return live || seen.contains(id);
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
