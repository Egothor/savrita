# Source contracts

A `Source<Q, T>` accepts an immutable query and returns a `Source.Work<T>`. The controller calls `load` on a virtual worker thread. Supply a bounded result and keep UI state out of the adapter. The owner publishes the result on a later `advance()` turn.

## Return a completed value

The workbench's local fixture returns a completed stage for a successful probe. This smaller adapter illustrates the same contract with a fixed set of routes.

```java
import java.util.concurrent.CompletableFuture;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;

Source<String, String> local = (route, context) -> {
    if (context.cancelled()) {
        throw new Source.Failure(Resources.Problem.CANCELLED);
    }
    String value = switch (route) {
        case "ok" -> "Local OK";
        case "empty" -> "";
        default -> throw new Source.Failure(Resources.Problem.INVALID_REQUEST);
    };
    return Source.Work.direct(CompletableFuture.completedFuture(value));
};

Resources.Read<String, String> probe = data.resource();
probe.load("ok", local);
```

Here `data` is the session's open controller. The adapter has no outstanding local work when it returns. If the result is already available on the UI thread, `probe.bind("ok", "Local OK")` avoids a dispatch entirely.

## Keep result and termination separate

`Work.result()` supplies the value or failure. `Work.termination()` signals that local work has stopped and resources have been released. Use `Work.direct(stage)` only when ordinary completion of that stage establishes both facts. Use `new Source.Work<>(result, termination)` when a client can complete its result before its transport or background task stops.

```mermaid
sequenceDiagram
    participant UI as Session owner
    participant Job as Controller dispatch
    participant Adapter as Source worker
    UI->>Job: load(query, source)
    Job->>Adapter: load(query, context)
    Adapter-->>Job: Work(result, termination)
    Adapter-->>Job: Result available
    Job-->>UI: Wake owner
    UI->>Job: advance()
    Job-->>UI: Publish current snapshot
    Adapter-->>Job: Local work stopped
    Job-->>UI: Wake owner
    UI->>Job: advance()
    Job-->>UI: Release active slot
```

The two signals can arrive in either order. The dispatch remains charged until the source has returned, the logical request has finished and the controller has observed termination. Cancelling either stage does not prove termination. A termination stage that completes with a cancellation exception cannot release the slot. Keep an independent termination signal when an external caller can cancel the result.

Throw directly from `load` only if no local work remains. For asynchronous requests, report completion on the returned stages. A timeout or superseding query prevents a late result from replacing the current snapshot, but the worker still has to finish.

## Use the request context

| Method | Contract |
| --- | --- |
| `id()` | Distinguishes admitted requests in one controller. |
| `generation()` | Identifies the resource generation captured at admission. |
| `scope()` | Supplies the authorization identity for adapter use. Keep it out of presentation text. |
| `remainingNanos()` | Reports the remaining monotonic time, including queue delay, floored at zero. |
| `cancelled()` | Reports logical cancellation or an expired deadline. |

Check cancellation before expensive work and between bounded operations. Use the remaining time when configuring each transport operation. The controller checks the deadline when accepting a response. A result available after the deadline can still produce a timeout.

## Bound remote input

The example's `Loopback.request` performs a synchronous HTTP exchange on the worker. It uses the remaining deadline for the request, closes the response stream and reads at most 1,025 bytes to detect a response over the 1,024-byte limit. It decodes only an accepted body as US-ASCII.

The following excerpt shows the body limit independently of the HTTP client. The caller owns the stream.

```java
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;

static String readBody(InputStream body) throws IOException, Source.Failure {
    byte[] bytes = body.readNBytes(1_025);
    if (bytes.length > 1_024) {
        throw new Source.Failure(Resources.Problem.INVALID_RESPONSE);
    }
    return new String(bytes, StandardCharsets.US_ASCII);
}
```

Use a transport that also bounds the time spent reading a streaming body. The controller's logical deadline alone cannot interrupt a blocked read. Close the stream before signaling termination.

## Exercise a loopback HTTP read

This standalone test reproduces four workbench routes on an ephemeral loopback port. It uses the JDK HTTP server and client and Savrita core. The server sends short, fixed responses immediately. The client accepts only the four named routes and keeps the response body out of failure messages.

Save the class as `demo/HttpProbe.java` in the application directory from [development checkout](../development-build.md).

