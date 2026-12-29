# Compare control states

These frames show the same tree before and after changes to its controls. The examples use a 58-column RGB profile. The surrounding panel has a one-cell border and one cell of padding. Each capture follows an owner-thread update.

## Change values and focus

The list starts empty with Daily highlighted. The initial state has an unchecked archive option and a slider at 30. The application uses the slider's value as the progress supplier.

```java
TextField field = new TextField("Team");
field.value("Operations");
CheckBox check = new CheckBox("Include archived", false);
Toggle toggle = new Toggle("Notifications", true);
Controls.Choice list = Controls.list("Period",
        List.of("Daily", "Weekly", "Monthly"), 3);
Controls.NumberField slider = Controls.slider("Volume", 0, 100, 30);
View meter = Controls.progress(slider::value);
```

=== "Initial values"

    ![Team field, unchecked archive option, notifications on and volume 30](../assets/screens/settings-initial.webp)

=== "Changed values"

    ![Team becomes read-only, archive is checked, notifications are off and volume is 85](../assets/screens/settings-changed.webp)

=== "Validation"

    ![Empty Team field displays a diagnostic and receives focus. Notifications is disabled.](../assets/screens/settings-validation.webp)

To reproduce the second frame, make these changes to the attached controls. The leaf IDs are `input`, `check`, `toggle`, `period`, `volume` and `meter`. Each field has room for a diagnostic row.

```java
field.readOnly(true);
check.checked(true);
toggle.checked(false);
list.selected(Set.of(0, 2));
slider.value(85);
root.focus("volume");
```

The check mark appears beside Include archived. The switch moves to OFF. The list marks Daily and Monthly. Moving the slider changes the progress indication because the meter reads the same value during presentation.

The final frame turns editing back on, clears the field and validates it. The disabled switch shows the reduced-intensity treatment and cannot receive focus.

```java
field.readOnly(false);
field.value("");
new InputForm().field("input", field, InputForm.required(24)).validate(root);
toggle.enabled(false);
```

A driver call to `tick()` presents the result. For a live application, make these changes during one input turn or from a callback posted to the owner thread. Consult [input controls](input.md) for the selection and validation rules.

## Change column widths and alignment

The table starts with two 16-cell columns. The paragraph below it starts left-aligned. Both views keep their data when their presentation changes.

```java
TextTable table = new TextTable(List.of("Queue", "Owner"), List.of(
        List.of("Imports", "Operations"), List.of("Exports", "Support")));
table.widths(16, 16);
Paragraph text = new Paragraph("All jobs completed.");
```

=== "Equal widths"

    ![Two 16-cell columns with a left-aligned caption](../assets/screens/table-initial.webp)

=== "Narrower first column"

    ![An eight-cell first column, a 24-cell second column and a centered caption](../assets/screens/table-changed.webp)

```java
table.widths(8, 24);
text.align(Paragraph.Alignment.CENTER);
root.invalidate();
```

The Owner column starts eight cells earlier. The centered caption uses the available row width. A full invalidation lets the layout recompute the affected geometry. See [tables](table.md) and [paragraphs](paragraph.md) for additional options.

## States, listeners and transitions

Focus names the current input destination. Effective availability follows the local flag and ancestors. Exposure requires a visible content cell in the current mask. A disabled control may still be exposed. A read-only field can stay focused. An application can observe the control and the root separately. These independent dimensions can change during the same update.

**Registration** `Root.observeFocus`, `Root.observeNodes`, `Root.observeScope`. See the exact signatures, event fields and Java examples in [Root focus, exposure and windows](../listeners-layout.md#root-focus-exposure-and-windows). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

```mermaid
stateDiagram-v2
    Other --> Focused : focus eligible target or traverse / FocusChange if target differs
    Focused --> Other : move or restore focus / FocusChange if target differs
```

```mermaid
stateDiagram-v2
    Eligible --> Unavailable : reconcile disabled ancestor / NodeChange if effective state differs
    Unavailable --> Eligible : reconcile enabled ancestor / NodeChange if effective state differs
```

```mermaid
stateDiagram-v2
    Exposed --> Covered : layout loses last visible cell / NodeChange
    Covered --> Exposed : layout restores visible cells / NodeChange
```
