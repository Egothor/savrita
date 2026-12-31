# DatePicker

Select a date and mark days of interest independently. The live gallery opens on the current local date. The capture uses December 29, 2026.

=== "Modern Dark"

    ![DatePicker in the widget gallery, Modern Dark](../assets/screens/parts/calendar.webp)

=== "Modern Light"

    ![DatePicker in the widget gallery, Modern Light](../assets/screens/parts/calendar-light.webp)

=== "Retro"

    ![DatePicker in the widget gallery, Retro](../assets/screens/parts/calendar-retro.webp)

Modern navigation changes `highlight()` and `visibleMonth()`. Press Space or Enter to select the highlighted date, or click a day. A window default retains Enter priority. `observeDate` reports both positions and immutable marks. Set `locale` for weekday labels and `today` for a deterministic reference date. The model supports every day in years 1–9999. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Create this control on the owner thread. Attach its leaf once and close the owning session when done.

```java
import java.time.LocalDate;
import java.util.Set;
import org.egothor.savrita.ui.*;

DatePicker picker = new DatePicker(LocalDate.of(2026, 12, 28));
Observation.Subscription changes = picker.observeDate(change ->
        System.out.println(change.marks().size()));
picker.marked(Set.of(LocalDate.of(2026, 12, 31)));
Node leaf = Node.leaf("calendar", picker).size(8, 8, 0);
LocalDate selected = picker.value();
```

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `DatePicker(LocalDate)` | Required initial selection and highlight. Years 1–9999. A null date fails. |
| `value()`, `value(LocalDate)` | Read or set the committed day. Setting it resets highlight and visible month. |
| `highlight()`, `visibleMonth()` | Read the navigation date and its YearMonth. No separate setter. |
| `marked()`, `marked(Set<LocalDate>)` | Initially empty. Replace with up to 366 dates in range. Invalid dates or counts raise IllegalArgumentException. |
| `today(LocalDate)`, `locale(Locale)` | Defaults to LocalDate.now() and Locale.ROOT. Non-null display settings. Modern weekday labels use two cells. The .today role marks the reference day. |

Use the direct picker for date arithmetic. For a generated form with textual dates, validate the date in the record. The control has no date-specific record annotation.

## Select a day

Allow 22 columns and eight rows. The header displays the highlighted year and month. The week starts on Monday. Each day occupies three cells. Modern presentation uses `>` for the selected date, `^` for a separate navigation cursor and `.` for today when no other marker takes priority. A marked date uses `*`, a marked selection uses `+` and a marked cursor uses `!`. Click a date or use the arrows at the ends of the header to change months.

| Key | Movement |
| --- | --- |
| Left, Right | One day backward or forward |
| Up, Down | One week backward or forward |
| Page Up, Page Down | One month backward or forward |
| Home, End | First or last day of the current month |

Legacy navigation selects immediately. A month change uses `LocalDate` arithmetic. Moving from January 31 to February selects the last available February day. Navigation outside years 1–9999 is declined. Set the selected date with `picker.value(date)`. Invalid years raise `IllegalArgumentException`.

## Mark dates

The initial marked set is empty. Replace it with `marked(days)` using up to 366 dates across months. Read the immutable snapshot with `marked()`. Clear all marks with `marked(Set.of())`.

In Legacy the selected day carries `>`, marked days carry `*` and a selected marked day carries `+`. In the example, select December 31 to see the combined marker. Style ordinary and marked dates with `.day` and `.markedDay`. The current date selection uses `:focus` when the picker has focus and `:selected` otherwise.

Place the direct control in a generated region with [`@Part` and the region companion](table.md#generated-region). The control retains the same ownership and listeners.

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/DatePicker.html">DatePicker</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

The highlight determines the month. Selection and marked days remain independent. A reference day and locale affect display. A setter can change both highlight and selection in one snapshot.

The example prints `1` when the mark is added. `DateChange(source, target, priorHighlight, highlight, previous, current, priorMarks, marks, cause)` distinguishes navigation from commitment. Switching to Legacy resets a different preview to the selected date. Close `changes` early or let detachment retire it.

**Registration** `DatePicker.observeDate`. See the exact signatures, event fields and Java examples in [Calendar](../listeners-fields.md#calendar). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Selected --> Preview : modern navigation to different day / DateChange
    Preview --> Preview : move within preview / DateChange if changed
    Preview --> Selected : Enter, Space or day click / DateChange if changed
    Selected --> Selected : legacy move, day click or value setter / DateChange if changed
    Preview --> Selected : value setter resets cursor / DateChange if changed
```

```mermaid
stateDiagram-v2
    Unmarked --> Marked : marked adds day / DateChange
    Marked --> Unmarked : marked removes day / DateChange
```
