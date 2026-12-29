# Connect live data to a view tree

The processor turns shared keys, bindings, callbacks and timers into a `Live` group attached to one tree. The group owns its registrations. A publisher may run on another thread, but the callback that changes the UI runs on the session owner.

## Display a shared value

Save as `src/main/java/demo/LiveDemo.java` in the [configured application](processor.md). Include Conflux 1.2.0 on the application classpath. The example uses a shared string, a read-only text field and a callback that copies the latest value for display.

```java
package demo;

import conflux.Key;
import conflux.shared.SharedContext;
import org.egothor.savrita.annotation.Bind;
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.annotation.Shared;
import org.egothor.savrita.annotation.Watch;
import org.egothor.savrita.annotation.Window;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.TextField;
import org.egothor.savrita.ui.View;

@Region(id = "monitor")
@Window(title = "Monitor", width = 32, height = 8, focus = "filter")
public final class LiveDemo {
    @Shared
    static final Key<String> TITLE = Key.of("title", String.class);

    @Part(order = 0)
    public final TextField filter = new TextField("Filter");

    @Part(order = 1)
    @Bind(key = "TITLE")
    public final TextField caption = new TextField("Caption");

    private String latest = "";

    @Part(order = 2)
    public final View subject = Controls.text(() -> latest);

    @Watch(key = "TITLE", targets = {"subject"})
    void changed(String value) {
        latest = value == null ? "" : value;
    }

    public static void main(String[] args) {
        Root root = new Root(Node.leaf("base", Controls.input("Base")),
                "base", 20, 4, new Theme(""));
        Resources data = new Resources("demo");
        try (SharedContext shared = SharedContext.create(error -> {
                 throw new IllegalStateException(error);
             });
             Automation session = new Automation(new Screen.Profile(80, 24, true),
                     data, root, Automation.Capture.DISABLED)) {
            LiveDemo owner = new LiveDemo();
            shared.publish(TITLE, "Initial");
            Root.Window window = LiveDemoWindow.open(root, owner, data, shared);
            session.tick();
            shared.publish(TITLE, "Ready");
            session.tick();
            if (!"Ready".equals(owner.caption.value()) || !"Ready".equals(owner.latest)) {
                throw new AssertionError("Expected the latest shared value");
            }
            window.close();
            shared.publish(TITLE, "Closed");
            session.tick();
            if (!"Ready".equals(owner.latest)) {
                throw new AssertionError("A closed window received a callback");
            }
            System.out.println(owner.latest);
        }
    }
}
```

Run `gradle run -Pdemo=demo.LiveDemo`. The output is `Ready`. The bound field receives the shared title, the callback updates the separate display and closing the window stops both registrations. The session closes the root and resource controller. The application closes the shared context after the session.

## Follow delivery and cleanup

```mermaid
flowchart LR
    Publisher["Publish or remove shared value"] --> Context["Conflux snapshot"]
    Context --> Delivery["Deliver latest value to UI owner"]
    Delivery --> Bind["Update bound control"]
    Delivery --> Watch["Run callback and invalidate targets"]
    Bind --> Frame["Present updated frame"]
    Watch --> Frame
    Close["Close owning tree"] --> Stop["Release subscriptions and timers"]
```

The generated subscription converts an absent snapshot value to `null`. Write a callback that handles absence. A subscription may deliver its current value during registration, so initialize callback state before opening the window. Several updates awaiting delivery can collapse into the latest value. Use this mechanism for snapshots whose intermediate values need not be observed.

A direct binding is one-way. A string controls read-only text and absence clears it. A Boolean controls a disabled check and absence unchecks it. An Integer controls a disabled number field and absence keeps the previous value. Keep numeric values within the control's range.

## Attach to an existing tree

For an owner without `@Window`, call `OwnerLive.attach(owner, root, resources, context)` after the target tree is active. The generated method returns a `Live` handle. Keep it if you need to release registrations earlier. Closing the tree also closes the group.

A generated window opens its tree and attaches the group automatically. Do not call `attach` a second time for that window. When a callback is attached to a non-window owner, the target identifiers must resolve in the active scope at registration.

## Add a timer

For a clock, define an accessible no-argument instance method returning `void` and mark it with `@Every(milliseconds = 1000, targets = {"clock"})`. The method updates the clock's local state. The target is a leaf ID. Omit `targets` only if the callback signals its own invalidation.

The owner coalesces overdue ticks. Do not count callbacks as elapsed time. Read a clock when accurate time matters. A timer-only owner needs `Resources` but can omit Conflux if it has no shared keys. A timer-only window opens with `OwnerWindow.open(root, owner, resources)`.

See the [workbench](../examples.md#workbench) for a shared settings snapshot and a periodic clock. The [live binding tests](../examples.md#livebindingstest) show cross-thread delivery, removal and cleanup.

Live updates delivered to controls use the `BINDING` cause. The ordinary setter remains the single change boundary. Observing a field adds no requests or polling.

## States, listeners and transitions

A generated subscription or timer updates the application on the owner thread. The model supplies the subscription and its close handle. A timer callback can change a widget through its public API. Neither the clock nor repaint generates a widget event. Observe a changed value on the actual control.

```mermaid
stateDiagram-v2
    Model --> Display : deliver current shared value / bound setter events if changed, no extra view event
```
