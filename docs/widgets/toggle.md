# Toggle

Use a switch for an on/off setting. The gallery enables notifications initially.

![Toggle in the widget gallery](../assets/screens/parts/toggle.webp)

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

Toggle notifications = new Toggle("Notifications", true);
Node leaf = Node.leaf("notifications", notifications);
boolean notify = notifications.checked();
```

The full switch uses a block knob or ASCII asterisk beside ON or OFF. At widths below eight cells, the caption disappears and only ON or OFF remains. Below three cells, the indicator becomes 1 or 0. Style the face with `.toggle`, `.toggle:selected`, `.toggle:focus` and `.toggle:disabled`. Focus takes precedence over selection. Disabled takes precedence over both.

## Change the value

Supply a nonblank caption up to 128 UTF-16 units and the initial boolean. The control starts enabled. Click it or press Space or Enter to invert the value. In a window with a default command, Enter defers to that command. Use Space to toggle instead.

Call `checked(false)` or `checked(true)` to assign a value. Read it with `checked()`. Call `enabled(false)` to remove the control from traversal and block user changes. Programmatic assignments still work. Restore interaction with `enabled(true)`. The value is local to the control. Read it in the action that applies the settings.

[Compare settings and rendered states](states.md).
