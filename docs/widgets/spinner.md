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
