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

Resources data = new Resources("reports");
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
Root root = new Root(browser, "file", 32, 6, org.egothor.savrita.style.Theme.modernDark());
```

The example supplies a flat listing. Treat the two streamed examples as alternatives to the initial picker. Use the same imports, controller, files and callback state. Attach only the selected variant. A directory-aware source uses the request key to return the appropriate immutable list. Import `org.egothor.savrita.data.Source` and `java.util.concurrent.CompletableFuture`. Use the same `Resources` controller as the timed session.

The constructor starts loading the initial directory. Each `Entry(name, key, directory)` has a display name and opaque application key, both nonblank and at most 128 UTF-16 units. The directory flag controls activation. The original list source receives one caller-owned immutable list. Small lists retain caller order. Larger responses are captured on a worker and presented in indexed pages. Use a streaming source to bound the provider’s own memory.

The first row displays the directory and load status. Up, Down, Home, End, Page Up and Page Down navigate a ready or partial listing. Enter or a click opens a directory or passes a file to the acceptance callback on the UI thread. Backspace returns to the preceding directory. The picker retains up to 16 parent directories. A scope change clears navigation and prevents further interaction with the old listing. Closing the picker disposes its read resource.

![The Archive listing with its parent highlighted](../assets/screens/parts/file-parent.webp)

The first real entry starts under the cursor when available. The first listing row is `..` whenever a known parent exists. Press Home or move up to it, then Enter, or click the row. Backspace returns directly. The parent is the only row in an empty child. During loading, use Backspace or click the parent. The root has no parent row. The picker uses the same directory request for all three routes. The parent has no file key, never reaches the acceptance callback and does not count towards the discovered entries.

The modern header shows the current caption first, then status and a breadcrumb. The original constructor uses Home for the root. Supply a separate public caption to display a different name. Each additional caption comes from a directory the user opened. A triangle identifies a directory and a dot identifies a file. The amber preview follows the highlight. A green check marks the accepted file in its directory. The focus marker identifies keyboard focus. A minus marks disabled rows. ASCII uses `+`, `.`, `>` and `*` for directories, files, previews and accepted files. The legacy catalogue keeps `>` and `/` with the original directory heading.

A successful empty listing shows **Empty**. A retained stale result cannot be activated. The progressive picker uses its directory service during discovery and its captured records for later sorting and filtering. If a child directory fails, press Backspace to return to its parent. A scope change requires a fresh picker with the current grant.

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `FilePicker(data, root, source, accept)` | Required controller, directory key, source and file callback. The localized default heading is Home in English. |
| `FilePicker(data, root, caption, source, accept)` | Supply a separate public caption. Blank or overlong keys and captions raise IllegalArgumentException. Null arguments fail. |
| `progressive(data, root, caption, source, accept)` | The worker publishes Entry records. Default storage policy. No metadata required. |
| `browse(data, root, caption, source, options, accept)` | Publish Metadata records. File size in bytes must be nonnegative or null. Directory size must be null. A null Instant means unknown. |
| `presentation(Presentation)` | LIST initially. Switch to DETAILS without a new directory request. |
| `sort(Column, boolean)`, `filter(String)` | NAME ascending and no filter initially. Choose NAME, SIZE or MODIFIED. The filter accepts 0–128 units. Use the empty string to clear it. |
| `state()`, `listing()`, `discovered()` | Read adopted navigation, visible results and discovered count without requesting a new listing. |

Use the direct picker for an application-owned directory service. The [document file dialogs](../document-files.md) provide a complete open and save flow.

## Progressive listings

![Modern Dark directory listing with a partial page during discovery](../assets/screens/directory/dark-partial.webp)

Use the progressive factory when a worker can publish entries as it discovers them. This example uses the same flat listing and callback as above.

```java
FilePicker progressive = FilePicker.progressive(data, "reports-key", "Reports",
        (key, context, publish) -> {
            for (FilePicker.Entry entry : files) {
                if (context.cancelled()) {
                    return;
                }
                publish.accept(entry);
            }
        }, file -> chosen[0] = file.name());