```java
package demo;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Resources.Problem;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;

public final class HttpProbe {
    private static Source<String, String> adapter(HttpClient client, String origin) {
        return (route, context) -> {
            switch (route) {
                case "ok", "large", "failure", "denied" -> {}
                default -> throw new Source.Failure(Problem.INVALID_REQUEST);
            }
            long remaining = context.remainingNanos();
            if (remaining == 0) {
                throw new Source.Failure(Problem.TIMEOUT);
            }
            if (context.cancelled()) {
                throw new Source.Failure(Problem.CANCELLED);
            }
            var request = HttpRequest.newBuilder(URI.create(origin + "/" + route))
                    .timeout(Duration.ofNanos(remaining)).build();
            try {
                var response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (var body = response.body()) {
                    if (response.statusCode() != 200) {
                        throw new Source.Failure(switch (response.statusCode()) {
                            case 400 -> Problem.INVALID_REQUEST;
                            case 401 -> Problem.UNAUTHORIZED;
                            case 403 -> Problem.FORBIDDEN;
                            case 503 -> Problem.UNAVAILABLE;
                            default -> Problem.INVALID_RESPONSE;
                        });
                    }
                    byte[] bytes = body.readNBytes(1025);
                    if (bytes.length > 1024 || bytes.length == 0) {
                        throw new Source.Failure(Problem.INVALID_RESPONSE);
                    }
                    for (byte value : bytes) {
                        if (value < 32 || value > 126) {
                            throw new Source.Failure(Problem.INVALID_RESPONSE);
                        }
                    }
                    return Source.Work.direct(CompletableFuture.completedFuture(
                            new String(bytes, StandardCharsets.US_ASCII)));
                }
            } catch (HttpTimeoutException expired) {
                throw new Source.Failure(Problem.TIMEOUT, expired);
            } catch (IOException transport) {
                throw new Source.Failure(Problem.UNAVAILABLE, transport);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                throw new Source.Failure(Problem.CANCELLED, stopped);
            }
        };
    }

    private static String display(Resources.Snapshot<String> snapshot) {
        return switch (snapshot.state()) {
            case READY -> "READY " + snapshot.value();
            case FAILED -> "FAILED " + snapshot.problem();
            default -> snapshot.state().name();
        };
    }

    private static void exercise(Source<String, String> source) {
        var data = new Resources("loopback");
        Resources.Read<String, String> probe = data.resource();
        var view = Node.rows("probe",
                Node.leaf("status", Controls.status(() -> display(probe.snapshot()))),
                Node.leaf("choice", Controls.checkbox("Local fixture", true)));
        var root = new Root(view, "choice", 40, 4, new Theme(""));
        try (var driver = new Automation(new Screen.Profile(80, 8, false),
                data, root, Automation.Capture.INTERNAL)) {
            for (String route : new String[]{"ok", "large", "failure", "denied"}) {
                probe.load(route, source);
                if (!driver.settle(5000)) {
                    throw new AssertionError("Probe did not settle");
                }
                System.out.println(route + " " + display(probe.snapshot()));
            }
        }
    }

    public static void main(String[] args) throws IOException {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 2);
        server.createContext("/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                int status = switch (path) {
                    case "/ok", "/large" -> 200;
                    case "/failure" -> 503;
                    case "/denied" -> 403;
                    default -> 400;
                };
                if (status != 200) {
                    exchange.sendResponseHeaders(status, -1);
                    return;
                }
                String value = path.equals("/large") ? "x".repeat(1025) : "Loopback OK";
                byte[] bytes = value.getBytes(StandardCharsets.US_ASCII);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try (var client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY)
                .connectTimeout(Duration.ofSeconds(1)).build()) {
            exercise(adapter(client, "http://127.0.0.1:" + server.getAddress().getPort()));
        } finally {
            server.stop(0);
        }
    }
}
```

Compile and run from the directory containing `demo/` and `libs/`.

```sh
javac --release 25 -cp 'libs/*' -d classes demo/HttpProbe.java
java -cp 'classes:libs/*' demo.HttpProbe
```

The headless driver advances the session until each request settles. The terminal output uses the same formatter as the status leaf. Compare the four lines with the expected results.

```text
ok READY Loopback OK
large FAILED INVALID_RESPONSE
failure FAILED UNAVAILABLE
denied FAILED FORBIDDEN
```

The adapter requires nonempty printable ASCII. The full workbench also supports an empty response. Each route is a distinct query, so loading a new route clears the preceding value. Run the denied case last because it invalidates the scope. The driver closes the view and controller before the client closes and the fixture stops.

The one-second connection timeout and the remaining request budget constrain the HTTP exchange. With `ofInputStream()`, the client can return after receiving headers. The subsequent body read can block beyond the request timeout if a remote peer stalls. For an external service, use a transport with a body deadline and cancellation that releases the stream. The five-second test wait only limits how long the driver waits for work to settle.

## Classify failures

Use `Source.Failure(problem)` or `Source.Failure(problem, cause)` for expected failures. The UI receives the category alone. Keep credentials, response bodies and continuation tokens out of diagnostics.

| Category | Meaning for a read |
| --- | --- |
| `TIMEOUT` | The request deadline expired. |
| `UNAVAILABLE` | The service or transport is unavailable. The loopback fixture maps HTTP 503 to this category. |
| `INVALID_REQUEST` | The service rejected the request. The fixture maps HTTP 400 here. |
| `INVALID_RESPONSE` | The result was null, malformed or outside the documented bounds. |
| `UNAUTHORIZED`, `FORBIDDEN` | The controller denies the current scope and clears retained data. The fixture maps HTTP 403 to `FORBIDDEN`. |
| `BUSY` | No dispatch or pending slot was available. |
| `CANCELLED` | The read enters `CANCELLED` with no problem field. |
| `INTERNAL` | An unexpected exception prevented completion. |

The controller unwraps completion and execution exceptions. It reports unexpected provider exceptions by class and stack location. An `Error` reported through the result path propagates on the owner thread. A termination-only failure signals the end of local work and does not replace the result. A dispatched write has [different outcome rules](mutations.md) because a transport failure can follow a successful change.
