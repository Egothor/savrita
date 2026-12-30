# Workspace layout

Use `WorkspaceLayout` to reopen application-selected tools. The independent
`Application.Workspace` setting controls desktop appearance. The layout file
has its own path and schema and leaves theme, glyphs, language and bindings alone.
Ordinary startup does no workspace I/O.

## Counter tools

The direct starter calls `WorkspaceTools.run` with its desktop. The annotated
starter uses `CounterApplication.create(new Counter(), UiOptions.DEFAULT)` and
the same tool code. The generated Counter button window stays unmanaged.
Use the installed launcher with `--workspace-save /absolute/path/layout` to
save the initial image, then launch separately with `--workspace /absolute/path/layout`.
The directory must already exist. Alt+T tiles and Alt+K cascades.
The direct client compiles with `-proc:none` alongside this shared source.

```java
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
```

## Registration and restoration

[WorkspaceLayout.open](../workspace.md) returns a handle for a registered key. Reuse the handle for the current attachment only. Use `root.observeWindows` to see actual openings, focus changes and closures. The registry itself has no semantic listener.

After raising a tool, use `root.observeTabs("tabs", listener)` for `Observation.TabChange` and `root.observeDivider("pane", listener)` for `Observation.DividerChange`. The tab strip reports selection with before and after targets or availability with the page's old and new enabled and shown flags. The divider reports target, axis and effective cell counts before and after allocation. Both include cause. A repeated selection or unchanged allocation is silent. Register on the active attachment. Close the subscriptions on the owner thread or let replacement or closure retire them. Reacquire them for a recreated tool. See [tab and divider delivery](../listeners-layout.md#tabs-stacks-dividers-and-scroll-regions).

| API | Contract |
| --- | --- |
| `new WorkspaceLayout(Root root, Path path, String namespace, boolean replace)` | All four inputs required. `replace` authorizes replacement of the inspected file version only. |
| `register(String key, Supplier<Node> content, String focus, Rect bounds, String tabs, String split)` | A fresh tree per opening. The optional IDs refer to the current tool's local tree. |
| Constructor | Live root, normalized absolute default-filesystem path up to 4096 characters, namespace and explicit replace permission. No discovery or implicit writes. |
| `register` | Up to 15 unique durable keys. Supply a fresh tree factory, local fallback focus or null, normal rectangle and optional tab strip and split IDs. Null omits that component. |
| `open` | Creates a managed bounded modeless window or returns the existing eligible handle. Keep factories free of root mutations and external effects. |
| `restore` | Once at idle startup before first layout or save. Empty diagnostics mean complete adoption. |
| `save` | Capture the registered eligible subset on the idle owner. The supplied session controller owns the guarded write. Inspect its mutation outcome and advance between turns. |

Identifiers begin with an ASCII letter and contain up to 64 ASCII letters,
digits, hyphens or underscores. Titles and local IDs may repeat between scopes.
Use distinct keys for distinct tools. A factory can decline by returning null.

Unknown keys, invalid bounds or duplicate registrations raise `IllegalArgumentException`. An unavailable factory, blocked scope, retired registry or non-idle owner turn raises `IllegalStateException`. Reopen a closed tool by its key. A modal prevents opening or arrangement. A disabled page falls back to ordinary selection. Keyboard and pointer operations follow [window controls](window.md#control-movement-resizing-and-zoom).

![Restored Sales and Orders windows with their selected pages, RGB 80 × 24](../assets/presentation/gb4-restored.svg)

<a href="../../javadoc/core/org/egothor/savrita/ui/WorkspaceLayout.html#open(java.lang.String)">WorkspaceLayout.open</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/WorkspaceLayout.html#register(java.lang.String,java.util.function.Supplier,java.lang.String,org.egothor.savrita.layout.Rect,java.lang.String,java.lang.String)">WorkspaceLayout.register</a>
The root retires the registry and cancels outstanding work. The caller owns
the controller. No layout listener is required. Use the existing
[window](window.md), [tab](tabs.md) and [divider](split-pane.md) channels.

```text
startup → missing → ordinary creation
        → valid → match or create → place → select → activate
        → invalid or inaccessible → report and block writes
owner capture → guarded write → confirmed / failed / cancelled / unknown
```

Restore processes saved windows back to front. Unknown keys and failed factories
are reported and skipped. A geometry request outside current limits is refused.
Unavailable components retain their existing defaults. If the active key is
unavailable, ordinary activation and focus fallback apply. Unlisted windows
remain attached. Modal, popup and gesture barriers block adoption. There is
no draft, document, resource, path or executable content in the image.

## Version 1

The file is canonical ASCII with LF endings and a maximum of 8192 bytes.
The first line names the schema, version, application namespace and active key.
Each remaining line contains key, x, y, width, height, zoom bit, strip, page,
split and preferred cells. A hyphen represents an absent ID. Normal dimensions
are positive, exclusive edges at most 65536 and area at most 65536 cells.
Duplicate keys, malformed data, incompatible versions and namespace mismatches
reject the whole image. There is no older layout schema to migrate.

```text
workspace 1 counter orders
sales 2 2 38 12 0 tabs weekly pane 20
orders 32 5 36 14 0 tabs daily pane 7
```

Use a dedicated file in a trusted directory. Missing files permit creation.
Replacement requires explicit authorization and the inspected target version.
The shared document store checks links and file identity, stages privately on
the same filesystem, uses no-clobber creation or atomic replacement and cleans
owned staging. Coordinate independent writers. There is no atomic compare and
swap or crash durability guarantee. A refused, failed or unknown write cannot
confirm a later edit. Reconcile unknown outcomes independently after worker
retirement before retrying. Never overwrite an unreadable or corrupt file.
