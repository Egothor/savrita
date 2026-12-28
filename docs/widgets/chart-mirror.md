# Mirrored columns

Compare imports and exports on a shared baseline. Both series contain positive percentages. Their direction identifies the series.

![Import columns above and export columns below a central rule](../assets/screens/parts/chart-5.webp)

## Create the view

```java
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.TextChart;

TextChart chart = new TextChart(TextChart.Kind.MIRROR,
        10, 30, 45, 80, 60, 35, 40, 55, 85, 100, 70, 50);
chart.second(20, 45, 30, 15, 25, 55, 65, 50, 30, 15, 10, 5);
Node view = Node.leaf("rates", chart).size(7, 7, 0);
```

Add the leaf to a [layout](../layout.md). The chart does not receive focus or handle input. Give its enclosing tree a focusable control such as a button. The example fixes the plot height at 7 rows. Use a positive weight to allocate surplus space when the surrounding layout permits it.

## Read the display

The first series grows upward from the center and the optional second grows downward. Each pair shares a column. Unequal lengths are legal. The longer series sets the visible extent up to the available width. Each nonzero value rounds up to at least one cell.

Use an odd height of at least three rows. Seven rows give three cells to each side and one to the rule. A two-row view uses one row per series without a rule. One row shows only the rule. At even heights above two, one row remains unused.

Set `bar` and `secondaryBar` independently. Unicode mode uses solid blocks for both. ASCII uses `#` above and `+` below.

=== "ASCII on a 42-column screen"

    ![Mirrored columns in ASCII mode](../assets/screens/parts/ascii-MIRROR.webp)

=== "Narrow allocation"

    ![Mirrored columns with 16 columns](../assets/screens/parts/compact-MIRROR.webp)

## Update the series

Call `chart.values(20, 75)` for the upper series and `chart.second(10, 25)` for the lower series. Each call leaves the other series unchanged. Create a new view to omit a previously supplied second series.

The constructor and update methods take 1–256 integer percentages from 0 through 100. A null array raises `NullPointerException`. An empty or oversized series or a value outside that range raises `IllegalArgumentException`. The chart copies each series. Update the chart on the session owner thread. A successful update requests a repaint. A worker can hand the samples to that thread with [Resources.post](../data/resources.md#ownership-and-the-event-loop).

The kind is fixed at construction. The second series is independent of the first. Axes are available only for line and scatter plots.
