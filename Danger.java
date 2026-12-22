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
