# Build Counter in direct Java

The optional [Preferences dialog](widgets/preferences.md) uses the same file and registration as the annotated starter. Supply `--preferences` and an absolute user-selected path to enable it.

Use the [Counter distribution](getting-started.md#run-counter). Save the following file as `direct/demo/DirectCounter.java` in the project root. The explicit ActionSet shares the command across the menu and status bar. The overload accepting a shortcut map applies typed startup overrides after the declared keys. The ordinary launch uses the declared keys. The [runtime example](commands.md#change-bindings-in-a-running-application) works with this application and the generated owner.

```java
--8<-- "examples/starter/direct/demo/DirectCounter.java"
```

```sh
mkdir -p direct/classes
javac --release 25 -encoding UTF-8 -proc:none -cp 'target/lib/*' -d direct/classes direct/demo/DirectCounter.java src/main/java/demo/WorkspaceTools.java
java -cp 'direct/classes:src/main/resources:target/lib/*' demo.DirectCounter
```

For Gradle use `build/install/counter/lib/*` in both commands. Copy the direct sources, WorkspaceTools and the resource bundles from the starter. For a processor-free build from scratch use only the core and terminal runtime dependencies from the [starter](getting-started.md#buildgradle). The explicit command above compiles only the direct files against those libraries.

F8 twice, Alt+N and Enter give A 3 / Added 3. Alt+E and Enter reset the count. F9 opens the typed settings draft. If Alt is unavailable, return to the desktop base through the system menu and use Ctrl+G to open the application menu. Navigate with arrows. Ctrl+G dismisses an open menu. F2 exits. The root owns the subscription. See [EventsApp](applications.md#event-driven-menu).

## Build with no processor

For a standalone application copy `direct/demo/DirectCounter.java` and `src/main/java/demo/WorkspaceTools.java` into `src/main/java/demo/`. Copy `src/main/resources` intact. Use the [starter build files](getting-started.md#prepare-a-separate-project) with these edits.

- Gradle. Keep only the two implementation dependencies. Remove the `compileJava` and `test` blocks. Add `options.compilerArgs.add('-proc:none')` to the existing JavaCompile configuration and use `demo.DirectCounter` as the application main class.
- Maven. In the [starter POM](getting-started.md#pomxml), keep the `savrita-core` and `savrita-terminal` dependencies at `${savrita.version}`. The processor appears only in the compiler configuration. Remove the entire `<annotationProcessors>` block naming `org.egothor.savrita.processor.FormProcessor` and the entire `<annotationProcessorPaths>` block containing `savrita-processor` and `savrita-core`. Keep the ordinary core dependency. For the standalone build omit the annotated tests and remove the test-scoped `org.junit.jupiter:junit-jupiter:5.14.1` dependency. Keep the runtime copy execution so `target/lib` is populated.

Replace the `maven-compiler-plugin` configuration with this block.

```xml
<configuration>
  <release>25</release>
  <proc>none</proc>
</configuration>
```

```sh
gradle -PsavritaRepo="$REPO" installDist
./build/install/counter/bin/counter --report
```

```sh
mvn -Dsavrita.repo="file://$REPO" package
java -cp 'target/counter-1.0.jar:target/lib/*' demo.DirectCounter --report
```

The guide uses a fresh DocumentViewer and an explicit window. The [annotated variant](getting-started.md#add-a-document-and-saved-settings) uses the generated region and window factories.
