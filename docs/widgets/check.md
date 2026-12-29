# CheckBox

Use a checkbox for an independent yes-or-no choice. The gallery starts with archived records included.

=== "Modern Dark"

    ![CheckBox in the widget gallery, Modern Dark](../assets/screens/parts/check.webp)

=== "Modern Light"

    ![CheckBox in the widget gallery, Modern Light](../assets/screens/parts/check-light.webp)

=== "Retro"

    ![CheckBox in the widget gallery, Retro](../assets/screens/parts/check-retro.webp)

Use `BooleanValue.observeBoolean` for both checkboxes and switches. A separate `TriStateCheck` accepts `TriStateChanges.State.MIXED`. The first activation checks a mixed control. Subsequent activations toggle the state. `observeState` reports the explicit transition. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

![A partial selection in the gallery](../assets/screens/parts/mixed.webp)

```java
import org.egothor.savrita.ui.*;

var partial = new TriStateCheck("Partial selection", TriStateChanges.State.MIXED);
partial.observeState(change -> System.out.println(change.current()));
```

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

CheckBox archived = new CheckBox("Include archived", true);
Node leaf = Node.leaf("archived", archived);
boolean include = archived.checked();
```

The equivalent factory `Controls.checkbox(label, initial)` returns a `Controls.Check`. The Legacy indicator is `[x]` when checked and `[ ]` when clear. The caption follows the mark. The checkbox inherits its surface style. Assign a class with `leaf.style("surface", "archive")` for independent styling. A disabled control displays a minus prefix.

## Change the value

Supply a nonblank caption up to 128 UTF-16 units and the initial boolean. The control starts enabled. Click it or press Space or Enter to invert the value. In a window with a default command, Enter defers to that command. Use Space to toggle instead.

Call `checked(false)` or `checked(true)` to assign a value. Read it with `checked()`. Call `enabled(false)` to remove the control from traversal and block user changes. Programmatic assignments still work. Restore interaction with `enabled(true)`. The value is local to the control. Read it in the action that applies the settings.

[Compare settings and rendered states](states.md).

## States, listeners and transitions

CheckBox inherits the boolean value and local access channels. TriStateCheck has a separate three-state model and no local enabled setter. Use Root for inherited availability. Neither focus nor a visual glyph change toggles the value.

**Registration** `BooleanValue.observeBoolean`, `TriStateChanges.observeState`, `Controls.Check.observeAccess`. See the exact signatures, event fields and Java examples in [Boolean and three-state controls](../listeners-fields.md#boolean-and-three-state-controls), [Local access and effective availability](../listeners-fields.md#local-access-and-effective-availability). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Unchecked --> Checked : activate or checked true / BooleanChange
    Checked --> Unchecked : activate or checked false / BooleanChange
```

```mermaid
stateDiagram-v2
    Mixed --> Checked : activate or state CHECKED / TriStateChange
    Mixed --> Unchecked : state UNCHECKED / TriStateChange
    Checked --> Unchecked : activate or state UNCHECKED / TriStateChange
    Unchecked --> Checked : activate or state CHECKED / TriStateChange
    Checked --> Mixed : state MIXED / TriStateChange
    Unchecked --> Mixed : state MIXED / TriStateChange
```

```mermaid
stateDiagram-v2
    Enabled --> Disabled : enabled false / Access
    Disabled --> Enabled : enabled true / Access
```
