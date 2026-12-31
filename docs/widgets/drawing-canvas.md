# Java 2D canvas

Use `org.egothor.savrita.graphics.DrawingCanvas` for a diagram with a fixed logical coordinate system. The [layout canvas](canvas.md) arranges children. The [custom view](custom-view.md) draws cells. Install the optional module through [Graphics installation and terminal compatibility](../graphics.md).

[See the diagram in native and character modes](../graphics.md#visual-graphics-gallery) inside a framed report window before, during and after a dialog overlaps the image.

## Direct construction

This diagram has a 120 × 60 logical extent. A click marks a point. Press Enter on the button to mark the center using the keyboard. The label provides the same position in text.

```java
import java.awt.Color;
import org.egothor.savrita.graphics.DrawingCanvas;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.ui.*;

double[] mark = {60, 30};
DrawingCanvas diagram = new DrawingCanvas(120, 60, (g, context) -> {
    g.setColor(Color.GRAY);
    g.drawLine(0, 30, 119, 30);
    g.drawLine(60, 0, 60, 59);
    g.setColor(Color.ORANGE);
    g.fillOval((int) mark[0] - 3, (int) mark[1] - 3, 6, 6);
});
Command center = new Command("center", "Mark center", () -> true, () -> {
    mark[0] = 60;
    mark[1] = 30;
    diagram.invalidate();
});
Node tree = Node.rows("panel",
        Node.leaf("diagram", diagram).size(1, 8, 1),
        Node.leaf("position", Controls.text(() ->
                "Point " + (int) mark[0] + ", " + (int) mark[1])).size(1, 1, 0),
        Node.leaf("center", Controls.button(center)).size(1, 1, 0));
Root root = new Root(tree, "center", 20, 3, Theme.modernDark());
diagram.onPoint((x, y) -> {
    mark[0] = x;
    mark[1] = y;
    diagram.invalidate();
    root.invalidate();
});
```

For an application with other selectable targets, expose those targets through keyboard commands too. Keep the displayed text independent of color. For [generated composition](../annotations/composition.md), supply the same instance as a `View` field annotated with `@Part`.

## Drawing contract

| API | Behavior |
| --- | --- |
| `new DrawingCanvas(width, height, painter)` | Both logical dimensions are positive integers. A nonpositive extent raises `IllegalArgumentException`. A null painter raises `NullPointerException`. |
| `Painter.paint(Graphics2D, Context)` | The context contains logical width and height, absolute viewport in cells and opaque background RGB. The framework disposes the graphics context after the call. |
| `invalidate()` | Retires the current hit geometry immediately. Repeated invalidations before the next paint coalesce. |
| `replace(painter)` | Installs a new non-null painter without changing the logical extent. |
| `onPoint(observer)` | Sets one optional synchronous `BiConsumer<Double, Double>` for logical x and y. Pass null to remove it. |

Use ordinary Java 2D shapes, gradients, images and text. Treat the painter as trusted owner-thread code. Read only the current application model during the callback. Avoid I/O, framework mutations, blocking and retaining the context. A painter exception produces `[!]` for that generation. Change the model and invalidate explicitly to retry.

The drawing is centered and clipped to its logical extent. With physical content size `W × H` and logical extent `w × h`, the scale is `min(W/w, H/h)`. Extra space uses the effective background. When cell geometry is unknown, one cell measures one unit across and two down. See [sampling and limits](../graphics.md#character-output).

The root routes primary clicks through its ordinary scope and visibility checks. The inverse fit maps the cell center to the drawing, with the origin at top left and y increasing downwards. Points outside `[0,w) × [0,h)` fall in the letterbox and produce no observation. A disabled, clipped-out, obscured or retired point cannot produce an observation. A modal scope blocks the underlying drawing. The observer runs once per accepted click on the owner thread. Replacing the observer removes the previous registration. This leaf stays outside keyboard focus traversal.

## States and transitions

```mermaid
stateDiagram-v2
    Pending --> Ready : visible paint succeeds
    Pending --> Placeholder : painter failure or quota
    Ready --> Pending : invalidate or replace
    Placeholder --> Pending : new generation
    Ready --> Pending : allocation or background changes
    Ready --> Closed : root releases leaf
    Placeholder --> Closed : root releases leaf
    Pending --> Closed : root releases leaf
```

Create and update the view on the session owner. Close abandoned instances. The root closes attached leaves on removal or session exit. See [Graphics Gallery](../graphics.md#try-the-gallery) for a terminal and headless example.
