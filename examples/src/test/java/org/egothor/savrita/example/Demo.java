/*
 * SPDX-License-Identifier: BSD-3-Clause
 *
 * BSD 3-Clause License
 *
 * Copyright (c) 2026, Leo Galambos
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. Neither the name of the copyright holder nor the names of its
 *    contributors may be used to endorse or promote products derived from
 *    this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

package org.egothor.savrita.example;

import static org.egothor.savrita.example.Presentation.SKINS;
import static org.egothor.savrita.example.Presentation.STATES;
import static org.egothor.savrita.example.Presentation.display;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.egothor.savrita.data.Resources.Outcome;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Layout;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.layout.Surface;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme.Style;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Session;

/**
 * G3 presentation fixture retained for geometry and keyboard regression tests.
 * The tests drive the same screen through scripted input and inspect its rendered cells.
 */
final class Demo implements Session.View {
    private enum Command {
        LOCAL("Local"), LOAD("Read"), EMPTY("Empty"), FAILURE("Failure"),
        TIMEOUT("Timeout"), CANCEL("Cancel"), SAVE("Save"), RESOLVE("Resolve"), THEME("Theme");

        final String label;

        Command(String label) {
            this.label = label;
        }
    }

    private static final Command[] COMMANDS = Command.values();
    private final Resources data;
    private final Resources.Read<String, String> local;
    private final Resources.Read<String, String> remote;
    private final Source<String, String> source;
    private final AtomicBoolean applied = new AtomicBoolean();
    private Resources.Target confirmation;
    private Resources.Mutation action;
    private Command focus = Command.LOCAL;
    private static final String SELECTION = "A";
    private boolean details;
    private int page;
    private int skin;
    private Theme theme;
    private static final Set<String> ACTIONS = Set.of("local", "load", "empty", "failure",
            "timeout", "cancel", "save", "resolve", "theme", "details", "quit");
    private int visits;

    Demo(Resources data, Source<String, String> source) {
        this(data, source, false);
    }

    Demo(Resources data, Source<String, String> source, boolean limited) {
        this.data = data;
        switchTheme(limited ? 2 : 0);
        this.source = source;
        local = data.resource();
        remote = data.resource();
        local.bind("record", "Record A");
    }

    void switchTheme(int index) {
        install(SKINS.get(index) + STATES);
        skin = index;
    }

    void install(String css) {
        theme = new Theme(css);
    }

    private boolean available(Command command) {
        return switch (command) {
            case CANCEL -> remote.snapshot().state() == Resources.State.LOADING;
            case SAVE -> local.snapshot().state() == Resources.State.READY
                    && (action == null || action.outcome() == Outcome.SUCCEEDED
                    || action.outcome() == Outcome.FAILED);
            case RESOLVE -> action != null && action.outcome() == Outcome.UNKNOWN
                    && data.metrics().active() == 0;
            default -> true;
        };
    }

    @Override
    public void handle(Screen.Input input) {
        if (confirmation != null) {
            if (input.key() == Screen.Key.ENTER) {
                applied.set(false);
                action = data.mutate(confirmation, false, (key, context) -> {
                    applied.set(true);
                    // The fixture applied the write but deliberately lost the reply.
                    return Source.Work.direct(CompletableFuture.completedFuture(Outcome.UNKNOWN));
                });
            }
            confirmation = null;
            return;
        }
        if (details) {
            switch (input.key()) {
                case NEXT -> page = Math.min(42, page + 1);
                case PREVIOUS -> page = Math.max(0, page - 1);
                case BACKSPACE, ENTER -> details = false;
                default -> { }
            }
            return;
        }
        switch (input.key()) {
            case BACKSPACE -> {
                details = true;
                page = 0;
            }
            case NEXT -> focus = COMMANDS[(focus.ordinal() + 1) % COMMANDS.length];
            case PREVIOUS -> focus = COMMANDS[Math.floorMod(focus.ordinal() - 1, COMMANDS.length)];
            case ENTER -> {
                Command command = focus;
                if (available(command)) {
                    invoke(command);
                }
            }
            default -> { }
        }
    }