```

`void FilePicker.DirectorySource.enumerate(String directory, Source.Context context, Consumer<FilePicker.Entry> publish) throws Exception` runs on a worker. Resolve the supplied directory key under the current grant. Publish each entry once with a stable key unique within its directory. Use the consumer only on that worker during the call. Check cancellation while enumerating and release any directory stream before returning. Report a failed enumeration by throwing. The picker adopts results on the owner thread. The default resident threshold is 256 records. The next record spills the capture to private temporary storage. It remains eligible for selection.

### Details and sorting

![Modern Dark directory listing with file details visible](../assets/screens/directory/dark-details.webp)

Use `FilePicker.browse` for typed metadata. Supply a nullable byte count for a file and an optional `Instant`. Directory sizes are unknown. A question mark represents an unknown attribute. Time displays in UTC. Names containing tabs or line breaks retain their original identity. The picker shows escaped whitespace.

```java
FilePicker reports = FilePicker.browse(data, "reports-key", "Reports",
        (key, context, publish) -> {
            if (!context.cancelled()) {
                publish.accept(new FilePicker.Metadata(files.getFirst(), 1200L, java.time.Instant.EPOCH));
            }
        }, FilePicker.Options.defaults(), file -> chosen[0] = file.name());
reports.presentation(FilePicker.Presentation.DETAILS);
reports.sort(FilePicker.Column.SIZE, false);
reports.filter("*.csv");
```

With the picker focused, press **D** to switch List and Details. Press **N**, **S** or **M** to order by name, size or modification time. Repeat to reverse direction. Click a heading in Details for the same operation. The active heading has an arrow. Details uses the shared table column layout. Under 55 cells it drops Last Modified. Under 32 cells only Name remains. The document chooser provides a Filter field and an independent filename field. A literal substring matches case-sensitively. A leading asterisk selects a suffix. Clear the filter to show all eligible files. Directories remain visible.

The parent stays first, followed by directories and then files. Sizes compare as integers and times as instants. Unknown values sort last. Ascending name and opaque key break ties. While the provider runs, a tilde marks provisional discovery order. The first resident window appears immediately. Unfiltered navigation can request later pages from the appendable capture. An explicit sort or filter applies to the captured data. At completion the picker restores the selected key and anchors the top row where the two positions fit together. A move beyond the current page requests a bounded replacement. Enter waits for that page to be adopted.

### Storage policy

`FilePicker.Options(Path temporaryDirectory, SpillableObjectStore.Limits limits, Duration deadline)` selects a trusted local temporary root, budget and finite deadline. The picker applies the duration to each enumeration, sort and page request. A null temporary root uses the JVM temporary root. The default storage budget is 16 MiB RAM and 1 GiB disk. A custom policy requires 1–256 resident records and a positive deadline when supplied. A null deadline uses the session read deadline, which defaults to three seconds. Set a longer duration up to one hour for slower providers. Use a zero disk budget for RAM-only capture. Never spill confidential filenames to untrusted storage. Compression offers no confidentiality. Closing or changing scope retires the capture and schedules worker cleanup. See [object storage](../spill-store.md) and [external sorting](../data/spill-records.md).

| Status | What the user can do |
| --- | --- |
| `IDLE` | The old scope has retired or the picker closed. Create a fresh picker for a new grant. |
| `STALE` | A cached listing is visible. Refresh it before accepting a file. |
| `LOADING` | Wait for the first entry or return to a known parent. |
| `PARTIAL` | Navigate and activate admitted entries while discovery continues. |
| `READY`, `EMPTY` | Browse the completed listing or return from an empty child. |
| `SORTING` | The worker filters and orders the capture. The previous available rows remain usable. |
| `QUOTA` | The listing is explicitly incomplete. The retained prefix supports filtering, ordering and independent target checks. |
| `TIMEOUT`, `BUSY`, `UNAVAILABLE`, `FAILED` | The request could not finish. Retained entries are disabled. |
| `CANCELLED` | The request ended without a complete listing. |

[Loading, partial and completed directory views](../gallery.md#progressive-directory-listing) show the same request in each supported profile.

New provisional entries follow discovery order. The worker sorts the final capture. The highlight follows its key as rows move. A click uses the displayed entry even if a new batch moves that entry during activation. A partial listing can omit a file that already exists. Validate the selected key and current permissions before using it.

On the owner thread, `discovered()` returns the adopted discovery count without the parent. `listing()` reports the current visible count and sort settings. The header shows the count and an activity indicator while loading. Both source modes support `cancel()` for pending work and `refresh()` for a new request in the same directory. Backspace still returns to the preceding directory. A superseded worker cannot publish into the new listing.

## Observe navigation and acceptance

```java
String[] help = {"Loading reports"};
Observation.Subscription subscription = picker.observe(change -> {
    if (change.kind() == FilePicker.Kind.LISTING) {
        help[0] = switch (change.after().status()) {
            case LOADING -> "Loading reports";
            case PARTIAL, READY -> "Enter selects a report";
            case EMPTY -> "No reports";
            default -> "Reports unavailable";
        };
    }
});
Observation.Subscription listing = picker.observeListing(change ->
        System.out.println(change.after().visible()));
