# Custom view and drawing canvas

For offscreen images and Java 2D primitives, use [ImageView](image-view.md) or [DrawingCanvas](drawing-canvas.md).

Use a `View` for one bounded semantic leaf. A [layout canvas](canvas.md) instead arranges children. For a standard command use a [button](button.md). Use direct code to implement the drawing callbacks. A generated [region](../annotations/composition.md) can wrap the resulting instance as a `@Part`.

## Count explicit input

Place this local class and construction in the [layout example method](../layout.md#run-a-layout-example). After the first update send `root.handle(new Screen.Input(Screen.Key.ENTER))` and update again. A pointer hit on the leaf also increments the count. The marker shows focus without color.

```java
final class Counter implements View {
    private int count;

    @Override public boolean handle(Screen.Input input) {
        if (input.key() != Screen.Key.ENTER) {
            return false;
        }
        count++;
        return true;
    }

    @Override public void paint(Canvas canvas) {
        String marker = canvas.disabled() ? "-" : canvas.focused() ? ">" : " ";
        canvas.text(0, marker + " Count " + count);
    }
}
Node tree = Node.leaf("count", new Counter());
String focus = "count";
```

Production frame, ASCII MONO, 16 × 1

```text
> Count 0
```

## Configure the leaf

| Callback | Contract |
| --- | --- |
| `Node.leaf(String id, View view)` | Fresh non-null view and unique ID. Follow [node settings](../layout.md#node-settings). A leaf defaults to type `surface`. |
| `measure()` | Pure `Layout.Variant`, default 1 × 1 cells and no required actions. The minimum cannot be negative. |
| `update(Rect box)` | Default no-op. Receives the clipped allocation in screen cells. Zero rectangle means hidden. |
| `focusable()`, `focusDependsOnAllocation()` | Defaults true and false. Return true from the second to recheck eligibility after allocation. |
| `attach(Invalidation changes)` | Once per attachment. Default forwards the signal to `attached(Runnable)`. Call `run()` for full updates, `content()` for paint only, `region(Rect)` for local damage including both cells of changed wide glyphs. |
| `handle(Screen.Input)`, `handleDefaultEnter()` | Default declines input. With a window default button, the latter delegates Enter to `handle` first. |
| `scroll(int direction)` | −1 or 1. Default delegates Up or Down to `handle`. Return false to allow an enclosing scroll region to act. |
| `hit(int row, int column)`, `press(int row, int column)` | Zero-based content cells. Default press immediately calls hit, which delegates Enter. Return true from press to capture until release. |
| `drag`, `release`, `releaseOutside`, `cancelPress`, `blur`, `close` | Defaults do nothing except outside release delegates cancellation. Release coordinates may be outside the allocation. Drop interaction state on blur and free owned resources on close. |

Keep callbacks prompt and bounded on the UI owner. Never retain the canvas or change state, schedule work or mutate the tree during measurement or painting. Disable or hide the node through Root to prevent interaction. Modal barriers apply. There is no built-in value listener. The example changes only its own counter. Observe effective focus and exposure through `root.observeFocus` and `root.observeNodes`.

```mermaid
stateDiagram-v2
    Ready --> Ready : Enter or default hit / increment
    Ready --> Disabled : root.enabled false
    Disabled --> Ready : root.enabled true
    Ready --> Closed : remove or close
```

## Drawing operations

| Canvas method | Cells and limits |
| --- | --- |
| `box()`, `visible(row, column, width)` | Absolute content rectangle and relative exposure query. A negative origin or nonpositive width gives false for the query. |
| `text(row, text)`, `text(row, column, text)` | Up to 4096 UTF-16 units. Column defaults to zero and can be signed. Rows outside the allocation are ignored. |
| `text(row, column, width, text)` | Same text limit. Negative column or width raises `IllegalArgumentException`. Clip to the requested column and exposed cells. |
| `state(row, text, state)` | Use a supported transient theme state. Invalid selectors raise `IllegalArgumentException`. |
| `strip(row, column, width, role, state)` | Clipped row target with semantic fill unless text-only. Use an empty role or state for no override. |
| `clear(Rect region, role, state)` | Fill a local area with spaces and return a clipped subcanvas with a new origin. Crossing wide glyphs are erased in full. |
| `glyph(GlyphSet.Role)`, `rule()` | Resolve a one-cell decoration or horizontal separator for the active profile. |
| `focused()`, `disabled()`, `defaultButton(Command)`, `color()`, `ascii()` | Read presentation state, command identity and profile. Use explicit markers for monochrome. |

The frame clips unsafe or unsupported text to the current profile. Drawing after the paint callback can raise `IllegalStateException`. Null required arguments raise `NullPointerException`.

[Theme selectors](styling.md) · [Delivery](../listeners.md#delivery-and-lifetime) · <a href="../../javadoc/core/org/egothor/savrita/ui/View.html#paint(org.egothor.savrita.ui.View.Canvas)">View.paint</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/View.Canvas.html">View.Canvas</a>
