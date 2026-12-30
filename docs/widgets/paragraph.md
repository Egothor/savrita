# Paragraph

Display a block of text that adapts to a resizable terminal.

=== "Modern Dark"

    ![Paragraph in a Savrita terminal, Modern Dark](../assets/screens/parts/paragraph.webp)

=== "Modern Light"

    ![Paragraph in a Savrita terminal, Modern Light](../assets/screens/parts/paragraph-light.webp)

=== "Retro"

    ![Paragraph in a Savrita terminal, Retro](../assets/screens/parts/paragraph-retro.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;
import java.util.List;

Paragraph notes = new Paragraph("First line\nSecond line")
        .align(Paragraph.Alignment.CENTER);
Node text = Node.leaf("notes", notes).size(3, 3, 0);
```

A paragraph accepts up to 4096 UTF-16 units, including LF line breaks. CR is invalid. The view wraps at spaces when possible and otherwise breaks at grapheme boundaries. Resizing the allocation reflows the text.

Use the leaf style for the text. The paragraph starts without a prefix. Choose NONE, BULLET, OPEN or NUMBERS. The default alignment is `LEFT`. Set `CENTER` or `RIGHT` with `align`. `value(text)` replaces the contents and resets the scroll position. `range()` reports the number of wrapped lines, viewport height and first visible line. `position(index)` clamps the first visible line to the available range.

A paragraph with overflow accepts focus. Up and Down scroll by one line. Page Up and Page Down move by a viewport. Home and End reach the boundaries. Wheel steps follow the same vertical navigation. To add a separate track, pass the paragraph to [ScrollBar](scroll-bar.md).

Use `notes.highlight(SyntaxHighlighter.javaLines())` for a source listing or `notes.highlight(null)` for plain text. See [syntax highlighting](syntax.md) for span rules. The callback sees each visible wrapped display line independently on color profiles. Its offsets restart at zero after a wrap. Ordinary documents instead supply complete logical source lines. The same alignment and scrolling rules apply.

[Compare settings and rendered states](states.md).

## Configuration

| API | Startup and runtime |
| --- | --- |
| `Paragraph(String)`, `value(String)`, `source()` | Required text. Replacement resets the offset. |
| `align(Alignment)`, `prefix(Prefix)`, `highlight(SyntaxHighlighter)` | Initially LEFT, NONE and plain. Change on the owner thread. |
| `range()`, `position(int)` | Starts at zero. Position is a wrapped line index. |

Use the direct factory in a [leaf](index.md#build-a-view-tree). The root owns the attached view. See <a href="../../javadoc/core/org/egothor/savrita/ui/Paragraph.html">Paragraph</a> and [styling](styling.md).

## Presentation and observation

Use `prefix(Paragraph.Prefix.BULLET)` or `prefix(Paragraph.Prefix.OPEN)` for one marker per logical line. Wrapped continuations indent under the text. The gutter yields to text on narrow allocations. `source()` returns the original string. Observe changes through `observeParagraph` and use `observableModel()` to share a range with linked bars.

## States, listeners and transitions

```java
try (Observation.Subscription changes = notes.observeParagraph(event ->
        System.out.println(event.setting() + " " + event.revision()))) {
    notes.prefix(Paragraph.Prefix.BULLET);
}
```

This reports PREFIX once with target, cause and old and new lengths. A changed range reports before and after ranges, cause and target through observeRange. Equal settings are silent. Delivery runs on the owner without replay. Close the subscription to stop future events. Detach retires it. Nested events queue and observer failures leave other subscriptions active.

Text replacement, alignment, prefix and highlight strategy change the revision. The source remains original text. Wrapping can change the range on allocation. Use the observable model for scrolling and the root for effective focus.

**Registration** `Paragraph.observeParagraph`, `ScrollBar.ObservableModel.observeRange`. See the exact signatures, event fields and Java examples in [Paragraph and error disclosure](../listeners-displays.md#paragraph-and-error-disclosure), [Scroll bars and linked models](../listeners-displays.md#scroll-bars-and-linked-models). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Content --> Content : value changes / CONTENT then changed RangeChange
    Layout --> Layout : align or prefix differs / ALIGNMENT or PREFIX
    Layout --> Layout : highlight strategy identity changes / HIGHLIGHT
```

```mermaid
stateDiagram-v2
    Top --> Scrolled : position changes / RangeChange
    Scrolled --> Top : layout clamp or position zero / RangeChange
```
