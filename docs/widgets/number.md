# Number spinner

Use a numeric spinner for a bounded count. The gallery starts at two retries.

![Number spinner in the widget gallery](../assets/screens/parts/number.webp)

Use `IntValue.observeInt` for both spinners and sliders. The modern spinner right-aligns the number and styles the decrement and increment independently at the bounds. Clamped steps that leave the value unchanged produce no event. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

Controls.NumberField retries = Controls.spinner("Retries", 0, 10, 2);
Node leaf = Node.leaf("retries", retries);
retries.value(3);
int attempts = retries.value();
```

The prompt displays the caption and current integer. In Legacy the last two cells show `-` and `+` in the `.button` style. Click the first to decrement or the second to increment. Clicking the prompt leaves the value unchanged. Leave enough width for the longest number and both buttons. For a loading animation, see [activity indicators](spinner.md).

## Set and adjust the range

Supply a nonblank caption up to 128 UTF-16 units, inclusive minimum, inclusive maximum and initial integer. Equal bounds are valid. Invalid ranges and out-of-range assignments raise `IllegalArgumentException`. Read with `value()` and assign with `value(int)`. The bounds remain fixed.

| Input | Effect |
| --- | --- |
| Up, Right, wheel up | Add one |
| Down, Left, wheel down | Subtract one |
| Page Up, Page Down | Add or subtract ten |
| Home, End | Select the minimum or maximum |

User changes clamp to the bounds. For example, Page Up from 8 in a 0–10 range selects 10. Use the enclosing node's availability to disable interaction.

## States, listeners and transitions

The integer spinner changes a bounded value in unit or page steps. Home and End reach endpoints. The spinner has no slider capture. It shares the integer observation channel with the slider.

**Registration** `IntValue.observeInt`. See the exact signatures, event fields and Java examples in [Integer values and slider capture](../listeners-fields.md#integer-values-and-slider-capture). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Value --> Value : value setter or bounded step / IntChange if changed
    Limit --> Limit : step past endpoint / no event
    Value --> Value : setter outside bounds / throws without event
```
