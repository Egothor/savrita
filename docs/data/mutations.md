# Guarded mutations

Use a mutation when an operation changes a selected record and an interrupted response could leave the outcome uncertain. The controller protects a combination of authorization scope, operation ID and stable domain key. A guard belongs to one controller and lasts only for that session.

## Capture the target before confirmation

For a scalar read, use `read.select(key, operation)` when the read holds a value. The application is responsible for matching the key to that value. A page lease checks the key against its current page. A virtual collection resolves the shared selection against its visible rows.

The workbench enables **Save selected** only when a view can target a fresh row, no probe is loading and the previous action allows another operation. It captures the target and key before opening the confirmation dialog.

In this variant, `saveSource` is a `Source<String, Resources.Outcome>`. The application stores the handle and key in fields so a later command can inspect the outcome and reconcile it.

```java
if (view.canTarget()) {
    Resources.Target target = view.target("save");
    String key = selection.key();
    if (target != null) {
        root.confirm(new Rect(2, 2, 40, 6), "Save " + key + "?", () -> {
            try {
                action = data.mutate(target, false, saveSource);
                actionKey = key;
            } catch (IllegalStateException expired) {
                root.message(new Rect(2, 2, 40, 6), "Selection expired", true);
            }
        });
    }
}
```

The controller checks that the target still belongs to the selected read, generation and scope. A new selection on the same read, rebinding, reloading or disposal can invalidate it. If the target expires, handle `IllegalStateException` by asking the user to select again. The workbench displays **Selection expired**.

The second argument permits retained stale data when true. The workbench passes false. For an operation that needs a fresh record, check `canTarget()` before opening the dialog and leave stale access disabled at submission. The application must also check any business rules that changed while the dialog was open.

## Interpret the outcome

| Outcome | Meaning |
| --- | --- |
| `BUSY` | The operation did not start. A guard already exists, all four guards are occupied or request capacity is exhausted. |
| `QUEUED` | The action is waiting for dispatch. |
| `RUNNING` | The controller dispatched the action. |
| `CANCELLED_BEFORE_DISPATCH` | The queued action was abandoned or expired before dispatch. |
| `SUCCEEDED` | The adapter or reconciliation confirmed success. |
| `FAILED` | An authoritative failure or an access denial ended the operation. |
| `CONFIRMED_CANCELLED` | The service confirmed cancellation. |
| `UNKNOWN` | The action may have taken effect. The guard remains in place. |

Call `action.outcome()` on the owner thread. Calling `action.cancel()` while queued prevents dispatch. After dispatch, cancellation, timeout, an unexpected exception or an inconclusive result can produce `UNKNOWN`. The controller never retries a write automatically.

## Resolve an uncertain write

The workbench deliberately returns `UNKNOWN` after recording a local receipt. With HTTP storage, the fixture records the key for a valid `POST /mark/{key}` and then replies with HTTP 503. The client cannot infer from this response whether the change took effect.

The **Resolve** command becomes available when the action is unknown, the session has access and no dispatch remains active. The workbench checks the original destination and key against the fixture's single outstanding receipt.

```java
if (fixture.confirm(actionKey, remoteWrite)) {
    data.reconcile(action, Resources.Outcome.SUCCEEDED);
}
```

A missing receipt leaves the outcome unknown. The fixture's receipt is held in memory and consumed by the check. An application that needs recovery after a restart should record a durable operation identity and obtain authoritative confirmation from its service.

`data.unresolved()` lists unknown handles for the current identity. Reconcile only after the corresponding dispatch has released its slot. The controller accepts `SUCCEEDED`, `FAILED` or `CONFIRMED_CANCELLED`. An unsupported outcome raises `IllegalArgumentException`. An ineligible handle, a different scope or unfinished local work raises `IllegalStateException`.

Reconciliation releases the guard. If the application needs a fresh view of the affected records, initiate a separate read or page refresh. Closing the controller clears its guards and ends the opportunity to reconcile through that controller.
