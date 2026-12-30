# Open, Save and document lifetime

A `DocumentFiles` controller connects one ordinary `DocumentEditor` to its application and the same session's `Resources`. Supply a trusted absolute local directory. With a suffix such as `.txt`, the chooser accepts names ending in that exact case-sensitive suffix. It never adds an extension.

Import `org.egothor.savrita.ui.*`, `org.egothor.savrita.data.Resources` and `java.nio.file.Path`. Use the session's `Resources resources` and the authorized `Path directory`. The [standalone editor](documents.md#standalone-editor) shows the enclosing resource and application lifetime.

```java
DocumentEditor editor = new DocumentEditor();
Application app = Application.canvas(Node.leaf("text", editor), "text");
DocumentFiles files = new DocumentFiles(app, resources, editor, directory, ".txt");
app.onExit(files::exit);
files.observe(change -> {
    if (change.after().phase() == DocumentFiles.Phase.UNKNOWN) {
        // Show an unresolved save and ask the operator to establish its outcome.
    }
});
```

Use `Application.run(Screen.Timed, Resources)` with the same resources. A standalone root can use `new DocumentFiles(root, resources, editor, directory)` and the application's own exit policy. The attached editor calls `files.update()` during layout. Standalone callers advance resources and call `update()` on the owner thread. Closing the editor retires the controller. On a window, route user dismissal through `window.onDismiss(() -> files.closeDocument(window::close))`.

![Modern Dark Open chooser with directory and filename](assets/screens/documents/dark-open.webp)

