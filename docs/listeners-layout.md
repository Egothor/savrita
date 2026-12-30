# Root, layout and windows

For a bounded test, see [scoped input](automation.md#send-scoped-input) and the [Counter scenario](automation.md#reproduce-a-counter-failure).

[Event catalogue](listeners.md#event-catalogue) · [Delivery and lifetime](listeners.md#delivery-and-lifetime) · [Component matrix](listeners-matrix.md)

## Root focus, exposure and windows

Root compares qualified targets and scopes at the end of a transition. A scope switch reports old window deactivation, scope change, new window activation and changed focus in that order where applicable. Opening reports OPENED before the scope transition. An effective zoom change reports ZOOMED or RESTORED even when the rectangle is identical. Geometry listeners require different rectangles. Removal reports DEACTIVATED for the active window, CLOSED and any built-in dialog disposition before restoration. Zoom and restore are distinct from geometry. A confirmation action runs after removal. Node reconciliation reports effective enablement and visible cells after layout. Hidden ancestors affect both. A covered but eligible leaf can remain enabled. Registration samples a baseline. No prompt or diagnostic text is included. ScopeId identifies the root, serial and modal flag. Target adds the node ID and attachment generation. WindowKind also distinguishes ZOOMED and RESTORED. DialogResult is CONFIRMED, CANCELLED or DISMISSED.

- `Observation.Subscription Root.observeFocus(Consumer<Observation.FocusChange> listener)`
- `Observation.Subscription Root.observeScope(Consumer<Observation.ScopeChange> listener)`
- `Observation.Subscription Root.observeNodes(Consumer<Observation.NodeChange> listener)`
- `Observation.Subscription Root.observeWindows(Consumer<Observation.WindowChange> listener)`
- `Observation.Subscription Root.observeDialogs(Consumer<Observation.DialogOutcome> listener)`

Payload components in declaration order

- `Observation.ScopeId(Object root, long serial, boolean modal)`
- `Observation.Target(ScopeId scope, String id, long generation)`
- `Observation.FocusChange(Target previous, Target current, Cause cause)`
- `Observation.ScopeChange(ScopeId previous, ScopeId current, Cause cause)`
- `Observation.NodeState(boolean enabled, boolean visible)`
- `Observation.NodeChange(Target target, NodeState previous, NodeState current, Cause cause)`
- `Observation.WindowChange(ScopeId scope, WindowKind kind, Rect before, Rect after, Cause cause)`
- `Observation.DialogOutcome(ScopeId scope, DialogResult result, Cause cause)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveRoot {
    static void observeFocusRoot(Root source, Consumer<Observation.FocusChange> listener, Runnable operation) {
        try (var subscription = source.observeFocus(listener)) {
            operation.run();
        }
    }

    static void observeScopeRoot(Root source, Consumer<Observation.ScopeChange> listener, Runnable operation) {
        try (var subscription = source.observeScope(listener)) {
            operation.run();
        }
    }

    static void observeNodesRoot(Root source, Consumer<Observation.NodeChange> listener, Runnable operation) {
        try (var subscription = source.observeNodes(listener)) {
            operation.run();
        }
    }

    static void observeWindowsRoot(Root source, Consumer<Observation.WindowChange> listener, Runnable operation) {
        try (var subscription = source.observeWindows(listener)) {
            operation.run();
        }
    }

    static void observeDialogsRoot(Root source, Consumer<Observation.DialogOutcome> listener, Runnable operation) {
        try (var subscription = source.observeDialogs(listener)) {
            operation.run();
        }
    }
}
```

## Tabs, stacks, dividers and scroll regions

Supply a live ID of the indicated kind in the active scope. A replacement retires the old attachment. Tab availability reports local page flags. Selection follows explicit selection, focus descent or fallback during layout. Stacks only report page changes. The first page may be selected on initial allocation. Divider movement is measured after clamping, with the initiating key or drag cause. Its first allocation establishes the baseline. A scroll region reports RANGE after an actual measured change and DRAG_STARTED, DRAG_FINISHED or DRAG_CANCELLED around capture. A resize can change the range before cancelling capture.

- `Observation.Subscription Root.observeTabs(String id, Consumer<Observation.TabChange> listener)`
- `Observation.Subscription Root.observeStack(String id, Consumer<Observation.StackChange> listener)`
- `Observation.Subscription Root.observeDivider(String id, Consumer<Observation.DividerChange> listener)`
- `Observation.Subscription Root.observeScroll(String id, Consumer<Observation.ScrollChange> listener)`

Payload components in declaration order

- `Observation.TabSelection(Target strip, Target before, Target after, Cause cause)`
- `Observation.TabAvailability(Target strip, Target page, boolean wasEnabled, boolean wasShown, boolean enabled, boolean shown, Cause cause)`
- `Observation.StackChange(Target stack, Target before, Target after, Cause cause)`
- `Observation.DividerChange(Target target, ScrollBar.Axis axis, int before, int after, Cause cause)`
- `Observation.Viewport(int extent, int page, int offset, int maximum)`
- `Observation.ScrollChange(Target target, ScrollBar.Axis axis, ScrollBar.Kind kind, Viewport before, Viewport after, Cause cause)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveNavigation {
    static void observeTabsRoot(Root source, String id, Consumer<Observation.TabChange> listener, Runnable operation) {
        try (var subscription = source.observeTabs(id, listener)) {
            operation.run();
        }
    }

    static void observeStackRoot(Root source, String id, Consumer<Observation.StackChange> listener, Runnable operation) {
        try (var subscription = source.observeStack(id, listener)) {
            operation.run();
        }
    }

    static void observeDividerRoot(Root source, String id, Consumer<Observation.DividerChange> listener, Runnable operation) {
        try (var subscription = source.observeDivider(id, listener)) {
            operation.run();
        }
    }

    static void observeScrollRoot(Root source, String id, Consumer<Observation.ScrollChange> listener, Runnable operation) {
        try (var subscription = source.observeScroll(id, listener)) {
            operation.run();
        }
    }
}
```

## Window frame and geometry

Frame actions identify the gesture and screen coordinates. A frame action need not move the rectangle. Actual placement, move, resize and zoom bounds changes report the resulting zoom flag. Equal bounds are silent. Deferred geometry is delivered after allocation if the window still has those bounds. A title double click is distinct from a zoom control. Keep the same callback for removal. Repeated registration is allowed and each removal removes one occurrence.

- `Root.Window Root.Window.addFrameListener(Consumer<Root.FrameEvent> listener) and void Root.Window.removeFrameListener(Consumer<Root.FrameEvent> listener)`
- `Root.Window Root.Window.addGeometryListener(Consumer<Root.GeometryChange> listener) and void Root.Window.removeGeometryListener(Consumer<Root.GeometryChange> listener)`

Payload components in declaration order

- `Root.FrameEvent(Window window, FrameAction action, int x, int y)`
- `Root.GeometryChange(Window window, Rect before, Rect after, boolean zoomed)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveWindow {
    static void addFrameListenerWindow(Root.Window source, Consumer<Root.FrameEvent> listener, Runnable operation) {
        source.addFrameListener(listener);
        try {
            operation.run();
        } finally {
            source.removeFrameListener(listener);
        }
    }

    static void addGeometryListenerWindow(Root.Window source, Consumer<Root.GeometryChange> listener, Runnable operation) {
        source.addGeometryListener(listener);
        try {
            operation.run();
        } finally {
            source.removeGeometryListener(listener);
        }
    }
}
```
