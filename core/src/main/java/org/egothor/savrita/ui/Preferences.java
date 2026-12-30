/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.ui;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Resources.Outcome;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.LocalDocumentStore.Selection;
import org.egothor.savrita.ui.LocalDocumentStore.Write;

/**
 * Opt-in preferences for one standard desktop. Open before running the UI.
 * The root owns the registration and retires it at shutdown. All instance
 * operations belong to the desktop owner. Only explicit saves dispatch writes.
 */
public final class Preferences {
    /**
     * Immutable public settings. The file schema is version 3.
     *
     * @param theme catalogue ID, at most 64 ASCII characters
     * @param glyph modern, basic, extended, ascii or legacy
     * @param workspace desktop shading
     * @param language en or cs for the next launch
     * @param commands complete application map, at most 128 entries with nonblank IDs of up to 128 UTF-16 units
     * @param headings up to 16 overrides with the same ID rules, zero removes a letter, omission uses
     *                 the declared letter in each language
     * @param scalar registered integer from 0 through 99
     */
    public record Snapshot(String theme, String glyph, Application.Workspace workspace, String language,
                           Map<String, FunctionKey> commands, Map<String, Character> headings, int scalar) {
        /**
         * Copies both maps and checks the portable schema. Desktop-specific
         * validation takes place at startup or application.
         *
         * @throws IllegalArgumentException for invalid values, counts or IDs
         * @throws NullPointerException for null components or entries
         */
        public Snapshot {
            PreferenceFile.identifier(theme);
            Objects.requireNonNull(workspace);
            if (!Set.of("modern", "basic", "extended", "ascii", "legacy").contains(glyph)
                    || !Set.of("en", "cs").contains(language) || scalar < 0 || scalar > 99
                    || commands.size() > 128 || headings.size() > 16) {
                throw new IllegalArgumentException("Invalid preference value");
            }
            commands = Map.copyOf(commands);
            headings = Map.copyOf(headings);
            commands.keySet().forEach(Controls::caption);
            headings.keySet().forEach(Controls::caption);
            for (char letter : headings.values()) {
                if (letter != 0 && (letter < 'a' || letter > 'z')) {
                    throw new IllegalArgumentException("Invalid heading");
                }
            }
        }
    }

    /**
     * Safe startup and save disposition. Invalid and unknown outcomes
     * require independent inspection and a fresh startup before writing.
     */
    public enum Status {
        /**
         * Missing target, using defaults.
         */
        MISSING,
        /**
         * Valid file loaded.
         */
        LOADED,
        /**
         * Invalid or inaccessible target, using defaults with writes disabled.
         */
        INVALID,
        /**
         * One save is outstanding.
         */
        SAVING,
        /**
         * Publication and readback confirmed.
         */
        SAVED,
        /**
         * Target version changed.
         */
        CONFLICT,
        /**
         * No publication confirmed due to a definitive failure or refusal.
         */
        FAILED,
        /**
         * Cancellation confirmed before publication.
         */
        CANCELLED,
        /**
         * Publication uncertain, further writes disabled.
         */
        UNKNOWN
    }

    /**
     * Owner notification after a changed application or save transition.
     *
     * @param applied current settings
     * @param generation current application generation, initially zero
     * @param status latest file disposition
     * @param dirty whether this generation lacks confirmation
     */
    public record Change(Snapshot applied, long generation, Status status, boolean dirty) {}

    private final Application app;
    private final Root root;
    private final Resources resources;
    private final PreferenceFile file;
    private final LocalDocumentStore store;
    private final boolean replace;
    private final Snapshot defaults;
    private final ActionSet english;
    private final ActionSet czech;
    private final Delivery.Signal<Change> changes;
    private final String scalar;
    private Selection target;
    private Snapshot applied;
    private Status status;
    private long generation;
    private long confirmed = -1;
    private long saving;
    private Write task;
    private Resources.Mutation mutation;
    private boolean retired;
    private PreferenceDialog dialog;
    private boolean pending;
    private Snapshot rejected;
    private java.util.function.BooleanSupplier origin;

    /**
     * Reads one authorized file synchronously before UI startup. The factory
     * must create fresh, equivalent standard desktops with stable declarations
     * and localized captions for English and Czech. It runs once per language.
     * The unused desktop closes immediately. Keep construction side-effect free.
     * Supply localized action declarations to the overload when available.
     *
     * @param path normalized absolute local target in a trusted directory
     * @param namespace application identity
     * @param scalar registered public integer ID, also used as its form label
     * @param initial declared scalar default from 0 through 99
     * @param replace explicit authorization to replace a verified existing file
     * @param factory direct or generated desktop factory using the supplied locale
     * @return owner-bound settings and the selected desktop
     * @throws IllegalArgumentException for an invalid path, registration or factory contract
     * @throws NullPointerException for null arguments
     */
    public static Preferences open(Path path, String namespace, String scalar, int initial,
                                   boolean replace, Function<Locale, Application> factory) {
        return open(path, namespace, scalar, initial, replace, factory, store(path));
    }

