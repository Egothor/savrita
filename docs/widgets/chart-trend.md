# Dual trend

Compare two series in two rows. The gallery pairs hourly import and export load from 08:00 through 19:00. A is imports and B is exports. The two rows are compact indicators on a common 0–100% scale. The gauges underneath report archive and network utilization separately.

![Import and export trends above archive and network usage](../assets/screens/parts/chart-0.webp)

## Create the view

```java
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.TextChart;

TextChart chart = new TextChart(TextChart.Kind.DUAL,
        10, 30, 45, 80, 60, 35, 40, 55, 85, 100, 70, 50);
chart.second(20, 45, 30, 15, 25, 55, 65, 50, 30, 15, 10, 5);
Node view = Node.leaf("rates", chart).size(2, 2, 0);
```

Add the leaf to a [layout](../layout.md). The chart does not receive focus or handle input. Give its enclosing tree a focusable control such as a button. The example fixes the plot height at 2 rows. Use a positive weight to allocate surplus space when the surrounding layout permits it.

## Read the display

In Legacy, each row uses one cell per sample. The two rows align by sample index, including when lengths differ. Trailing samples outside the allocated width are clipped. If the second series is absent, only the upper row is drawn.

In Legacy, the intensity index is `floor(value × 7 / 100)`. The eight Unicode levels are `▁▂▃▄▅▆▇█`. ASCII uses `._-~^*#@`. A zero sample still draws the first level. Style the containing leaf with `.rates { color: #71edcd }`. Add a legend to identify the rows.

=== "ASCII on a 42-column screen"

    ![Dual trend in ASCII mode](../assets/screens/parts/ascii-DUAL.webp)

=== "Narrow allocation"

    ![Dual trend with 16 columns](../assets/screens/parts/compact-DUAL.webp)

## Update the series

Call `chart.values(10, 35, 90)` to update the top row or `chart.second(15, 65, 75)` to update the lower row. Supply both in one turn to preserve the alignment of a new batch.

The constructor and update methods take 1–256 integer percentages from 0 through 100. A null array raises `NullPointerException`. An empty or oversized series or a value outside that range raises `IllegalArgumentException`. The chart copies each series. Update the chart on the session owner thread. A successful update requests a repaint. A worker can hand the samples to that thread with [Resources.post](../data/resources.md#ownership-and-the-event-loop).

The kind is fixed at construction. The second series is independent of the first. Axes are available only for line and scatter plots.

## Presentation and observation

Modern rows use A and B when space permits, with separate bar and secondaryBar roles. The two rows share a sample-index scale. When samples outnumber cells, the view selects evenly spaced indices across the longer series. Name the series and units in the surrounding caption. Use `chart.observeChart` to receive bounded series revisions without sample copies or paint notifications.

## States, listeners and transitions

The two trend rows have independent sample replacements. Stored percentages change through values. The event reports a bounded interval and counts. There is no point selection, paint event or sample array in the payload. Use second for series two.

**Registration** `TextChart.observeChart`. See the exact signatures, event fields and Java examples in [Charts and stored gauges](../listeners-displays.md#charts-and-stored-gauges). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Series --> Series : values replaces unequal samples / DataChanged
    Series --> Series : repeat equal samples / no event
```

```mermaid
stateDiagram-v2
    SeriesTwo --> SeriesTwo : second replaces unequal samples / DataChanged series 2
```
