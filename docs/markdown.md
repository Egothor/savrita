# Markdown subset

Use `Markdown.parse(source)` to construct a [rich document](rich-text.md). In Documents, **F8** or **Edit → Markdown preview** opens a read-only snapshot. Editing, saving and undo continue to use plain source. Preview is explicit.

````text
# Packing list
> Check **each** item.
- *Small* box
1. Scan `ID` and [read the guide](guide)
---
| Item | Count |
| --- | --- |
| Box | 1 |

```text
**literal**
```
````

## Block rules

Use LF throughout or CRLF throughout. Each physical line forms a paragraph unless a rule below applies. Empty and trailing lines remain. CRLF becomes LF.

- One to six leading hashes followed by a space and content form a heading.
- Repeated leading `> ` prefixes quote a line. Each counts towards the nesting limit.
- `- `, `* ` or one to nine ASCII digits followed by a period and space introduce a list item. Markers stay in the readable text.
- A line containing exactly three hyphens forms a rule.
- Three backticks at the start of a line open literal code. An optional language token uses letters, digits, hyphens and underscores. A line of three backticks alone closes the fence. An unclosed fence preserves the remaining lines literally.
- A table needs outer pipes, 2–16 nonempty trimmed header cells and a matching separator line of three or more hyphens per cell. Matching rows continue until the first mismatch. Escape a pipe with a backslash. Cells use inline rules. The projection joins them with ` | ` and omits the separator line.

## Inline rules

Pair single stars for emphasis and double stars for strong text. Different delimiters may nest. A single backtick pair encloses literal code. Runs must contain text. A backslash escapes ASCII punctuation outside literal code. Unpaired markers, runs of three or more stars and runs of multiple backticks remain visible.

A link uses `[label](target)` with a nonempty plain label and a nonempty target of up to 256 units. Labels exclude brackets and backslashes. Targets exclude whitespace, parentheses and backslashes. Nested or malformed bracket groups remain literal. The label appears in the document. The application receives the destination only on explicit activation. Images remain literal. Raw HTML, scripts and unsupported constructs have no execution semantics. Ordinary inline rules can still apply to their text. This subset has its own grammar.

## Rejection and safety

The parser accepts at most 1,048,576 UTF-16 units before normalization. The readable projection plus destinations must also fit. Both forms have at most 50,000 lines of 16,384 units each. The model admits up to 50,000 semantic elements and 16 nested levels. Malformed Unicode, split clusters, bare CR, mixed newlines, binary controls, escape characters and bidirectional controls raise a fixed `IllegalArgumentException`. Tabs and LF are allowed. The parser performs no I/O. It never interprets a destination as a file, program or network resource.
