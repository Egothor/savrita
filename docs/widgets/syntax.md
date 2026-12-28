# Syntax highlighting

Color individual spans within a paragraph. The gallery distinguishes Java keywords, a numeric literal, a comment and a string.

![Syntax highlighting in a Savrita terminal](../assets/screens/parts/syntax.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;
import java.util.List;

Paragraph code = new Paragraph("int count = 3; // retries\nreturn \"Count: \" + count;")
        .highlight(SyntaxHighlighter.javaLines());
Node source = Node.leaf("sourceCode", code).style("surface", "source");
```

The built-in highlighter recognizes a fixed set of Java keywords, decimal digit sequences, quoted strings and characters, and line comments. Each wrapped display line is processed independently. The default is plain text. `highlight(null)` restores it. Highlighting applies only on explicit color profiles.

A custom highlighter receives one visible wrapped line without its line separator. Return ordered, non-overlapping `Span(start, end, kind)` objects. Offsets are UTF-16 indices, with an inclusive start and exclusive end. Both must fall on grapheme boundaries. A malformed span sequence falls back to plain text for that line.

```java
SyntaxHighlighter warnings = line -> line.startsWith("WARN ")
        ? List.of(new SyntaxHighlighter.Span(0, 4, SyntaxHighlighter.Kind.KEYWORD))
        : List.of();
Paragraph log = new Paragraph("WARN Queue is full").highlight(warnings);
```

`KEYWORD`, `STRING`, `NUMBER` and `COMMENT` select the respective roles `syntaxKeyword`, `syntaxString`, `syntaxNumber` and `syntaxComment`. Define their colors in the [theme](styling.md).

The line offsets refer to the displayed text after wrapping. Keep a custom lexer free of side effects. A resize may change the line boundaries.
