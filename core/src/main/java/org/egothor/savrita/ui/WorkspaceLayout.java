/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Resources.Outcome;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.ui.LocalDocumentStore.Selection;
import org.egothor.savrita.ui.LocalDocumentStore.Write;
import org.egothor.savrita.ui.Root.Window;

/**
 * An optional owner-thread registry for up to 15 bounded modeless windows.
 * Each declaration selects at most one tab strip and one divider. The root
 * retires this registry. The application owns the resource controller and
 * coordinates writers. Appearance and domain data are outside this schema.
 */
public final class WorkspaceLayout {
    private static final int LIMIT = 8192;
    private static final int WINDOWS = 15;

    private record Entry(String key, Rect bounds, boolean zoom, String tabs, String page,
                         String split, int preferred) {}

    private record Image(List<Entry> entries, String active) {}

    private record Factory(Supplier<Node> content, String focus, Rect bounds, String tabs, String split) {}

    private final Root root;
    private final Map<String, Factory> factories = new LinkedHashMap<>();
    private final Map<String, Window> windows = new LinkedHashMap<>();
    private final String namespace;
    private final Path path;
    private final LocalDocumentStore store;
    private final boolean replace;
    private Selection target;
    private Resources.Mutation mutation;
    private Write task;
    private boolean restored;
    private boolean creating;
    private boolean retired;

    /**
     * Authorizes one workspace file without accessing it. Use a distinct file
     * from preferences. Existing files require a successful read before replacement.
     *
     * @param root live owner
     * @param path normalized absolute local file in a trusted directory
     * @param namespace application identifier, 1–64 ASCII letters, digits,
     *        underscores or hyphens, beginning with a letter
     * @param replace whether to permit replacement of the inspected version
     * @throws IllegalArgumentException for invalid registration
     * @throws IllegalStateException for a blocked or closed root or off owner
     */
    public WorkspaceLayout(Root root, Path path, String namespace, boolean replace) {
        this(root, path, namespace, replace, LocalDocumentStore.authorized(path));
    }

    WorkspaceLayout(Root root, Path path, String namespace, boolean replace, LocalDocumentStore store) {
        root.workspaceReady();
        this.root = root;
        this.namespace = PreferenceFile.identifier(namespace);
        this.path = path;
        this.store = store;
        this.replace = replace;
        target = new Selection(path, null);
        root.own(() -> {
            retired = true;
            if (mutation != null) {
                mutation.cancel();
            }
            factories.clear();
            windows.clear();
        });
    }

    private void ready() {
        root.workspaceReady();
        if (retired || creating || root.delivery().busy()) {
            throw new IllegalStateException("Expected idle workspace");
        }
    }

    private static String optional(String id) {
        return id == null ? "-" : PreferenceFile.identifier(id);
    }

    /**
     * Declares a unique key and a fresh, side-effect-free tree factory.
     * The factory may reject creation by returning null. Selected component
     * and page IDs use the namespace grammar and are local to this window.
     *
     * @param key durable application key using the namespace grammar
     * @param content factory for an unattached tree
     * @param focus ordinary fallback ID, or null for the first eligible target
     * @param bounds initial normal rectangle within the root geometry budget
     * @param tabs tab strip ID or null to omit selection
     * @param split split pane ID or null to omit its preference
     * @throws IllegalArgumentException for invalid IDs, geometry, duplicate key or excess declarations
     * @throws IllegalStateException outside an idle live owner turn
     */
    public void register(String key, Supplier<Node> content, String focus, Rect bounds, String tabs, String split) {
        ready();
        Factory factory = new Factory(Objects.requireNonNull(content), focus, Root.validate(bounds),
                optional(tabs), optional(split));
        if (factories.size() == WINDOWS || factories.putIfAbsent(PreferenceFile.identifier(key), factory) != null) {
            throw new IllegalArgumentException("Duplicate key or workspace limit");
        }
    }

    /**
     * Opens a registered window using normal root attachment. Reuses an existing
     * eligible handle. A closed window can be opened explicitly again.
     *
     * @param key declared key
     * @return the managed live window
     * @throws IllegalArgumentException for an unknown key
     * @throws IllegalStateException for unavailable creation, ineligibility or a blocked owner
     */
    public Window open(String key) {
        ready();
        Factory factory = factories.get(key);
        if (factory == null) {
            throw new IllegalArgumentException("Unknown workspace key");
        }
        Window window = windows.get(key);
        if (window == null || !window.open()) {
            Node tree;
            creating = true;
            try {
                tree = factory.content.get();
            } finally {
                creating = false;
            }
            ready();
            if (tree == null || windows.get(key) != window) {
                throw new IllegalStateException("Creation declined or superseded");
            }
            window = root.open(tree, factory.focus, factory.bounds, false);
            windows.put(key, window);
            ready();
            window.managed(true);
        }
        if (!window.eligible()) {
            throw new IllegalStateException("Window unavailable");
        }
        return window;
    }

