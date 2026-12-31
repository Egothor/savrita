# ImageView

Use `org.egothor.savrita.graphics.ImageView` for a static, caller-owned `BufferedImage`. The view takes a private ARGB copy. The same image supplies the [character and native paths](../graphics.md). The widget is passive and has no focus, activation or image-change listener.

[Compare the desktop image across rendering modes](../graphics.md#visual-graphics-gallery) inside a framed report window before, during and after a dialog overlaps the image.

## Direct construction

This example shows a blue strip on a transparent background. An adjacent text label keeps the description visible when the image is present.

```java
import java.awt.image.BufferedImage;
import org.egothor.savrita.graphics.ImageView;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;

BufferedImage sample = new BufferedImage(12, 4, BufferedImage.TYPE_INT_ARGB);
for (int x = 0; x < sample.getWidth(); x++) {
    sample.setRGB(x, 1, 0xff0055ff);
}
ImageView image = new ImageView(sample, "Blue stripe on the upper row");
Node tree = Node.rows("preview",
        Node.leaf("image", image).size(1, 6, 1),
        Node.leaf("caption", Controls.label(image.alternative())).size(1, 1, 0));
```

Use this tree alongside an ordinary focusable control. A generated region can also receive `image` through a `View` field annotated with `@Part`. Mutating `sample` after construction cannot change the displayed generation.

## Source and fit

| API | Behavior |
| --- | --- |
| `new ImageView(image, alt)` | A null image starts empty. The non-null description accepts up to 256 UTF-16 units. Longer descriptions raise `IllegalArgumentException`. Control, format, surrogate and line or paragraph separator characters become spaces. |
| `set(image)` | Copies a stable non-null source once. Returns false for a rejected size or reservation and retires the preceding image. |
| `clear()` | Releases the source and invalidates outstanding update tokens. |
| `alternative()` | Returns the sanitized description. Empty and rejected views show it within the available cells. |
| `fit(mode)` | Selects a non-null `ImageView.Fit` for the next visible paint. |

`CONTAIN` is the default. It centers the full image and fills unused space with the effective background. `COVER` preserves aspect ratio and crops symmetrically at the edges. `STRETCH` scales each axis independently, which can distort shapes. Resizing recomputes the fit. Transparent pixels blend onto the same opaque background before sampling. The terminal wallpaper and lower windows cannot show through.

The source limit is 4096 pixels per axis and 8,000,000 pixels in total. The [owner budget](../graphics.md#limits-and-lifetime) can reject smaller images. Use an application label or semantic data to describe critical information even when the image is visible.

## Decode outside the UI

Call `image.ticket()` on the owner before submitting a request. In a bounded worker, pass an authorized stream to `Images.decode(stream)` and close the stream there. This helper selects built-in PNG and JPEG readers, checks dimensions before decoding and uses memory-backed streams. Input is limited to 16 MiB. A concurrent decode, insufficient space for the input reservation, corrupt image or unsupported format raises `IOException`. The returned mutable image belongs to the caller.

Post the completed image to the owner using the existing [resource dispatch](../data/resources.md). Check whether posting succeeded. On the owner, call `ticket.apply(decoded)` once. It returns false for a stale request or rejected admission. A later ticket, source change or retirement invalidates the earlier token. A failed decode leaves the current view alone unless the application explicitly clears it.

## States and transitions

```mermaid
stateDiagram-v2
    Empty --> Ready : admitted source
    Ready --> Ready : set or change fit
    Ready --> Empty : clear or rejected source
    Ready --> Closed : root releases leaf
    Empty --> Closed : root releases leaf
```

The root owns attached views. Close any abandoned view on its creating thread to release its reservation. See [Graphics Gallery](../graphics.md#try-the-gallery) for a static image and drawing in one session.