    private void invoke(Command command) {
        switch (command) {
            case LOCAL -> local.bind("record", "Record A / visit " + ++visits);
            case LOAD -> remote.load("ok", source);
            case EMPTY -> remote.load("empty", source);
            case FAILURE -> remote.load("failure", source);
            case TIMEOUT -> remote.load("timeout", source);
            case CANCEL -> remote.cancel();
            case SAVE -> confirmation = local.select(SELECTION, "save");
            case THEME -> switchTheme((skin + 1) % SKINS.size());
            case RESOLVE -> data.reconcile(action, applied.get() ? Outcome.SUCCEEDED : Outcome.FAILED);
        }
    }

    private Style style(String type, String name, Style parent, Set<String> states) {
        return theme.resolve(new Theme.Node(type, name, name, states), parent);
    }

    private Style base(String name, Style parent) {
        return style("surface", name, parent, Set.of());
    }

    record Plan(Layout.Choice choice, List<Rect> panes, Style split, List<Style> styles) {}

    Plan plan(Rect box, Palette palette) {
        Style root = style("app", "root", null, Set.of());
        Style split = style("split", "workspace", root, Set.of());
        Style main = base("main", split);
        Style side = base("side", split);
        Style info = base("info", split);
        int a = Surface.separation(palette, split, main, side);
        int b = Surface.separation(palette, split, side, info);
        int m = Surface.overhead(main);
        int s = Surface.overhead(side);
        int i = Surface.overhead(info);
        int normal = 60 + m + a + 16 + s;
        int height = Math.max(6 + m, 6 + s);
        List<Layout.Variant> choices = List.of(
                new Layout.Variant(normal + b + 32 + i, Math.max(height, 6 + i), ACTIONS),
                new Layout.Variant(normal, height, ACTIONS),
                new Layout.Variant(36 + m, 6 + m, ACTIONS));
        Layout.Choice choice = Layout.choose(box, choices);
        List<Style> styles = List.of(main, side, info);
        if (choice.index() < 0) {
            return new Plan(choice, List.of(), split, styles);
        }
        if (choice.index() == 2) {
            return new Plan(choice, List.of(box), split, styles);
        }
        List<Layout.Part> parts = List.of(new Layout.Part(60 + m, 60 + m, 2),
                new Layout.Part(16 + s, 16 + s, 0), new Layout.Part(32 + i, 32 + i, 1));
        int count = 3 - choice.index();
        List<Rect> panes = Layout.arrange(box, true, parts.subList(0, count), List.of(a, b).subList(0, count - 1));
        return new Plan(choice, panes, split, styles);
    }

    @Override
    public boolean fits(Rect box) {
        int inset = Surface.overhead(base("main", style("split", "workspace",
                style("app", "root", null, Set.of()), Set.of())));
        return box.width() >= 36 + inset && box.height() >= 6 + inset;
    }

    @Override
    public void paint(Frame frame, Rect box) {
        Plan plan = plan(box, frame.profile().palette());
        if (plan.panes().isEmpty()) {
            frame.text(box, 0, "Ctrl-Q quit", false);
            frame.text(box.below(1), 0, "Resize to 36x6", false);
            return;
        }
        Rect previous = null;
        for (int n = 0; n < plan.panes().size(); n++) {
            Rect pane = plan.panes().get(n);
            if (previous != null) {
                int start = previous.x() + previous.width();
                Surface.divider(frame, new Rect(start, box.y(), pane.x() - start, box.height()), plan.split(), true);
            }
            Style style = plan.styles().get(n);
            Rect content = Surface.paint(frame, pane, style);
            switch (n) {
                case 0 -> paintMain(frame, content, style, plan.choice().index() == 2);
                case 1 -> {
                    line(frame, content, 0, "Selection", style);
                    line(frame, content, 1, "* Record " + SELECTION, style);
                    line(frame, content, 3, "Theme", style);
                    line(frame, content, 4, List.of("Dark", "Light", "Limited").get(skin), style);
                }
                case 2 -> {
                    line(frame, content, 0, "Inspector", style);
                    line(frame, content, 1, "Key: " + SELECTION, style);
                    line(frame, content, 2, "Visits: " + visits, style);
                    line(frame, content, 3, "HTTP " + remote.snapshot().state(), style);
                }
                default -> throw new IllegalStateException();
            }
            previous = pane;
        }
    }

