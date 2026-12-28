# Number spinner

Use a numeric spinner for a bounded count. The gallery starts at two retries.

![Number spinner in the widget gallery](../assets/screens/parts/number.webp)

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

Controls.NumberField retries = Controls.spinner("Retries", 0, 10, 2);
Node leaf = Node.leaf("retries", retries);
retries.value(3);
int attempts = retries.value();
```

The prompt displays the caption and current integer. The last two cells show `-` and `+` in the `.button` style. Click the first to decrement or the second to increment. Clicking the prompt leaves the value unchanged. Leave enough width for the longest number and both buttons. For a loading animation, see [activity indicators](spinner.md).

## Set and adjust the range

Supply a nonblank caption up to 128 UTF-16 units, inclusive minimum, inclusive maximum and initial integer. Equal bounds are valid. Invalid ranges and out-of-range assignments raise `IllegalArgumentException`. Read with `value()` and assign with `value(int)`. The bounds remain fixed.

| Input | Effect |
| --- | --- |
| Up, Right, wheel up | Add one |
| Down, Left, wheel down | Subtract one |
| Page Up, Page Down | Add or subtract ten |
| Home, End | Select the minimum or maximum |

User changes clamp to the bounds. For example, Page Up from 8 in a 0–10 range selects 10. Use the enclosing node's availability to disable interaction.
