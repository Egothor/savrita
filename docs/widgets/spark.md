# Sparkline

Show a short history in a single row alongside a current numerical reading.

![Six samples with a peak at the fourth position](../assets/screens/parts/spark.webp)

## Create the view

```java
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.TextChart;

TextChart chart = new TextChart(TextChart.Kind.SPARKLINE, 10, 30, 60, 90, 50, 20);
Node view = Node.leaf("rates", chart).size(1, 1, 0);
```

Add the leaf to a [layout](../layout.md). The chart does not receive focus or handle input. Give its enclosing tree a focusable control such as a button. The example fixes the plot height at one row. Use a positive weight to allocate surplus space when the surrounding layout permits it.

## Read the display

The first sample appears at the left. A value maps to intensity index `floor(value × 7 / 100)`. Unicode levels are `▁▂▃▄▅▆▇█`. ASCII uses `._-~^*#@`. The first level represents zero and the highest level requires 100.

The allocation limits the number of samples. A width of four cells shows the first four values. Use a bounded history for a rolling display. Set the foreground and background on the leaf, for example `.rates { color: #71edcd }`.

=== "ASCII on a 42-column screen"

    ![Sparkline in ASCII mode](../assets/screens/parts/ascii-SPARKLINE.webp)

=== "Narrow allocation"

    ![Sparkline with 16 columns](../assets/screens/parts/compact-SPARKLINE.webp)

## Update the series

Use `chart.values(30, 60, 90, 50, 20, 85)` to shift the series by one observation. For two aligned series use a [dual trend](chart-trend.md).

The constructor and update methods take 1–256 integer percentages from 0 through 100. A null array raises `NullPointerException`. An empty or oversized series or a value outside that range raises `IllegalArgumentException`. The chart copies each series. Update the chart on the session owner thread. A successful update requests a repaint. A worker can hand the samples to that thread with [Resources.post](../data/resources.md#ownership-and-the-event-loop).

The kind is fixed at construction. Calling `second()` raises `IllegalStateException` for this kind. Axes are available only for line and scatter plots.
