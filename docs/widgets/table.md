# Editable text table

![Editable text table in the widget gallery](../assets/screens/parts/table.webp)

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

The header uses `columnHeader` and data cells use `record`. The focused cell uses `.record:focus`. The current cell when focus leaves the grid and the marked cells use `.record:selected`. The current cell has a leading `>`. Other marked cells show `*`. A locked column has `=` in its header. Fixed widths include the marker and separator, so a width of 16 leaves 14 cells for text.

Automatic sizing displays up to one column per ten cells, with at least one column. Fixed sizes allow narrow columns and clip content at the edge. Navigate right to bring a hidden column into view. Try editing the owner of Imports and pressing Escape. The committed snapshot still contains Operations. Starting an edit clears a rectangular selection. A click on a data cell selects it and discards any pending edit.

## Compare column widths

The following two frames use the two original rows before insertion. Changing the first width from 16 to 8 cells moves the Owner column eight cells to the left. The second width grows from 16 to 24 cells.

=== "16 and 16"

    ![Two equally sized columns](../assets/screens/table-initial.webp)

=== "8 and 24"

    ![Narrower Queue and wider Owner columns](../assets/screens/table-changed.webp)