See <a href="../javadoc/core/org/egothor/savrita/ui/DocumentFiles.html#choose(org.egothor.savrita.ui.DocumentFiles.Mode,java.util.function.Consumer)">DocumentFiles.choose</a> and the [standalone editor](documents.md#standalone-editor). The chooser uses the current application theme and the picker glyph fallback. It is an owned dialog reached through the controller. Use direct Java for the file grant and callbacks.

## Dialog configuration

| API | Required inputs, defaults and changes |
| --- | --- |
| `DocumentFiles(application, resources, editor, directory)` or `DocumentFiles(root, resources, editor, directory)` | One ordinary editor, live owner, session resources and a normalized absolute default-filesystem directory up to 4,096 UTF-16 units. The grant is fixed. The root overload requires caller-managed exit and resource advancement. |
| `DocumentFiles(application, resources, editor, directory, extension)` | Empty suffix by default. A nonempty suffix starts with a dot and must be a valid filename component. Match is case-sensitive. Invalid grants or suffixes raise IllegalArgumentException. A second controller on the editor raises IllegalStateException. |
| `admit(Predicate<byte[]>)` | Optional startup check, absent by default. Install once before the first operation. Inspect borrowed bytes without retaining or modifying them. Rejection preserves the editor and binding. |
| `listingOptions(FilePicker.Options)` | Defaults to the JVM temporary root, 256 resident records, 16 MiB RAM, 1 GiB disk and the session read deadline. Configure between chooser requests. Resident records range from 1 to 256. An explicit deadline must be positive and at most one hour. |
| `choose(Mode, Consumer<Optional<Target>>)` | Required OPEN or SAVE_AS and callback. No default. Cancellation returns an empty result. Use an accepted target with the issuing controller before another request. |
| `open()`, `save()`, `saveAs()` | Initially untitled. Open and Save As request a target. Save uses the existing binding if present. An existing replacement target requires consent. |
| `state()`, `path()`, `busy()`, `cancel()` | Inspect the live operation, optional binding and work in flight. Cancel a pending read or dialog, or request cancellation before publication. A committed write retains its outcome. See [observations](#observations) and [write recovery](#document-decisions). |

The chooser inherits the current theme and glyph profile. The [picker storage policy](widgets/file.md#storage-policy) gives the finite budget and deadline details. Use the same owner thread for configuration, actions and subscription removal.

## Choosing a target

![Modern Dark Save As with the filename field](assets/screens/documents/dark-save-as.webp)

![Modern Dark overwrite confirmation](assets/screens/documents/dark-overwrite.webp)

Call `open()`, `save()` or `saveAs()`. Save uses the bound destination or asks for one when untitled. Save As always asks. The chooser displays the directory relative to the grant, labeled Documents. Tab moves between the list, filename and actions. Enter on a directory or a click opens it. Select `..` or press Backspace in the list to go up. Enter on a file or a click selects it. Type a filename in the field and press Enter or use the action bar. Escape dismisses the active modal. A conflicting, invalid or inaccessible name leaves the field available for correction. A higher modal blocks programmatic cancellation or closure until dismissed. If the grant expires under a higher modal, access ends immediately and retirement waits for the barrier to clear. Declining overwrite returns to the chooser.

The worker publishes eligible entries as it discovers them. The picker shows a running count and a spinner during discovery and sorting. It keeps parents first, followed by directories and files. The default 256-record threshold triggers temporary compressed storage. The depth limit remains 16. The extension policy applies before capture. The **Filter** field narrows the captured names without another directory scan. The **File** field accepts a direct name. Press D in the listing for Details and N, S or M for sorting. See the [picker guide](widgets/file.md#details-and-sorting).

Configure `files.listingOptions(FilePicker.Options)` before opening the chooser to set its resident threshold, storage quotas, temporary parent and deadline for enumeration, sorting and page requests. The local adapter supports a stable JDK Unix device and inode identity or a scalar provider key. The subsequent open and publication checks retain the actual provider key. A provider with an unsupported key fails explicitly.

Filenames are single components of at most 128 UTF-16 units. Blank names, dot components, separators, controls, format characters, reserved `.savrita-` names and malformed Unicode are rejected. Only eligible files and directories appear. A path is limited to 4,096 UTF-16 units. Names are checked again by the worker.

Type a known filename in **File** and press Enter while the directory loads, during sorting or after the listing reaches its quota. The worker checks the parent directory and the exact target independently of the filter and listing progress. A missing row tells you nothing about whether the file exists. Selecting a displayed file also requires its captured identity, timestamp, size and permissions to match fresh attributes.

Open requires a readable, supported file. Save As asks for explicit overwrite consent for an existing destination. For a new name, the worker must confirm that the authorized parent is writable and the target is absent. Publication still checks the target again and protects a new file against clobbering.

Editing the name, navigating, sorting or changing the filter cancels a pending check. A listing failure other than quota exhaustion invalidates a pending check or overwrite decision. The chooser dismisses an invalid confirmation after any higher modal closes. Use Backspace to return to a parent or Escape to cancel and reopen the chooser. Scope expiry, dismissal and completion discard the chooser’s listing metadata.

For selection alone, use `choose(DocumentFiles.Mode, Consumer<Optional<DocumentFiles.Target>>)`. Explicit cancellation or dismissal delivers an empty result. Controller retirement drops the outstanding callback. A present target includes its inspected version and applicable consent. Use `open(Target)` or `saveAs(Target)` on its issuing controller before another request. `Target.path()` and `DocumentFiles.path()` explicitly expose the authorized path. Selection does not open or save document content.

```mermaid
stateDiagram-v2
    [*] --> Pick: choose and admit / PICK
    [*] --> Failed: resource or window admission fails / FAILED
    Pick --> Pick: directory or parent / listing generation changes
    Pick --> Pick: arrow or pointer changes entry / HIGHLIGHT
    Pick --> Pick: unchanged active entry / silent
    Pick --> Pick: first or further batch / PROGRESS and changed listing or highlight
    Pick --> Check: typed name during loading or sorting / CHECK
    Pick --> Pick: listing adoption / RESOLVED or FAILED then LISTING
    Pick --> Pick: sort or filter captured names / SORT or FILTER
    Pick --> Pick: layout or page changes / PRESENTATION or PAGE
    Pick --> Check: typed name after quota exhaustion / CHECK
    Check --> Pick: sort or filter invalidates validation / PICK
    Pick --> Pick: navigate during discovery / SUPERSEDED then REQUESTED
    Pick --> Check: listed file activation / CHECK then SELECTED milestone
    Pick --> Pick: filename changed / validity and name revision
    Pick --> Pick: invalid name or unavailable listing / FAILED or listing status
    Pick --> Pick: no eligible command or unchanged name / silent
    Pick --> Check: typed name in ready or empty listing / CHECK
    Check --> Pick: edit or navigation / PICK
    Check --> Check: more entries in same generation / PROGRESS
    Check --> Pick: listing timeout or failure / FAILED then LISTING
    Check --> Pick: invalid target or stale version / FAILED or CONFLICT
    Check --> Pick: post or confirmation admission denied / FAILED
    Check --> Check: submitted name installed from listing / name revision
    Check --> Check: pending worker or posted result / silent
    Check --> Selected: readable Open target or verified absent save target / SELECTED
    Check --> Overwrite: existing destination / OVERWRITE
    Overwrite --> Overwrite: more entries in same generation / PROGRESS
    Overwrite --> Pick: listing fails / invalidate confirmation
    Overwrite --> Pick: deny or dismiss / DECLINED
    Overwrite --> Selected: affirm / SELECTED
    Pick --> Cancelled: cancel or dismiss / CANCELLED
    Check --> Cancelled: cancel or dismiss / CANCELLED
    Overwrite --> Cancelled: cancel controller / CANCELLED
    Pick --> Pick: higher modal blocks cancellation or retirement / silent
    Check --> Check: higher modal blocks cancellation or retirement / silent
    Check --> Check: higher modal covers completed validation / defer silently
    Overwrite --> Overwrite: higher modal blocks cancellation or retirement / silent
    Pick --> Retired: close or grant expires / CLOSED
    Check --> Retired: close or grant expires / CLOSED
    Overwrite --> Retired: close or grant expires / CLOSED
    Selected --> [*]: callback with target before listener delivery
    Cancelled --> [*]: callback with empty result before listener delivery
    Failed --> [*]: empty callback on admission failure
    Retired --> [*]: release without callback
```

## Document decisions

![Modern Dark dirty document decision with Save, Discard and Cancel](assets/screens/documents/dark-dirty.webp)

New, Open, Close and Exit prompt for Save, Discard or Cancel while dirty. Discard authorizes the pending request. It leaves the original content intact until an actual replacement or close. Cancel aborts the request. With Save, failure, cancellation, uncertainty or a newer dirty edit aborts the destructive continuation. An ordinary save keeps undo and redo. A successful New or Open resets history and installs the new baseline. A failed or stale read preserves the prior document and target.

```mermaid
stateDiagram-v2
    [*] --> Ready: untitled editor / IDLE
    Ready --> Decision: destructive request while dirty / DECIDE
    Ready --> Ready: no pending operation and cancel / silent
    Ready --> Ready: initial dialog or resource refused / FAILED
    Ready --> Destination: Save As or untitled Save / PICK
    Ready --> Writing: save with accepted destination / WRITING
    Decision --> Ready: cancel or revision changed / CANCELLED
    Decision --> Decision: higher modal blocks cancellation or retirement / silent
    Decision --> Request: discard / continue original request
    Ready --> Request: clean destructive request / proceed
    Decision --> Destination: save untitled / PICK
    Decision --> Writing: save bound target / WRITING
    Destination --> Writing: accept same document / SELECTED then WRITING
    Destination --> Ready: cancel or changed identity / CANCELLED
    Destination --> Ready: admission failure / FAILED
    Writing --> Request: committed and clean with continuation / COMMITTED
    Writing --> Ready: continuation queue full after save / COMMITTED then FAILED
    Request --> Ready: queued continuation invalidated / CANCELLED
    Writing --> Ready: ordinary save committed / COMMITTED
    Writing --> Ready: committed with later edits / COMMITTED and dirty
    Writing --> Ready: known failure or cancellation / abort
    Writing --> Ready: superseded identity / STALE
    Writing --> Unknown: uncertain publication / UNKNOWN
    Unknown --> Ready: reconcile after termination / COMMITTED or FAILED or STALE
    Unknown --> Unknown: repeated update without change / silent
    Request --> Ready: new document / COMMITTED
    Request --> Reading: open with current selection / READING
    Request --> Ready: revision changed before reading / CANCELLED
    Request --> Ready: read admission denied / FAILED
    Reading --> Ready: current lossless load / COMMITTED
    Reading --> Ready: stale or rejected load / CANCELLED or FAILED or CONFLICT
    Request --> Ready: selection cancelled / CANCELLED
    Request --> Closing: close callback or exit / COMMITTED
    Closing --> Closed: detach / CLOSED
    Ready --> Closed: controller retirement / CLOSED
    Decision --> Closed: controller retirement / CLOSED
    Destination --> Closed: controller retirement / CLOSED
    Reading --> Closed: controller retirement / CLOSED
    Writing --> Closed: retire during write / actual outcome then CLOSED
    Unknown --> Closed: retire unresolved / CLOSED
    Closed --> [*]: release / silent
```

The diagrams show logical decisions. A clean save queues the continuation on the owner through Resources.post. The next owner turn checks the request, grant, revision, dirty flag and modal barrier before proceeding. A full queue aborts the continuation after the save. The controller reports SAVE with COMMITTED first, then the original operation with FAILED or CANCELLED if the continuation cannot run. Test `files.busy()` when enabling file commands. This passive query remains true during the interval between a committed save and a queued continuation. Explicit cancellation can also abandon a queued continuation. A higher modal defers pending validation and grant retirement until the dialog is uncovered. Request and Closing are continuation steps, while Ready permits a new request. An adopted replacement clears any old binding before rebinding the new target. A normal save captures exact UTF-8 bytes for one revision, up to 4 MiB. The editor preserves its BOM, line-ending convention, final newline and trailing spaces. A successful write adopts the snapshot as its baseline. Later edits remain dirty if they differ. EOF and fatal session cleanup can terminate without a save.

## Local storage boundary

Use a trusted local directory with stable ancestors and no hostile namespace mutation. The worker checks each directory component without following links and requires a regular file with a usable file key. It checks access and compares identity, size, last modification time and available POSIX permission bits. Changes invisible to this metadata can escape detection. These checks cannot provide a sandbox or portable compare-and-swap against concurrent writers. Filesystem aliases and hard links require the same trust.

Open checks the file before and after the bounded read. Save stages complete bytes in the same directory with exclusive creation, closes the channel and checks the target again immediately before publication. Where available, channel creation uses a secure directory stream. New files require a no-clobber hard link. Replacement requires atomic move and preserves POSIX permission bits. Ownership, ACLs, extended attributes and other metadata can change. Unsupported publication fails without a destructive fallback. Atomic visibility provides no crash-durability guarantee. Final target-version validation and atomic replacement are separate operations, not an atomic compare-and-swap. Coordinate independent external writers to avoid a change between validation and replacement.

```mermaid
stateDiagram-v2
    [*] --> Pending: save snapshot / WRITING
    Pending --> CancelPending: cancel / CANCELLING
    Pending --> Pending: queued or running / silent
    Pending --> Retired: retire / actual outcome then CLOSED
    Pending --> Conflict: version changed or collision / CONFLICT
    Pending --> Failed: staging or unsupported publication / FAILED
    Pending --> Committed: successful publication / COMMITTED
    Pending --> Stale: published after new document / STALE
    Stale --> [*]: preserve current buffer and destination
    Pending --> Unknown: ambiguous result or timeout / UNKNOWN
    CancelPending --> Cancelled: cancellation before publication / CANCELLED
    CancelPending --> Committed: publication completed / COMMITTED
    CancelPending --> Stale: superseded identity / STALE
    CancelPending --> Unknown: outcome uncertain / UNKNOWN
    CancelPending --> Failed: known failure / FAILED
    CancelPending --> Conflict: known conflict / CONFLICT
    CancelPending --> Retired: retire / actual outcome then CLOSED
    Unknown --> Unknown: late cleanup failure / updated cleanup flag
    Unknown --> Unknown: unchanged update or cancel / silent
    Unknown --> Retired: retire unresolved / CLOSED
    Unknown --> Committed: authoritative success and recorded identity / reconcile true
    Unknown --> Failed: authoritative failure / reconcile false
    Unknown --> Stale: confirmed success for former document / STALE
    Committed --> [*]: baseline and target adoption
    Failed --> [*]: preserve buffer
    Conflict --> [*]: preserve buffer
    Cancelled --> [*]: preserve buffer
    Retired --> [*]: release local handle / silent
```

An unresolved save blocks a new file operation. Direct editor adoption during a pending write changes document identity. Publication of the old snapshot then reports STALE and cannot bind the new document. After local termination, call `reconcile(boolean committed)` only with independent evidence of the outcome. Confirmed success requires a recorded post-publication identity. An unresolved save never retries or restarts a destructive continuation. Cleanup removes only an owned staging file. A cleanup failure is reported separately, including a late failure while the write remains unresolved. Revocation or closure retires the controller and can leave an unresolved resource guard for the original scope.

## Observations

`Observation.Subscription observe(Consumer<DocumentFiles.Change> listener)` uses the editor's typed owner delivery. Registration does not replay a state or fetch data. Close the subscription to remove it. Each committed transition carries the immutable before and after values, including the original cause. Nested changes follow the current notification in FIFO order. A failing listener is isolated. The controller retires on detachment, closure or resource scope expiry. A retired controller rejects new requests. A passive caption, paint, repeated idle update or redundant cancellation produces no notification. A completed write awaiting adoption is resolved before explicit controller closure. Retirement abandons any dependent continuation.

```java
record Change(DocumentFiles source, Observation.Target target, State before, State after, Observation.Cause cause)
record State(Operation operation, Phase phase, long sequence, long revision,
             long binding, boolean bound, boolean cleanupFailed, FilePicker.Status listing,
             long listingGeneration, long nameRevision, boolean validName)
```

`Observation.Subscription observePicker(Consumer<DocumentFiles.PickerChange> listener)` exposes listing and selection milestones with the same registration and retirement rules. It carries the original picker cause and opaque identities. The picker can report its own SELECTED while the controller is still checking the name. Only the controller's SELECTED accepts the target. An expired grant suppresses queued picker events.

```java
record PickerChange(DocumentFiles source, Observation.Target target, FilePicker.Kind kind,
                    FilePicker.State before, FilePicker.State after, Observation.Cause cause)
```

`Observation.Subscription observeListing(Consumer<DocumentFiles.ListingChange> listener)` relays the chooser’s listing counters, layout, sort and filter settings. The actual filter text and paths remain private. Registration is silent. The controller retires the subscription with its existing channels.

```java
record ListingChange(DocumentFiles source, Observation.Target target, FilePicker.Kind kind,
                     FilePicker.Listing before, FilePicker.Listing after, Observation.Cause cause)
```

D06 covers lifecycle decisions and binding, D08 covers listing and filename validity, selection and overwrite responses, and D09 covers I/O and reconciliation. The sequence identifies the request, while revision identifies the captured document. The listing generation identifies the current directory request. The controller carries no paths, names, contents or exceptions in its event values. The [file picker](widgets/file.md) owns listing highlights and viewport changes. The controller forwards listing and highlight milestones, including PROGRESS and SUPERSEDED. The private picker displays the running count. Its progress state exposes the current directory and generation. The internal viewport is local to the picker. The [window](widgets/window.md) owns focus and exposure. The editor owns dirty and history transitions. A pure storage check has no independent subscription.

