# Live delivery

Use `Live` to connect a retained view tree to external notifications or periodic updates. A group belongs to the tree active when it is attached. Attach after creating the leaves and on the same thread that owns the root and its `Resources` controller.

## Subscribe to a changing value

The registration function receives a listener and returns an `AutoCloseable` handle. The group owns that handle. The receive callback runs on the UI thread and updates the state used by the target leaf.

```java
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import org.egothor.savrita.ui.Live;

AtomicReference<String> label = new AtomicReference<>("Waiting");
AtomicReference<Consumer<String>> subscriber = new AtomicReference<>();
Function<Consumer<String>, AutoCloseable> subscribe = listener -> {
    if (!subscriber.compareAndSet(null, listener)) {
        throw new IllegalStateException("Already subscribed");
    }
    return () -> subscriber.compareAndSet(listener, null);
};
Live live = Live.attach(root, data);
live.watch(subscribe, label::set, "status");
```

The existing leaf named `status` displays `label.get()`. This example supports one subscriber. A worker can publish a status by reading `subscriber.get()` and calling `accept` on the listener when present. Closing the group removes the listener. If a producer sends an initial value during registration, the receive callback can run before `watch` returns. Initialize the state and target leaf first.

For a producer that already exposes a subscription function, pass it directly to `watch`. The basic overload requests content repaint. Choose the overload accepting `UpdateKind` when the value affects focus or geometry.

| Update kind | Effect |
| --- | --- |
| `CONTENT` | Marks the target leaf's content for repaint. |
| `ELIGIBILITY` | Requests a fresh availability and focus traversal check. |
| `LAYOUT` | Requests layout and focus recalculation for the owning tree. |

Targets are leaf IDs in the attached scope. A subscription requires 1–256 targets. A timer may omit targets when its callback performs its own invalidation. An unknown ID or a container ID causes `IllegalArgumentException`.

## Delivery and backpressure

A notification on the owner thread can run the callback immediately when no delivery is pending. A worker notification posts an update to the controller. While that delivery is pending, the latest value replaces any earlier pending value. The callback runs before the requested invalidations.

```mermaid
sequenceDiagram
    participant Producer
    participant Live as Live registration
    participant Queue as Resources
    participant Owner as UI owner
    Producer->>Live: Publish A from a worker
    Live->>Queue: Post delivery
    Producer->>Live: Publish B while pending
    Owner->>Queue: advance()
    Queue->>Live: Run queued delivery
    Live->>Owner: Receive B
    Live->>Owner: Invalidate targets
```

The queue accepts 16 posted callbacks across the session. A full queue causes a live registration to retry after 20 milliseconds while the group and controller remain open. Direct callers of `Resources.post` must handle its false return themselves.

Scope invalidation discards queued deliveries and clears their pending values. The subscription can receive a later notification. If the producer exposes scope-specific data, arrange for it to change subscriptions or revalidate its values when authorization changes.

Use this delivery model for replaceable state such as the latest status. A sequence in which every event matters needs an application-level protocol that preserves those events independently of the UI.

## Test a burst of worker notifications

A dispatch feed reports three transitions for the same shipment. The operator needs the current state and a history of all three transitions. This test publishes an immutable snapshot after each transition. Each snapshot contains the entire history so far. The UI can skip intermediate snapshots without losing the underlying events.

![Dispatch feed showing one UI delivery, current state Dispatched and three ordered events](../assets/screens/live.webp)

Save this standalone test as `demo/LiveBurst.java`. It requires Java 25 and the Savrita core JAR. The virtual terminal uses 120 columns and 50 rows.

