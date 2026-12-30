# Commands, menus and status

For a bounded test, see [scoped input](automation.md#send-scoped-input) and the [Counter scenario](automation.md#reproduce-a-counter-failure).

[Event catalogue](listeners.md#event-catalogue) · [Delivery and lifetime](listeners.md#delivery-and-lifetime) · [Component matrix](listeners-matrix.md)

## Commands and action bars

Root observes actual routed calls from buttons, bars, menus, status items, defaults, shortcuts and declared actions. Invocation records COMPLETED, DENIED or FAILED in its finally block, root first and local bar second. A cancelled bar capture reports CANCELLED locally without invoking the command. Direct Command.invoke and standalone ActionSet.handle have no root observer. Bar selection is synchronous after a changed index. The first lookup establishes the initial index silently. Update can replace a newly unavailable command or clear the index. Read selected() for the initial value. A successful command can start asynchronous work.

- `Observation.Subscription Root.observeCommands(Consumer<Observation.Activation> listener)`
- `Observation.Subscription Controls.ActionBar.observeActivation(Consumer<Observation.Activation> listener)`
- `void Controls.ActionBar.addSelectionListener(Consumer<Controls.SelectionChange> listener) and void Controls.ActionBar.removeSelectionListener(Consumer<Controls.SelectionChange> listener)`

Payload components in declaration order

- `Observation.Activation(Target target, Surface surface, String commandId, Result result, Cause cause)`
- `Controls.SelectionChange(Optional<Command> previous, Optional<Command> current)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveCommands {
    static void observeCommandsRoot(Root source, Consumer<Observation.Activation> listener, Runnable operation) {
        try (var subscription = source.observeCommands(listener)) {
            operation.run();
        }
    }

    static void observeActivationActionBar(Controls.ActionBar source, Consumer<Observation.Activation> listener, Runnable operation) {
        try (var subscription = source.observeActivation(listener)) {
            operation.run();
        }
    }

    static void addSelectionListenerActionBar(Controls.ActionBar source, Consumer<Controls.SelectionChange> listener, Runnable operation) {
        source.addSelectionListener(listener);
        try {
            operation.run();
        } finally {
            source.removeSelectionListener(listener);
        }
    }
}
```

## Button gestures

The legacy callback receives PRESSED before invocation. A successful action ends with RELEASED_WITH_ACTION. A release outside, cancellation, disabled release or exception reports RELEASED_WITHOUT_ACTION with OUTSIDE, CANCELLED, DISABLED or FAILED. An initially disabled button does not start a gesture. A failure propagates after notification. Source distinguishes keyboard and pointer. The root command channel covers actual attempts.

- `void Button.addListener(Consumer<Button.Event> listener) and void Button.removeListener(Consumer<Button.Event> listener)`

Payload components in declaration order

- `Button.Event(Button button, Kind kind, Source source, Reason reason)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveButton {
    static void addListenerButton(Button source, Consumer<Button.Event> listener, Runnable operation) {
        source.addListener(listener);
        try {
            operation.run();
        } finally {
            source.removeListener(listener);
        }
    }
}
```

## Menu interaction and sampled items

OPENED identifies the initial command. HIGHLIGHTED reports navigation, including disabled items. Closing the hierarchy precedes the leaf invocation. ACTIVATED follows only a successful return. A submenu opens without invoking its parent. The originating level precedes its ancestors. Typed interaction snapshots are queued before synchronous compatibility delivery. Menu listeners filter OPENED and CLOSED. Item listeners filter HIGHLIGHTED and ACTIVATED. ItemChange compares existing availability and mark samples. The first sample is silent. Marks come from their suppliers and never trigger a new poll. A menu dismissal identifies activation, Escape, return to parent, traversal, replacement, blur or programmatic closure.

- `Observation.Subscription Controls.Menu.observeInteractions(Consumer<Observation.MenuChange> listener)`
- `Observation.Subscription Controls.Menu.observeItems(Consumer<Observation.ItemChange> listener)`
- `void Controls.Menu.addListener(Consumer<Controls.Menu.Event> listener) and void Controls.Menu.removeListener(Consumer<Controls.Menu.Event> listener)`
- `void Controls.Menu.addMenuListener(Consumer<Controls.Menu.Event> listener) and void Controls.Menu.removeMenuListener(Consumer<Controls.Menu.Event> listener)`
- `void Controls.Menu.addItemListener(Consumer<Controls.Menu.Event> listener) and void Controls.Menu.removeItemListener(Consumer<Controls.Menu.Event> listener)`

Payload components in declaration order

- `Observation.MenuChange(Target target, int level, String menuId, Controls.Menu.Kind kind, String previous, String current, Dismissal dismissal, Cause cause)`
- `Observation.ItemState(boolean enabled, Controls.Menu.CheckState check, Boolean radio)`
- `Observation.ItemChange(Target target, String menuId, String commandId, ItemState previous, ItemState current, Cause cause)`
- `Controls.Menu.Event(Menu menu, Kind kind, Command command, boolean enabled)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveMenu {
    static void observeInteractionsMenu(Controls.Menu source, Consumer<Observation.MenuChange> listener, Runnable operation) {
        try (var subscription = source.observeInteractions(listener)) {
            operation.run();
        }
    }

    static void observeItemsMenu(Controls.Menu source, Consumer<Observation.ItemChange> listener, Runnable operation) {
        try (var subscription = source.observeItems(listener)) {
            operation.run();
        }
    }

    static void addListenerMenu(Controls.Menu source, Consumer<Controls.Menu.Event> listener, Runnable operation) {
        source.addListener(listener);
        try {
            operation.run();
        } finally {
            source.removeListener(listener);
        }
    }

    static void addMenuListenerMenu(Controls.Menu source, Consumer<Controls.Menu.Event> listener, Runnable operation) {
        source.addMenuListener(listener);
        try {
            operation.run();
        } finally {
            source.removeMenuListener(listener);
        }
    }

    static void addItemListenerMenu(Controls.Menu source, Consumer<Controls.Menu.Event> listener, Runnable operation) {
        source.addItemListener(listener);
        try {
            operation.run();
        } finally {
            source.removeItemListener(listener);
        }
    }
}
```

## Status line and items

The first update reports a line with an empty previous state and ADDED items. Later updates send changed line mode or layout first, REMOVED items in old order, then ADDED or CHANGED items in current order. An unchanged item is silent. ACTIVATED follows a successful action. MENU_OPENED and MENU_CLOSED describe popup lifetime. Text and enabled state reflect the sampled model. An action must fit and be exposed. A clock refresh changes only its item. Layout and text may contain application data.

- `Observation.Subscription StatusBar.observeLine(Consumer<StatusBar.LineChange> listener)`
- `Observation.Subscription StatusBar.observeItem(Consumer<StatusBar.Event> listener)`

Each typed call returns an independent handle. To retire it with the attached bar, use `root.own(bar, () -> bar.observeLine(listener))`. The legacy synchronous pairs `addLineListener` and `removeLineListener`, or `addItemListener` and `removeItemListener`, require the same callback for removal.

Payload components in declaration order

- `StatusBar.LineState(Mode mode, Layout layout)`
- `StatusBar.LineChange(Optional<LineState> previous, LineState current)`
- `StatusBar.State(String text, boolean enabled)`
- `StatusBar.Event(String id, Kind kind, Optional<State> previous, Optional<State> current)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveStatus {
    static void line(StatusBar source, Consumer<StatusBar.LineChange> listener, Runnable operation) {
        try (Observation.Subscription registration = source.observeLine(listener)) {
            operation.run();
        }
    }

    static void item(StatusBar source, Consumer<StatusBar.Event> listener, Runnable operation) {
        try (Observation.Subscription registration = source.observeItem(listener)) {
            operation.run();
        }
    }
}
```

## Desktop preference

`Application.observeWorkspace(Consumer<Application.WorkspaceChange>)` returns `Observation.Subscription`. See [selection and fallback](workspace.md#observe-selection).
