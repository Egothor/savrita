# Command palette and startup shortcuts

![Czech command palette with search field and the effective F3 and F9 bindings](assets/presentation/palette.webp)

The renderer capture shows the [localized starter](translations.md) with F3 assigned to Add. Open `root.palette()` from an application action. Choose a gesture in the application. The palette searches the active action window or application by command label, ID and effective key. Type space-separated fragments, press Tab to move into the list and use arrows and Enter. Click a result to choose it. Ctrl+G closes the palette. Search and highlighting never execute an action.

Only placed commands appear. The palette excludes cancel actions, submenu headings and private unplaced commands. Availability is sampled at opening. The originating scope and attachment must still be current after dismissal. A later modal invalidates the opening. The ordinary command route checks availability again and emits the same activation event.

Use `actions.withShortcuts(Map.of("add", "F3"))` before constructing a direct application. The new set shares command identity and layout. Unknown IDs, collisions and reserved keys reject the entire assignment. F5–F7 belong to window management and F2 remains the system exit. A window's local shortcuts take precedence. No global bindings are installed.

For a generated desktop, pass a `UiOptions` instance to the generated `create` overload. The [localized starter](translations.md) uses F3 instead of F8.

## Editable suggestions

Use the [checkout example classpath](examples.md#explore-the-demonstration). From the repository root, run

```sh
CP="$(./gradlew -q :terminal:exampleClasspath)"
java -cp "$CP" org.egothor.savrita.example.SearchDemo
```

Type **P**. When the results are ready, press Enter to open the list. Choose Prague or Paris and press Enter to accept. Press F8, type **clear** and press Enter to run Clear city. F3 invokes the same command directly. Exit with F2.

The same editable combo can request suggestions through the session's Resources. An ordinary local source can return a completed work stage. A delayed source must report authoritative termination. Free text remains committed until a choice is accepted. Enter opens a ready list, arrows preview, Enter accepts and Ctrl+G cancels. Pending, empty and failed states do not commit anything.

A query is limited to 128 UTF-16 units. Results contain at most 32 distinct single-line captions of 128 units each. A new query, loss of focus or scope, or disposal invalidates the old read. The controller admits two active jobs, four queued jobs and eight scalar reads. Cancelled workers remain charged until termination. Use ordinary editable controls only.

```java
--8<-- "examples/src/main/java/org/egothor/savrita/example/SearchDemo.java"
```
