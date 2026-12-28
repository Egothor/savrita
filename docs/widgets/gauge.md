# Percentage gauges

Choose a stored sample when a reading should remain fixed until an explicit update. Choose a supplier when a gauge should follow a value already available to the view. Both gauges are noninteractive and use one row.

## Compare the indicators

The first line is an editable slider. The second is a fixed-width progress indicator. The third is a stored gauge. The last line is a live gauge.

=== "Initial value"

    ![All indicators display 70 percent](../assets/screens/parts/gauge-first.webp)

=== "After End"

    ![Progress and the line gauge now read 100 percent while the stored gauge remains at 70 percent](../assets/screens/parts/gauge-last.webp)

```java
import org.egothor.savrita.ui.*;

Controls.NumberField load = Controls.slider("Load", 0, 100, 70);
TextChart stored = new TextChart(TextChart.Kind.GAUGE, 70);
LineGauge live = new LineGauge(load::value);
Node panel = Node.rows("panel",
        Node.leaf("input", load).size(1, 1, 0),
        Node.leaf("progress", Controls.progress(load::value)).size(1, 1, 0),
        Node.leaf("stored", stored).size(1, 1, 0),
        Node.leaf("live", live).size(1, 1, 0));
```

Use the slider as the initial focus target. Press End to move it to 100. Call `stored.values(load.value())` to commit that reading to the third row. The [progress indicator](progress.md) and line gauge read the current value each time the row is painted.

## Stored gauge

`TextChart.Kind.GAUGE` requires exactly one integer from 0 through 100. Both construction and `values` reject an invalid count or value with `IllegalArgumentException`. A null array raises `NullPointerException`. The update copies the sample and requests a redraw. The gauge accepts neither axes nor a second series.

The right-aligned percentage and following space reserve five cells. The remaining width, up to 4,096 cells, contains hash marks and dots. The filled length rounds down. A narrow allocation clips the prefix or bar.

## LineGauge

The non-null `IntSupplier` runs when the row is visible. Its result is clamped to 0–100. The line gauge prints the percentage followed by a space. The prefix uses only as much space as the current number needs. The rest of the line forms the track. The filled portion rounds down. It uses heavy strokes in Unicode mode or equals signs in ASCII. The unfilled track uses the ordinary horizontal rule.

Keep the supplier fast and side-effect free. It does not schedule an update. For external changes, post an update on the session owner thread and invalidate the affected view.

## Color and layout

Use the `bar` role for the fill in both gauges. The line gauge also uses `track` for the unfilled portion. The stored gauge draws its dots on the enclosing surface.

```css
split { separation: none }
.bar { color: #10243b; background-color: #71edcd }
.track { color: #9db1c7 }
```

On a 42-column screen at 70%, the stored gauge has 37 cells available and fills 25. The line gauge has 38 cells available and fills 26. The [progress indicator](progress.md) reserves ten interior cells regardless of the window width.