    /**
     * Uses the existing localized action declarations to validate both languages
     * before constructing the selected desktop. The declaration factory must
     * use the same captions, placements and defaults as the desktop factory.
     * Both factories run on the startup owner and must be side-effect free.
     *
     * @param path normalized absolute local target in a trusted directory
     * @param namespace application identity
     * @param scalar registered public integer ID
     * @param initial declared scalar default from 0 through 99
     * @param replace explicit authorization to replace the verified target
     * @param declarations localized action factory called once per supported language
     * @param factory desktop factory called for the selected language, with English fallback
     * @return owner-bound settings and the selected desktop
     * @throws IllegalArgumentException for an invalid path, registration or factory contract
     * @throws NullPointerException for null arguments
     */
    public static Preferences open(Path path, String namespace, String scalar, int initial, boolean replace,
                                   Function<Locale, ActionSet> declarations, Function<Locale, Application> factory) {
        return open(path, namespace, scalar, initial, replace, factory, store(path), Objects.requireNonNull(declarations));
    }

    private static LocalDocumentStore store(Path path) {
        return LocalDocumentStore.authorized(path);
    }

    static Preferences open(Path path, String namespace, String scalar, int initial, boolean replace,
                            Function<Locale, Application> factory, LocalDocumentStore store) {
        return open(path, namespace, scalar, initial, replace, factory, store, null);
    }

    private static Preferences open(Path path, String namespace, String scalar, int initial, boolean replace,
                                    Function<Locale, Application> factory, LocalDocumentStore store,
                                    Function<Locale, ActionSet> declarations) {
        if (initial < 0 || initial > 99) {
            throw new IllegalArgumentException("Invalid preference registration");
        }
        PreferenceFile file = new PreferenceFile(namespace, scalar);
        Selection target;
        Snapshot loaded = null;
        try {
            target = store.inspect(path, true);
            if (target.version() != null) {
                LocalDocumentStore.Opened data = store.readStartup(target, PreferenceFile.LIMIT);
                if (!data.conflict()) {
                    loaded = file.decode(data.bytes(), initial);
                }
            }
        } catch (IOException | IllegalArgumentException | SecurityException | UnsupportedOperationException failure) {
            target = null;
        }
        if (declarations != null) {
            return new Preferences(declarations.apply(Locale.ENGLISH), declarations.apply(Locale.forLanguageTag("cs")),
                    factory, namespace, scalar, initial, replace, file, store, target, loaded);
        }
        Application en = factory.apply(Locale.ENGLISH);
        Application cs = null;
        try {
            cs = factory.apply(Locale.forLanguageTag("cs"));
            Application alternate = cs;
            Preferences settings = new Preferences(en.actions(), cs.actions(),
                    locale -> locale.equals(Locale.ENGLISH) ? en : alternate,
                    namespace, scalar, initial, replace, file, store, target, loaded);
            if (settings.app == en) {
                cs.close();
            } else {
                en.close();
            }
            return settings;
        } catch (RuntimeException failure) {
            en.close();
            if (cs != null) {
                cs.close();
            }
            throw failure;
        }
    }

    private Preferences(ActionSet english, ActionSet czech, Function<Locale, Application> factory,
                        String namespace, String scalar, int initial,
                        boolean replace, PreferenceFile file, LocalDocumentStore store,
                        Selection target, Snapshot loaded) {
        this.file = file;
        this.store = store;
        this.scalar = scalar;
        this.replace = replace;
        this.target = target;
        this.english = english;
        this.czech = czech;
        if (!english.defaults().headings().keySet().equals(czech.defaults().headings().keySet())
                || !english.defaults().commands().equals(czech.defaults().commands())
                || !english.messages().locale().equals(Locale.ENGLISH)
                || !czech.messages().locale().equals(Locale.forLanguageTag("cs"))) {
            throw new IllegalArgumentException("Expected English and Czech desktops");
        }
        status = target == null ? Status.INVALID : Status.MISSING;
        Application selected = null;
        Snapshot initialValues = null;
        if (loaded != null) {
            try {
                validate(loaded);
            } catch (IllegalArgumentException failure) {
                status = Status.INVALID;
            }
            if (status != Status.INVALID) {
                selected = factory.apply(Locale.forLanguageTag(loaded.language()));
                try {
                    initialValues = startup(selected, initial);
                    selected.adopt(loaded, bindings(selected.actions(), loaded), () -> applied = loaded);
                    status = Status.LOADED;
                    confirmed = 0;
                } catch (IllegalArgumentException failure) {
                    if (!loaded.language().equals("en")) {
                        selected.close();
                        selected = null;
                        initialValues = null;
                    }
                    status = Status.INVALID;
                } catch (RuntimeException failure) {
                    selected.close();
                    throw failure;
                }
            }
        }
        app = selected == null ? factory.apply(Locale.ENGLISH) : selected;
        root = app.root();
        try {
            Snapshot startup = initialValues == null ? startup(app, initial) : initialValues;
            defaults = new Snapshot(startup.theme(), startup.glyph(), startup.workspace(), "en",
                    english.defaults().commands(), Map.of(), initial);
            validate(defaults);
            if (applied == null) {
                applied = startup;
                validate(applied);
            }
            resources = new Resources(namespace);
            changes = new Delivery.Signal<>(root.delivery(), false);
            root.preferences(this);
        } catch (RuntimeException failure) {
            app.close();
            throw failure;
        }
    }

