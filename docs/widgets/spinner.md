# Spinner

The glyph changes beside the operation caption.

![Spinner in a Savrita terminal](../assets/screens/parts/spinner.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;

Spinner activity = new Spinner("Loading", () -> true, "Ready");
Node view = Node.leaf("activity", activity).size(1, 1, 0);
```

The active view displays a moving glyph and a caption. The inactive view displays the ready caption. The default Unicode sequence uses ten dotted frames. ASCII mode cycles through hyphen, backslash, vertical bar and slash. A fourth constructor argument accepts 1–64 custom Unicode frames, each one non-control, non-surrogate UTF-16 unit occupying one cell. The two captions are nonblank and at most 128 units each.

## Control the clock

This view extends `AnimatedView`. In a timed session, the owner advances exposed, active animations at a default interval of 100 milliseconds. The interval accepts 1–86,400,000 milliseconds. Late updates coalesce missed frames. `pause()` freezes the phase, `resume()` starts a fresh interval and `paused()` reports the setting. The activity predicate still controls the inactive presentation. `advance()` requests one manual step while active and unpaused.

The view is noninteractive. In a test, advance the phase on the owner thread and call `driver.tick()` to present the result. For a live operation, supply an activity predicate that reads the current state without blocking.

??? info "Play the animation"
    The glyph changes beside the operation caption.

    ![Spinner and wave text advancing on the session clock](../assets/screens/activity.png)

## Configuration

| API | Startup and runtime |
| --- | --- |
| `Spinner(String, BooleanSupplier, String)` | Required captions and predicate. Defaults to BRAILLE. |
| `Spinner(String, BooleanSupplier, String, List<String>)` | Fixed custom sequence. |
| `styled(String, BooleanSupplier, String, Style)` | Fixed frame family. The active predicate remains live. |

Use the direct factory in a [leaf](index.md#build-a-view-tree). The root owns the attached view. See <a href="../../javadoc/core/org/egothor/savrita/ui/Spinner.html">Spinner</a> and [styling](styling.md).

## Presentation and observation

Use `Spinner.styled("Indexing", job::active, "Ready", Spinner.Style.QUARTERS)`. BRAILLE, CIRCLE, QUARTERS, BLOCKS and LINE select the frame family. Compare all five at the end of the modern gallery. Modern and Extended display each sequence in any theme. Basic and ASCII use printable line frames. The original Legacy presentation retains its dotted spinner and line substitutes. `observeActivity` reports changes to pause and interval settings. Observe job activity upstream.

## States, listeners and transitions

```java
try (Observation.Subscription changes = activity.observeActivity(event ->
        System.out.println(event.current().paused()))) {
    activity.pause();
}
```

This prints true once. ActivityStateChanged carries the target, cause and previous and current pause and interval settings. Equal settings are silent. Delivery runs on the owner without replay. Close the subscription to stop future events. Detach retires it. Nested events queue and observer failures leave other subscriptions active.

Built-in and custom frame families use the same scheduler. The active supplier chooses loading or ready. Observe the model for work starting or stopping. Only pause, resume and interval changes have widget events.

**Registration** `AnimatedView.observeActivity`. See the exact signatures, event fields and Java examples in [Animation scheduling](../listeners-displays.md#animation-scheduling). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Running --> Paused : pause / ActivityStateChanged
    Paused --> Running : resume / ActivityStateChanged
    Running --> Running : intervalMillis changes / ActivityStateChanged
    Paused --> Paused : intervalMillis changes / ActivityStateChanged
```

```mermaid
stateDiagram-v2
    Model --> Display : sample activity or advance frame / no view event
```
