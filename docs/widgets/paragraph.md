# Paragraph

Display a block of text that adapts to a resizable terminal.

![Paragraph in a Savrita terminal](../assets/screens/parts/paragraph.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;
import java.util.List;

Paragraph notes = new Paragraph("First line\nSecond line")
        .align(Paragraph.Alignment.CENTER);
Node text = Node.leaf("notes", notes).size(3, 3, 0);
```

A paragraph accepts up to 4096 UTF-16 units, including LF line breaks. CR is invalid. The view wraps at spaces when possible and otherwise breaks at grapheme boundaries. Resizing the allocation reflows the text.

Use the leaf style for the text. The default alignment is `LEFT`. Set `CENTER` or `RIGHT` with `align`. `value(text)` replaces the contents and resets the scroll position. `range()` reports the number of wrapped lines, viewport height and first visible line. `position(index)` clamps the first visible line to the available range.

A paragraph with overflow accepts focus. Up and Down scroll by one line. Page Up and Page Down move by a viewport. Home and End reach the boundaries. Wheel steps follow the same vertical navigation. To add a separate track, pass the paragraph to [ScrollBar](scroll-bar.md).

Use `notes.highlight(SyntaxHighlighter.javaLines())` for a source listing or `notes.highlight(null)` for plain text. See [syntax highlighting](syntax.md) for span rules. The same alignment and scrolling rules apply.

[Compare settings and rendered states](states.md).
