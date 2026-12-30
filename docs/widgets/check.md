# CheckBox

Use a checkbox for an independent yes-or-no choice. The gallery starts with archived records included.

=== "Modern Dark"

    ![CheckBox in the widget gallery, Modern Dark](../assets/screens/parts/check.webp)

=== "Modern Light"

    ![CheckBox in the widget gallery, Modern Light](../assets/screens/parts/check-light.webp)

=== "Retro"

    ![CheckBox in the widget gallery, Retro](../assets/screens/parts/check-retro.webp)

Use `BooleanValue.observeBoolean` for both checkboxes and switches.

## Three-state check

A separate `TriStateCheck` accepts `TriStateChanges.State.MIXED`. The first activation checks a mixed control. Subsequent activations toggle the state. `observeState` reports the explicit transition. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

![Mixed check in the Modern Dark gallery](../assets/screens/parts/mixed.webp)

```java
import org.egothor.savrita.ui.*;

TriStateCheck partial = new TriStateCheck("Partial selection", TriStateChanges.State.MIXED);
Node mixed = Node.leaf("partial", partial);
Observation.Subscription states = partial.observeState(change -> System.out.println(change.current()));
```

`TriStateChange(source, target, previous, current, cause)` reports the explicit state after user activation or `state(next)`. Space or a click changes MIXED to CHECKED. Enter defers to the window default. A repeated state is silent. Close `states` when done or let the root retire it on detach.

## Create the control

Create this control on the owner thread. Attach its leaf once and close the owning session when done.

```java
import org.egothor.savrita.ui.*;

CheckBox archived = new CheckBox("Include archived", true);
Node leaf = Node.leaf("archived", archived);
boolean include = archived.checked();
Observation.Subscription changes = archived.observeBoolean(
        change -> System.out.println(change.current()));
```

The equivalent factory `Controls.checkbox(label, initial)` returns a `Controls.Check`. The Legacy indicator is `[x]` when checked and `[ ]` when clear. The caption follows the mark. The checkbox inherits its surface style. Assign a class with `leaf.style("surface", "archive")` for independent styling. A disabled control displays a minus prefix.

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `CheckBox(String, boolean)` or `Controls.checkbox(String, boolean)` | Caption and initial state required. Blank or overlong captions raise IllegalArgumentException. Null captions fail. |
| `checked()`, `checked(boolean)` | Read or replace the local boolean. The application decides when to persist the value. |
| `enabled(boolean)` | True by default. Disabling blocks activation, including pointer input. |
| `TriStateCheck(String, State)`, `state()`, `state(State)` | Required initial CHECKED, UNCHECKED or MIXED. Null states fail. Set any of the three explicitly. Use root.enabled for availability. |

Modern marks use `.checkMark` with CHECKED, CHECK_EMPTY or MIXED glyph roles. A narrow row clips the caption.

## Change the value

Supply a nonblank caption up to 128 UTF-16 units and the initial boolean. The control starts enabled. Click it or press Space or Enter to invert the value. In a window with a default command, Enter defers to that command. Use Space to toggle instead.

Call `checked(false)` or `checked(true)` to assign a value. Read it with `checked()`. Call `enabled(false)` to remove the control from traversal and block user changes. Programmatic assignments still work. Restore interaction with `enabled(true)`. The value is local to the control. Read it in the action that applies the settings.

[Compare settings and rendered states](states.md).

## Generated form

For a draft with Save, confirmation and Cancel, use the [record form processor](../annotations/forms.md). Add the imports at file scope and put the declaration inside your application class.

```java
import org.egothor.savrita.annotation.Form;
import org.egothor.savrita.annotation.Check;

@Form(title = "Settings")
record Settings(@Check(label = "Include archived") boolean archived) {}
```

Keep the model holder in the application. Open the draft from a command with the live `root`. Confirmation replaces the saved record. Cancel leaves it unchanged.

```java
java.util.concurrent.atomic.AtomicReference<Settings> saved =
        new java.util.concurrent.atomic.AtomicReference<>(new Settings(true));
Draft<Settings> draft = SettingsForm.open(root, saved.get(), saved::set);
```

The generated checkbox has two states. Use a direct `TriStateCheck` for mixed values. [Defaults and declaration rules](../annotations/reference.md#record-component-controls).

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/CheckBox.html">CheckBox</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.Check.html">Controls.Check</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/TriStateCheck.html">TriStateCheck</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

CheckBox inherits the boolean value and local access channels. TriStateCheck has a separate three-state model and no local enabled setter. Use Root for inherited availability. Neither focus nor a visual glyph change toggles the value.

The first Space on the example prints `false`. `BooleanChange(source, target, previous, current, cause)` reports user and programmatic changes. `Access(target, enabled, readOnly, cause)` keeps readOnly false. Equal assignments are silent. Close `changes` explicitly or let detachment retire it.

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
