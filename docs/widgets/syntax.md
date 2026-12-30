# Syntax highlighting

Color individual spans within a paragraph. The gallery distinguishes Java keywords, a numeric literal, a comment and a string.

![Syntax highlighting in a Savrita terminal](../assets/screens/parts/syntax.webp)

See <a href="../../javadoc/core/org/egothor/savrita/ui/SyntaxHighlighter.html#javaLines()">SyntaxHighlighter.javaLines</a> for the line strategy. Use the [paragraph](paragraph.md) for reflow and the [editor](../documents.md#editing) for editing. The strategy is a direct Java callback and has no independent event or input lifecycle.

## Paragraph display lines

```java
import org.egothor.savrita.ui.*;
import java.util.List;

Paragraph code = new Paragraph("int count = 3; // retries\nreturn \"Count: \" + count;")
        .highlight(SyntaxHighlighter.javaLines());
Node source = Node.leaf("sourceCode", code).style("surface", "source");
```

The built-in highlighter recognizes a fixed set of Java keywords, decimal digit sequences, quoted strings and characters, and line comments. Each wrapped display line is processed independently. The default is plain text. `highlight(null)` restores it. Highlighting applies only on explicit color profiles.

For Paragraph, a custom highlighter receives one visible wrapped line without its line separator. Return ordered, non-overlapping `Span(start, end, kind)` objects. Offsets are UTF-16 indices, with an inclusive start and exclusive end. Both must fall on grapheme boundaries. A malformed span sequence falls back to plain text for that line.

```java
SyntaxHighlighter warnings = line -> line.startsWith("WARN ")
        ? List.of(new SyntaxHighlighter.Span(0, 4, SyntaxHighlighter.Kind.KEYWORD))
        : List.of();
Paragraph log = new Paragraph("WARN Queue is full").highlight(warnings);
```

`KEYWORD`, `STRING`, `NUMBER` and `COMMENT` select the respective roles `syntaxKeyword`, `syntaxString`, `syntaxNumber` and `syntaxComment`. Define their colors in the [theme](styling.md).

For Paragraph, the offsets refer to the displayed text after wrapping. Keep a custom lexer free of side effects. A resize may change the line boundaries.

## Editor and viewer source lines

[DocumentEditor](../documents.md#highlighting) and [DocumentViewer](../document-viewer.md#highlighting) each expose `void highlight(SyntaxHighlighter)`. Both start plain. Use the same call on the UI owner before attachment or while live. Passing null restores plain text. Reusing the same instance is silent. A different instance requests repaint. Closing releases the callback. A retired view ignores configuration. No annotation is required.

The following Java 25 example uses the same source in two leaves. The viewer starts plain in the first capture. The driver installs the Java helper, searches in the editor and then switches the viewer to a custom warning rule. The automation driver owns and closes the root.

```java
/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.DocumentEditor;
import org.egothor.savrita.ui.DocumentViewer;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.SyntaxHighlighter;

final class HighlightDemo {
    private static final String SOURCE = "public class Counter {\n"
                + "\tint count = 42; // retries after a timeout\n"
                + "\tString name = \"界e\u0301\";\n"
                + "}\nWARN Queue is full";

    private static Root documents(DocumentEditor editor, DocumentViewer viewer) {
        editor.insert(SOURCE);
        editor.jump(0);
        editor.wrap(true);
        viewer.wrap(true);
        SyntaxHighlighter java = SyntaxHighlighter.javaLines();
        editor.highlight(java);
        viewer.highlight(java);
        SyntaxHighlighter warnings = line -> line.startsWith("WARN ")
                ? List.of(new SyntaxHighlighter.Span(0, 4, SyntaxHighlighter.Kind.KEYWORD))
                : List.of();
        viewer.highlight(warnings);
        viewer.highlight(null);
        return new Root(Node.columns("body", Node.leaf("edit", editor),
                Node.leaf("read", viewer)), "edit", 1, 1, Theme.modernDark());
    }

    /**
     * Captures ordinary documents on the candidate renderer.
     *
     * @param args output directory
     * @throws Exception if a capture cannot be written
     */
    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[0]);
        for (Palette palette : List.of(Palette.RGB, Palette.ANSI16, Palette.MONO)) {
            DocumentEditor editor = new DocumentEditor();
            DocumentViewer viewer = new DocumentViewer(SOURCE);
            Root root = documents(editor, viewer);
            Screen.Profile profile = new Screen.Profile(60, 9, palette != Palette.RGB, palette);
            try (Automation ui = new Automation(profile, root)) {
                Files.writeString(output.resolve("plain-" + palette + ".svg"), ui.screenshot());
                viewer.highlight(SyntaxHighlighter.javaLines());
                ui.tick();
                Files.writeString(output.resolve("java-" + palette + ".svg"), ui.screenshot());
                editor.search("retries after a timeout", false);
                ui.tick();
                Files.writeString(output.resolve("selection-" + palette + ".svg"), ui.screenshot());
                viewer.highlight(line -> line.startsWith("WARN ")
                        ? List.of(new SyntaxHighlighter.Span(0, 4, SyntaxHighlighter.Kind.KEYWORD))
                        : List.of());
                root.focus("read");
                ui.tick();
                Files.writeString(output.resolve("custom-" + palette + ".svg"), ui.screenshot());
            }
        }
    }
}
```

![Java keywords, number, comment and string in the editor and viewer](../assets/presentation/gb5-java-RGB.svg)

![A custom rule marks WARN in the focused viewer](../assets/presentation/gb5-custom-RGB.svg)

### Input and validation

The document callback receives a complete logical line without its separator, including original tabs. It sees neither the gutter nor display substitutions. Soft wrapping, tab alignment, clipping and resize leave the offsets in the original string. For example, in `int	界é` the tab occupies [3,4), the wide ideograph [4,5) and the combined letter [5,7). A span may cross wraps and cover a tab. Each displayed cell of that tab uses the same role.

Use half-open UTF-16 offsets on the same grapheme boundaries as selection. Return a stable, non-null list in ascending order, with nonempty, disjoint spans and non-null kinds. Adjacent spans are legal. An empty list leaves the line plain. The document ceiling is 16,384 units and at most one span per unit. A null result or entry, excess count, invalid boundary, overlap, out-of-range interval or runtime exception leaves the entire line plain for this paint. The framework discards the exception message. The callback supplies roles only. Glyphs come from the original text through the usual renderer.

The UI owner calls the strategy at most once per needed complete logical line per paint. One line's validated span references serve all visible fragments. There is no retained token cache. A new paint may call the strategy again. Keep it pure, prompt and bounded. Avoid I/O, blocking, mutation and cross-line state. The framework cannot control arbitrary callback execution. Use only ordinary, non-confidential documents. The Java helper has no multiline grammar, language server or background processing.

### Appearance

On RGB, ANSI256 and ANSI16 the active theme resolves the four syntax roles and the renderer applies its usual palette and contrast rules. Unmarked text keeps its ordinary ink. Search selects the hit. Selection wins over syntax and the focused caret inverts the resulting cell or wide pair. An unfocused enabled view retains token colors without a caret. Disabled leaves, incomplete previews, MONO and UNKNOWN skip the callback and use ordinary presentation. ASCII substitution is independent of color. A cluster exceeding the renderer's 4,096-unit text limit displays as one question mark. RichTextViewer retains its own semantic presentation.

## Paragraph presentation and observation

Use `paragraph.prefix(Paragraph.Prefix.NUMBERS)` for one-based source line numbers. Wrapped continuation rows leave the number column blank. The strategy receives visible text without the gutter. Neither the gutter nor the token styles change `source()`.

## States, listeners and transitions

Paragraph reports a strategy identity change through its own observation channel. Ordinary documents request repaint only. There are no independent syntax, token or paint notifications.

**Registration** `Paragraph.observeParagraph`. See the exact signatures, event fields and Java examples in [Paragraph and error disclosure](../listeners-displays.md#paragraph-and-error-disclosure). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Plain --> Highlighted : install strategy / Paragraph Change HIGHLIGHT
    Highlighted --> Plain : remove strategy / Paragraph Change HIGHLIGHT
    Highlighted --> Highlighted : replace strategy / Paragraph Change HIGHLIGHT
    Highlighted --> Highlighted : render token / no strategy event
```
