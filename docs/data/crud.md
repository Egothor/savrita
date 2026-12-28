# Maintain a route directory

The dispatch operator assigns a destination to each route. The editor runs against a private, eight-record map. It supports lookup, creation, modification and confirmed removal. The list shows saved records, while the fields hold the current draft. All records disappear on exit.

![The 120 by 50 route editor shows R17 updated to South dock and R24 still assigned to West dock](../assets/screens/crud.webp)

## Build the editor

Keep `Monitoring.java` from the [queue monitor](monitoring.md) for the shared layout, terminal setup and headless driver. Set `mainClass = 'demo.Crud'` in the Gradle application block and save this class as `src/main/java/demo/Crud.java`.

```java
package demo;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;

public final class Crud {
    private final Map<String, String> routes = new LinkedHashMap<>();
    private final Controls.Field key = Controls.input("Route ID");
    private final Controls.Field name = Controls.input("Destination");
    private String message = "Enter an ID and read the route";
    private Root root;

    private Crud() {
        routes.put("R17", "North dock");
        routes.put("R24", "West dock");
        key.value("R17");
    }

    private String id() {
        return key.value().strip();
    }

    private void read() {
        String route = id();
        if (!route.matches("R[0-9]{2}")) {
            message = "Use R followed by two digits";
        } else if (!routes.containsKey(route)) {
            message = "Route missing. Enter a destination to create it.";
            name.value("");
        } else {
            name.value(routes.get(route));
            message = "Loaded " + route;
        }
        root.invalidate();
    }

    private void save(boolean create) {
        String route = id();
        String destination = name.value().strip();
        if (!route.matches("R[0-9]{2}") || !destination.matches("[A-Za-z0-9 -]{1,24}")) {
            message = "Use R plus two digits and 1-24 letters, digits, spaces or hyphens";
        } else if (create && routes.containsKey(route)) {
            message = "Duplicate ID. Read the existing route.";
        } else if (!create && !routes.containsKey(route)) {
            message = "Route missing. Create it first.";
        } else if (create && routes.size() == 8) {
            message = "Directory full (8 routes)";
        } else {
            routes.put(route, destination);
            message = (create ? "Created " : "Updated ") + route;
        }
        root.invalidate();
    }

    private void delete() {
        String route = id();
        if (!routes.containsKey(route)) {
            message = "Route missing";
            root.invalidate();
            return;
        }
        String destination = routes.get(route);
        root.confirm(new Rect(12, 6, 58, 6), "Delete " + route + " / " + destination + "?", () -> {
            routes.remove(route);
            name.value("");
            message = "Deleted " + route;
            root.invalidate();
        });
    }

    private Root view() {
        Command read = new Command("read", "Read", () -> true, this::read);
        Command create = new Command("create", "Create", () -> true, () -> save(true));
        Command update = new Command("update", "Update", () -> true, () -> save(false));
        Command delete = new Command("delete", "Delete", () -> true, this::delete);
        Node[] lines = new Node[8];
        for (int i = 0; i < lines.length; i++) {
            int row = i;
            lines[i] = Monitoring.line("row" + row, () -> routes.entrySet().stream()
                    .skip(row).findFirst().map(e -> e.getKey() + "     " + e.getValue()).orElse(""));
        }
        Node body = Node.rows("directory",
                Monitoring.line("site", () -> "Warehouse 04    /    Local route directory    /    Session only"),
                Node.leaf("route", key).size(2, 2, 0),
                Node.leaf("destination", name).size(2, 2, 0),
                Monitoring.line("keys", () -> "Alt+L Read    Alt+C Create    Alt+U Update    Alt+D Delete"),
                Monitoring.line("heading", () -> "ID      Destination                     " + routes.size() + " of 8 routes"),
                Node.rows("records", lines).size(8, 8, 0));
        root = Monitoring.panel("Route editor", body, () -> message, List.of(read, create, update, delete));
        root.mnemonic('l', read);
        root.mnemonic('c', create);
        root.mnemonic('u', update);
        root.mnemonic('d', delete);
        read();
        return root;
    }

    public static void main(String[] args) throws IOException {
        Resources data = new Resources("warehouse-04");
        Crud editor = new Crud();
        Monitoring.run(args, data, editor.view(), driver -> {
            editor.name.value("South dock");
            Monitoring.key(driver, "u");
        });
    }
}
```

## Edit a route

Rebuild with `gradle installDist` and launch `./build/install/handover/bin/handover --interactive` in a terminal. To capture the scripted update at 120 by 50 cells, run `./build/install/handover/bin/handover > crud.svg` separately. The script sets the draft destination to South dock and sends the update mnemonic.

1. Press **Alt+L** to read R17. The destination field shows North dock. Navigate with **Tab** and **Shift+Tab**. Press **Home** and then **Delete** once per character to clear an existing value.
2. Enter R31 and press **Alt+L**. The editor clears the destination for a missing route. Enter East dock and press **Alt+C**. Check **Created R31** and the new directory row. Repeat **Alt+C** to exercise duplicate detection.
3. Replace East dock with South dock and press **Alt+U**. The editor uses the ID currently in the field. Read R31 again and confirm that the destination matches the saved row.
4. Press **Alt+D**. Check the ID and stored destination in the prompt. Press **Ctrl+G** to cancel and verify that the row remains. Open the prompt again and press **Enter** to remove the route.
5. Press **Ctrl+Q**. Restart the program to restore the original two records.

If a save fails, correct the draft and submit it again. The ID must be an uppercase R followed by two ASCII digits. The trimmed destination must contain 1–24 ASCII letters, digits, spaces or hyphens. When the directory contains eight routes, updates still work. A ninth creation is rejected.

### Inspect the draft and the stored row

The duplicate check leaves the editor and directory intact. The status line explains why the second creation failed.

![The directory shows R31 once, with East dock as its destination](../assets/screens/parts/duplicate.webp)

![Duplicate ID message in the status row](../assets/screens/parts/duplicate-status.webp)

The delete prompt shows the stored destination. Check both fields before confirming.

![Delete confirmation for R31 and East dock](../assets/screens/parts/delete.webp)

## Replace the fixture with durable storage

The example changes the map synchronously on the UI thread. Its single owner prevents another writer from changing the row during confirmation. A shared repository requires a different submission boundary.

| Operation | Service contract | Operator response |
| --- | --- | --- |
| Read | Return the authorized route and its revision. Use a worker [source](sources.md) for network or disk access. | Keep an unsaved draft separate from a refresh. |
| Create | Enforce unique IDs in the transaction. | On conflict, show the existing route and preserve the draft. |
| Update | Capture the edited ID, revision and immutable draft before dispatch. Compare the revision in the transaction. | On conflict, fetch the current record and review both versions before resubmitting. |
| Delete | Show the captured ID and destination. Require the same revision and verify that no active shipment uses the route. | If the record changed, reopen the review with current data. |

For a remote write, retain its operation ID and use a [guarded mutation](mutations.md) for the selected record. Check uncertain outcomes before repeating the request. Reload the row after success and update the visible list from the authoritative result.

## Administer the directory

Grant read and write permissions separately in the service. Record the actor, route ID, prior and resulting revisions, operation and outcome in the repository audit trail. Test recovery by restoring a backup to an isolated database and comparing route counts and sampled revisions. The in-memory exercise has no database, migration, audit trail or backup to administer.
