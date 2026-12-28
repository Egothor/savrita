# Scatter chart

Compare independent measurements without implying what happened between readings. Sample order determines the horizontal position.

![Independent hourly observations on a percentage scale](../assets/screens/parts/chart-3.webp)

## Create the view

```java
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.TextChart;

TextChart chart = new TextChart(TextChart.Kind.SCATTER,
        10, 30, 45, 80, 60, 35, 40, 55, 85, 100, 70, 50).axes("08:00", "19:00");
Node view = Node.leaf("rates", chart).size(7, 7, 0);
```

Add the leaf to a [layout](../layout.md). The chart does not receive focus or handle input. Give its enclosing tree a focusable control such as a button. The example fixes the plot height at 7 rows. Use a positive weight to allocate surplus space when the surrounding layout permits it.

## Read the display

An asterisk marks each sample. There are no connecting strokes. With equally spaced samples, each column position represents a time interval. For irregular observations, label the endpoints as sequence numbers or provide timestamps separately.

With `axes(start, end)`, the vertical scale labels 100% and 0%. Each endpoint must be nonblank and contain 1–24 printable ASCII characters. A single sample shows only the first label, but both arguments are required. The chart needs at least five rows and five columns beyond the larger of the sample count and the combined label widths plus one separating cell. For one sample use the first label width alone.

When axes fit, the plot uses the full width between endpoints. Without axes, or when space runs out, each sample uses one column and trailing samples are clipped. The top row represents 100% and the bottom row 0%. The row index is `floor((plotHeight - 1) × (100 - value) / 100)`. Set the foreground on the leaf class, for example `.rates { color: #71edcd }`.

=== "ASCII on a 42-column screen"

    ![Scatter chart in ASCII mode](../assets/screens/parts/ascii-SCATTER.webp)

=== "Narrow allocation"

    ![Scatter chart with 16 columns](../assets/screens/parts/compact-SCATTER.webp)

## Update the series

Replace the samples with `chart.values(30, 65, 90)`. Adjust the labels to match the new interval with `chart.axes("08:00", "10:00")`. For an unlabeled plot construct a fresh chart without calling `axes`.

The constructor and update methods take 1–256 integer percentages from 0 through 100. A null array raises `NullPointerException`. An empty or oversized series or a value outside that range raises `IllegalArgumentException`. The chart copies each series. Update the chart on the session owner thread. A successful update requests a repaint. A worker can hand the samples to that thread with [Resources.post](../data/resources.md#ownership-and-the-event-loop).

The kind is fixed at construction. Calling `second()` raises `IllegalStateException` for this kind. 
