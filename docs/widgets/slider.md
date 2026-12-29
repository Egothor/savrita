# Slider

Use a slider when the operator needs a visual position within an integer range. The gallery shows volume at 65 out of 100.

=== "Modern Dark"

    ![Slider in the widget gallery, Modern Dark](../assets/screens/parts/slider.webp)

=== "Modern Light"

    ![Slider in the widget gallery, Modern Light](../assets/screens/parts/slider-light.webp)

=== "Retro"

    ![Slider in the widget gallery, Retro](../assets/screens/parts/slider-retro.webp)

In modern presentation the filled track ends at a distinct handle. Use `.sliderHandle` for its style. Call `volume.sliderHandle(GlyphSet.Role.SLIDER_DIAMOND)` to change the shape. The other choices are `SLIDER_HANDLE`, `SLIDER_BLOCK` and `SLIDER_BAR`. `observeGestures` reports capture start and either finish or cancellation. A cancelled drag retains committed steps. `IntValue.observeInt` reports each actual value change. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

Controls.NumberField volume = Controls.slider("Volume", 0, 100, 65);
Node leaf = Node.leaf("volume", volume);
volume.value(75);
int level = volume.value();
```

The prompt displays the caption and current integer. In Legacy the track begins at the smaller of half the available width and the caption's cell width plus 15. The `.thumb` role styles the single `#` handle. The first track cell represents the minimum and the last represents the maximum. With equal bounds the handle stays at the start.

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

## States, listeners and transitions

A slider adds a pointer gesture channel to the bounded integer. Track press starts capture before changing the value. Drag steps commit immediately. Cancelling capture leaves the last committed integer in place.

**Registration** `IntValue.observeInt`, `Controls.NumberField.observeGestures`. See the exact signatures, event fields and Java examples in [Integer values and slider capture](../listeners-fields.md#integer-values-and-slider-capture). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Idle --> Captured : usable track press / STARTED then IntChange if changed
    Captured --> Captured : changed drag step / IntChange
    Captured --> Idle : release / FINISHED
    Captured --> Idle : capture loss / CANCELLED
```
