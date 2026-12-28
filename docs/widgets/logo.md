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
