# Horizontal bar chart

Compare a short list of percentages. Each row represents one sample and includes its numeric value. The workbench uses a separate label and one-sample chart per queue. Inbox is 20% full, Pending 40% and Archive 95%. Each track runs from empty to full.

![Capacity used in Inbox, Pending and Archive](../assets/screens/parts/chart-1.webp)

## Create the view

```java
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.TextChart;

TextChart chart = new TextChart(TextChart.Kind.BARS, 20, 40, 65, 95);
Node view = Node.leaf("rates", chart).size(7, 7, 0);
```

Add the leaf to a [layout](../layout.md). The chart does not receive focus or handle input. Give its enclosing tree a focusable control such as a button. This standalone example uses four rows of data in a seven-row allocation. Use a positive weight to allocate surplus space when the surrounding layout permits it.

## TextChart.Kind.BARS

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

In Legacy, the available width determines the number of cells available after the five-cell numeric prefix. At 25 columns a 65% sample fills 13 of the remaining 20 columns. The fill uses `#` and the remainder uses dots in both character modes. The filled length rounds down. Rows beyond the allocation are clipped. The bar length is capped at 4,096 cells.

Use `.bar { color: #154e48; background-color: #83d8c8 }` for the fill. The rest of the line uses the enclosing surface. Give the plot a separate label if the order of samples is meaningful.

=== "ASCII on a 42-column screen"

    ![Horizontal bar chart in ASCII mode](../assets/screens/parts/ascii-BARS.webp)

=== "Narrow allocation"

    ![Horizontal bar chart with 16 columns](../assets/screens/parts/compact-BARS.webp)

## Update the series

Call `chart.values(40, 80, 25, 60)` to replace the rows. A single reading can use a [gauge](gauge.md).

The constructor and update methods take 1–256 integer percentages from 0 through 100. A null array raises `NullPointerException`. An empty or oversized series or a value outside that range raises `IllegalArgumentException`. The chart copies each series. Update the chart on the session owner thread. A successful update requests a repaint. A worker can hand the samples to that thread with [Resources.post](../data/resources.md#ownership-and-the-event-loop).

The kind is fixed at construction. Calling `second()` raises `IllegalStateException` for this kind. Axes are available only for line and scatter plots.

## Presentation and observation

Modern bars keep the numeric prefix and round to the nearest eighth of a cell on detailed profiles. ASCII and Basic use whole cells. The `bar` and `track` roles separate the reading from the unused span. Use `chart.observeChart` to receive bounded series revisions without sample copies or paint notifications.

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

One series supplies horizontal bars and readings. Stored percentages change through values. The event reports a bounded interval and counts. There is no point selection, paint event or sample array in the payload.

**Registration** `TextChart.observeChart`. See the exact signatures, event fields and Java examples in [Charts and stored gauges](../listeners-displays.md#charts-and-stored-gauges). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Series --> Series : values replaces unequal samples / DataChanged
    Series --> Series : repeat equal samples / no event
```
