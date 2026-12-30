# Percentage gauges

Choose the control by how the value changes. The slider accepts input. The other three display a reading in one row and take no keyboard focus.

| What you need | Control | Bar width |
| --- | --- | --- |
| Let the operator change a value | [Slider](#slider) | Space after the prompt |
| Show a live value in a compact field | [Progress indicator](#progress-indicator) | Always 10 cells |
| Hold a reading until the next update | [Stored gauge](#stored-gauge) | Remaining space, up to 4,096 cells |
| Show a live value across the row | [Line gauge](#line-gauge) | Remaining space |

The four screenshots show the same reading of 70. The output tables illustrate Legacy formatting. Each Java example uses `import org.egothor.savrita.ui.*;`. Progress and the line gauge read the slider. The stored gauge holds a separate snapshot.

## Slider

![Load slider at 70](../assets/screens/parts/gauge-first.webp){ .sv-gauge-row .sv-gauge-slider }

```java
Controls.NumberField load = Controls.slider("Load", 0, 100, 70);
Node input = Node.leaf("input", load).size(1, 1, 0);
```

Set the caption, inclusive minimum, inclusive maximum and initial integer in that order. The slider shows the integer itself. Use a range of 0–100 when the value feeds a percentage display. Read it with `load.value()` or set it with `load.value(70)`.

In Legacy the prompt comes first. The track starts at the smaller of half the row width and the caption width plus 15 cells. The single `#` marks the current position. Change its color with `.thumb`. The slider has its own layout and takes no `GaugeFormat`.

| Input | Unicode track, 11 cells | ASCII track, 11 cells |
| --- | --- | --- |
| Home, value 0 | `#──────────` | `#----------` |
| Value 70 | `───────#───` | `-------#---` |
| End, value 100 | `──────────#` | `----------#` |

Click or drag on the track, use the arrow keys for one step or Page Up and Page Down for ten. See [slider settings](slider.md).

## Progress indicator

![Fixed ten-cell progress indicator at 70 percent](../assets/screens/parts/gauge-first.webp){ .sv-gauge-row .sv-gauge-progress }

```java
View progress = Controls.progress(load::value);
Node fixed = Node.leaf("progress", progress).size(1, 1, 0);
```

The supplier runs when the row is painted. Its value is clamped to 0–100. The default puts the percentage first and surrounds the ten-cell bar with brackets. Reserve 17 columns for the longest default output. A narrower row clips the result.

Pass a [format and style](#format-and-style) as the second argument to change the display.

```java
View compact = Controls.progress(load::value,
        new GaugeFormat(GaugeFormat.AFTER, GaugeFormat.Style.LINE));
```

| Configuration | Output at 70 |
| --- | --- |
| Default, Unicode | `70% [███████░░░]` |
| Default, ASCII | `70% [#######...]` |
| `AFTER` with `LINE`, Unicode | `━━━━━━━───  70%` |
| `"Load: %d %s"` with `MARKER`, ASCII | `Load: 70 ------#---` |

See [progress indicator](progress.md) for update and layout details.

## Stored gauge

### TextChart.Kind.GAUGE

Use <a href="../../javadoc/core/org/egothor/savrita/ui/TextChart.html#gaugeFormat(org.egothor.savrita.ui.GaugeFormat)">TextChart.gaugeFormat</a> for the fixed GAUGE kind. The root owns the leaf. The view takes no keyboard or pointer input. Its format changes on the owner thread.

| Setting | Default | Runtime |
| --- | --- | --- |
| `values(int...)` | One required percentage | Replaces the reading |
| `gaugeFormat(GaugeFormat)` | BEFORE and BLOCKS | Replaces the format |
| `axes`, `braille`, `second` | Unavailable | IllegalStateException |


![Stored percentage and a bar spanning the rest of the row](../assets/screens/parts/gauge-first.webp){ .sv-gauge-row .sv-gauge-stored }

```java
TextChart stored = new TextChart(TextChart.Kind.GAUGE, 70);
Node snapshot = Node.leaf("stored", stored).size(1, 1, 0);
```

The gauge holds one integer from 0 through 100. If you press End on the slider, the stored reading stays at 70. Call `stored.values(load.value())` to copy the new reading and request a redraw.

The default reserves five cells for a right-aligned percentage and a space. The bar uses the remaining width, up to 4,096 cells. Set a [format and style](#format-and-style) on the chart to change the layout and request a redraw.

```java
stored.gaugeFormat(new GaugeFormat(GaugeFormat.AFTER_BRACKETS, GaugeFormat.Style.SHADED));
```

| Configuration | Output at 70 in a 17-column row |
| --- | --- |
| Default, Unicode | ` 70% ████████▍░░░` |
| Default, ASCII | ` 70% ########....` |
| `AFTER_BRACKETS` with `SHADED`, Unicode | `[▓▓▓▓▓▓▓░░░]  70%` |
| `BEFORE_BRACKETS` with `HASH` | ` 70% [#######...]` |

Construction and `values` reject an invalid sample count or percentage with `IllegalArgumentException`. A null array raises `NullPointerException`. A gauge supports one series without axes.

The subscription reports target, cause and previous and current values or formats. Equal settings are silent. Delivery has no replay. Nested changes queue and failures leave other observers active. Close on the owner or let detachment retire the subscription.

```java
try (Observation.Subscription changes = stored.observeChart(event -> {
    if (event instanceof TextChart.ValueChanged value) {
        System.out.println(value.current());
    }
})) {
    stored.values(80);
}
```

This prints 80 once.

## Line gauge

The two <a href="../../javadoc/core/org/egothor/savrita/ui/LineGauge.html">LineGauge</a> constructors require an IntSupplier. The optional fixed format replaces the default line style. Use the same leaf ownership as the stored gauge. The live gauge has no input or semantic event.

![Live percentage followed by a heavy line and a thin track](../assets/screens/parts/gauge-first.webp){ .sv-gauge-row .sv-gauge-live }

```java
LineGauge live = new LineGauge(load::value);
Node reading = Node.leaf("live", live).size(1, 1, 0);
```

The supplier runs when the row is visible. Its value is clamped to 0–100. The default uses a heavy line for the fill and a thin line for the rest. In Legacy the percentage uses only the space it needs, so the bar loses one cell when 99 becomes 100.

Pass a [format and style](#format-and-style) to the constructor. A three-digit field keeps the bar width stable.

```java
LineGauge stable = new LineGauge(load::value,
        new GaugeFormat(GaugeFormat.BEFORE_BRACKETS, GaugeFormat.Style.BLOCKS));
```

| Configuration | Output at 70 in a 17-column row |
| --- | --- |
| Default, Unicode | `70% ━━━━━━━━━────` |
| Default, ASCII | `70% =========----` |
| `BEFORE_BRACKETS` with `BLOCKS`, Unicode | ` 70% [███████░░░]` |
| `AFTER` with `MARKER`, Unicode | `───────◆────  70%` |

Keep both live suppliers fast and side-effect free. For an external change, post the update on the session owner thread and invalidate the affected view.

## Format and style

Use `new GaugeFormat(format, style)` with `Controls.progress`, `TextChart.Kind.GAUGE` or `LineGauge`. The format controls the position of the number and bar. The style controls the characters inside the bar.

| Layout constant | Format | Example with a four-cell ASCII bar |
| --- | --- | --- |
| `GaugeFormat.BEFORE` | `%3d%% %s` | ` 50% ##..` |
| `GaugeFormat.BEFORE_BRACKETS` | `%3d%% [%s]` | ` 50% [##..]` |
| `GaugeFormat.AFTER` | `%2$s %1$3d%%` | `##..  50%` |
| `GaugeFormat.AFTER_BRACKETS` | `[%2$s] %1$3d%%` | `[##..]  50%` |

A custom format needs one `%d` for the value and one `%s` for the bar in either order. Write `%%` for a literal percent sign. Brackets, spaces and captions are literal. For example, `"Load: %d %s"` omits the percent sign and `"%s %d%%"` puts the percentage last.

The optional positions `1$` and `2$` designate the number and bar. A width from 1 to 4,096 pads the number on the left. Invalid tokens, missing or repeated fields, control characters and oversized labels raise `IllegalArgumentException`.

| `GaugeFormat.Style` | Unicode at 65% | ASCII at 65% |
| --- | --- | --- |
| `BLOCKS` | `██████▌░░░` | `######....` |
| `SHADED` | `▓▓▓▓▓▓░░░░` | `######....` |
| `LINE` | `━━━━━━────` | `======----` |
| `MARKER` | `─────◆────` | `-----#----` |
| `HASH` | `######....` | `######....` |

These Legacy examples use ten cells. The fill rounds down to whole cells. Unicode `BLOCKS` also shows the remainder in eighths of a cell, rounded down. `MARKER` marks only the last complete cell and shows a plain track until the first cell fills.

## Put the four rows together

```java
Node panel = Node.rows("panel", input, fixed, snapshot, reading);
```

Give the slider initial focus. Press End to move it to 100. Progress and the line gauge follow it on the next paint. The stored gauge stays at 70 until you update it.

Use `.bar` for the fill or marker and `.track` for the remaining cells. The surrounding text uses the enclosing surface.

```css
split { separation: none }
.thumb { color: #10243b; background-color: #71edcd }
.bar { color: #10243b; background-color: #71edcd }
.track { color: #9db1c7 }
```

## Presentation and observation

The gallery shows all five gauge styles reading the same slider value.

![Volume displayed using five gauge styles](../assets/screens/parts/formats.webp)

Modern layouts reserve space for the longest percentage even with a variable-width format. BLOCKS rounds to the nearest eighth on detailed profiles. Other styles and restricted profiles round to whole cells. Subscribe to `stored.observeChart` for `ValueChanged` and `FormatChanged`. Observe supplier changes in the application model.

## States, listeners and transitions

The stored gauge reports one changed percentage or a changed format. LineGauge reads a supplier and has no independent event. Subscribe to the source, such as a slider through IntValue. Formatting alone changes no reading.

**Registration** `TextChart.observeChart`, `IntValue.observeInt`. See the exact signatures, event fields and Java examples in [Charts and stored gauges](../listeners-displays.md#charts-and-stored-gauges). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Reading --> Reading : values replaces percentage / ValueChanged
    Format --> Format : gaugeFormat differs / FormatChanged
```

```mermaid
stateDiagram-v2
    Model --> LineGauge : sample percentage / no view event
```