    private static Snapshot startup(Application desktop, int initial) {
        return new Snapshot(desktop.preferenceTheme(), desktop.preferenceGlyph(), desktop.workspace(), "en",
                desktop.bindings().commands(), Map.of(), initial);
    }

    private static ActionSet.Bindings bindings(ActionSet actions, Snapshot value) {
        Map<String, Character> headings = new HashMap<>(actions.defaults().headings());
        headings.putAll(value.headings());
        return new ActionSet.Bindings(value.commands(), headings);
    }

    private void validate(Snapshot value) {
        file.encode(value);
        english.resolve(bindings(english, value)).headings();
        czech.resolve(bindings(czech, value)).headings();
    }

    private void check() {
        root.delivery().check();
        if (retired) {
            throw new IllegalStateException("Preferences retired");
        }
    }

    /**
     * Returns the selected desktop for application setup.
     *
     * @return live application
     * @throws IllegalStateException after retirement or off owner
     */
    public Application application() {
        check();
        return app;
    }

    /**
     * Returns the immutable English startup defaults with locale-relative headings.
     *
     * @return reset candidate
     * @throws IllegalStateException after retirement or off owner
     */
    public Snapshot defaults() {
        check();
        return defaults;
    }

    /**
     * Samples the current desktop, including changes made through system menus.
     *
     * @return effective settings with the requested next language
     * @throws IllegalStateException after retirement, off owner or for custom presentation
     */
    public Snapshot applied() {
        check();
        ActionSet.Bindings live = app.bindings();
        Map<String, Character> headings = applied.headings();
        if (!bindings(app.actions(), applied).headings().equals(live.headings())) {
            headings = live.headings();
        }
        return new Snapshot(app.preferenceTheme(), app.preferenceGlyph(), app.workspace(), applied.language(),
                live.commands(), headings, applied.scalar());
    }

    /**
     * Returns the latest file outcome without advancing work.
     *
     * @return startup or save disposition
     * @throws IllegalStateException after retirement or off owner
     */
    public Status status() {
        check();
        return status;
    }

    /**
     * Checks confirmation for the current generation and live presentation.
     *
     * @return true for missing, changed or uncertain settings
     * @throws IllegalStateException after retirement, off owner or for custom presentation
     */
    public boolean dirty() {
        check();
        return confirmed != generation || !applied.equals(applied());
    }

    /**
     * Registers an owner listener without replay. Equal listeners share one
     * registration. Delivery follows ordinary root observer rules.
     *
     * @param listener receives application and save transitions
     * @return removable subscription retired with the root
     * @throws IllegalStateException after retirement or off owner
     * @throws NullPointerException for a null listener
     */
    public Observation.Subscription observe(Consumer<Change> listener) {
        check();
        return changes.subscribe(listener);
    }

    private void publish() {
        root.invalidate();
        changes.emit(new Change(applied, generation, status, dirty()));
    }

    /**
     * Opens a modal form with a private draft. Apply and Save dismiss the
     * form before queuing a guarded owner turn. Cancel discards the draft.
     *
     * @return the active preferences window
     * @throws IllegalStateException for another modal, pending submission,
     * retirement, wrong thread or an unsupported desktop
     */
    public Root.Window dialog() {
        check();
        if (pending || dialog != null || root.activeScope().modal()) {
            throw new IllegalStateException("Preferences unavailable");
        }
        if (rejected != null) {
            Snapshot draft = rejected;
            Root.Window window = show(draft, root.messages().text("prefs.invalid"));
            rejected = null;
            return window;
        }
        return show(applied(), "");
    }

    private Root.Window show(Snapshot candidate, String error) {
        origin = root.preferenceOrigin();
        dialog = new PreferenceDialog(this, scalar, candidate, error);
        Root.Window window = dialog.window;
        window.onClose(() -> dialog = null);
        return window;
    }

