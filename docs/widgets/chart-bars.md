# Horizontal bar chart

Compare a short list of percentages. Each row represents one sample and includes its numeric value.

![Four bars labeled 20%, 40%, 65% and 95%](../assets/screens/parts/chart-1.webp)

## Create the view

```java
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.TextChart;

TextChart chart = new TextChart(TextChart.Kind.BARS, 20, 40, 65, 95);
Node view = Node.leaf("rates", chart).size(7, 7, 0);
```

Add the leaf to a [layout](../layout.md). The chart does not receive focus or handle input. Give its enclosing tree a focusable control such as a button. The example fixes the plot height at 7 rows. Use a positive weight to allocate surplus space when the surrounding layout permits it.

## Read the display

The available width determines the number of cells available after the five-cell numeric prefix. At 25 columns a 65% sample fills 13 of the remaining 20 columns. The fill uses `#` and the remainder uses dots in both character modes. The filled length rounds down. Rows beyond the allocation are clipped. The bar length is capped at 4,096 cells.

Use `.bar { color: #154e48; background-color: #83d8c8 }` for the fill. The rest of the line uses the enclosing surface. Give the plot a separate label if the order of samples is meaningful.

=== "ASCII on a 42-column screen"

    ![Horizontal bar chart in ASCII mode](../assets/screens/parts/ascii-BARS.webp)

=== "Narrow allocation"

    ![Horizontal bar chart with 16 columns](../assets/screens/parts/compact-BARS.webp)

## Update the series

Call `chart.values(40, 80, 25, 60)` to replace the rows. A single reading can use a [gauge](gauge.md).

The constructor and update methods take 1–256 integer percentages from 0 through 100. A null array raises `NullPointerException`. An empty or oversized series or a value outside that range raises `IllegalArgumentException`. The chart copies each series. Update the chart on the session owner thread. A successful update requests a repaint. A worker can hand the samples to that thread with [Resources.post](../data/resources.md#ownership-and-the-event-loop).

The kind is fixed at construction. Calling `second()` raises `IllegalStateException` for this kind. Axes are available only for line and scatter plots.