Observation.Subscription viewport = picker.observeViewport(change ->
        System.out.println(change.after().capacity()));
```

Read `picker.state()` for the last adopted state. Registration has no replay. The constructor starts the first request before registration. A directory change emits `REQUESTED` with the read generation. The owner adopts the current completion during update or before interaction. It emits `RESOLVED` for a ready or empty directory and `FAILED` for a failed or oversized response. Superseded completions produce no outcome. The outcome precedes `LISTING` and `HIGHLIGHT` when those states differ. A click that moves the cursor reports the highlight before the activation.

`SELECTED` follows a successful return from the existing callback, once per activation, including repeat confirmation. An exception propagates from the callback and reports `ACCEPT_FAILED` without changing the last accepted identity. A callback that closes the picker retires its subscriptions.

Each change carries the picker, attachment when available, cause and bounded before and after states. These states carry the directory, generation, status, highlighted entry (null on the parent) and accepted file identity with its directory. Supply stable opaque IDs within each directory. Keep private paths and credentials out of keys. Observers receive no display names, listing contents or exception messages.

Register and close on the UI thread. Closing the subscription is idempotent. Detach and close retire registrations. Delivery uses registration order and a stable dispatch snapshot. Changes from an observer queue behind the current event. The framework isolates runtime listener failures and bounds reentrant mutations. Observers cannot consume input. Painting, focus changes and unchanged cursor positions generate no file events.

Use the root and its controller in the same timed session. The session closes them on exit. With focus on the picker, press Down then Enter to display Weekly.csv in the status row. Validate the selected key in the service before opening a file.

## Recover the initial listing

```java
FilePicker replacement = new FilePicker(data, "reports-key", "Reports",
        (key, context) -> Source.Work.direct(CompletableFuture.completedFuture(files)),
        file -> chosen[0] = file.name());
root.replace("file", Node.leaf("file", replacement));
```

The root closes the previous view. Use a fresh picker with the current controller and clear the displayed choice if the scope changed. Keep authorization checks in the directory service.

Place the direct control in a generated region with [`@Part` and the region companion](table.md#generated-region). The control retains the same ownership and listeners.

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/FilePicker.html">FilePicker</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/FilePicker.Options.html">FilePicker.Options</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

Entry highlight and committed key are independent. Backspace loads a known parent. An empty listing, error, cancellation or stale listing cannot activate an entry. Quota exhaustion preserves the retained validated choices. The viewport counts the parent. Current adoption and viewport changes occur on the owner thread. The observer never initiates a read.

`Change(source, target, kind, before, after, cause)` carries directory, generation, status, highlighted and committed keys and the committed directory. `ListingChange` has the same envelope with listing snapshots. Its PROGRESS, PAGE, PRESENTATION, SORT and FILTER milestones track adopted data and layout. `ListViewportChange(target, before, after, cause)` reports first row, capacity and count after layout. The count includes the parent, excluding the header. Each returned handle can be closed early.

**Registration** `FilePicker.observe`, `FilePicker.observeViewport`, `FilePicker.observeListing`. See the exact signatures, event fields and Java examples in [File picker](../listeners-collections.md#file-picker), [Choice highlights, membership and viewports](../listeners-fields.md#choice-highlights-membership-and-viewports). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

### Streamed capture

```mermaid
stateDiagram-v2
    [*] --> Loading : construct / silent initial request
    Loading --> Partial : first discovery / PROGRESS then LISTING
    Partial --> Partial : more discoveries / PROGRESS
    Loading --> Empty : zero eligible records / RESOLVED then LISTING
    Partial --> Sorting : capture sealed while work pending / LISTING
    Partial --> Ready : result adopted in same turn / RESOLVED then LISTING
    Partial --> Empty : filter removes all rows / RESOLVED then LISTING
    Sorting --> Ready : sorted result / RESOLVED then LISTING
    Sorting --> Empty : filtered result empty / RESOLVED then LISTING
    Pending --> Quota : storage exhausted / FAILED then LISTING
    Pending --> Disabled : timeout busy unavailable or failed / FAILED then LISTING
    Pending --> Cancelled : cancel / LISTING
    Pending --> Loading : refresh or navigation / SUPERSEDED then REQUESTED
    Settled --> Loading : refresh or navigation / REQUESTED
    Settled --> Settled : cancel / silent
    Live --> Retired : scope expiry or close / silent
    Retired --> [*] : release / silent
