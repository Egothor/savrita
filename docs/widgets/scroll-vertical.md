# Vertical scrolling

![A vertical panel scrolled to show routes R13 through R17](../assets/screens/parts/vertical.webp)

Use a tall layout when the content needs more rows than its viewport provides.

```java
import org.egothor.savrita.ui.*;
import org.egothor.savrita.style.Theme;

Node[] routes = new Node[12];
for (int i = 0; i < routes.length; i++) {
    routes[i] = Node.leaf("row" + i, Controls.label("Route R" + (10 + i))).size(1, 1, 0);
}
Node pane = Node.scroll("rows", false, routes).wheelStep(2);
```

`Node.scroll(id, horizontal, children...)` allocates 1–256 children along the chosen axis. Use `true` for columns and `false` for rows. Minimum child sizes determine overflow. A one-cell track appears when needed. An overflowing panel without eligible children becomes a keyboard stop. Use arrows, Page Up, Page Down, Home and End, or drag its thumb.

After the first layout, `root.scroll(id, position)` sets a clamped absolute offset in cells. `root.offset(id)` reads it. `wheelStep(cells)` accepts 0–256. The default zero lets children handle wheel input first. A positive value gives an overflowing panel priority, including over empty space. `Node.canvas(id, children...)` uses vertical scrolling. Pass `Node.Overflow.PAGES` as the second argument to advance a page at a time.

Allocate five rows to this panel. After the first layout, call `root.scroll("rows", 3)` to reproduce the screenshot. The track appears along the right edge. Press End to inspect the last rows and Home to return to the start. The example uses a wheel step of two cells. Set it before attaching the panel to its root.

## Track and focus

For a standalone panel use `new Root(pane, "rows", 12, 2, new Theme("split { separation: none }"))`. The panel can serve as the fallback when the viewport is too small for its children. The scroll region has no separate focus stop when it fits and has no interactive descendants.

Click before or after the thumb to move one viewport. Drag the thumb to change the offset. Unicode draws a dotted track `░` with a `●` leading the shaded handle `▒`. ASCII uses dots and hash marks. The panel paints the track with its own surface style. To style it independently, use a [standalone scroll bar](scroll-bar.md) with a compatible model.
