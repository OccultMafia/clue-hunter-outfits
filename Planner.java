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

    /**
     * {@code needs} with every made item (see {@link Items#recipe}) replaced by its inputs, for
     * as many as aren't owned yet: what the GE must sell.
     */
    static Map<Req, Integer> buyable(Map<Req, Integer> needs, ToIntFunction<Req> have) {
        Map<Req, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<Req, Integer> e : needs.entrySet()) {
            Item[] inputs = Items.recipe(e.getKey().buy);
            if (inputs == null) {
                out.merge(e.getKey(), e.getValue(), Integer::sum);
                continue;
            }
            int toMake = Math.max(0, e.getValue() - have.applyAsInt(e.getKey()));
            for (Item in : inputs) {
                if (toMake > 0) out.merge(Items.used(in), toMake, Integer::sum);
            }
        }
        return out;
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
