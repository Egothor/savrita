# Modal dialogs

Use a bounded dialog to ask a question without losing the underlying [window](window.md). Use a full-allocation modal for a multi-control task. For validated records use [typed forms](../forms.md). The helpers below run directly on the owner thread. A generated window can also use `@Window(modal = true, ...)` with explicit title, width and height. See the [complete window declaration](../annotations/actions.md).

## Ask and then prompt

```java
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.*;

List<Optional<String>> names = new ArrayList<>();
try (Application app = Application.dialogs();
     Observation.Subscription outcomes = app.root().observeDialogs(event ->
             System.out.println(event.result()))) {
    app.ask("Add a name?", answer -> {
        if (answer == Observation.DialogResult.CONFIRMED) {
            app.prompt("Name", names::add);
        }
    });
    try (Automation session = new Automation(new Screen.Profile(60, 12, true), app.root())) {
        session.send(new Screen.Input(Screen.Key.ENTER));
        session.send(new Screen.Input(Screen.Key.TEXT, "Ada"));
        session.send(new Screen.Input(Screen.Key.ENTER));
    }
}
System.out.println(names);
```

The two confirmations print `CONFIRMED` twice, then `[Optional[Ada]]`. Use a live session instead of [automation](../automation.md) for ordinary interaction.

Production frame, ASCII MONO, 60 × 12, confirmation awaiting input

![Confirmation asking whether to add a name](../assets/presentation/gb7-confirm.svg)

![ASCII MONO, 60 × 12, Name prompt after accepting the question](../assets/presentation/gb7-prompt.svg)

## Open a modal

| Method | Required inputs and defaults |
| --- | --- |
| `Application.dialogs()`, `dialogs(ActionSet actions)` | Blank host, no chrome. The default action set is empty. The supplied set rejects reserved and window-only commands. |
| `app.ask(String question, Consumer<DialogResult> callback)` | Single-line public prompt and callback. Fixed rectangle (3, 2, 44, 6). |
| `app.prompt(String label, Consumer<Optional<String>> callback)` | Ordinary public text only. Fixed rectangle (3, 2, 44, 7). The field starts empty. |
| `root.show(Node dialog)` | Fresh tree with eligible initial focus. Full allocation. Returns void. Use `root.dismiss()` to close the top modal. |
| `root.open(Node content, String fallbackId, Rect bounds, boolean modal)` | Pass true for bounded modal input. Null fallback selects the first eligible target. |
| `root.message(Rect bounds, String message, boolean error)` | Required message and flag. False for information, true for explicit error prefix. OK is the default action. |
| `root.error(Rect bounds, String category, ErrorDisplay report)` | Single-line safe category and fresh [diagnostic](error.md). A vertical track accompanies the report. |
| `root.confirm(Rect bounds, String question, Runnable accept)` | Public question and non-null action. Only confirmation invokes it. |

Use nonblank captions up to 128 UTF-16 units including any localized prefix. Keep private details out of messages, questions and reports. The rectangle uses absolute screen cells, positive dimensions, area and exclusive right and bottom edges at most 65,536. Invalid geometry or captions raise `IllegalArgumentException`. Null required values raise `NullPointerException`. The 16-tree budget includes the base. Exceeding it or opening a modeless window below a modal raises `IllegalStateException`.

## Message and diagnostic

Within a [live root](../layout.md#run-a-layout-example), call one of the following at a time. Every bounded helper returns a `Root.Window` for further [frame settings](window.md#decorate-the-frame). Closing the handle retires the content.

```java
Rect bounds = new Rect(3, 2, 44, 9);
root.message(bounds, "Complete", false);
root.dismiss();
root.message(bounds, "Unavailable", true);
root.dismiss();
root.error(bounds, "Read", new ErrorDisplay("Cannot open", "Retry later"));
root.dismiss();
root.confirm(bounds, "Retry?", () -> System.out.println("Retry"));
root.dismiss();
root.show(Node.leaf("note", Controls.input("Note")));
root.dismiss();
```

The following captures show the individual operations before each dismissal, using an ASCII MONO profile at 60 × 12.

### Information and error messages

![Message with a focused OK action](../assets/presentation/gb7-message.svg)

![Error prefix and focused OK action](../assets/presentation/gb7-error-message.svg)

### Diagnostic report

![Read error with collapsed details and a vertical track](../assets/presentation/gb7-diagnostic.svg)

### Confirmation

![Retry question with Confirm selected](../assets/presentation/gb7-retry.svg)

### Full allocation

![Full modal with the Note editor focused](../assets/presentation/gb7-full-modal.svg)

## Input and outcomes

A modal keeps keyboard focus and pointer input inside the top scope. Tab traverses its enabled visible targets. Enter accepts the default when the focused control declines it. Click an available action on mouse-capable profiles. Disabled controls cannot act. Escape or a close request can dismiss the top window. Use the visible Cancel action to cancel explicitly. Narrow terminals clip content and controls. The message has a text prefix and the modern profile adds a status glyph. The error dialog toggles summary and details, then focuses the report. Its Close action dismisses it.

`root.observeDialogs(Consumer<Observation.DialogOutcome>)` supplies `scope`, `result` and `cause` for built-in dispositions. The event carries no prompt text. A custom modal has window and scope events through `root.observeWindows` and `root.observeScope`. The helper callback runs once after removal and before queued observers. The next step may open another modal. Prompt confirmation gives a present value even for empty text. Cancellation or dismissal gives an empty optional. Session teardown alone does not deliver a decision.

No replay occurs. Closing the subscription on its owner stops observation. Repeated closure does not repeat a result. Observers receive queued events in registration order. Reentrant mutations queue behind the current event. Observer failures are isolated. Keep actions prompt. See [delivery](../listeners.md#delivery-and-lifetime).

```mermaid
stateDiagram-v2
    Open --> Confirmed : OK or Confirm
    Open --> Cancelled : Cancel
    Open --> Dismissed : close or dismiss
    Confirmed --> Prompt : callback opens next dialog
```

[Window lifecycle](window.md#observe-scope-and-lifecycle) · <a href="../../javadoc/core/org/egothor/savrita/ui/Application.html#ask(java.lang.String,java.util.function.Consumer)">Application.ask</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Application.html#prompt(java.lang.String,java.util.function.Consumer)">Application.prompt</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Root.html#confirm(org.egothor.savrita.layout.Rect,java.lang.String,java.lang.Runnable)">Root.confirm</a>
