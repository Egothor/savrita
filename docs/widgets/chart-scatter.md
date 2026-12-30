# Scatter chart

Compare independent measurements without implying what happened between readings. Sample order determines the horizontal position. This example plots hourly export load from 08:00 to 19:00.

![Independent hourly observations on a percentage scale](../assets/screens/parts/chart-3.webp)

## Create the view

```java
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.TextChart;

TextChart chart = new TextChart(TextChart.Kind.SCATTER,
        20, 45, 30, 15, 25, 55, 65, 50, 30, 15, 10, 5).axes("08:00", "19:00").braille(true);
Node view = Node.leaf("rates", chart).size(7, 7, 0);
```

Add the leaf to a [layout](../layout.md). The chart does not receive focus or handle input. Give its enclosing tree a focusable control such as a button. The example fixes the plot height at 7 rows. Use a positive weight to allocate surplus space when the surrounding layout permits it.

## TextChart.Kind.SCATTER

The gallery preview uses Modern Dark RGB. The configuration below applies to this kind.

### Configuration

| API | Initial value and runtime changes |
| --- | --- |
| `TextChart(Kind, int...)` | Required kind and 1–256 percentages, 0–100 inclusive. The kind is fixed. |
| `values(int...)` | Replaces the first series with a copy. Invalid samples fail before mutation. |
| `second(int...)` | Unsupported for this kind. |
| `axes(String, String)`, `braille(boolean)` | Initially no labels and cell plotting. Set both endpoints together or prefer Braille at runtime. |
| `gaugeFormat(GaugeFormat)` | Reserved for the [stored gauge](gauge.md#stored-gauge). |

Unsupported setters throw `IllegalStateException`. The [gallery](../gallery.md) uses the modern glyph profile. Use the direct chart inside a leaf, including in an annotated region. The root owns the attached view. See <a href="../../javadoc/core/org/egothor/savrita/ui/TextChart.html#observeChart(java.util.function.Consumer)">TextChart.observeChart</a>.

## Read the display

In a cell plot an asterisk marks each sample. There are no connecting strokes. With equally spaced samples, each column position represents a time interval. For irregular observations, label the endpoints as sequence numbers or provide timestamps separately.

In Legacy, with `axes(start, end)`, the vertical scale labels 100% and 0%. Each endpoint must be nonblank and contain 1–24 printable ASCII characters. A single sample shows only the first label, but both arguments are required. The chart needs at least five rows and five columns beyond the larger of the sample count and the combined label widths plus one separating cell. For one sample use the first label width alone.

In Legacy, when axes fit, the plot uses the full width between endpoints. Without axes, or when space runs out, each sample uses one column and trailing samples are clipped. The top row represents 100% and the bottom row 0%. The row index is `floor((plotHeight - 1) × (100 - value) / 100)`. Set the foreground on the leaf class, for example `.rates { color: #71edcd }`.

=== "Braille"

    ![Hourly export load as independent Braille dots](../assets/screens/parts/braille-scatter.webp)

=== "Basic"

    ![Scatter plot with the Basic catalogue](../assets/screens/parts/scatter-basic.webp)

=== "Extended"

    ![Scatter plot with the Extended catalogue](../assets/screens/parts/scatter-extended.webp)

=== "Custom"

    ![Scatter plot with the Custom catalogue](../assets/screens/parts/scatter-custom.webp)

=== "ASCII on a 42-column screen"

    ![Scatter chart in ASCII mode](../assets/screens/parts/ascii-SCATTER.webp)

=== "Narrow allocation"

    ![Scatter chart with 16 columns](../assets/screens/parts/compact-SCATTER.webp)

## Update the series

Replace the samples with `chart.values(30, 65, 90)`. Adjust the labels to match the new interval with `chart.axes("08:00", "10:00")`. For an unlabeled plot construct a fresh chart without calling `axes`.

The constructor and update methods take 1–256 integer percentages from 0 through 100. A null array raises `NullPointerException`. An empty or oversized series or a value outside that range raises `IllegalArgumentException`. The chart copies each series. Update the chart on the session owner thread. A successful update requests a repaint. A worker can hand the samples to that thread with [Resources.post](../data/resources.md#ownership-and-the-event-loop).

The kind is fixed at construction. Calling `second()` raises `IllegalStateException` for this kind.

## Presentation and observation

Use `chart.braille(true)` for independent points on a 2×4 grid. Scatter and line each accept a single series, including in Braille. A second series requires Dual or Mirror. Samples that land on the same dot share that dot. The visible mark carries no count. Different dots in one cell share one foreground. ASCII, Basic and Legacy retain the cell plot. Modern axes need five rows and five columns beyond the endpoint labels and their separating space. Dense samples can share a column. Without axes, the full allocation is available for the plot. Use `chart.observeChart` to receive bounded series revisions without sample copies or paint notifications.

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

The first replacement prints one interval. The equal update is silent. The event also carries the target, cause, generation and old and new counts. AxesChanged carries the two labels and RenderModeChanged carries the requested Braille flag, each with target and cause. Delivery runs on the owner after the copy, with no replay. Closing the subscription stops future delivery. Detachment retires it. Nested events queue behind the current fan-out and a failing listener leaves the others active.

A single series plots discrete points. Stored percentages change through values. The event reports a bounded interval and counts. There is no point selection, paint event or sample array in the payload. Endpoint labels and the requested Braille mode have separate events. Restricted rendering keeps the requested mode.

**Registration** `TextChart.observeChart`. See the exact signatures, event fields and Java examples in [Charts and stored gauges](../listeners-displays.md#charts-and-stored-gauges). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Series --> Series : values replaces unequal samples / DataChanged
    Series --> Series : repeat equal samples / no event
```

```mermaid
stateDiagram-v2
    Cells --> Dots : braille true / RenderModeChanged
    Dots --> Cells : braille false / RenderModeChanged
    Labels --> Labels : axes changes either endpoint / AxesChanged
```