    private Image capture() {
        List<Entry> entries = new ArrayList<>();
        String active = "-";
        for (Window window : root.managedWindows()) {
            for (Map.Entry<String, Window> item : windows.entrySet()) {
                if (item.getValue() != window) {
                    continue;
                }
                String key = item.getKey();
                Factory factory = factories.get(key);
                Region tabs = factory.tabs.equals("-") ? null : window.component(factory.tabs);
                Region split = factory.split.equals("-") ? null : window.component(factory.split);
                if (!factory.tabs.equals("-") && (tabs == null || tabs.node.kind != Node.Kind.TABS)
                        || !factory.split.equals("-") && (split == null || split.node.kind != Node.Kind.DIVIDER)) {
                    throw new IllegalStateException("Invalid workspace component");
                }
                String page = tabs == null || tabs.active == null ? "-" : optional(tabs.active.node.id);
                entries.add(new Entry(key, window.preferredBounds(), window.zoomed(), factory.tabs, page,
                        factory.split, split == null ? -1 : split.preferredDivider()));
                if (root.active(window)) {
                    active = key;
                }
            }
        }
        return new Image(List.copyOf(entries), active);
    }

    private byte[] encode(Image image) {
        StringBuilder text = new StringBuilder("workspace 1 ").append(namespace).append(' ')
                .append(image.active).append('\n');
        for (Entry entry : image.entries) {
            Rect box = entry.bounds;
            text.append(entry.key).append(' ').append(box.x()).append(' ').append(box.y()).append(' ')
                    .append(box.width()).append(' ').append(box.height()).append(' ')
                    .append(entry.zoom ? 1 : 0).append(' ').append(entry.tabs).append(' ')
                    .append(entry.page).append(' ').append(entry.split).append(' ')
                    .append(entry.preferred).append('\n');
        }
        byte[] bytes = text.toString().getBytes(StandardCharsets.US_ASCII);
        if (bytes.length > LIMIT) {
            throw new IllegalStateException("Workspace size limit");
        }
        return bytes;
    }

    private static String token(String value) {
        return value.equals("-") ? value : PreferenceFile.identifier(value);
    }

    private Image decode(byte[] bytes) {
        String[] lines = new String(bytes, StandardCharsets.US_ASCII).split("\n", -1);
        String[] header = lines[0].split(" ", -1);
        if (header.length != 4 || !header[0].equals("workspace") || !header[1].equals("1")
                || !namespace.equals(header[2]) || lines.length < 2 || lines.length > WINDOWS + 2
                || !lines[lines.length - 1].isEmpty()) {
            throw new IllegalArgumentException("Invalid workspace header");
        }
        Set<String> keys = new HashSet<>();
        List<Entry> entries = new ArrayList<>();
        for (int i = 1; i < lines.length - 1; i++) {
            String[] fields = lines[i].split(" ", -1);
            if (fields.length != 10 || !keys.add(PreferenceFile.identifier(fields[0]))
                    || !Set.of("0", "1").contains(fields[5])) {
                throw new IllegalArgumentException("Invalid workspace entry");
            }
            Rect box = Root.validate(new Rect(Integer.parseInt(fields[1]), Integer.parseInt(fields[2]),
                    Integer.parseInt(fields[3]), Integer.parseInt(fields[4])));
            int position = Integer.parseInt(fields[9]);
            if (position < -1 || position > 65535 || fields[8].equals("-") && position != -1
                    || fields[6].equals("-") && !fields[7].equals("-")) {
                throw new IllegalArgumentException("Invalid workspace state");
            }
            entries.add(new Entry(fields[0], box, fields[5].equals("1"), token(fields[6]),
                    token(fields[7]), token(fields[8]), position));
        }
        Image image = new Image(List.copyOf(entries), header[3]);
        if (!header[3].equals("-") && !keys.contains(header[3])
                || !java.util.Arrays.equals(bytes, encode(image))) {
            throw new IllegalArgumentException("Invalid workspace encoding");
        }
        return image;
    }