    private static void line(Frame frame, Rect box, int row, String text, Style style) {
        frame.text(box.below(row), 0, text, Surface.ink(style));
    }

    private void paintMain(Frame frame, Rect box, Style main, boolean compact) {
        Resources.Snapshot<String> snapshot = remote.snapshot();
        if (details) {
            line(frame, box, 0, "Details   Enter back   Ctrl-Q quit", main);
            line(frame, box, 1, "* Record " + SELECTION + "   Visits: " + visits, main);
            line(frame, box, 2, "HTTP " + snapshot.state() + " " + (snapshot.problem() == null ? "" : snapshot.problem()), main);
            line(frame, box, 3, "Tab/Shift-Tab page " + (page + 1), main);
            String value = snapshot.value() == null ? "" : snapshot.value();
            // The one-cell overlap keeps a wide glyph crossing a page edge readable.
            frame.text(box.below(4).split(25)[0], -page * 24, value, Surface.ink(main));
            return;
        }
        line(frame, box, 0, compact ? "Tab select Enter run Ctrl-Q quit"
                : "Savrita   Tab/Shift-Tab select   Enter run   Ctrl-Q quit", main);
        line(frame, box, 1, "Local " + display(local.snapshot()),
                style("row", "record", main, Set.of("selected")));
        HashSet<String> states = new HashSet<>();
        if (snapshot.state() == Resources.State.LOADING) {
            states.add("loading");
        }
        if (snapshot.state() == Resources.State.FAILED) {
            states.add("error");
        }
        if (snapshot.stale()) {
            states.add("stale");
        }
        line(frame, box, 2, "HTTP  " + display(snapshot), style("row", "http", main, states));
        Rect row = box.below(3).top(1);
        for (Command command : COMMANDS) {
            if (compact && command != focus) {
                continue;
            }
            if (!compact && command == Command.RESOLVE) {
                row = box.below(4).top(1).split(36)[1];
            }
            boolean enabled = available(command);
            HashSet<String> flags = new HashSet<>();
            if (command == focus) {
                flags.add("focus");
            }
            if (!enabled) {
                flags.add("disabled");
            }
            String label = (command == focus ? ">" : " ") + command.label + (enabled ? " " : "-");
            Rect[] split = row.split(label.length());
            line(frame, split[0], 0, label, style("command", command.label, main, flags));
            row = split[1];
        }
        String outcome = action == null ? "AVAILABLE" : action.outcome().name();
        if (action != null && action.outcome() == Outcome.UNKNOWN) {
            outcome += " - Resolve before retry";
        }
        line(frame, box, 4, "Save " + outcome, main);
        if (compact) {
            line(frame, box.below(3).split(12)[1], 0, "- disabled", main);
        }
        line(frame, box, 5, "* Record " + SELECTION + "   Backspace details", main);
        if (compact) {
            line(frame, box, 6, "Shift-Tab back", main);
            line(frame, box, 7, "Theme: " + List.of("Dark", "Light", "Limited").get(skin), main);
        }
        if (confirmation != null) {
            frame.fill(box.below(5).top(1), Surface.ink(main));
            line(frame, box, 5, "Confirm save " + SELECTION + "? Enter yes, other cancels",
                    style("modal", "confirm", main, Set.of("focus")));
        }
    }
}
