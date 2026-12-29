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

## Presentation and observation

`observeActivity` reports pause, resume and interval changes. Frame advances invalidate the affected caption region. The activity supplier remains passive.

## States, listeners and transitions

The moving highlight uses the same scheduler as Spinner. The application supplies activity. Observe the model for work starting or stopping. Only pause, resume and interval changes have widget events.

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
