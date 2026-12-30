# Logo

Display a short monochrome wordmark in a terminal header.

![Logo in a Savrita terminal](../assets/screens/parts/logo.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;
import java.util.List;

Node banner = Node.leaf("banner", new Logo("Savrita")).size(5, 5, 0);
```

A logo accepts 1–64 ASCII letters, digits, spaces and hyphens, with at least one non-space character. The centered uppercase banner needs five rows and `4 × caption.length() − 1` columns. ASCII mode uses hash marks and Unicode mode uses solid blocks. When either dimension is too small, the view centers the original mixed-case caption on one line.

Use the leaf foreground for the block color. The logo does not take focus. Use a different leaf or replace the node to change the caption.

## Configuration

| API | Startup and runtime |
| --- | --- |
| `Logo(String)` | Required caption, solid blocks. |
| `Logo(String, boolean)` | Set light shading at construction. Both forms use the same fitting rule. |

Use the direct factory in a [leaf](index.md#build-a-view-tree). The root owns the attached view. See <a href="../../javadoc/core/org/egothor/savrita/ui/Logo.html">Logo</a> and [styling](styling.md).

## Presentation and observation

Use `new Logo("Savrita", true)` for a lighter shaded wordmark on detailed modern profiles. The original constructor keeps solid blocks. The wordmark remains passive.

## States, listeners and transitions

A fixed logo has no owned activity, frame or selection. The theme and glyph policy choose its appearance. This view has no independent state-change listener. Repainting never creates a notification.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Model --> Display : render supplied or fixed content / no view event
```
