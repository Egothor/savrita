# Build Counter in direct Java

Use the [Counter project](getting-started.md#prepare-a-separate-project) with core, terminal and JLine. For a direct-only project remove both `annotationProcessor` dependencies and remove the `options.compilerArgs` line. Keep only the direct source below. If you also keep the annotated Counter, leave processing enabled.

Save `src/main/java/demo/DirectCounter.java`. A Command owns the change and its availability check. The ActionSet gives it F8 and two placements. Application.desktop builds the root tree, including the workspace leaf and status node. The same factory serves the generated version. A dynamic application can decide which commands to include at construction time, or combine a direct shell with a generated record editor.

```java
package demo;

import java.io.IOException;
import java.util.List;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.ActionSet;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.StatusBar;

public final class DirectCounter {
    private int count;

    private Application create() {
        Command add = new Command("add", "Add", () -> true, () -> count++);
        ActionSet.Layout layout = new ActionSet.Layout(
                List.of(new ActionSet.Group("count", "Count", 0, "", false)),
                List.of(new ActionSet.Placement("add", ActionSet.Placement.Surface.MENU,
                                "count", 0, false, false),
                        new ActionSet.Placement("add", ActionSet.Placement.Surface.STATUS,
                                "", 0, false, false)));
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(add, FunctionKey.F8, false)), layout);
        Application app = Application.desktop("Counter", "Count accepted entries", actions,
                ThemeCatalogue.builtIns(), List.of(new StatusBar.Text("total", () -> " | Total " + count)));
        app.root().own(app.root().observeCommands(event -> {
            if (event.commandId().equals("add") && event.result() == Observation.Result.COMPLETED) {
                app.root().invalidate();
            }
        }));
        return app;
    }

    public static void main(String[] args) throws IOException {
        try (Application app = new DirectCounter().create()) {
            app.run(new JLineBackend(false, Palette.RGB, true).open());
        }
    }
}
```

```sh
gradle installDist -Pdemo=demo.DirectCounter
./build/install/counter/bin/counter
```

Press F8 twice, then Ctrl+G and Enter. Expect Total 3. F2 exits. The observer requests a refresh after a completed addition. The root owns the subscription and retires it at disposal. For a custom content node, see [EventsApp](applications.md#event-driven-menu).
