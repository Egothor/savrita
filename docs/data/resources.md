# Resources and the session lifecycle

Create `Resources` on the thread that will run the session. Supply a trusted authorization identity of 1–128 UTF-16 units. The workbench starts with the identity `fixture`. A production application supplies its own identity and enforces authorization in the underlying service.

## Bind a local value

This example uses only the core module. A scalar read starts in `IDLE`. Binding a value publishes it synchronously, without a worker or a queue slot.

```java
import org.egothor.savrita.data.Resources;

try (Resources data = new Resources("fixture")) {
    Resources.Read<String, String> probe = data.resource();
    probe.bind("probe", "Local OK");
    Resources.Snapshot<String> snapshot = probe.snapshot();
    System.out.println(snapshot.state() + " " + snapshot.value());
    probe.dispose();
}
```

The output is `READY Local OK`. Both arguments to `bind` must be non-null. Use an empty string or collection for a successful empty result. Dispose of a scalar read when its owner no longer needs it. Disposal clears the snapshot, invalidates the selection and frees the scalar slot.

## Read a snapshot

`load(query, source)` supersedes any previous request on the same read. A new query clears the old value immediately. An equal query can retain it while the replacement loads. Equality uses the query's `equals` method, so the query should include everything that determines which results are interchangeable.

| State | Meaning | Presentation |
| --- | --- | --- |
| `IDLE` | No current request or value | Show the initial state. |
| `LOADING` | The request is queued or running | Show progress and mark any retained value as stale. |
| `READY` | A value was bound or successfully loaded | Display the result, including a valid empty result. |
| `FAILED` | The request failed | Show the safe `problem()` category and mark any retained value as stale. |
| `CANCELLED` | The owner abandoned the request or the adapter reported cancellation | Show cancellation. A retained value remains stale. |

`snapshot.stale()` is true exactly when a non-null value exists outside `READY`. The `lastSuccessNanos()` stamp uses a monotonic clock and is meaningful only while a value is present. A snapshot is a point-in-time record. Read it again after a session turn to observe later changes.

`cancel()` abandons the current request without waiting. A later result cannot replace the cancelled snapshot. A subsequent `bind` or `load` also invalidates any target selected from the previous generation.

## Ownership and the event loop

On the UI thread, transfer the active timed screen, controller and view to `Session.run(screen, data, root)`. On exit the session closes the view first, then the controller, then the screen. This order lets a view release its subscriptions while the controller is still available. If setup fails before the handoff, the caller remains responsible for any resources already acquired.

Only `post(Runnable)` and `closed()` are safe to call on the controller from other threads. Read handles, page leases and mutation handles belong to the owner. Workers receive a separate [request context](sources.md).

For a custom pump, call `advance()` on the owner thread. It processes completions and deadlines, dispatches waiting requests as capacity permits, then runs at most one posted callback. Its return value reports a data revision change during the turn or a callback that ran. A direct binding can change the revision before the turn starts.

Use `nextWaitNanos()` to determine when work is due. Zero means immediate work and `Long.MAX_VALUE` means no scheduled deadline. Install a nonblocking, thread-safe `wakeup` callback that returns normally. A wakeable screen uses `screen::wake` so a worker can interrupt an idle wait without running application code.

## Session limits

| Resource | Limit | Behavior at capacity |
| --- | ---: | --- |
| Scalar reads | 8 | `resource()` throws `IllegalStateException`. |
| Active dispatches | 2 | Additional requests enter the pending queue. |
| Pending requests | 4 | A further read reports `BUSY`. A write receives a `BUSY` handle. |
| Posted callbacks | 16 | `post` returns false. |
| Page reservations | 6 | A new page request can return null. An existing matching page can still be shared. |
| Mutation guards | 4 | A new guarded operation receives a `BUSY` handle. |
| Read deadline | 3 seconds | The read reports `TIMEOUT`. |
| Mutation deadline | 5 seconds | A queued action is cancelled before dispatch. A dispatched action can become `UNKNOWN`. |

Reads, pages and mutations share dispatch and queue capacity. Deadlines start at admission and include time spent waiting. A worker that has yet to terminate can keep an active slot after its logical deadline.

On the owner thread, `metrics()` reports active work, pending requests, live deadlines, posted callbacks, guards and cumulative terminal transitions. Compare `active()` with `timers()` when investigating abandoned work. A finished request can still be active while it has no live deadline. After close, `metrics()` returns the final accounting snapshot.

### Directory storage lifetime

`Read.load(query, source, Duration)` selects a positive deadline of at most one hour for that request. The session defaults still apply to ordinary reads. `Resources.releaseOnRetirement(Runnable)` reserves an owner handle for a worker cleanup. Closing that handle, retiring its scope or closing the session submits the operation once. At most eight reservations, including unfinished cleanups, share one serial drain on the existing worker executor. Exhaustion returns null. A release must be independent of UI state. Closing a handle does not wait for storage operations.

Directory retirement invalidates the listing immediately. The cleanup worker waits for active capture, sorting or page work to leave the storage critical section before closing the store. A timeout or cancellation can therefore leave storage charged until the worker finishes. The [store's reference queue](../spill-store.md#abandoned-ownership) handles abandoned owners during later storage work. It uses no additional session worker or cleanup reservation.

## Change authorization scope

Call `scope(newIdentity)` on the owner thread when the authorization identity changes. A different identity clears reads, page demand and selections, abandons outstanding work for the old scope and discards queued updates. The controller increments `epoch()` so views can recognize invalidated state. Passing the same identity has no effect.

A source failure categorized as `UNAUTHORIZED` or `FORBIDDEN` also invalidates the scope. Check `denied()` before offering data operations. After the application establishes a new authorization identity, pass that distinct identity to `scope`. The controller does not authenticate users or grant permission.

Closing the controller stops admission, clears subscriptions and abandons work. It does not wait for adapters. Resolve uncertain writes before ending the session or retain the information necessary for reconciliation outside the controller.
