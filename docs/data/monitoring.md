---
search:
  boost: 3
---

# Monitor a dispatch queue in a data grid

The warehouse operator needs to distinguish a high queue depth from a lost telemetry feed. This exercise uses a data grid to display one queue, simulates a disconnect and preserves the last reading with a stale marker. The [route directory](crud.md) and [incident desk](control.md) reuse its layout and launcher. Each program starts its own fixture.

![The 120 by 50 queue monitor retains 860 jobs after a simulated disconnect and labels the reading STALE](../assets/screens/monitoring.webp)

## Build the console

Start with the [Counter project](../getting-started.md#prepare-a-separate-project). In the Gradle `application` block set `mainClass = 'demo.Monitoring'`. Save the following class as `src/main/java/demo/Monitoring.java`. Keep it in the project for the other two exercises.

The interactive mode opens a JLine terminal with direct color. Use a terminal at least 84 columns by 22 rows. The headless mode uses a fixed 120 by 50 profile and prints a single SVG to standard output. It skips the timer so the captured state depends only on the scripted inputs.

```java
package demo;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Live;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.Session;
import org.egothor.savrita.ui.TextChart;

public final class Monitoring {
    private record Sample(int percent, int depth, String observed) {}

    private final Resources.Read<String, Sample> queue;
    private final int[] history = new int[72];
    private final TextChart plot;
    private long plottedAt;
    private boolean offline;
    private boolean polling;
    private int sequence;

    private Monitoring(Resources data) {
        queue = data.resource();
        for (int i = 0; i < history.length; i++) {
            history[i] = 45 + i / 2 + i % 7;
        }
        plot = new TextChart(TextChart.Kind.LINE, history).axes("Oldest", "Latest");
    }

    private void updatePlot() {
        var snapshot = queue.snapshot();
        if (snapshot.state() != Resources.State.READY || snapshot.lastSuccessNanos() == plottedAt) {
            return;
        }
        plottedAt = snapshot.lastSuccessNanos();
        System.arraycopy(history, 1, history, 0, history.length - 1);
        history[history.length - 1] = snapshot.value().percent();
        plot.values(history);
    }

    private void refresh() {
        boolean fail = offline;
        int tick = sequence++ % 10;
        queue.load("imports", (key, context) -> {
            if (context.cancelled()) {
                throw new Source.Failure(Resources.Problem.CANCELLED);
            }
            if (fail) {
                throw new Source.Failure(Resources.Problem.UNAVAILABLE);
            }
            return Source.Work.direct(CompletableFuture.completedFuture(
                    new Sample(86 - tick, 860 - tick * 10, "Sample " + tick)));
        });
    }

    private String reading() {
        var snapshot = queue.snapshot();
        if (snapshot.value() == null) {
            return "Waiting for first sample";
        }
        Sample value = snapshot.value();
        return (snapshot.stale() ? "STALE   " : "CURRENT   ")
                + value.observed() + "   " + value.depth() + " / 1000 jobs   "
                + (value.percent() >= 80 ? "HIGH" : "NORMAL");
    }

    private String status() {
        var s = queue.snapshot();
        return s.state() + (s.problem() == null ? "" : "   " + s.problem())
                + (polling ? "   Polling every 5 s" : "   Manual refresh");
    }

    private Root view(Resources data, boolean interactive) {
        Command retry = new Command("retry", "Reconnect", () -> true, () -> {
            offline = false;
            refresh();
        });
        Command fault = new Command("fault", "Disconnect", () -> true, () -> {
            offline = true;
            refresh();
        });
        Command poll = new Command("poll", "Toggle polling", () -> true, () -> polling = !polling);
        Node body = Node.rows("monitor",
                line("site", () -> "Warehouse 04    /    Import queue    /    Simulated telemetry"),
                line("sample", this::reading),
                Node.leaf("fill", Controls.progress(() -> {
                    Sample sample = queue.snapshot().value();
                    return sample == null ? 0 : sample.percent();
                })).size(1, 1, 0),
                line("limit", () -> "High water mark 80%    |    Capacity 1000 jobs"),
                line("response", () -> "High load: inspect consumers and verify the last successful import."),
                line("loss", () -> "Stale reading: verify the source before acting on the queue."),
                line("keys", () -> "Alt+D Disconnect    Alt+C Reconnect    Alt+P Toggle polling"),
                line("history", () -> "Queue utilization (%)    /    Last 72 readings"),
                Node.leaf("plot", plot).size(5, 12, 1));
        Root root = panel("Queue monitor", body, this::status, List.of(fault, retry, poll));
        root.mnemonic('d', fault);
        root.mnemonic('c', retry);
        root.mnemonic('p', poll);
        polling = interactive;
        if (interactive) {
            Live live = Live.attach(root, data);
            live.every(250, this::updatePlot);
            live.every(5000, () -> {
                if (polling && queue.snapshot().state() != Resources.State.LOADING) {
                    refresh();
                }
            }, "sample");
        }
        refresh();
        return root;
    }

    static Node line(String id, Supplier<String> value) {
        return Node.leaf(id, Controls.text(value)).size(1, 1, 0);
    }

    static Root panel(String title, Node body, Supplier<String> status, List<Command> commands) {
        Node content = Node.dock("console", Map.of(
                Node.Dock.TOP, line("title", () -> "  Dispatch operations    /    " + title),
                Node.Dock.CENTER, body.style("split", "panel"),
                Node.Dock.BOTTOM, Node.rows("footer",
                        Node.leaf("commands", Controls.bar(commands)).size(2, 2, 0),
                        Node.leaf("status", Controls.status(status)).size(1, 1, 0)).size(3, 3, 0)));
        return new Root(content, "commands", 84, 22, new Theme("""
                :root { color: white; background-color: #10243b }
                split { separation: none }
                .panel { padding: 1 }
                .title { background-color: #b8d5df; color: black; font-weight: bold }
                .status { background-color: #b8d5df; color: black }
                .plot { color: #71edcd }
                .history { color: #b8d5df; font-weight: bold }
                .button { background-color: #006543; color: white }
                .button:focus { background-color: #00c472; color: black }
                .dialog { color: black; background-color: #d7d7d7; border-style: line; shadow: true }
                """));
    }

    static void run(String[] args, Resources data, Root root, Consumer<Automation> scenario)
            throws IOException {
        boolean transferred = false;
        try {
            if (interactive(args)) {
                Screen.Timed screen = new JLineBackend(false, Palette.RGB, false).open();
                transferred = true;
                Session.run(screen, data, root);
            } else {
                var profile = new Screen.Profile(120, 50, false, Palette.RGB);
                transferred = true;
                try (var driver = new Automation(profile, data, root, Automation.Capture.INTERNAL)) {
                    settle(driver);
                    scenario.accept(driver);
                    settle(driver);
                    System.out.print(driver.screenshot());
                }
            }
        } finally {
            if (!transferred) {
                try (data) {
                    root.close();
                }
            }
        }
    }

    static boolean interactive(String[] args) {
        return args.length == 1 && args[0].equals("--interactive");
    }

    static void settle(Automation driver) {
        if (!driver.settle(2000)) {
            throw new IllegalStateException("The fixture did not settle in two seconds");
        }
    }

    static void key(Automation driver, String letter) {
        driver.send(new Screen.Input(Screen.Key.MNEMONIC, letter));
    }

    public static void main(String[] args) throws IOException {
        Resources data = new Resources("warehouse-04");
        Monitoring monitor = new Monitoring(data);
        run(args, data, monitor.view(data, interactive(args)), driver -> {
            monitor.updatePlot();
            key(driver, "d");
        });
    }
}
```

## Operate the monitor

Run the following commands in the application directory. The first builds the distribution using the project name `counter` from Getting started. The second runs the console in a real terminal. The third writes the simulated outage to `monitoring.svg`.

```sh
gradle installDist
./build/install/counter/bin/counter --interactive
./build/install/counter/bin/counter > monitoring.svg
```

1. Check for **READY** and **CURRENT**. The first sample shows 860 jobs out of 1,000. The queue is above the 80% threshold. Every five seconds the fixture removes ten jobs from the displayed count until it wraps back to 860.
2. Press **Alt+P** to pause polling. Press **Alt+D** to simulate a disconnect. The status changes to **FAILED UNAVAILABLE**. The previous count stays visible with **STALE**. Treat it as historical evidence.
3. Press **Alt+C** to reconnect. Each attempt advances the fixture counter, including a failed read. If you paused at 860 and disconnected once, the next successful sample shows 840. Press **Alt+P** again to resume automatic sampling.
4. Press **Ctrl+Q** to leave. The session closes the root and its timer, then the controller and terminal. The headless driver closes its resources when the capture finishes.

## Connect a telemetry service

The [line chart](../widgets/chart-line.md) starts with 72 synthetic readings. Every 250 ms, the UI checks whether a new successful observation has arrived. It shifts the bounded history by one position and replaces the chart series once per success. A failed read leaves the plot intact. The timestamp identifies a local completion. Use a service sequence number when two observations could have the same timestamp.

The timer schedules a refresh on the UI thread. The callback skips requests while the read is loading. The worker receives a copy of the failure switch and sequence number. The supplier reads the published snapshot on the UI thread. Reusing the same query lets Savrita retain a previous value during a refresh or failure.

Replace the fixture with a [source adapter](sources.md) that accepts a site and queue identity, checks the request deadline and validates the returned count and capacity. Include both identities in the query so a site change clears the old sample. Return the service's observation timestamp and display its age. The fixture's sequence is a counter. A successful response with an old observation can still require an alert even when the snapshot is ready.

## Diagnose an outage

Check the feed independently before treating a high reading as a reason to intervene. For a persistent **TIMEOUT**, compare `data.metrics().active()` with `data.metrics().timers()` on the owner thread. A worker can still occupy a slot after the read deadline. Check transport timeouts and termination before increasing the polling interval. For **UNAUTHORIZED** or **FORBIDDEN**, restore access through the identity provider and establish the correct [authorization scope](resources.md) before resuming the feed.
