# Standalone report viewer

Use the [Counter project](getting-started.md#prepare-a-separate-project). Save this class as `src/main/java/ReportViewer.java` and run

```sh
gradle installDist -Pdemo=ReportViewer
./build/install/counter/bin/counter
```

The application supplies the report, topic registry and fallback command.
F1 opens a modeless help window when the focused control has a topic.
The application handles report links through the same command. Help links
use the topic's explicit map. Close help with Alt+X to restore focus to the report. Press Ctrl+Q to leave the session.

```java
import java.util.List;
import java.util.Map;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.HelpBrowser;
import org.egothor.savrita.ui.Markdown;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.RichText;
import org.egothor.savrita.ui.RichTextViewer;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.StatusBar;

/** Provides a standalone report and caller-controlled help for one session. */
public final class ReportViewer {
    private final Root root;

    public static void main(String[] args) throws java.io.IOException {
        ReportViewer viewer = new ReportViewer(() -> {});
        org.egothor.savrita.ui.Session.run(
                new org.egothor.savrita.terminal.adapter.JLineBackend(false).open(), viewer.root());
    }

    /**
     * Builds the report and binds its application actions on the owner thread.
     *
     * @param fallback existing application behavior for other contexts
     */
    public ReportViewer(Runnable fallback) {
        RichText report = RichText.builder()
                .heading(1, "Morning shift")
                .paragraph("Bay 3 received six packages.")
                .paragraph("See: ")
                .link("Counting rules", "count").build();
        RichTextViewer view = new RichTextViewer(report);
        Command help = new Command("help", "Help", () -> true, () -> openHelp(fallback));
        view.onLink(link -> {
            if ("count".equals(link.target())) {
                help.invoke();
            }
        });
        StatusBar status = new StatusBar(new StatusBar.Layout(
                List.of(new StatusBar.Action(FunctionKey.F1, help)), List.of()));
        root = new Root(Node.rows("panel", Node.leaf("report", view),
                Node.leaf("status", status).size(1, 1, 0)), "report", 24, 6, Theme.modernDark());
    }

    private void openHelp(Runnable fallback) {
        HelpBrowser.Topic count = new HelpBrowser.Topic("count", "Counting rules",
                Markdown.parse("# Counting rules\nCount each package once. [See examples](examples)"),
                Map.of("examples", "examples"));
        HelpBrowser.Topic examples = new HelpBrowser.Topic("examples", "Examples",
                Markdown.parse("Two boxes and one envelope count as **three** packages."), Map.of());
        HelpBrowser browser = new HelpBrowser(new RichTextViewer(count.content()), List.of(count, examples));
        browser.help(() -> "report".equals(root.focused()) ? "count" : "other",
                () -> root.open(Node.leaf("helpTopic", browser), "helpTopic",
                        new Rect(2, 2, 50, 12), false).title("Report help"), fallback).invoke();
    }

    /**
     * Returns the session root for the application's existing driver.
     *
     * @return owner-thread root to close at session teardown
     */
    public Root root() {
        return root;
    }
}
```
