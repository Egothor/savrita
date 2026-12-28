# Wave text

A highlight moves across a fixed caption.

![Wave text in a Savrita terminal](../assets/screens/parts/wave.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;

WaveText activity = new WaveText("Savrita", () -> true);
activity.intervalMillis(160);
Node view = Node.leaf("activity", activity).size(1, 1, 0);
```

The highlight moves by grapheme across a nonblank single-line caption of at most 128 UTF-16 units. Inactive text is plain. Color profiles use `wavePeak`, `waveSlope` for nearby glyphs and `wave` for the remainder. Monochrome reverses the peak cell.

## Control the clock

This view extends `AnimatedView`. In a timed session, the owner advances exposed, active animations at a default interval of 100 milliseconds. The interval accepts 1–86,400,000 milliseconds. Late updates coalesce missed frames. `pause()` freezes the phase, `resume()` starts a fresh interval and `paused()` reports the setting. The activity predicate still controls the inactive presentation. `advance()` requests one manual step while active and unpaused.

The view is noninteractive. In a test, advance the phase on the owner thread and call `driver.tick()` to present the result. For a live operation, supply an activity predicate that reads the current state without blocking.

??? info "Play the animation"
    A highlight moves across a fixed caption.

    ![Spinner and wave text advancing on the session clock](../assets/screens/activity.png)
