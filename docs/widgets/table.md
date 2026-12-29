# Editable text table

=== "Modern Dark"

    ![Editable text table in the widget gallery, Modern Dark](../assets/screens/parts/table.webp)

=== "Modern Light"

    ![Editable text table in the widget gallery, Modern Light](../assets/screens/parts/table-light.webp)

=== "Retro"

    ![Editable text table in the widget gallery, Retro](../assets/screens/parts/table-retro.webp)

```java
import java.util.*;
import org.egothor.savrita.ui.*;

TextTable queues = new TextTable(List.of("Queue", "Owner"), List.of(
        List.of("Imports", "Operations"),
        List.of("Exports", "Support")));
queues.widths(16, 16);
queues.readOnly(0, true);
queues.insert(2, List.of("Reports", "Finance"));
Node grid = Node.leaf("queues", queues).size(4, 4, 0);
```

The constructor copies 1–16 nonblank headers and 1–256 rows. Each row has one single-line string per column. Cells may be empty and accept at most 128 UTF-16 units. Use nonblank headers of at most 128 UTF-16 units each. Keep captions on one line for readability. The first row of the allocation holds the header. All columns start editable.

- **Widths.** The default layout divides the visible width equally among displayed columns. `widths(int... cells)` sets one width of 3–128 cells per column, including the marker and separator. Call `widths()` to restore automatic sizing.
- **Editing.** Arrows move between cells and Page Up or Page Down moves by a viewport. Enter starts editing an unlocked cell. Enter commits the edit and Escape or loss of focus discards it. `readOnly(index, locked)` locks or unlocks a zero-based column. Locking the current column cancels its pending edit.
- **Selection.** Space anchors a rectangle at the current cell. Move the cursor to extend the rectangle and press Space again to clear it. A pointer drag across data cells also creates a rectangle. `selection()` returns immutable copies of the committed cells in the rectangle, or an empty list without an anchor.
- **Data.** `values()` returns an immutable snapshot of all committed cells. `firstValue()` reads the top-left data cell directly. `insert(index, cells)` accepts indices from zero through the current row count and retains the current record and anchor. A full grid rejects insertion. An invalid position raises `IndexOutOfBoundsException`. A malformed row raises `IllegalArgumentException`.

## Check the viewport

The edit caret inverts the current grapheme or a blank at the end. The header uses `columnHeader` and data cells use `record`. The focused cell uses `.record:focus`. The current cell when focus leaves the grid and the marked cells use `.record:selected`. Legacy uses a leading `>` for the current cell and `*` for other marked cells. Modern grids use a separate header band and vertical rules. Amber marks the focused cursor, green marks the rectangle and the editor shows a distinct input field and caret. The focus marker, selection tick and inverted edit cell distinguish these states in monochrome. A locked column has `=` in its header. Fixed widths include the marker and separator, so a width of 16 leaves 14 cells for text.

Automatic sizing displays up to one column per ten cells, with at least one column. Fixed sizes allow narrow columns and clip content at the edge. Navigate right to bring a hidden column into view. Try editing the owner of Imports and pressing Escape. The committed snapshot still contains Operations. Starting an edit clears a rectangular selection. A click on a data cell selects it and discards any pending edit.

## Compare column widths

The following two frames use the two original rows before insertion. Changing the first width from 16 to 8 cells moves the Owner column eight cells to the left. The second width grows from 16 to 24 cells.

=== "16 and 16"

    ![Two equally sized columns](../assets/screens/table-initial.webp)

=== "8 and 24"

    ![Narrower Queue and wider Owner columns](../assets/screens/table-changed.webp)

## Display and observation

```java
queues.columns(new Columns(2).right(1, true));
queues.observe(change -> {
    if (change.kind() == TextTable.Kind.EDIT_COMMITTED) {
        System.out.println(change.after().active().rowId());
    }
});
```

Use `right(index, true)` for known numeric columns. `rules(false)` hides separators while keeping the same hit geometry. A supplied heading overrides the original modern caption. Use `sort(index, direction)` only to describe an order your application has established. Changing display metadata leaves the rows in their original order.

`state()` gives the active cell, selection endpoints, editing flag, row count, viewport and column configuration. A row ID stays with its record when insertion shifts its zero-based index. Events report the inserted ID and position, changed column configuration, active cell, selection, editing milestones and viewport. Each event includes the prior and resulting states, attachment when available and cause. Cell values, draft text and selected data stay behind the explicit data accessors.

An insertion or column change precedes any resulting cancellation, active cell and selection changes. Opening a draft follows selection clearing. Enter reports a commit even if the submitted value matches the previous value. Escape, blur, a different pointer target or a lock can cancel the draft. Repeated configuration and navigation at a boundary produce no change. Viewport events follow actual layout changes.

Register on the UI owner thread. Registration is idempotent and has no replay. Closing the subscription or detaching the control retires it. Nested changes follow the current notification in FIFO order. Repainting emits no events.

For a summary, use `state().selection()` for the endpoints and `firstSelected()` for the upper-left committed value. Both avoid copying the rectangle. Use `selection()` only when the application explicitly needs every marked value.

## States, listeners and transitions

Active cell and rectangle selection are distinct. Read-only columns reject editing. Enter accepts the cell draft, Escape cancels it, and insertion retains stable row identity. Column changes include width, lock and sort descriptors. Sort indicators describe application order. The grid does not send cell text.

**Registration** `TextTable.observe`. See the exact signatures, event fields and Java examples in [Local grid](../listeners-collections.md#local-grid). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Browsing --> Editing : Enter on editable cell / EDIT_STARTED
    Browsing --> Browsing : Enter on locked cell / no edit event
    Editing --> Browsing : Enter / EDIT_COMMITTED
    Editing --> Browsing : Escape or blur / EDIT_CANCELLED
    Editing --> Browsing : lock current column / COLUMNS then EDIT_CANCELLED
```

```mermaid
stateDiagram-v2
    Unmarked --> Marked : Space sets anchor / SELECTION
    Marked --> Marked : move extends rectangle / SELECTION if changed
    Marked --> Unmarked : Space clears anchor / SELECTION
    Browsing --> Browsing : insert valid row / INSERTED then changed state events
```
