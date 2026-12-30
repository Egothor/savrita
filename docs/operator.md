# Operate a Savrita application

Use the handover form to practise editing and confirmation. Use the workbench to practise browsing, monitoring and resolving a save. Both are examples. The workbench generates records on demand and uses an in-memory store. In a deployed application, use the commands and authorization rules supplied by its operator.

## Start a session

Open a Linux terminal with UTF-8 and an xterm-compatible profile. Set it to 120 columns by 50 rows for the workbench. A physical terminal reserves its last column, so the application receives 119 columns. The shell should regain its cursor and normal input mode after **Ctrl+Q**.

For the [handover application](handover.md), run the installed launcher from the application directory.

```sh
./build/install/handover/bin/handover
```

For the [workbench](data/workbench.md), run these commands from the Savrita source directory. Use the same classpath for subsequent launches in this shell.

```sh
CP=$(./gradlew -q :terminal:exampleClasspath)
java -cp "$CP" org.egothor.savrita.example.Example
```

The workbench starts in Modern Dark. Choose `--modern-light`, `--dark`, `--light`, `--limited` or `--retro` for another theme. Use `--legacy` for the original layout. The header displays **Local** and the current theme. To compare the loopback HTTP service, quit and repeat the Java command with `--http`. The header now displays **HTTP**. Both modes use generated data. The HTTP service runs inside the example process.

| What you see | What to do |
| --- | --- |
| A single collection | Below 91 physical columns the workbench displays one collection at a time. Use **F4** or the **Browse** menu to change it. |
| Screen too small for input | Enlarge the workbench to at least 37 × 9 physical cells or the handover form to 45 × 13. Resize or quit while the view is too small. |
| Broken borders or misaligned text | Restart the workbench with `--ascii`. For limited colors, add `--mono` or `--16`. |
| Mouse gestures have no effect | Restart with `--mouse` on a terminal that supports xterm SGR mouse reporting. Otherwise use the keyboard. |

## Navigate and edit

