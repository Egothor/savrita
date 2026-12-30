# Workbench demonstration

This example combines three independent views to demonstrate shared selection. An application can use any one of these views on its own. The example uses the same view tree with a local fixture or a loopback HTTP service. Both modes generate rows on demand. The HTTP mode exercises request deadlines, response validation and ambiguous writes without an external server.

## Launch the example

Use Java 25 and run the commands from the project root in a Linux xterm-compatible terminal. The classpath task compiles the example and its generated companions. Launch Java directly so standard input and output stay attached to the terminal.

```sh
classpath=$(./gradlew -q :terminal:exampleClasspath)
java -cp "$classpath" org.egothor.savrita.example.Example
```

![Example running Workbench in Modern Dark with an indexed table, a cursor list and a tree](../assets/screens/workbench-dark.webp)

To compare the HTTP fixture, exit with Ctrl+Q and run the same entry point with `--http`.

```sh
java -cp "$classpath" org.egothor.savrita.example.Example --http
```

The default presentation is Modern Dark. Choose **Alt+Y → Appearance** to change it. The header identifies the mode as **Local** or **HTTP**. Use Ctrl+G to open the menu. A wide terminal shows the table, cursor list and tree together. The workbench also supports a compact layout. Use **Browse** to focus a collection.

## Inspect a large collection

The workbench instantiates three `Records` sources and shares one `Virtual.Selection` across their views. The table uses indexed access and a known total. The list and tree use opaque cursors with backward navigation and an unknown total.

1. Select **Browse → Table jump** and enter `9999993`. Press Tab to focus Jump, then Enter. Wait for the requested row to appear. The offset is zero-based. The remaining seven records run from `R9999993` through `R9999999`.
2. Press Enter to select a row. The inspector displays the stable key and label when a visible view resolves it.
3. Select **Query → Reverse**. The order changes. The selected key survives even if it is temporarily outside the visible pages.
4. Select **Query → Even**. The fixture keeps records whose path components are even. A selected odd record is cleared.
5. Select **Query → Empty**. The collection reports an empty result. Restore **All** before exploring the tree.
6. Focus the tree and press Right to enter the focused branch. Each unfiltered child group contains 64 records. Press Left to return to the saved parent position.

The two cursor panels show at most 16 records per page. In a taller viewport, focus highlights the header and active record. The space below the page keeps the panel background.

=== "List"

    ![Local Modern Dark with focus in the list and blank rows below R15](../assets/screens/parts/panel-list.webp)

=== "Tree"

    ![Local Modern Dark with focus in the tree and blank rows below R15](../assets/screens/parts/panel-tree.webp)

The generated root collection contains ten million records. A query changes the mapping from positions to keys. For example, the first row in **Reverse** is `R9999999`, while the first row in **Even** is `R0`. The controller retains at most six page reservations across the session.

## Observe read failures

Open **Probe → Read** and wait for the successful value. Then try the following commands.

| Command | Expected result |
| --- | --- |
| **Unavailable** | The probe reports `FAILED UNAVAILABLE`. A successful value for the same probe identity remains visible with a stale marker. |
| **Error details** | The dialog opens with a summary. Activate **Details** to inspect the source, safe category, retention status and activity counts. |
| **Retry** | The workbench requests a fresh successful probe. |
| **Empty result** | The probe reports `READY (empty)`. The empty route uses a distinct query identity. |
| **Timeout** | A delayed probe reaches its read deadline. Keyboard navigation remains available. |
| **Cancel** | During loading, abandons the request and reports `CANCELLED`. |
| **Deny access** | The fixture reports forbidden access. The controller clears data and invalidates selections. |
| **New scope** | The fixture switches identity, restores the **All** query and focuses the table. |

The local adapter returns `Local OK` for a successful read. The HTTP adapter returns `Loopback OK`. Both use the same presentation states. In HTTP mode the server listens on a loopback address and an ephemeral port. The client uses a bounded ASCII response and disables proxies for this fixture.

## Confirm and resolve a save

Select a visible row and press F10 or choose **Action → Save selected**. The confirmation dialog shows the captured key. Highlighting a row alone leaves the committed key unchanged. A loading or stale page cannot supply a fresh target. Choose **Save** and observe `UNKNOWN` in the status area. The fixture deliberately withholds an authoritative result.

When **Action → Resolve** becomes available, choose it to consume the receipt. The workbench reports the saved key if the receipt matches. A missing receipt leaves the action unresolved. This exercise illustrates [guarded mutations](mutations.md) without a persistent database.

F2 opens **Settings**, where the storage choice controls the save destination. In HTTP mode a remote save sends a POST to the loopback fixture. Local mode can simulate both destinations in memory. The workbench records the destination used for the original operation so later changes to settings cannot redirect reconciliation.

F3 opens the live inspector. Its record, probe, activity and progress controls reflect session state. The footer clock and preference updates use [live delivery](live.md).

## Repeat a scenario without a terminal

The automation driver uses a 100-column by 25-row virtual screen. The following input waits for initial data, selects the first table entry and requests a snapshot.

```sh
printf '%s\n' 'WAIT 5000' ENTER SNAP QUIT |
  java -cp "$classpath" org.egothor.savrita.example.Example \
    --automation --capture=external
```

Add `--http` to exercise the loopback service. `WAIT` accepts a timeout of 0–10,000 milliseconds and returns `OK` when active requests, pending requests and posted callbacks are empty. It returns `TIMEOUT` if the deadline expires. Periodic timers can still run. `SNAP` requires external capture permission.

## Implementation references

The example sources are under `examples/src/main/java/org/egothor/savrita/example`. Start with `Example` for session ownership, `Workbench` for command handlers, `Records` for page generation, `Fixture` for probes and saves, and `Loopback` for HTTP transport. The integration tests `WorkbenchIT`, `LoopbackIT` and `LiveBindingsTest` exercise the corresponding interactions.
