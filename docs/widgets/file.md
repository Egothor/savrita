# File picker

=== "Modern Dark"

    ![File picker in the widget gallery, Modern Dark](../assets/screens/parts/file.webp)

=== "Modern Light"

    ![File picker in the widget gallery, Modern Light](../assets/screens/parts/file-light.webp)

=== "Retro"

    ![File picker in the widget gallery, Retro](../assets/screens/parts/file-retro.webp)

Use an application-owned directory service. The picker accepts opaque keys and passes the chosen entry to your callback.

```java
import java.util.*;
import java.util.concurrent.CompletableFuture;
import org.egothor.savrita.data.*;
import org.egothor.savrita.ui.*;

List<FilePicker.Entry> files = List.of(
        new FilePicker.Entry("Daily.csv", "daily", false),
        new FilePicker.Entry("Weekly.csv", "weekly", false));
String[] chosen = {"No file selected"};
FilePicker picker = new FilePicker(data, "reports-key", "Reports",
        (key, context) -> Source.Work.direct(CompletableFuture.completedFuture(files)),
        file -> chosen[0] = file.name());
Node browser = Node.rows("browser",
        Node.leaf("file", picker),
        Node.leaf("selection", Controls.status(() -> chosen[0])).size(1, 1, 0));
```

The example supplies a flat listing. A directory-aware source uses the request key to return the appropriate immutable list. Import `org.egothor.savrita.data.Source` and `java.util.concurrent.CompletableFuture`. Use the same `Resources` controller as the timed session.

The constructor starts loading the initial directory. Each `Entry(name, key, directory)` has a display name and opaque application key, both nonblank and at most 128 UTF-16 units. The directory flag controls activation. Supply at most 256 entries. A larger response produces **Too many entries** and the picker exposes no selectable rows.

The first row displays the directory and load status. Up, Down, Home, End, Page Up and Page Down navigate a ready listing. Enter or a click opens a directory or passes a file to the acceptance callback on the UI thread. Backspace returns to the preceding directory. The picker retains up to 16 parent directories. A scope change clears navigation and prevents further interaction with the old listing. Closing the picker disposes its read resource.

![The Archive listing with its parent highlighted](../assets/screens/parts/file-parent.webp)

The first real entry starts under the cursor when available. The first listing row is `..` whenever a known parent exists. Press Home or move up to it, then Enter, or click the row. Backspace returns directly. The parent is the only row in an empty child. During loading, use Backspace or click the parent. The root has no parent row. The picker uses the same directory request for all three routes. The parent has no file key, never reaches the acceptance callback and does not count towards the 256 source entries.

The modern header shows the current caption first, then status and a breadcrumb. The original constructor uses Home for the root. Supply a separate public caption to display a different name. Each additional caption comes from a directory the user opened. A triangle identifies a directory and a dot identifies a file. The amber preview follows the highlight. A green check marks the accepted file in its directory. The focus marker identifies keyboard focus. A minus marks disabled rows. ASCII uses `+`, `.`, `>` and `*` for directories, files, previews and accepted files. The legacy catalogue keeps `>` and `/` with the original directory heading.

A successful empty listing shows **Empty**. A retained stale result cannot be activated. If a child directory fails, press Backspace to return to its parent. After an initial failure or a scope change, correct the source or restore access and replace the picker. The old picker retains its original scope.

## Observe navigation and acceptance

```java
String[] help = {"Loading reports"};
Observation.Subscription subscription = picker.observe(change -> {
    if (change.kind() == FilePicker.Kind.LISTING) {
        help[0] = change.after().status() == FilePicker.Status.READY
                ? "Enter selects a report" : "Reports unavailable";
    }
});
```

Read `picker.state()` for the last adopted state. Registration has no replay. The constructor starts the first request before registration. A directory change emits `REQUESTED` with the read generation. The owner adopts the current completion during update or before interaction. It emits `RESOLVED` for a ready or empty directory and `FAILED` for a failed or oversized response. Superseded completions produce no outcome. The outcome precedes `LISTING` and `HIGHLIGHT` when those states differ. A click that moves the cursor reports the highlight before the activation.

