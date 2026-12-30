# Toggle

Use a switch for an on/off setting. The gallery enables notifications initially.

![Toggle in the Modern Dark widget gallery](../assets/screens/parts/toggle.webp)

Modern switches use a round knob, a compact track at three to seven cells and a single digit below three. The `BooleanValue` capability supplies `observeBoolean` for both switch and checkbox transitions. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Create this control on the owner thread. Attach its leaf once and close the owning session when done.

```java
import org.egothor.savrita.ui.*;

Toggle notifications = new Toggle("Notifications", true);
Node leaf = Node.leaf("notifications", notifications);
boolean notify = notifications.checked();
Observation.Subscription changes = notifications.observeBoolean(
        change -> System.out.println(change.current()));
```

The legacy switch uses a block knob or ASCII asterisk beside ON or OFF. At widths below eight cells, the caption disappears and only ON or OFF remains. Below three cells, the indicator becomes 1 or 0. Style the face with `.toggle`, `.toggle:selected`, `.toggle:focus` and `.toggle:disabled`. Focus takes precedence over selection. Disabled takes precedence over both.

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `Toggle(String, boolean)` | Caption and initial state required. Blank or overlong captions raise IllegalArgumentException. Null captions fail. |
| `checked()`, `checked(boolean)` | Read or replace the local boolean. The application decides when to persist the value. |
| `enabled(boolean)` | True by default. Disabling blocks activation, including pointer input. |

The switch uses `.toggleTrack` in modern presentation. Both the switch and [checkbox](check.md) fit one row.

## Change the value

Supply a nonblank caption up to 128 UTF-16 units and the initial boolean. The control starts enabled. Click it or press Space or Enter to invert the value. In a window with a default command, Enter defers to that command. Use Space to toggle instead.

Call `checked(false)` or `checked(true)` to assign a value. Read it with `checked()`. Call `enabled(false)` to remove the control from traversal and block user changes. Programmatic assignments still work. Restore interaction with `enabled(true)`. The value is local to the control. Read it in the action that applies the settings.

[Compare settings and rendered states](states.md).

## Generated form

For a draft with Save, confirmation and Cancel, use the [record form processor](../annotations/forms.md). Add the imports at file scope and put the declaration inside your application class.

```java
import org.egothor.savrita.annotation.Form;
import org.egothor.savrita.annotation.Check;
import org.egothor.savrita.annotation.CheckKind;

@Form(title = "Settings")
record Settings(@Check(label = "Notifications", kind = CheckKind.TOGGLE) boolean notifications) {}
```

Keep the model holder in the application. Open the draft from a command with the live `root`. Confirmation replaces the saved record. Cancel leaves it unchanged.

```java
java.util.concurrent.atomic.AtomicReference<Settings> saved =
        new java.util.concurrent.atomic.AtomicReference<>(new Settings(true));
Draft<Settings> draft = SettingsForm.open(root, saved.get(), saved::set);
```

[Defaults and declaration rules](../annotations/reference.md#record-component-controls).

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/Toggle.html">Toggle</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.Check.html">Controls.Check</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

Toggle inherits checked, enabled and both listener channels from Check. A disabled switch rejects user activation but accepts an explicit checked assignment. There is no mixed value or animation listener.

The first Space on the example prints `false`. `BooleanChange(source, target, previous, current, cause)` reports user and programmatic changes. `Access(target, enabled, readOnly, cause)` keeps readOnly false. Equal assignments are silent. Close `changes` explicitly or let detachment retire it.

**Registration** `BooleanValue.observeBoolean`, `Controls.Check.observeAccess`. See the exact signatures, event fields and Java examples in [Boolean and three-state controls](../listeners-fields.md#boolean-and-three-state-controls), [Local access and effective availability](../listeners-fields.md#local-access-and-effective-availability). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Off --> On : activate or checked true / BooleanChange
    On --> Off : activate or checked false / BooleanChange
```

```mermaid
stateDiagram-v2
    Enabled --> Disabled : enabled false / Access
    Disabled --> Enabled : enabled true / Access
```
