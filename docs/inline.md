# Passive inline output

Use inline output for a command that already owns its workflow, such as a file check or a batch import. Keep earlier output in the main terminal buffer, update a few status rows in place and leave important log entries above them. For keyboard input, menus, focus, windows or dialogs, use an [interactive application](applications.md).

`JLineBackend.inline(rows)` acquires an `InlineDisplay` lease. It uses Savrita's existing renderer. It starts no input reader, session or polling loop, and uses neither raw input mode nor the alternate screen.

## Run the example

Start with [Getting Started, Path A](getting-started.md#path-a-inline-progress-for-an-existing-cli). Save its two Java files and one build configuration in a directory named `inline`. For a local **0.9.4** candidate set `REPO` to its repository. For Maven Central follow the repository instructions in Getting Started and omit the local repository arguments below. The example runs on JDK 25 and uses the ordinary core and terminal dependencies.

=== "Gradle"

    ```sh
    gradle -PsavritaRepo="$REPO" installDist
    ./build/install/inline/bin/inline
    ./build/install/inline/bin/inline --plain > check.log
    ```

=== "Maven"

    ```sh
    mvn -Dsavrita.repo="file://$REPO" compile dependency:copy-dependencies
    java -cp 'target/classes:target/dependency/*' CheckFiles
    java -cp 'target/classes:target/dependency/*' CheckFiles --plain > check.log
    ```

From a source checkout, run the canonical example alone with the example classpath. This version omits the surrounding CLI lines.

```sh
CP="$(./gradlew -q :terminal:exampleClasspath)"
java -cp "$CP" org.egothor.savrita.example.InlineProgress
java -cp "$CP" org.egothor.savrita.example.InlineProgress --plain > check.log
```

## Recorded output

This transcript comes from the owner's Linux terminal run with `TERM=xterm-256color`. Only trailing spaces were removed. The first and last lines came from the shell. The log stayed above the two status rows, and ordinary CLI output resumed after the lease closed.

```text
Earlier output • report batch
Starting file check
Read report.txt
Checked 2 / 2
Done
Back to the CLI
Ordinary shell output resumed
```

The following is an **actual 80 × 24 PTY byte trace** from the Gradle and Maven runs of `CheckFiles`. The table lists text fragments in emission order, omitting cursor escapes and padding. It is not a terminal screenshot. The final update writes only changed cells.

| Operation | Text written |
| --- | --- |
| Ordinary CLI output | `Starting file check` |
| First `show` | `Checking 1 / 2` and `Waiting` |
| Managed `line` above the status | `Read report.txt` |
| Status restored after the log | `Checking 1 / 2` and `Waiting` |
| Second `show` | `ed 2 / 2` after the unchanged prefix `Check`, then `Done` |
| Ordinary CLI output after close | `Back to the CLI` |

The terminal receives the log above the current two rows. The last status reads **Checked 2 / 2** and **Done**. Close leaves the cursor beneath it. The caller can print again. Scrollback and reflow depend on the terminal.

## Terminal requirements

- Use an attached Linux UTF-8 terminal with `TERM=xterm` or `xterm-256color`. Standard input and output must be TTYs. Start on a fresh line with ordinary scrolling margins.
- Reserve **1–8 status rows** and allow at least two more rows, one for a log and one for the cursor. The terminal must be **2–4096 columns** wide. The last column is deliberately unused to avoid automatic wrapping.
- Acquire, update and close on the **same thread**. Keep stdout, stderr, logging frameworks and other writers off that terminal while the lease is active. Route progress from workers to the owner thread.
- A full-screen lease and an inline lease cannot coexist. Close one before opening the other. The terminal must also be free of other programs writing into the same region.

## Update and close

```java
--8<-- "examples/src/main/java/org/egothor/savrita/example/InlineProgress.java"
```

`show(List<String>)` replaces the status. It blanks omitted rows and clips text to usable cells, including wide characters. `line(String)` inserts a clipped line above the region and restores the current status. Savrita retains the current status, not a growing log. Call these methods when work changes. The example runs two updates consecutively, so the first state may be brief.

Each row or log entry accepts at most **4096 UTF-16 units**. Controls, format characters, line and paragraph separators and unpaired surrogates become spaces. Excess rows or text raise `IllegalArgumentException`. Wrong-thread or closed use raises `IllegalStateException`.

## Resize, failures and redirection

Use try-with-resources. A resize detected during an update ends the lease and raises `IOException`. The adapter advances to a fresh line rather than addressing the old region after possible reflow. Output failures also end the lease. Handle the failure outside the resource block. If the destination is still usable, continue with ordinary output or choose a new lease on a fresh line after checking the terminal. Do not retry the old display or repeat a log whose delivery is uncertain.

Choose plain output before acquisition when redirecting to a file, pipe or CI log. `--plain` is the example's explicit switch. `InlineDisplay.plain(destination, text)` writes one sanitized, newline-terminated line without cursor escapes. The caller owns flushing and closing the destination. The plain run of `CheckFiles` produces

```text
Starting file check
Checked 2 files
Back to the CLI
```
