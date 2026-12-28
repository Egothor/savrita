# Busy indicator

Mark outstanding work without a clock or an animation.

![Busy indicator in a Savrita terminal](../assets/screens/parts/busy.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;

boolean[] running = {true};
Node reading = Node.leaf("reading", Controls.busy("Loading", () -> running[0], "Ready")).size(1, 1, 0);
```

The view shows `[...] Loading` while the predicate returns true and `Ready` otherwise. The overload `Controls.busy("Loading")` always displays the busy caption. Both captions must be nonblank and at most 128 UTF-16 units. Null captions or predicates fail at construction. For a moving indicator use a [spinner](spinner.md).

## Appearance and updates

This is a noninteractive view. It takes no keyboard focus and consumes no pointer input. Allocate one row. The line is clipped to the available width. Use the leaf class to set the foreground and background, for example `.reading { color: #71edcd; background-color: #10243b }`. The default class is the node ID. Set a different class with `.style("surface", "reading")`.

A supplier is evaluated when the visible row is painted. Return a bounded, non-null value promptly on the owner thread. A change to the value alone does not schedule a repaint. Use `root.invalidate()` after changing local state outside an input turn, or [subscribe to updates](../data/live.md).
