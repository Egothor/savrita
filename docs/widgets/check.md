# CheckBox

Use a checkbox for an independent yes-or-no choice. The gallery starts with archived records included.

![CheckBox in the widget gallery](../assets/screens/parts/check.webp)

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

CheckBox archived = new CheckBox("Include archived", true);
Node leaf = Node.leaf("archived", archived);
boolean include = archived.checked();
```

The equivalent factory `Controls.checkbox(label, initial)` returns a `Controls.Check`. The indicator is `[x]` when checked and `[ ]` when clear. The caption follows the mark. The checkbox inherits its surface style. Assign a class with `leaf.style("surface", "archive")` for independent styling. A disabled control displays a minus prefix.

## Change the value

Supply a nonblank caption up to 128 UTF-16 units and the initial boolean. The control starts enabled. Click it or press Space or Enter to invert the value. In a window with a default command, Enter defers to that command. Use Space to toggle instead.

Call `checked(false)` or `checked(true)` to assign a value. Read it with `checked()`. Call `enabled(false)` to remove the control from traversal and block user changes. Programmatic assignments still work. Restore interaction with `enabled(true)`. The value is local to the control. Read it in the action that applies the settings.

[Compare settings and rendered states](states.md).
