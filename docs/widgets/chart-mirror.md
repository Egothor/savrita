# Mirrored columns

Compare imports and exports on a shared baseline. Each side spans 0–100%. The center rule represents zero for both series. The gallery aligns hourly readings from 08:00 through 19:00. A column extending down to 45% represents 45% export load. Its direction identifies the series.

![Import columns above and export columns below a central rule](../assets/screens/parts/chart-5.webp)

## Create the view

```java
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.TextChart;

TextChart chart = new TextChart(TextChart.Kind.MIRROR,
        10, 30, 45, 80, 60, 35, 40, 55, 85, 100, 70, 50);
chart.second(20, 45, 30, 15, 25, 55, 65, 50, 30, 15, 10, 5);
Node view = Node.leaf("rates", chart).size(7, 7, 0);
```

Add the leaf to a [layout](../layout.md). The chart does not receive focus or handle input. Give its enclosing tree a focusable control such as a button. The example fixes the plot height at 7 rows. Use a positive weight to allocate surplus space when the surrounding layout permits it.

## TextChart.Kind.MIRROR

The gallery preview uses Modern Dark RGB. The configuration below applies to this kind.

### Configuration

| API | Initial value and runtime changes |
| --- | --- |
| `TextChart(Kind, int...)` | Required kind and 1–256 percentages, 0–100 inclusive. The kind is fixed. |
| `values(int...)` | Replaces the first series with a copy. Invalid samples fail before mutation. |
| `second(int...)` | Optional second series, absent until supplied. Same bounds as the first. |
| `axes(String, String)`, `braille(boolean)` | Unsupported for this kind. |
| `gaugeFormat(GaugeFormat)` | Reserved for the [stored gauge](gauge.md#stored-gauge). |

Unsupported setters throw `IllegalStateException`. The [gallery](../gallery.md) uses the modern glyph profile. Use the direct chart inside a leaf, including in an annotated region. The root owns the attached view. See <a href="../../javadoc/core/org/egothor/savrita/ui/TextChart.html#observeChart(java.util.function.Consumer)">TextChart.observeChart</a>.

## Read the display

In Legacy, the first series grows upward from the center and the optional second grows downward. Each pair shares a column. Unequal lengths are legal. The longer series sets the visible extent up to the available width. Each nonzero value rounds up to at least one cell.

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

## Presentation and observation

Modern upper columns use eighths. The lower side uses whole and upper-half blocks, so its resolution is half a cell. Restricted profiles use whole cells with distinct shapes. Dense paired series share the same sampled indices. Both directions represent positive percentages. Use `chart.observeChart` to receive bounded series revisions without sample copies or paint notifications.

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

The two series share a baseline and retain independent sample counts. Stored percentages change through values. The event reports a bounded interval and counts. There is no point selection, paint event or sample array in the payload. Use second for series two.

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
