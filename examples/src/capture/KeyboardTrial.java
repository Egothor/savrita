/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HexFormat;
import java.util.List;

import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Renderer;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.Button;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;

/**
 * Exercises the terminal adapter and renderer in a disposable terminal.
 */
final class KeyboardTrial {
    private int helps;
    private int exports;
    private final Controls.Field editor = Controls.input("Editor");
    private final Command help = new Command("help", "Help", () -> true, () -> helps++);
    private final Command branch = new Command("export", "~Export", () -> true, () -> {});
    private final Command csv = new Command("csv", "~CSV", () -> true, () -> exports++);
    private final Controls.Menu menu = Controls.menu("~History", List.of(new Controls.Group("Main", List.of(branch))));
    private final Controls.Menu child = menu.submenu("export", List.of(new Controls.Group("Formats", List.of(csv))));

    private Root desktop() {
        Node tree = Node.rows("tree", Node.leaf("menu", menu).size(1, 1, 0),
                Node.leaf("button", new Button(help, "F1")).size(1, 1, 0),
                Node.leaf("field", editor).size(1, 1, 0),
                Node.leaf("results", Controls.text(() -> "Help " + helps + "   CSV " + exports)));
        Root root = new Root(tree, "field", 1, 1, Theme.modernDark());
        root.bind(FunctionKey.F1.input(), help);
        root.bind(FunctionKey.F2.input(), new Command("dialog", "Dialog", () -> true,
                () -> root.open(Node.leaf("modal", Controls.input("Modal")), "modal", new Rect(2, 5, 40, 8), true)
                        .title("Modal dialog")));
        return root;
    }

    /**
     * Records one event per requested gesture and waits for the capture to finish.
     *
     * @param args new event log path, completion marker path, event count and palette name
     * @throws IOException if terminal acquisition, rendering or logging fails
     * @throws InterruptedException if interrupted while waiting for the capture
     */
    public static void main(String[] args) throws IOException, InterruptedException {
        Path log = Path.of(args[0]);
        Path finish = Path.of(args[1]);
        int count = Integer.parseInt(args[2]);
        Files.createFile(log);
        KeyboardTrial trial = new KeyboardTrial();
        Palette palette = Palette.valueOf(args[3]);
        try (Screen.Timed screen = new JLineBackend(false, palette).open(); Root root = trial.desktop()) {
            Renderer renderer = new Renderer(screen);
            paint(screen, renderer, root);
            String version = System.getenv("KONSOLE_VERSION");
            Files.writeString(log, "READY " + System.getenv("TERM") + " " + palette + " " + version + "\n",
                    StandardOpenOption.APPEND);
            for (int index = 0; index < count; index++) {
                Screen.Input input = screen.read();
                String payload = HexFormat.of().formatHex(input.text().getBytes(StandardCharsets.UTF_8));
                String event = input.key() + " " + input.modifiers() + " " + payload;
                root.handle(input);
                paint(screen, renderer, root);
                event += " " + trial.state(root);
                Files.writeString(log, event + "\n", StandardOpenOption.APPEND);
            }
            for (int attempt = 0; attempt < 100 && !Files.exists(finish); attempt++) {
                Thread.sleep(100);
            }
        }
        Files.writeString(log, "CLOSED\n", StandardOpenOption.APPEND);
    }

    /**
     * Records command counts, menu levels, focus and editor contents for each gesture.
     */
    private String state(Root root) {
        String value = HexFormat.of().formatHex(editor.value().getBytes(StandardCharsets.UTF_8));
        return helps + " " + exports + " " + menu.opened() + " " + child.opened()
                + " " + root.focused() + " " + value;
    }

    private static void paint(Screen screen, Renderer renderer, Root root) throws IOException {
        Screen.Profile profile = screen.profile();
        Frame frame = renderer.nextFrame(profile);
        Rect box = new Rect(0, 0, profile.columns(), profile.rows());
        root.update(box, profile.palette());
        root.paint(frame, box);
        renderer.present(frame);
    }
}