    /**
     * Reads and adopts the file once before the first layout. A missing file
     * permits creation. Invalid, inaccessible or conflicting data disables
     * saving. Individual unavailable entries leave other entries eligible.
     *
     * @return immutable diagnostics in file order, empty on complete restoration
     * @throws IllegalStateException outside idle startup, after a save or a previous restore
     */
    public List<String> restore() {
        root.workspaceStartup();
        if (retired || creating || restored || mutation != null) {
            throw new IllegalStateException("Workspace already used");
        }
        restored = true;
        Image image;
        try {
            target = store.inspect(path, true);
            if (target.version() == null) {
                return List.of("missing");
            }
            if (target.version().size() > LIMIT) {
                target = null;
                return List.of("invalid");
            }
            LocalDocumentStore.Opened data = store.readStartup(target, LIMIT);
            if (data.conflict()) {
                target = null;
                return List.of("conflict");
            }
            image = decode(data.bytes());
        } catch (IllegalArgumentException failure) {
            target = null;
            return List.of("invalid");
        } catch (IOException | SecurityException | UnsupportedOperationException failure) {
            target = null;
            return List.of("inaccessible");
        }
        List<String> issues = new ArrayList<>();
        Window active = null;
        for (Entry entry : image.entries) {
            ready();
            Factory factory = factories.get(entry.key);
            if (factory == null) {
                issues.add(entry.key + ": unavailable");
                continue;
            }
            Window window;
            try {
                window = open(entry.key);
            } catch (RuntimeException failure) {
                issues.add(entry.key + ": creation failed");
                continue;
            }
            ready();
            if (!window.accepts(entry.bounds, entry.zoom)) {
                issues.add(entry.key + ": geometry refused");
                continue;
            }
            window.raise();
            ready();
            if (!root.active(window) || !window.accepts(entry.bounds, entry.zoom)) {
                issues.add(entry.key + ": changed");
                continue;
            }
            if (!window.preferredBounds().equals(entry.bounds) || window.zoomed() != entry.zoom) {
                window.place(entry.bounds);
                ready();
                if (!root.active(window) || !window.accepts(entry.bounds, entry.zoom)
                        || !window.preferredBounds().equals(entry.bounds)) {
                    issues.add(entry.key + ": changed");
                    continue;
                }
                if (entry.zoom) {
                    window.zoom();
                }
            }
            ready();
            if (!root.active(window) || !window.eligible()) {
                issues.add(entry.key + ": changed");
                continue;
            }
            if (!entry.split.equals("-")) {
                Region split = window.component(entry.split);
                if (entry.split.equals(factory.split) && split != null && split.node.kind == Node.Kind.DIVIDER) {
                    root.preferDivider(root.dividerTarget(entry.split), entry.preferred);
                } else {
                    issues.add(entry.key + ": split unavailable");
                }
            }
            if (!entry.page.equals("-") && !select(window, factory, entry)) {
                issues.add(entry.key + ": tab unavailable");
            }
            ready();
            if (!window.eligible() || !root.active(window)) {
                issues.add(entry.key + ": changed");
                continue;
            }
            if (entry.key.equals(image.active)) {
                active = window;
            }
        }
        ready();
        if (active != null && active.eligible()) {
            active.raise();
        } else if (!image.active.equals("-")) {
            issues.add("active unavailable");
        }
        return List.copyOf(issues);
    }

    private boolean select(Window window, Factory factory, Entry entry) {
        Region tabs = window.component(entry.tabs);
        if (!entry.tabs.equals(factory.tabs) || tabs == null || tabs.node.kind != Node.Kind.TABS) {
            return false;
        }
        for (int i = 0; i < tabs.children.size(); i++) {
            Region page = tabs.children.get(i);
            if (page.node.id.equals(entry.page) && page.enabled()) {
                root.select(entry.tabs, i);
                return true;
            }
        }
        return false;
    }

    /**
     * Captures a fresh immutable image and submits one guarded write. The
     * outcome applies only to this image. Advance the supplied controller
     * between turns and inspect the returned handle. Never retry UNKNOWN
     * until independent reconciliation. No implicit save or clean marker exists.
     *
     * @param resources live owner controller for this session
     * @return mutation handle including admission refusal and cancellation
     * @throws IllegalStateException for an idle-turn violation, invalid state,
     *         unavailable target, forbidden replacement or unresolved previous write
     */
    public Resources.Mutation save(Resources resources) {
        ready();
        if (mutation != null) {
            Outcome outcome = mutation.outcome();
            if (outcome == Outcome.QUEUED || outcome == Outcome.RUNNING || outcome == Outcome.UNKNOWN) {
                throw new IllegalStateException("Workspace save unresolved");
            }
            if (outcome == Outcome.SUCCEEDED) {
                target = task.committed;
                if (target == null) {
                    throw new IllegalStateException("Workspace version unavailable after reconciliation");
                }
            }
        }
        if (target == null || target.version() != null && !replace) {
            throw new IllegalStateException("Workspace target unavailable");
        }
        Write image = new Write(target, encode(capture()));
        Resources.Read<Long, Boolean> selection = resources.resource();
        try {
            selection.bind(1L, Boolean.TRUE);
            Resources.Target authorization = selection.select(namespace, "workspace");
            mutation = resources.mutate(authorization, false, (key, context) ->
                    Source.Work.direct(CompletableFuture.completedFuture(store.write(image, context))));
            task = image;
            return mutation;
        } finally {
            selection.dispose();
        }
    }
}
