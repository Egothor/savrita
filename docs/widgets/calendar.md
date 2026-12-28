# DatePicker

Select a date and mark days of interest independently. The gallery opens on the current local date.

![DatePicker in the widget gallery](../assets/screens/parts/calendar.webp)

## Create the control

Use the following code on the session owner thread.

```java
import java.time.LocalDate;
import java.util.Set;
import org.egothor.savrita.ui.*;

DatePicker picker = new DatePicker(LocalDate.of(2026, 12, 28));
picker.marked(Set.of(LocalDate.of(2026, 12, 31)));
Node leaf = Node.leaf("calendar", picker).size(8, 8, 0);
LocalDate selected = picker.value();
```

## Select a day

Allow 22 columns and eight rows. The header displays the selected year and month. The week starts on Monday. Each day occupies three cells. Click a date or use the arrows at the ends of the header to change months.

| Key | Movement |
| --- | --- |
| Left, Right | One day backward or forward |
| Up, Down | One week backward or forward |
| Page Up, Page Down | One month backward or forward |
| Home, End | First or last day of the current month |

A month change uses `LocalDate` arithmetic. Moving from January 31 to February selects the last available February day. Navigation outside years 1–9999 is declined. Set the selected date with `picker.value(date)`. Invalid years raise `IllegalArgumentException`.

## Mark dates

The initial marked set is empty. Replace it with `marked(days)` using up to 366 dates across months. Read the immutable snapshot with `marked()`. Clear all marks with `marked(Set.of())`.

The selected day carries `>`, marked days carry `*` and a selected marked day carries `+`. In the example, select December 31 to see the combined marker. Style ordinary and marked dates with `.day` and `.markedDay`. The current date selection uses `:focus` when the picker has focus and `:selected` otherwise.