| Key | Action |
| --- | --- |
| **Tab**, **Shift+Tab** | Move forward or backward through eligible controls. |
| **Enter** | Activate the focused control or the window's default command. In a collection, select the current record. |
| **Ctrl+G** | Dismiss a dialog or menu. At the workbench base screen, open the main menu. Use this key for Escape because a literal Escape byte starts a terminal sequence. |
| **Arrow keys**, **Home**, **End** | Move the cursor or navigate the focused control. |
| **Backspace**, **Delete** | Erase text in an editor. In a collection, Backspace requests a retry. |
| **Page Up**, **Page Down** | Move between pages in a collection or scroll a view that supports paging. |
| **Ctrl+C**, **Ctrl+V** | Copy and paste in the session. |
| **Ctrl+Alt+C** | [Copy to system clipboard](document-clipboard.md#copy-to-system-clipboard) if enabled. The menu displays the chosen shortcut. |
| **Ctrl+Q**, **Ctrl+D** | Request session exit. Resolve outstanding saves before quitting. |

For a long value, paste in smaller pieces. The adapter limits each bracketed paste to 1,024 UTF-8 bytes and replaces ISO control characters with question marks. The destination field may impose a shorter limit. Check the visible value before submitting.

### Confirm a handover

1. Press **F2** or **Alt+S** with the Team field empty. The form requests a name of 1–24 characters.
2. Type `Operations`. Press **Tab** to focus Review, then **Enter**. Check the name in the confirmation dialog.
3. Press **Ctrl+G**. The status still reads **No handover yet**. The editor retains the name for another review.
4. Press **Alt+S** and then **Enter**. The status changes to **Accepted: Operations**. This example keeps the accepted name for the current session.

## Use workbench commands

Press **Ctrl+G** at the base screen. Use **Up** and **Down** to browse the menu, **Home** or **End** to reach an endpoint and **Enter** to run an available command. Open a submenu with **Right** or **Enter**. Return one level with **Left** or **Ctrl+G**. A disabled command remains visible. Check the current selection and activity before trying it again.

| Shortcut | Workbench action |
| --- | --- |
| **F2** or **Alt+S** | Open Settings. Saving can change the theme, query, collection and storage choice. Reopen Settings if the form reports a concurrent change. |
| **F3** or **Alt+I** | Open the live inspector for the current record, probe and activity. |
| **F4** or **Alt+W** | Cycle windows when several are available. At the base screen, switch between the table, cursor list and tree. |
| **F5** or **Alt+M** | Start moving a movable window. Use arrows, then **Enter** or **Ctrl+G** to finish. |
| **F6** or **Alt+R** | Resize a resizable window with the arrows. Finish with **Enter** or **Ctrl+G**. Both keys leave the adjusted geometry in place. |
| **F7** or **Alt+X** | Close the active overlay. |
| **F9** or **Alt+C** | Open the context menu. Press **Alt+C** again to dismiss an open popup. |
| **F10** or **Alt+D** | Review a save for the selected record when the command is enabled. |

Use **Alt+Z** to toggle zoom on a window that permits it. Restore the window before moving or resizing it. A modal dialog restricts access to the underlying commands. Press **Alt+Y** or click the leading system heading to open the system menu. Choose a theme in **Appearance** or **Display → Theme**. Use **Appearance → Glyph set** to change symbols independently. **Legacy preset** applies Dark and Legacy together. Explore controls under **Display → Widget gallery**.

### Navigate with the keyboard

1. In the modern Workbench press **Alt+B**, then **Down** and **Enter** to move from Table to Cursor list. Press **Alt+Q** to preview All. Press **Ctrl+G** to return to the list.
2. Press **F3** to open Inspector. Press **F4** to return to the list, then **F4** again to bring the same inspector forward. Press **F7** to close it. A modal dialog keeps control until dismissed.
3. If Alt is unavailable, press **Ctrl+G** on the base screen and use **Home**, **Down** and **Enter**. Browse starts at the first row. Query follows Browse. On a narrow display the main menu still contains every group. Use **Tab** and **Shift+Tab** to reach visible headings and **Enter** to open one.

![Modern Dark Workbench at 100 × 28 cells with Query open and All highlighted](assets/presentation/gb1-query.webp)

## Locate and inspect a record

1. Choose **Browse → Table jump**. Enter `9999993`, press **Tab** to focus Jump and press **Enter**. The offset is zero-based. Under **Query → All**, the last seven rows run through `R9999999`.
2. Move to a row with the arrows and press **Enter**. Check the stable key in the inspector line. A moving highlight identifies the current row. A selection identifies the record to act on.
3. Choose **Query → Reverse**. The position changes while the selection keeps its key. Choose **Even** to remove odd records from the result. An odd selection clears.
4. Restore **All**. Choose **Browse → Tree**. Press **Right** to enter a branch and **Left** to return to the saved parent position. In the cursor list, those keys request the next and previous pages.

Use **Query → Refresh pages** to refresh the collections. The table supports an indexed jump. The list and tree use cursors, so browse those collections one page at a time.

## Monitor a read and recover

Choose **Probe → Read**. Press **F3** to open the inspector and observe the probe and activity while navigating. The progress control distinguishes active requests from zero active requests. Check the probe result separately.

| State | Operator response |
| --- | --- |
| Loading | Continue navigating or choose **Probe → Cancel** while the read is pending. |
| `READY (empty)` | Choose **Probe → Empty result**. This request uses a different query and returns an empty value. Choose **Probe → Read** to restore the normal fixture. |
| `FAILED UNAVAILABLE` with stale data | Choose **Probe → Read** and wait for the successful value. Then choose **Probe → Unavailable**. The query stays the same, so the previous value remains as historical evidence. Choose **Probe → Error details**, open **Details**, dismiss the report and use **Probe → Retry**. |
| Timeout or cancellation | Choose **Probe → Timeout** and wait for the deadline. To practise cancellation, start another timeout and choose **Probe → Cancel** while it is loading. Check the status before choosing **Probe → Read**. |
| Access denied | With no unresolved write, choose **Probe → Deny access**. The workbench clears data and invalidates selections. In the fixture choose **Probe → New scope**. In a deployed application obtain the required access through its normal process. |

## Resolve an uncertain save

Select a visible row with **Enter**, then press **F10**. Compare the key in the dialog with the intended record. Choose **Cancel** to abandon the request or **Save** to submit it. The fixture deliberately returns `UNKNOWN`.

Wait for **Action → Resolve** to become available. Choose it to check the original receipt. A matching receipt reports the saved key. If the result remains unresolved, record the key and outcome and escalate to the application owner. Avoid repeating the write while its outcome is uncertain. Changing Settings cannot redirect the receipt check to a different store.

For startup failures, missing terminal features or a damaged shell after an interruption, see the [administrator guide](admin.md).
