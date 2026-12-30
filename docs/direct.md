# Build Counter in direct Java

Use the [Counter distribution](getting-started.md#run-counter). Save the following file as `direct/demo/DirectCounter.java` in the project root. The explicit ActionSet shares the command across the menu and status bar.

```java
--8<-- "examples/starter/direct/demo/DirectCounter.java"
```

```sh
mkdir -p direct/classes
javac --release 25 -encoding UTF-8 -proc:none -cp 'target/lib/*' -d direct/classes direct/demo/DirectCounter.java
java -cp 'direct/classes:target/lib/*' demo.DirectCounter
```

For Gradle use `build/install/counter/lib/*` in both commands. F8 twice, Ctrl+G and Enter give Total 3. F2 exits. The root owns the subscription. See [EventsApp](applications.md#event-driven-menu).
