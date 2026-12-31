# Number spinner

Use a numeric spinner for a bounded count. The gallery starts at two retries.

![Number spinner in the Modern Dark widget gallery](../assets/screens/parts/number.webp)

Use `IntValue.observeInt` for both spinners and sliders. The spinner right-aligns the number and marks unavailable directions at the bounds. Clamped steps that leave the value unchanged produce no event. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Create this control on the owner thread. Attach its leaf once and close the owning session when done.

```java
import org.egothor.savrita.ui.*;

Controls.NumberField retries = Controls.spinner("Retries", 0, 10, 2);
Node leaf = Node.leaf("retries", retries);
Observation.Subscription changes = retries.observeInt(
        change -> System.out.println(change.current()));
retries.value(3);
int attempts = retries.value();
```

The prompt displays the caption and current integer. The number ends one blank cell before the two adjustment buttons. The preferred width reserves the longest signed endpoint, the caption, its focus marker and separator, the gap and both buttons. Use `Node.size` to allocate a wider row. Very narrow rows can show only the buttons or a clipped-value indicator. The spinner needs at least two cells for pointer adjustment.

Click the first button to decrement or the second to increment. An unavailable direction shows a small circle or an ASCII period. Clicking the prompt leaves the value unchanged. For a loading animation, see [activity indicators](spinner.md).

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `Controls.spinner(String, int, int, int)` | Caption, minimum, maximum and initial value are required. Bounds are inclusive and fixed. A null caption fails. |
| `Controls.spinner(String, int, int, int, int)` | The fifth argument sets the positive step. The four-argument factory uses one. |
| `value()`, `value(int)` | Read or replace the current integer. Out-of-range assignments fail without a change. |
| `sliderHandle`, `observeGestures` | Slider only. Calls on a spinner raise IllegalArgumentException and IllegalStateException respectively. |

Use a [slider](slider.md) for a draggable track. The spinner has one focus stop and fits one row.

## Set and adjust the range

Supply a nonblank caption up to 128 UTF-16 units, inclusive minimum, inclusive maximum and initial integer. Equal bounds are valid. Invalid ranges and out-of-range assignments raise `IllegalArgumentException`. Read with `value()` and assign with `value(int)`. The bounds remain fixed.

| Input | Effect |
| --- | --- |
| Up, Right, wheel up | Add one step |
| Down, Left, wheel down | Subtract one step |
| Page Up, Page Down | Add or subtract ten steps |
| Home, End | Select the minimum or maximum |

User changes clamp to the bounds. For example, Page Up from 8 in a 0–10 range selects 10. Use the enclosing node's availability to disable interaction.

Press an enabled button for one step. Holding it repeats after 400 ms and then every 100 ms. A delayed session turn performs at most one repeat. Release adds no step. Moving off the button, Escape, lost capture, a blocking window, invalidated geometry, loss of availability or exposure, reaching the bound or five seconds of holding stops repetition. A terminal without release tracking supports single clicks and keyboard steps.

## Generated form

For a draft with Save, confirmation and Cancel, use the [record form processor](../annotations/forms.md). Add the imports at file scope and put the declaration inside your application class.

```java
import org.egothor.savrita.annotation.Form;
import org.egothor.savrita.annotation.Range;

@Form(title = "Settings")
record Settings(@Range(label = "Retries", min = 0, max = 10, step = 2) int retries) {}
```

Keep the model holder in the application. Open the draft from a command with the live `root`. Confirmation replaces the saved record. Cancel leaves it unchanged.

```java
java.util.concurrent.atomic.AtomicReference<Settings> saved =
        new java.util.concurrent.atomic.AtomicReference<>(new Settings(2));
Draft<Settings> draft = SettingsForm.open(root, saved.get(), saved::set);
```

[Defaults and declaration rules](../annotations/reference.md#record-component-controls).

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.NumberField.html">Controls.NumberField</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.html">Controls</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

The integer spinner changes a bounded value in single or page steps. Home and End reach endpoints. Each actual change during a hold emits one integer observation. The separate gesture channel belongs to sliders.

The example prints 3 once. `IntChange(source, target, previous, current, cause)` includes keyboard, pointer and programmatic changes. Close `changes` on early removal. Detachment retires it.

**Registration** `IntValue.observeInt`. See the exact signatures, event fields and Java examples in [Integer values and slider capture](../listeners-fields.md#integer-values-and-slider-capture). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Value --> Value : value setter or bounded step / IntChange if changed
    Limit --> Limit : step past endpoint / no event
    Value --> Value : setter outside bounds / throws without event
    Value --> Held : enabled press / one step
    Held --> Held : repeat due / one step
    Held --> Value : release or cancellation or bound or timeout
```
