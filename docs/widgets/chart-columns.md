# Column chart

Use vertical columns to show a compact history of normalized readings. The gallery shows twelve hourly import readings from 08:00 through 19:00. The caption identifies the 0–100% scale. Each column rises from zero.

![Import rates represented by rising columns](../assets/screens/parts/chart-4.webp)

## Create the view

```java
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.TextChart;

TextChart chart = new TextChart(TextChart.Kind.COLUMNS,
        10, 30, 45, 80, 60, 35, 40, 55, 85, 100, 70, 50);
Node view = Node.leaf("rates", chart).size(7, 7, 0);
```

Add the leaf to a [layout](../layout.md). The chart does not receive focus or handle input. Give its enclosing tree a focusable control such as a button. The example fixes the plot height at 7 rows. Use a positive weight to allocate surplus space when the surrounding layout permits it.

## TextChart.Kind.COLUMNS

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

In Legacy, one column represents one sample. The first sample is on the left. Columns grow from the bottom. A nonzero value rounds up to at least one cell. At seven rows, 50% fills four cells. A zero value leaves the column empty. Excess samples are clipped at the right edge.

Use the `bar` role for the filled area. Unicode mode uses solid blocks and ASCII uses hash marks. The enclosing surface supplies the background. This kind has no built-in scale or axis labels.

=== "ASCII on a 42-column screen"

    ![Column chart in ASCII mode](../assets/screens/parts/ascii-COLUMNS.webp)

=== "Narrow allocation"

    ![Column chart with 16 columns](../assets/screens/parts/compact-COLUMNS.webp)

## Update the series

Call `chart.values(15, 50, 100, 25)` to redraw the four columns. Keep the sample count within the available width when the latest value must remain visible.

The constructor and update methods take 1–256 integer percentages from 0 through 100. A null array raises `NullPointerException`. An empty or oversized series or a value outside that range raises `IllegalArgumentException`. The chart copies each series. Update the chart on the session owner thread. A successful update requests a repaint. A worker can hand the samples to that thread with [Resources.post](../data/resources.md#ownership-and-the-event-loop).

The kind is fixed at construction. Calling `second()` raises `IllegalStateException` for this kind. Axes are available only for line and scatter plots.

## Presentation and observation

Modern columns round to the nearest eighth on detailed profiles and to whole cells on restricted profiles. A very small nonzero value can round to zero. When the series is wider than the allocation, the view samples evenly spaced indices across the full interval. Use `chart.observeChart` to receive bounded series revisions without sample copies or paint notifications.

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

One series supplies vertical columns. Stored percentages change through values. The event reports a bounded interval and counts. There is no point selection, paint event or sample array in the payload.

**Registration** `TextChart.observeChart`. See the exact signatures, event fields and Java examples in [Charts and stored gauges](../listeners-displays.md#charts-and-stored-gauges). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Series --> Series : values replaces unequal samples / DataChanged
    Series --> Series : repeat equal samples / no event
```
