# Logging and diagnostics

Savrita uses `java.util.logging` (JUL). Libraries obtain named loggers under `org.egothor.savrita`. The host application controls handlers, destinations, levels and retention. Configure logging before opening the terminal so console output cannot overwrite the active screen.

## Interpret the events

| Logger suffix | Level | What the record identifies |
| --- | --- | --- |
| `terminal.adapter.JLineBackend` | FINE | Opening the system terminal and acquiring its lease. |
| `ui.Session` | FINE | Normal start and end of an interactive session. |
| `ui.Session` | SEVERE | Failed phase and original throwable after cleanup. |
| `ui.Automation` | SEVERE | Failure during an in-memory session, including the throwable. |
| `ui.Delivery` | WARNING | Typed observer failure and exception class only. |
| `ui.Root`, `ui.Region` | WARNING | View class and content rectangle for failed update or paint callbacks. |
| `ui.Live` | WARNING | Failed registration cleanup and its exception. |
| `data.Resources` | WARNING | Unexpected provider failure, exception class and stack frames. |

The session reports phases such as `read input`, `advance resources`, `handle ENTER`, `update layout`, `paint`, `present terminal output` and `cleanup`. The input phase records the event kind. A failing callback may also produce a widget warning, so two records can describe one incident.

A categorized `Source.Failure` becomes a problem in the resource snapshot. For unexpected failures, the resource logger omits the provider message because it can contain request data. This protection is local to that logging path. A throwable attached to a session record can still include application text or nested causes. Keep secrets out of exceptions and protect access to the log directory.

## Configure a launcher

A standalone application can configure JUL with a properties file. Create a private directory before running the example below. Use an absolute path for the file and ensure that the directory is writable by the application account.

```properties
handlers=java.util.logging.FileHandler
.level=INFO
org.egothor.savrita.level=FINE
java.util.logging.FileHandler.level=FINE
java.util.logging.FileHandler.pattern=%h/.savrita/logs/handover-%u-%g.log
java.util.logging.FileHandler.limit=1048576
java.util.logging.FileHandler.count=3
java.util.logging.FileHandler.append=true
java.util.logging.FileHandler.formatter=java.util.logging.SimpleFormatter
```

```sh
mkdir -p "$HOME/.savrita/logs"
java -Djava.util.logging.config.file="$PWD/logging.properties" \
  -cp 'build/install/handover/lib/*' demo.Handover
```

Set both the logger and the handler to FINE for session lifecycle messages. In a shared JVM, configure only the Savrita namespace and attach a suitable handler there. If a parent has a console handler, disable propagation for that namespace while the terminal is active. Restore any previous configuration when the application relinquishes control.

## Inspect the example logs

The workbench installs its own rotating file handler under `~/.savrita/logs`. Its pattern is `savrita-%u-%g.log`, with three generations, an approximate limit of 1,048,576 bytes per generation and append mode. The unique number separates competing writers. The generation number distinguishes rotations.

The example logs application startup and normal completion at INFO. It suppresses parent handlers during the session, records the current startup or execution stage on failure and avoids logging the same throwable twice when the session already recorded it. Afterward it removes and closes its handler and restores the logger's previous level and parent-handler setting. In automation mode, standard output remains available for the protocol.

If startup fails, check whether the log directory can be created and written. The example reports a concise failure on standard error and returns status 1. Invalid launch options return status 2. A normal exit returns zero.
