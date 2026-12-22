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
