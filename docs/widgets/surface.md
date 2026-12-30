# Surface and border geometry

Use `Surface` when drawing directly into a [Frame](../layout.md#run-a-layout-example). For ordinary controls let the root allocate and decorate each [node](../layout.md#node-settings). A surface has no focus, keyboard or pointer action, semantic listener or independent lifecycle. Use direct Java for frame operations.

## Paint a border

```java
import java.util.Set;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.layout.Surface;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;

Frame frame = new Frame(new Screen.Profile(16, 5, true));
Theme theme = new Theme("surface { border-style: line; padding: 1 }");
Theme.Style style = theme.resolve(new Theme.Node("surface", "panel", "panel", Set.of()), null);
Rect box = new Rect(0, 0, 16, 5);
Rect content = Surface.paint(frame, box, style, Surface.Border.ROUNDED);
frame.text(content, 0, "Report", Surface.ink(style));
```

Production frame, ASCII MONO, 16 × 5, rounded border request

```text
----------------
|              |
| Report       |
|              |
----------------
```

The inner rectangle starts at column 2, row 2 and spans 12 × 1 cells. The ASCII profile uses its common fallback. A Unicode profile with suitable glyphs and room for both axes shows rounded corners.

## Configuration

| Operation | Contract |
| --- | --- |
| `paint(Frame, Rect, Theme.Style)` | Fill and draw the themed border with PLAIN shape. Return the content allocation. |
| `paint(Frame, Rect, Theme.Style, Surface.Border)` | Select PLAIN, ROUNDED, DOUBLE or THICK. Basic profiles use catalogue glyphs. Border shape alone cannot enable a border. |
| `paintBorder(Frame, Rect, Theme.Style, Surface.Border)` | Draw only when the resolved style has a border. A zero axis draws nothing. |
| `content(Rect, Theme.Style)`, `overhead(Theme.Style)` | Inset by padding plus one cell per bordered side. The total cost per axis is twice that inset. Content clips to zero. |
| `ink(Theme.Style)` | Use foreground, inherited fill, attributes and disabled flag. Invalid ink raises `IllegalArgumentException`. |
| `distinct(Palette, Theme.Style, Theme.Style)` | True for distinct mapped opaque backgrounds without reverse video. |
| `separation(Palette, Theme.Style, Theme.Style, Theme.Style)` | Split style first, then adjacent surfaces. `auto` costs one cell unless backgrounds are distinct. `space` uses the gap, `line` costs one, `none`, `surface` and `adaptive` cost zero here. Invalid modes raise `IllegalArgumentException`. |
| `divider(Frame, Rect, Theme.Style, boolean)` | Fill the separator. True draws a vertical rule between side-by-side panes, false a horizontal rule. Space separation draws fill only. |
| `horizontalLine(Frame, Rect, Ink, Surface.Border)` | Draw the shape's horizontal glyph over the given rule allocation. |

Use an unpresented frame on the owner thread. The theme defaults to transparent fill, no border, padding zero, gap one and automatic separation. Padding and gaps accept 0–65,536 cells. Choose `border-style: line` to reserve a frame. Resolve style again for changed themes. Recompute the content allocation after resize. A sealed frame rejects writes.

[Styling](styling.md) · [Window frames](window.md#decorate-the-frame) · <a href="../../javadoc/core/org/egothor/savrita/layout/Surface.html#paint(org.egothor.savrita.render.Frame,org.egothor.savrita.layout.Rect,org.egothor.savrita.style.Theme.Style,org.egothor.savrita.layout.Surface.Border)">Surface.paint</a>