    boolean submit(Snapshot value, boolean save) {
        long submitted = generation;
        Root.Window source = dialog.window;
        if (!resources.post(() -> {
            pending = false;
            if (retired || source.open() || dialog != null) {
                return;
            }
            if (!origin.getAsBoolean() || submitted != generation) {
                rejected = value;
                return;
            }
            try {
                adopt(value);
            } catch (IllegalArgumentException | IllegalStateException failure) {
                if (submitted != generation) {
                    throw failure;
                }
                show(value, root.messages().text("prefs.invalid"));
                return;
            }
            if (submitted != generation) {
                publish();
            }
            if (save) {
                save();
                show(value, "");
            }
        })) {
            return false;
        }
        pending = true;
        return true;
    }

    /**
     * Validates both languages and adopts one complete candidate between turns.
     * Equal settings are silent. No file operation is scheduled.
     *
     * @param value proposed settings
     * @throws IllegalArgumentException for invalid or conflicting settings
     * @throws IllegalStateException for an ineligible desktop, retirement or wrong thread
     * @throws NullPointerException for a null candidate
     */
    public void apply(Snapshot value) {
        check();
        long previous = generation;
        adopt(value);
        if (generation != previous) {
            publish();
        }
    }

    private void adopt(Snapshot value) {
        if (value.equals(applied) && value.equals(applied())) {
            return;
        }
        validate(value);
        app.adopt(value, bindings(app.actions(), value), () -> {
            applied = value;
            generation++;
        });
    }

    /**
     * Requests one guarded save of the current validated generation.
     * A pending request or a confirmed unchanged generation is silent.
     *
     * @throws IllegalStateException after retirement or off owner
     * @throws IllegalArgumentException for invalid live settings
     */
    public void save() {
        check();
        if (root.delivery().busy()) {
            throw new IllegalStateException("Save requires an idle owner");
        }
        if (mutation != null || !dirty() || status == Status.INVALID || status == Status.UNKNOWN) {
            return;
        }
        apply(applied());
        if (mutation != null) {
            return;
        }
        if (target.version() != null && !replace) {
            if (status != Status.FAILED) {
                status = Status.FAILED;
                publish();
            }
            return;
        }
        Write image = new Write(target, file.encode(applied));
        Resources.Read<Long, Boolean> selection = resources.resource();
        try {
            selection.bind(generation, Boolean.TRUE);
            Resources.Target authorization = selection.select("preferences", "save");
            mutation = resources.mutate(authorization, false, (key, context) ->
                    Source.Work.direct(CompletableFuture.completedFuture(store.write(image, context))));
        } finally {
            selection.dispose();
        }
        task = image;
        saving = generation;
        if (mutation.outcome() == Outcome.BUSY) {
            advance(resources);
            return;
        }
        status = Status.SAVING;
        publish();
        advance(resources);
    }

    /**
     * Requests cancellation of a pending save. Dispatched work can become unknown.
     *
     * @throws IllegalStateException after retirement or off owner
     */
    public void cancelSave() {
        check();
        if (mutation != null) {
            mutation.cancel();
            advance(resources);
        }
    }

    void advance(Resources controller) {
        if (controller != resources || mutation == null || retired) {
            return;
        }
        Outcome result = mutation.outcome();
        if (result == Outcome.RUNNING || result == Outcome.QUEUED) {
            return;
        }
        if (result == Outcome.SUCCEEDED) {
            target = task.committed;
            confirmed = saving;
            status = Status.SAVED;
        } else if (result == Outcome.UNKNOWN) {
            status = Status.UNKNOWN;
        } else if (result == Outcome.CANCELLED_BEFORE_DISPATCH || result == Outcome.CONFIRMED_CANCELLED) {
            status = Status.CANCELLED;
        } else {
            status = task.conflict ? Status.CONFLICT : Status.FAILED;
        }
        task = null;
        mutation = null;
        publish();
    }

    /**
     * Advances the bounded controller once for a manually driven desktop.
     * Call between turns only. Timed sessions do this automatically.
     *
     * @throws IllegalStateException after retirement, off owner or during delivery
     */
    public void update() {
        check();
        if (root.delivery().busy()) {
            throw new IllegalStateException("Expected an idle owner");
        }
        resources.advance();
        advance(resources);
    }

    /**
     * Runs the selected desktop with its resource controller and closes both
     * and the terminal at shutdown.
     *
     * @param screen timed terminal
     * @throws IOException on terminal failure
     * @throws IllegalStateException after retirement or off owner
     */
    public void run(Screen.Timed screen) throws IOException {
        check();
        app.run(screen, resources);
    }

    void retire() {
        retired = true;
        dialog = null;
        rejected = null;
        origin = null;
        task = null;
        mutation = null;
        changes.retire();
        resources.close();
    }
}
