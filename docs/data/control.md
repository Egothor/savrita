# Acknowledge an incident

An operator takes responsibility for a queue alert. The training service records the acknowledgement, then simulates a lost reply. The operator must check the receipt before the desk can display a confirmed result. This exercise runs entirely in memory. It sends no commands to warehouse equipment and does not change the queue.

![The 120 by 50 incident desk shows an unknown acknowledgement outcome and the last confirmed state OPEN](../assets/screens/control.webp)

## Build the incident desk

Keep `Monitoring.java` from the [queue monitor](monitoring.md). Set `mainClass = 'demo.Control'` in the Gradle application block and save this class as `src/main/java/demo/Control.java`.

```java
package demo;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;

public final class Control {
    private static final String INCIDENT = "INC-482";
    private final Resources data;
    private final Resources.Read<String, String> incident;
    private final AtomicBoolean receipt = new AtomicBoolean();
    private Resources.Mutation action;
    private Root root;

    private Control(Resources data) {
        this.data = data;
        incident = data.resource();
        incident.bind(INCIDENT, "OPEN");
    }

    private void confirm() {
        Resources.Target target = incident.select(INCIDENT, "acknowledge");
        root.confirm(new Rect(12, 6, 58, 6), "Acknowledge " + INCIDENT + " at Warehouse 04?", () -> {
            action = data.mutate(target, false, (key, context) -> {
                if (context.cancelled() || !INCIDENT.equals(key)) {
                    return Source.Work.direct(CompletableFuture.completedFuture(Resources.Outcome.FAILED));
                }
                receipt.set(true);
                return Source.Work.direct(CompletableFuture.completedFuture(Resources.Outcome.UNKNOWN));
            });
            root.invalidate();
        });
    }

    private boolean canResolve() {
        return action != null && action.outcome() == Resources.Outcome.UNKNOWN
                && data.metrics().active() == 0;
    }

    private void resolve() {
        if (receipt.get()) {
            data.reconcile(action, Resources.Outcome.SUCCEEDED);
            incident.bind(INCIDENT, "ACKNOWLEDGED");
            root.invalidate();
        }
    }

    private String status() {
        if (action == null) {
            return "Ready for review";
        }
        return action.outcome() == Resources.Outcome.UNKNOWN
                ? "UNKNOWN   Check the receipt before any further action"
                : action.outcome().name();
    }

    private Root view() {
        Command acknowledge = new Command("ack", "Acknowledge", () -> action == null, this::confirm);
        Command resolve = new Command("resolve", "Check receipt", this::canResolve, this::resolve);
        Node body = Node.rows("incident",
                Monitoring.line("site", () -> "Warehouse 04    /    Incident desk    /    Simulated service"),
                Monitoring.line("event", () -> INCIDENT + "    Import queue above 80%    |    Priority 2"),
                Monitoring.line("owner", () -> "Assigned to: Dispatch operations    |    Operator: training"),
                Monitoring.line("state", () -> "Last confirmed state: " + incident.snapshot().value()),
                Monitoring.line("effect", () -> "Acknowledgement records ownership. The queue continues running."),
                Monitoring.line("keys", () -> "Alt+A Acknowledge    Alt+C Check receipt    Ctrl+G Cancel dialog"));
        root = Monitoring.panel("Incident control", body, this::status, List.of(acknowledge, resolve));
        root.mnemonic('a', acknowledge);
        root.mnemonic('c', resolve);
        return root;
    }

    public static void main(String[] args) throws IOException {
        Resources data = new Resources("warehouse-04");
        Control console = new Control(data);
        Monitoring.run(args, data, console.view(), driver -> {
            Monitoring.key(driver, "a");
            driver.send(new Screen.Input(Screen.Key.ENTER));
            Monitoring.settle(driver);
        });
    }
}
```

## Confirm and reconcile

Rebuild with `gradle installDist` and launch `./build/install/handover/bin/handover --interactive` in a terminal. To capture the uncertain state at 120 by 50 cells, run `./build/install/handover/bin/handover > control.svg` separately. The headless script accepts the prompt and waits for local work to finish.

1. Check the incident ID, site and last confirmed state. Press **Alt+A**. Press **Ctrl+G** to close the prompt and verify that the desk remains ready for review.
2. Open the prompt again. Press **Enter** to acknowledge INC-482. The simulated service records the receipt and returns **UNKNOWN**. The last confirmed state stays **OPEN**. The action is now disabled.
3. Press **Alt+C** when **Check receipt** becomes available. The desk checks the receipt, reconciles the original action and binds **ACKNOWLEDGED**. The status shows **SUCCEEDED**.
4. Press **Ctrl+Q** after reconciliation. Restarting resets the fixture, including its receipt.

### Inspect the confirmation and the receipt

The confirmation identifies the incident and the site. The operator can still read the last confirmed state above the dialog.

![Confirmation for INC-482 at Warehouse 04, with Confirm and Cancel actions](../assets/screens/parts/acknowledge.webp)

After reconciliation the incident reads **ACKNOWLEDGED**. The status line at the bottom of the terminal reports the outcome of the original request.

![Incident desk after reconciliation with the acknowledged state](../assets/screens/parts/reconciled.webp)

![Status line showing SUCCEEDED](../assets/screens/parts/reconciled-status.webp)

## Understand the command boundary

The desk selects the stable incident key before opening the dialog. Passing false to `mutate` disallows a stale selection. The fixture has one fixed incident, one scope and one attempt per session. Its worker writes only the atomic receipt. The owner reads the handle and reconciles it after dispatch has finished. The receipt is reliable in this exercise because there is exactly one possible command.

A real incident service must authorize the actor and verify the current incident revision at execution. If a refresh or scope change invalidates the target while the dialog is open, catch `IllegalStateException` on submission, reload the incident and ask for fresh confirmation. The controller's [mutation guard](mutations.md) protects its own session. Other sessions require service-side duplicate detection.

## Recover after a lost response

Persist the operation ID, incident ID, intended transition, actor and expected revision before dispatch. Have the service associate its durable result with that operation ID. Use a separate, bounded read to query the receipt. An absent receipt can mean that the service is still processing the command.

| Evidence | Operator action |
| --- | --- |
| Service confirms the transition | Reconcile as `SUCCEEDED` and refresh the incident. |
| Service confirms rejection or cancellation | Reconcile as `FAILED` or `CONFIRMED_CANCELLED` respectively. Review the current state before starting another operation. |
| Receipt is missing or the service is unreachable | Keep the outcome unknown. Escalate with the operation ID and avoid resubmission. |

After a restart, recover the operation from the durable journal and query the service. An old mutation handle cannot be reused in a new controller. For equipment control, enforce interlocks, authorization and independent feedback at the controller or service boundary. A confirmation dialog and an acknowledgement receipt alone cannot establish physical state.
