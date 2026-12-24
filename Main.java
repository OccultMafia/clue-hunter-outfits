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
import net.runelite.api.ChatMessageType;
import net.runelite.api.GameState;
import net.runelite.api.WorldType;
import net.runelite.api.events.ChatMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import org.pureapps.api.scripts.Script;
import org.pureapps.api.scripts.ScriptManifest;

@ScriptManifest(name = "Clue Hunter Outfits", version = "0.1.23",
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
    private final Set<Integer> seen = new HashSet<>();
    private int seenSaved;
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
        if (flagsLoaded && seen.size() != seenSaved) saveSeen();
        noticeDoneSteps();
        if (!running || (runner != null && runner.isPaused())) {
            bridge.progress(); // idle or paused on purpose: not stuck
        }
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
            runner = new Runner(api, next, flags, seen, this, random);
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
        ChatMessageType t = e.getType();
        boolean game = t == ChatMessageType.GAMEMESSAGE || t == ChatMessageType.SPAM || t == ChatMessageType.MESBOX
                || t == ChatMessageType.ENGINE || t == ChatMessageType.DIALOG;
        if (runner != null && game) runner.onMessage(e.getMessage());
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
            api.bank.cancelActions();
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

    /**
     * A step without a piece (the Robes of Ruin dig) is remembered whenever its success text shows
     * in a dialogue, even while idle, so a step done by hand isn't done again.
     */
    private void noticeDoneSteps() {
        if (!flagsLoaded || !api.dialogue.isOpen()) return;
        String text = api.dialogue.getText();
        if (text == null) return;
        for (OutfitSet set : OutfitSet.values()) {
            for (Step s : set.steps) {
                if (s.pieces.isEmpty() && s.successMessage != null && text.contains(s.successMessage) && flags.add(s.id)) {
                    log("Saw '{}': step {} counts as done", s.successMessage, s.id);
                    saveFlags();
                }
            }
        }
    }

    // ------------------------------------------------------------------ state

    private void publish() {
        Map<OutfitSet, String> owned = new EnumMap<>(OutfitSet.class);
        for (OutfitSet s : OutfitSet.values()) {
            int n = 0;
            for (Item p : s.pieces) {
                if (api.inventory.contains(p.id) || api.equipment.isEquipped(p.id) || api.bank.cachedQuantity(p.id) > 0
                        || (api.bank.isOpen() && api.bank.contains(p.id))) {
                    seen.add(p.id);
                }
                if (seen.contains(p.id)) n++;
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
        String p = configManager.getConfiguration(GROUP, "pieces-" + client.getAccountHash());
        if (p != null && !p.isEmpty()) {
            for (String id : p.split(",")) {
                try {
                    seen.add(Integer.parseInt(id.trim()));
                } catch (NumberFormatException ignored) {
                    // a damaged entry
                }
            }
        }
        seenSaved = seen.size();
    }

    private void saveSeen() {
        if (client.getAccountHash() == -1) return;
        List<String> ids = new ArrayList<>();
        for (int id : seen) ids.add(Integer.toString(id));
        configManager.setConfiguration(GROUP, "pieces-" + client.getAccountHash(), String.join(",", ids));
        seenSaved = seen.size();
    }

    private void saveFlags() {
        if (client.getAccountHash() == -1) return;
        configManager.setConfiguration(GROUP, "flags-" + client.getAccountHash(), String.join(",", flags));
    }
}