`SELECTED` follows a successful return from the existing callback, once per activation, including repeat confirmation. An exception propagates from the callback and reports `ACCEPT_FAILED` without changing the last accepted identity. A callback that closes the picker retires its subscriptions. The picker has no separate cancellation or retry action.

Each change carries the picker, attachment when available, cause and bounded before and after states. These states carry the directory, generation, status, highlighted entry (null on the parent) and accepted file identity with its directory. Supply stable opaque IDs within each directory. Keep private paths and credentials out of keys. Observers receive no display names, listing contents or exception messages.

Register and close on the UI thread. Closing the subscription is idempotent. Detach and close retire registrations. Delivery uses registration order and a stable dispatch snapshot. Changes from an observer queue behind the current event. The framework isolates runtime listener failures and bounds reentrant mutations. Observers cannot consume input. Painting, focus changes and unchanged cursor positions generate no file events.

Create `Resources data = new Resources("reports")` on the owner thread before constructing the picker. With focus on the picker, press Down then Enter to display Weekly.csv in the status row. Validate the selected key in the service before opening a file.

## Recover the initial listing

```java
var replacement = new FilePicker(data, "reports-key", "Reports",
        (key, context) -> Source.Work.direct(CompletableFuture.completedFuture(files)),
        file -> chosen[0] = file.name());
root.replace("file", Node.leaf("file", replacement));
```

The root closes the previous view. Use a fresh picker with the current controller and clear the displayed choice if the scope changed. Keep authorization checks in the directory service.

## States, listeners and transitions

Entry highlight and committed key are independent. Backspace loads a known parent. An empty listing, oversized listing, error, cancellation or stale listing cannot activate an entry. The viewport counts the parent. Current adoption and viewport changes occur on the owner thread. The observer never initiates a read.

**Registration** `FilePicker.observe`, `FilePicker.observeViewport`. See the exact signatures, event fields and Java examples in [File picker](../listeners-collections.md#file-picker), [Choice highlights, membership and viewports](../listeners-fields.md#choice-highlights-membership-and-viewports). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Ready --> Loading : enter authorized child or return to parent / REQUESTED then LISTING
    Empty --> Loading : return to parent / REQUESTED then LISTING
    Failed --> Loading : return to parent / REQUESTED then LISTING
    Loading --> Loading : return while pending / REQUESTED without LISTING
    Loading --> Ready : adopt current entries / RESOLVED then LISTING
    Loading --> Empty : adopt empty result / RESOLVED then LISTING
    Loading --> TooMany : adopt excess / FAILED then LISTING
    Loading --> Failed : adopt error / FAILED then LISTING
    Loading --> Stale : stale snapshot / FAILED if failed then LISTING
    Loading --> Cancelled : adopt cancelled read / LISTING
    Loading --> Retired : scope loss / delivery suppressed
    TooMany --> Loading : return to parent / REQUESTED then LISTING
    Stale --> Loading : return to parent / REQUESTED then LISTING
    Cancelled --> Loading : return to parent / REQUESTED then LISTING
    Stale --> Ready : adopt fresh entries / RESOLVED then LISTING
    Ready --> Retired : scope loss / delivery suppressed
```

```mermaid
stateDiagram-v2
    Highlighted --> Highlighted : move to different entry / HIGHLIGHT
    Highlighted --> Parent : Home or Up to parent / HIGHLIGHT with null key
    Parent --> Loading : Enter when settled or click / REQUESTED then LISTING if changed
    Highlighted --> Highlighted : file callback returns with picker live / SELECTED
    Highlighted --> Retired : callback closes picker / no SELECTED
    Highlighted --> Highlighted : callback throws with picker live / ACCEPT_FAILED
```
