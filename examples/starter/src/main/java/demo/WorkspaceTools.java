/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package demo;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.WorkspaceLayout;

/**
 * Shared direct and generated counter startup with two independent tool windows.
 */
public final class WorkspaceTools {
    private WorkspaceTools() {}

    private static Node tool(String label, boolean horizontal) {
        return Node.splitPane("pane", horizontal, Node.tabs("tabs",
                Node.leaf("daily", Controls.input(label)).tabCaption("Daily"),
                Node.leaf("weekly", Controls.input("Total")).tabCaption("Weekly")),
                Node.leaf("notes", Controls.input("Notes")));
    }

    /**
     * Restores a workspace before the first frame and installs Alt+T and Alt+K.
     *
     * @param root owner of the counter desktop
     * @param file authorized absolute workspace file
     * @return the registered layout for explicit saves
     * @throws IllegalStateException if the file is unusable or startup is blocked
     */
    public static WorkspaceLayout start(Root root, Path file) {
        WorkspaceLayout layout = new WorkspaceLayout(root, file, "counter", true);
        layout.register("sales", () -> tool("Sales", true), "daily",
                new Rect(2, 2, 38, 12), "tabs", "pane");
        layout.register("orders", () -> tool("Orders", false), "daily",
                new Rect(32, 5, 36, 14), "tabs", "pane");
        List<String> report = layout.restore();
        if (report.equals(List.of("missing"))) {
            layout.open("sales").title("Sales");
            root.select("tabs", 1);
            root.preferDivider(root.dividerTarget("pane"), 20);
            layout.open("orders").title("Orders");
            root.preferDivider(root.dividerTarget("pane"), 7);
        } else if (!report.isEmpty()) {
            throw new IllegalStateException("Workspace: " + report);
        } else {
            layout.open("sales").title("Sales");
            layout.open("orders").title("Orders");
        }
        root.mnemonic('t', new Command("tile", "Tile", () -> true, root::tile));
        root.mnemonic('k', new Command("cascade", "Cascade", () -> true, root::cascade));
        return layout;
    }

    /**
     * Runs the tools or saves the initial layout on explicit request.
     *
     * @param app fresh desktop, closed on return
     * @param file absolute caller-authorized workspace path
     * @param save true to submit the initial image and exit after confirmation
     * @throws IOException on terminal or save failure
     */
    public static void run(Application app, Path file, boolean save) throws IOException {
        try (app; Resources resources = new Resources("counter")) {
            WorkspaceLayout layout = start(app.root(), file);
            if (!save) {
                app.run(new JLineBackend(false, Palette.RGB, true).open(), resources);
                return;
            }
            Resources.Mutation write = layout.save(resources);
            long deadline = System.nanoTime() + 5_000_000_000L;
            while (write.outcome() == Resources.Outcome.QUEUED || write.outcome() == Resources.Outcome.RUNNING) {
                if (System.nanoTime() >= deadline) {
                    write.cancel();
                    throw new IOException("Workspace save unresolved");
                }
                resources.advance();
                Thread.yield();
            }
            if (write.outcome() != Resources.Outcome.SUCCEEDED) {
                throw new IOException("Workspace save: " + write.outcome());
            }
        }
    }
}