```java
package demo;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Live;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;

public final class LiveBurst {
    private static final List<String> EVENTS = List.of("Queued", "Packed", "Dispatched");
    private final AtomicReference<Consumer<List<String>>> listener = new AtomicReference<>();
    private int deliveries;
    private List<String> history = List.of();

    private AutoCloseable subscribe(Consumer<List<String>> next) {
        if (!listener.compareAndSet(null, next)) {
            throw new IllegalStateException("Duplicate subscription");
        }
        return () -> listener.compareAndSet(next, null);
    }

    private void publish() {
        var events = new ArrayList<String>();
        for (String event : EVENTS) {
            events.add(event);
            listener.get().accept(List.copyOf(events));
        }
    }

    private Node row(int index) {
        return Node.leaf("event" + index, Controls.text(() ->
                index < history.size() ? "   " + (index + 1) + "     " + history.get(index) : ""))
                .size(1, 1, 0);
    }

    private Root view() {
        var clear = new Command("clear", "Clear view", () -> true, () -> {
            history = List.of();
            deliveries = 0;
        });
        Node content = Node.rows("feed",
                Node.leaf("title", Controls.label("  Dispatch feed    /    Shipment S-104"))
                        .size(1, 1, 0),
                Node.leaf("current", Controls.value("Current state", () ->
                        history.isEmpty() ? "Waiting" : history.getLast())).size(1, 1, 0),
                Node.leaf("count", Controls.value("UI deliveries", () ->
                        Integer.toString(deliveries))).size(1, 1, 0),
                Node.leaf("heading", Controls.label("   Seq   Event history")).size(1, 1, 0),
                row(0), row(1), row(2),
                Node.leaf("clear", Controls.button(clear)).size(2, 2, 0));
        return new Root(content, "clear", 40, 10, new Theme("""
                :root { background-color: #10243b; color: white }
                split { separation: none }
                .title { background-color: #b8d5df; color: black; font-weight: bold }
                .current { color: #00c472; font-weight: bold }
                .heading { background-color: #25476b; color: white }
                """));
    }

    private String capture() {
        var data = new Resources("dispatch");
        Root root = view();
        var profile = new Screen.Profile(120, 50, false, Palette.RGB);
        Thread owner = Thread.currentThread();
        try (var driver = new Automation(profile, data, root, Automation.Capture.INTERNAL)) {
            Live.attach(root, data).watch(this::subscribe, events -> {
                if (Thread.currentThread() != owner) {
                    throw new AssertionError("Callback ran outside the owner thread");
                }
                deliveries++;
                history = events;
            }, "current", "count", "event0", "event1", "event2");

            CompletableFuture.runAsync(this::publish).join();
            if (deliveries != 0 || data.metrics().posts() != 1) {
                throw new AssertionError("Expected one pending delivery");
            }
            if (!driver.settle(2000) || deliveries != 1 || !history.equals(EVENTS)) {
                throw new AssertionError("Expected one delivery with all three events");
            }
            return driver.screenshot();
        }
    }

    public static void main(String[] args) {
        var test = new LiveBurst();
        String svg = test.capture();
        if (test.listener.get() != null) {
            throw new AssertionError("Subscription survived closure");
        }
        System.out.print(svg);
    }
}
```

With the core JAR in `libs/` as in [development checkout](../development-build.md), compile and run from the directory containing `demo/`.

```sh
javac --release 25 -cp 'libs/*' -d classes demo/LiveBurst.java
java -cp 'classes:libs/*' demo.LiveBurst > live.svg
```

Open `live.svg` and check that **Current state** reads **Dispatched**, **UI deliveries** reads **1**, and the history lists **Queued**, **Packed** and **Dispatched** in order. The program writes the image only after the driver closes the root and the test verifies that the subscription handle removed the listener.

The **Clear view** button supplies the initial focus target. It stays enabled even when the history is empty. Clearing the view resets the local display and delivery count. The next snapshot can repopulate the history.

The test waits for the worker before advancing the UI so all three notifications arrive during one pending delivery. This is a deterministic test barrier. In a running session the owner can process a notification between publications, so the callback count can vary. Keep the event log in the producer or a durable service. For a long history, publish a bounded window with sequence numbers and retrieve missing ranges separately.

## Schedule a periodic update

The workbench's generated binding is equivalent to the following registration.

```java
live.every(1_000, clock::tick, "clock");
```

The period is 1–86,400,000 milliseconds. The first tick is due after one interval. A root shares one timer worker across its registrations. Pending ticks coalesce, and the callback runs on the owner thread. Derive time-sensitive values from a clock rather than assuming that each callback represents exactly one elapsed interval.

## Bind shared state with annotations

The workbench uses the example module's Conflux dependency. Its shared preferences key is a typed, accessible static final field. The watch method accepts the same value type as the key.

```java
@Shared
static final conflux.Key<Settings.Saved> PREFERENCES =
        conflux.Key.of("preferences", Settings.Saved.class);

@Watch(key = "PREFERENCES", targets = {"inspector"})
void preferencesChanged(Settings.Saved next) {
    preferences = next;
}

@Every(milliseconds = 1000, targets = {"clock"})
void tickClock() {
    clock.tick();
}
```

The processor generates `WorkbenchLive.attach(this, root, data, shared)`. It uses `watchManaged` for the shared subscription and passes null to the callback when the shared snapshot contains no value. The workbench publishes default preferences before attaching. Its inspector window registers a separate watch targeting its own `subject` leaf.

For a one-way control binding, use `@Bind` with a compatible accessible instance field. The processor makes string fields read-only, disables Boolean checks and disables integer controls. An absent value clears the string, unchecks the Boolean or leaves the integer unchanged. Secret fields cannot be bound this way.

## Close subscriptions

A tree can own up to 32 live groups. Each group can hold up to 256 subscriptions and timers combined. The group rejects further registrations when closed, over budget or called from another thread.

Close a group explicitly when its subscriptions are no longer needed. Closing its tree also closes the group. Closure stops delivery, cancels timers and releases handles in reverse registration order. A cleanup failure raises `IllegalStateException`.

Use `watchManaged` only when the service handle can close on a background thread and does not retain the UI owner, tree or callback through a strong reference. Its fallback cleaner is for abandoned owners. Explicit closure provides deterministic cleanup.

## States, listeners and transitions

Subscribe at the source. Live.watch and watchManaged connect the application subscription to an owner update. The supplied view reads current state and does not report its own value change. Removal and close belong to the owning scope.

```mermaid
stateDiagram-v2
    Model --> View : owner updates model and invalidates / no view event
```
