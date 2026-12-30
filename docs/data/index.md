# Data and live updates

Savrita keeps presentation state on the UI thread. A session can display a local value immediately, delegate a read to a worker, or request only the rows visible in a collection. The same session can receive updates from another thread and guard a write while its outcome remains uncertain.

## Dispatch operations

Start with the queue monitor to set up the shared launcher. Each exercise runs interactively in a terminal or produces a scripted 120 × 50 SVG capture. The fixtures are independent. The guides describe the service contracts needed to connect them to a production system.

| Operator task | Guide |
| --- | --- |
| Distinguish a busy queue from an interrupted feed | [Monitor a dispatch queue](monitoring.md) |
| Create, inspect, edit and remove a route | [Maintain a route directory](crud.md) |
| Confirm an acknowledgement and recover a lost reply | [Acknowledge an incident](control.md) |

## API guides

| Task | Guide |
| --- | --- |
| Capture compressed objects with a bounded lifetime | [Temporary storage](../spill-store.md) |
| Order records and browse indexed results | [External sorting](spill-records.md) |
| Choose a direct binding or an asynchronous read | [Resources and the session lifecycle](resources.md) |
| Handle HTTP errors and validate a bounded response | [Loopback HTTP exercise](sources.md#exercise-a-loopback-http-read) |
| Implement a worker adapter and handle deadlines | [Source contracts](sources.md) |
| Jump to the end of ten million records | [Indexed table exercise](collections.md#inspect-the-last-seven-rows) |
| Display a large table, list or tree | [Page sources and virtual collections](collections.md) |
| Confirm a write without submitting it twice | [Guarded mutations](mutations.md) |
| Connect a subscription or timer to the UI | [Live delivery](live.md) |
| Preserve event history across coalesced updates | [Worker notification exercise](live.md#test-a-burst-of-worker-notifications) |
| Compare local and HTTP behavior in a sample application | [Workbench demonstration](workbench.md) |

## Choosing an API

Use the types in `org.egothor.savrita.data` for reads and mutations. The `Virtual` and `Live` classes belong to `org.egothor.savrita.ui`.

| Input | API | What the UI observes |
| --- | --- | --- |
| An immutable value already available on the UI thread | `Resources.Read.bind` | A ready snapshot before the call returns |
| A request that can block or finish asynchronously | `Resources.Read.load` with a `Source` | A sequence of snapshots published by the owner |
| Rows addressed by offset or continuation token | `Virtual` with a `PageSource` | A bounded viewport and a shared selection key |
| A change to a selected record | `Resources.mutate` | A handle whose outcome can require reconciliation |
| An external notification or periodic tick | `Live.watch` or `Live.every` | The latest pending value or a coalesced tick |

One `Resources` controller serves one UI session. Its read, page and mutation limits apply across all panes. A view that abandons a request can stop showing the result while the worker still occupies capacity. The distinction matters when diagnosing a slow adapter or deciding whether a write can be retried.
