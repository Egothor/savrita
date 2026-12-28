# Slider

Use a slider when the operator needs a visual position within an integer range. The gallery shows volume at 65 out of 100.

![Slider in the widget gallery](../assets/screens/parts/slider.webp)

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

Controls.NumberField volume = Controls.slider("Volume", 0, 100, 65);
Node leaf = Node.leaf("volume", volume);
volume.value(75);
int level = volume.value();
```

The prompt displays the caption and current integer. The track begins at the smaller of half the available width and the caption's cell width plus 15. The `.thumb` role styles the single `#` handle. The first track cell represents the minimum and the last represents the maximum. With equal bounds the handle stays at the start.

Click or drag along the track to choose the nearest value. Dragging beyond the ends clamps the position. A track with only one cell cannot resolve a pointer position. Use the keyboard for exact values when the range exceeds the available travel.

## Set and adjust the range

Supply a nonblank caption up to 128 UTF-16 units, inclusive minimum, inclusive maximum and initial integer. Equal bounds are valid. Invalid ranges and out-of-range assignments raise `IllegalArgumentException`. Read with `value()` and assign with `value(int)`. The bounds remain fixed.

| Input | Effect |
| --- | --- |
| Up, Right, wheel up | Add one |
| Down, Left, wheel down | Subtract one |
| Page Up, Page Down | Add or subtract ten |
| Home, End | Select the minimum or maximum |

User changes clamp to the bounds. For example, Page Up from 8 in a 0–10 range selects 10. Use the enclosing node's availability to disable interaction.

[Compare settings and rendered states](states.md).
