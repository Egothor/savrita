# Sparkline

Show a short history in a single row. The gallery labels six hourly readings from 08:00 through 13:00 on a 0–100% scale. This compact indicator shows the shape of the history. Use a separate numeric reading when the operator needs an exact value.

![Six samples with a peak at the fourth position](../assets/screens/parts/spark.webp)

## Create the view

```java
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.TextChart;

TextChart chart = new TextChart(TextChart.Kind.SPARKLINE, 10, 30, 60, 90, 50, 20);
Node view = Node.leaf("rates", chart).size(1, 1, 0);
```

Add the leaf to a [layout](../layout.md). The chart does not receive focus or handle input. Give its enclosing tree a focusable control such as a button. The example fixes the plot height at one row. Use a positive weight to allocate surplus space when the surrounding layout permits it.

## TextChart.Kind.SPARKLINE

The gallery preview uses Modern Dark RGB. The configuration below applies to this kind.

### Configuration

| API | Initial value and runtime changes |
| --- | --- |
| `TextChart(Kind, int...)` | Required kind and 1–256 percentages, 0–100 inclusive. The kind is fixed. |
| `values(int...)` | Replaces the first series with a copy. Invalid samples fail before mutation. |
| `second(int...)` | Unsupported for this kind. |
| `axes(String, String)`, `braille(boolean)` | Unsupported for this kind. |
| `gaugeFormat(GaugeFormat)` | Reserved for the [stored gauge](gauge.md#stored-gauge). |

Unsupported setters throw `IllegalStateException`. The [gallery](../gallery.md) uses the modern glyph profile. Use the direct chart inside a leaf, including in an annotated region. The root owns the attached view. See <a href="../../javadoc/core/org/egothor/savrita/ui/TextChart.html#observeChart(java.util.function.Consumer)">TextChart.observeChart</a>.

## Read the display

In Legacy, the first sample appears at the left. A value maps to intensity index `floor(value × 7 / 100)`. Unicode levels are `▁▂▃▄▅▆▇█`. ASCII uses `._-~^*#@`. The first level represents zero and the highest level requires 100.

In Legacy, the allocation limits the number of samples. A width of four cells shows the first four values. Use a bounded history for a rolling display. Set the foreground and background on the leaf, for example `.rates { color: #71edcd }`.

=== "ASCII on a 42-column screen"

    ![Sparkline in ASCII mode](../assets/screens/parts/ascii-SPARKLINE.webp)

=== "Narrow allocation"

    ![Sparkline with 16 columns](../assets/screens/parts/compact-SPARKLINE.webp)

## Update the series

Use `chart.values(30, 60, 90, 50, 20, 85)` to shift the series by one observation. For two aligned series use a [dual trend](chart-trend.md).

The constructor and update methods take 1–256 integer percentages from 0 through 100. A null array raises `NullPointerException`. An empty or oversized series or a value outside that range raises `IllegalArgumentException`. The chart copies each series. Update the chart on the session owner thread. A successful update requests a repaint. A worker can hand the samples to that thread with [Resources.post](../data/resources.md#ownership-and-the-event-loop).

The kind is fixed at construction. Calling `second()` raises `IllegalStateException` for this kind. Axes are available only for line and scatter plots.

## Presentation and observation

Modern sparklines round to the nearest of eight levels. When samples outnumber cells, the view selects evenly spaced indices including both ends when at least two cells fit. A single cell represents the first sample. Use `chart.observeChart` to receive bounded series revisions without sample copies or paint notifications.

## States, listeners and transitions

```java
try (Observation.Subscription changes = chart.observeChart(event -> {
    if (event instanceof TextChart.DataChanged data) {
        System.out.println(data.series() + " " + data.from() + " " + data.to());
    }
})) {
    chart.values(25, 50);
    chart.values(25, 50);
}
```

The first replacement prints one interval. The equal update is silent. The event also carries the target, cause, generation and old and new counts. Delivery runs on the owner after the copy, with no replay. Closing the subscription stops future delivery. Detachment retires it. Nested events queue behind the current fan-out and a failing listener leaves the others active.

A single row shows the samples that fit. Stored percentages change through values. The event reports a bounded interval and counts. There is no point selection, paint event or sample array in the payload.

**Registration** `TextChart.observeChart`. See the exact signatures, event fields and Java examples in [Charts and stored gauges](../listeners-displays.md#charts-and-stored-gauges). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Series --> Series : values replaces unequal samples / DataChanged
    Series --> Series : repeat equal samples / no event
```