```

Pending covers Loading, Partial and Sorting. Settled covers Ready, Empty, Disabled, Cancelled and Quota. Live includes both groups. A changed status adds LISTING. A changed active key adds HIGHLIGHT last. A short operation can deliver its first and final results in one owner turn. Disabled groups TIMEOUT, BUSY, UNAVAILABLE and FAILED. The former TOO_MANY enum member is retained for compatibility.

### Sorting, filters and paging

```mermaid
stateDiagram-v2
    Capturing --> Capturing : change filter or sort / FILTER or SORT
    Captured --> Sorting : new filter or order / FILTER or SORT then LISTING
    Sorting --> Sorting : newer request / SUPERSEDED then FILTER or SORT
    Sorting --> Sorting : changed anchor / relocate without sorting again
    Sorting --> Captured : current result / RESOLVED or quota FAILED
    Captured --> Captured : unchanged settings / silent
    List --> Details : switch / PRESENTATION
    Details --> List : switch / PRESENTATION
    Ready --> Paging : move beyond retained page / request
    Paging --> Ready : current page / PAGE
    Paging --> Disabled : unavailable page / FAILED
    Paging --> Loading : navigate or refresh / REQUESTED
```

Captured includes Ready, Empty and Quota. Sorting uses the sealed capture or its retained quota prefix. A page request preserves the last displayed rows until adoption. A generation change cancels pending page work. Rendering and observation do not trigger a page read.

### List source

```mermaid
stateDiagram-v2
    [*] --> Loading : construct / silent initial request
    Loading --> Ready : small nonempty list / RESOLVED then LISTING
    Loading --> Empty : empty list / RESOLVED then LISTING
    Loading --> Capturing : large list or requested order / worker transfer
    Ready --> Capturing : change order or filter / SORT or FILTER
    Loading --> Failed : uncached failure / FAILED then LISTING
    Loading --> Stale : cached refresh fails or cancels / FAILED if failed then LISTING
    Loading --> Cancelled : uncached cancellation / LISTING
    Settled --> Loading : refresh or parent / REQUESTED then LISTING
    Loading --> Loading : pending request replaced / SUPERSEDED then REQUESTED
    Live --> Retired : scope loss or closure / silent
    Retired --> [*] : release / silent
```

Captured lists use the streamed lifecycle after transfer. Settled includes Ready, Empty, Failed, Stale and Cancelled. Live covers every state before retirement.

### Selection

```mermaid
stateDiagram-v2
    Highlighted --> Highlighted : move to different entry / HIGHLIGHT
    Highlighted --> Parent : Home or Up to parent / HIGHLIGHT with null key
    Parent --> Loading : Enter when settled or click / REQUESTED then LISTING if changed
    Highlighted --> Highlighted : file callback returns with picker live / SELECTED
    Highlighted --> Retired : callback closes picker / no SELECTED
    Highlighted --> Highlighted : callback throws with picker live / ACCEPT_FAILED
```
