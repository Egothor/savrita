# Getting Started with Savrita

Start with the [annotated Counter](#first-launch) for a desktop, or use [direct Java](direct.md) without a processor. For a CLI that keeps its scrollback, use [inline progress](#path-a-inline-progress-for-an-existing-cli).

- [Path A · Add inline progress to a CLI](#path-a-inline-progress-for-an-existing-cli) keeps ordinary terminal history and returns control to your program after the last update.
- [Path B · Build an interactive Counter](#path-b-an-interactive-terminal-application) runs a desktop with keyboard input, commands, a typed form and a listener. For hand-written Java, start with [Direct Java](direct.md).

## Before you start

For offscreen Java 2D drawing and images, see [Graphics installation and terminal compatibility](graphics.md). The optional 0.9.6 candidate uses a separate local dependency.

Use JDK 25 with Gradle 9.9.4 or Maven 3.9.11. Both paths use **Savrita 0.9.5**. When the artifacts are available on Maven Central, use `mavenCentral()` in Gradle or Maven’s default Central repository. Remove the `exclusiveContent` block from the Gradle build or the `<repositories>` block from the Maven POM. Omit the local repository arguments below.

For a local candidate, keep the supplied repository configuration and set `REPO` to the absolute directory containing `org/egothor`. Maven Central supplies other dependencies. For a source checkout, see [development builds](development-build.md).

```sh
REPO=/absolute/path/to/repository
export ORG_GRADLE_PROJECT_savritaRepo="$REPO"
```

## First launch

Copy the standalone `examples/starter` folder from the 0.9.5 source distribution into an empty working directory. The starter builds independently of the framework checkout. Use a UTF-8 Linux terminal with `TERM=xterm-256color`, true color and at least 65 columns by 16 rows. An SSH session with an allocated PTY works when it supplies these capabilities. Use `ssh -t` for a remote command.

```sh
cp -R /absolute/path/to/starter counter
cd counter
```

Choose one tool. The first launch needs no file paths or saved settings.

=== "Gradle"

    ```sh
    gradle -PsavritaRepo="$REPO" installDist
    ./build/install/counter/bin/counter
    ```

=== "Maven"

    ```sh
    mvn -Dsavrita.repo="file://$REPO" package
    java -cp 'target/counter-1.0.jar:target/lib/*' demo.Counter
    ```

Press F8 once, then Alt+N and Enter. Both routes use the same Add command. The status shows A 2 / Added 2. F2 exits. [Build the desktop from its declarations](#path-b-an-interactive-terminal-application) to see the form, test and distribution steps.

## Path A · Inline progress for an existing CLI

Run this in a UTF-8 Linux terminal with `TERM=xterm` or `xterm-256color`, attached input and output and at least four rows. The example uses a two-row [passive lease](inline.md) with no annotation processor. It writes one ordinary line before acquisition, inserts a managed log above the status, closes the lease and resumes ordinary output.

### Create the inline project

```sh
mkdir -p inline/src/main/java
cd inline
```

Save the following as `src/main/java/CheckFiles.java`. It calls the canonical example below. Pass `--plain` to print a summary instead of acquiring a terminal.

```java
import java.io.IOException;
import org.egothor.savrita.example.InlineProgress;

/**
 * Shows where an existing CLI can hand over and resume terminal output.
 */
public final class CheckFiles {
    private CheckFiles() {}

    /**
     * Runs the progress example between two ordinary lines.
     *
     * @param args optional --plain for redirected output
     * @throws IOException if terminal acquisition or output fails
     */
    public static void main(String[] args) throws IOException {
        System.out.println("Starting file check");
        InlineProgress.main(args);
        System.out.println("Back to the CLI");
    }
}
```

Save the canonical example as `src/main/java/InlineProgress.java`. Its package declaration determines the compiled class path.

```java
--8<-- "examples/src/main/java/org/egothor/savrita/example/InlineProgress.java"
```

### Build with Gradle or Maven

Choose one build tool. Use the same repository choice as for Counter. Launch Java directly so the program owns the terminal.

=== "Gradle"

    Save `settings.gradle` with `rootProject.name = 'inline'`. Save the following as `build.gradle`.

    ```groovy
    plugins {
        id 'application'
    }

    repositories {
        exclusiveContent {
            forRepository { maven { url = uri(providers.gradleProperty('savritaRepo').get()) } }
            filter {
                includeModule('org.egothor', 'savrita-core')
                includeModule('org.egothor', 'savrita-terminal')
            }
        }
        mavenCentral()
    }

    java {
        toolchain.languageVersion = JavaLanguageVersion.of(25)
    }

    dependencies {
        implementation 'org.egothor:savrita-core:0.9.5'
        implementation 'org.egothor:savrita-terminal:0.9.5'
    }

    application {
        mainClass = 'CheckFiles'
    }
    ```

    ```sh
    gradle -PsavritaRepo="$REPO" installDist
    ./build/install/inline/bin/inline
    ./build/install/inline/bin/inline --plain > check.log
    ```

=== "Maven"

    Save as `pom.xml`.

    ```xml
    <project xmlns="http://maven.apache.org/POM/4.0.0">
      <modelVersion>4.0.0</modelVersion>
      <groupId>demo</groupId>
      <artifactId>inline</artifactId>
      <version>1.0</version>
      <properties>
        <maven.compiler.release>25</maven.compiler.release>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
      </properties>
      <repositories>
        <repository>
          <id>savrita-candidate</id>
          <url>${savrita.repo}</url>
          <snapshots><enabled>true</enabled></snapshots>
        </repository>
      </repositories>
      <dependencies>
        <dependency>
          <groupId>org.egothor</groupId>
          <artifactId>savrita-core</artifactId>
          <version>0.9.5</version>
        </dependency>
        <dependency>
          <groupId>org.egothor</groupId>
          <artifactId>savrita-terminal</artifactId>
          <version>0.9.5</version>
        </dependency>
      </dependencies>
      <build>
        <plugins>
          <plugin>
            <groupId>org.apache.maven.plugins</groupId>
            <artifactId>maven-compiler-plugin</artifactId>
            <version>3.14.1</version>
          </plugin>
          <plugin>
            <groupId>org.apache.maven.plugins</groupId>
            <artifactId>maven-dependency-plugin</artifactId>
            <version>3.8.1</version>
          </plugin>
        </plugins>
      </build>
    </project>
    ```

    ```sh
    mvn -Dsavrita.repo="file://$REPO" compile dependency:copy-dependencies
    java -cp 'target/classes:target/dependency/*' CheckFiles
    java -cp 'target/classes:target/dependency/*' CheckFiles --plain > check.log
    ```

Check `check.log` for the start line, the plain summary and the final line. The two updates run back to back in the interactive example. See the [actual output trace](inline.md#recorded-output) and [ownership rules](inline.md#terminal-requirements).

## Path B · An interactive terminal application

Counter shares one Add action between a button, the Count menu and the status line. F8 adds an entry, F9 edits its name and F2 exits. Alt+N opens Count and Alt+E opens Reset. Press Enter to confirm a highlighted command. The application owns the terminal while the session runs. Try the [direct Java alternative](direct.md) if you prefer to compose the controls yourself.

![Annotated Counter with Count open and two completed additions, Modern Dark RGB 80 × 24](assets/presentation/gb7-counter.svg)

### Prepare a separate project

Use a UTF-8 Linux xterm-compatible terminal with true color and at least 65 columns and 16 rows. The adapter reserves the last column.

Copy the following files from this page or obtain the complete `examples/starter` directory. Create an empty project and save the files under the indicated names.

```sh
mkdir -p counter/src/{main,test}/java/demo
cd counter
REPO=/absolute/path/to/repository
export ORG_GRADLE_PROJECT_savritaRepo="$REPO"
```

### settings.gradle

```groovy
--8<-- "examples/starter/settings.gradle"
```

### build.gradle

```groovy
--8<-- "examples/starter/build.gradle"
```

### pom.xml

```xml
--8<-- "examples/starter/pom.xml"
```

### Declare the desktop

Save `src/main/java/demo/Counter.java`. The processor generates CounterApplication, CounterActions, CounterListeners and OptionsForm. The startup hook takes the same command from the application for the button. The root owns the listener. Only a confirmed form replaces the name.

```java
--8<-- "examples/starter/src/main/java/demo/Counter.java"
```

Add the [three application bundles](translations.md) under `src/main/resources/demo/` for the localized launch and tests. Save the optional extension sources below alongside Counter. The compiler needs these files even when you launch without arguments.

#### src/main/java/demo/WorkspaceTools.java

```java
--8<-- "examples/starter/src/main/java/demo/WorkspaceTools.java"
```

#### src/main/java/demo/Guide.java

```java
--8<-- "examples/starter/src/main/java/demo/Guide.java"
```

### Run Counter

Choose one build tool. The exported Gradle property also supplies the repository for later tutorials. Run the application in an attached terminal.

```sh
gradle -PsavritaRepo="$REPO" installDist
./build/install/counter/bin/counter
```

```sh
mvn -Dsavrita.repo="file://$REPO" package
java -cp 'target/counter-1.0.jar:target/lib/*' demo.Counter
```

Press Enter on the button. The status shows A 1 / Added 1. Press F9, Home, Delete and F8. The required name stays focused. Type Books, press F8 and confirm with Enter. Open the form again and press Ctrl+G to discard changes. Exit with F2.

![Counter settings with the name field focused, Modern Dark RGB 80 × 24](assets/presentation/gb7-settings.svg)

### Change the action and form

In `Counter.java`, change the Add action label to `Tally` and the Name input maximum from 16 to 12. Change `counter.add` to `Tally` in the English `messages.properties` too. A localized launch resolves the resource before falling back to the declaration. Rebuild and check the same command on the button, menu, status and F8. Test the new limit in F9. Keep the stable ID `add` for existing bindings and listeners.

### Run your first Counter test

Save `src/test/java/demo/CounterTest.java`. The localization test checks French, Czech and English fallback. The test uses the real input path in memory. It checks the count and the independent activation observer after one button press.

```java
--8<-- "examples/starter/src/test/java/demo/CounterTest.java"
```

```sh
gradle -PsavritaRepo="$REPO" test installDist
mvn -Dsavrita.repo="file://$REPO" package
```

Distribute the whole `build/install/counter` directory or the Maven JAR and `target/lib` together. The processor runs during compilation only.

For a reproducible report, include the version, RGB profile, 80 × 24 starting size, resize to 70 × 20, Enter on the button and expected count 1. With synthetic data only, save `ui.screenshot()` as UTF-8 SVG before exit. Review the image before sharing. Omit secrets, clipboard contents and raw input logs.

## What the processor supplies

| Responsibility | Annotated Counter | Direct Counter |
| --- | --- | --- |
| Desktop | `@SavritaApplication` provides CounterApplication and calls ready | Construct Application.desktop, register and open the button window |
| Commands | `@Action`, `@MenuGroup`, `@Place`, `@StatusText` generate CounterActions and status text | Construct three commands, three entries, two groups, four placements and a status supplier |
| Observations | `@Listen` generates CounterListeners and scoped registration | Register activated with observeCommands and transfer the subscription to the root |
| Form | `@Form` and `@Input` generate OptionsForm for the Options record | Initialize the field and create InputForm, Draft.Part and Draft with the record reader and commit callback |
| Guide | `@Region`, `@Window`, `@Part` generate GuideRegion and GuideWindow | Construct a fresh viewer, leaf and window with the same geometry |

Both clients own the count, the completed-command check, the reset predicate, preference authorization and accepted record. The framework handles focus, event routing, window lifetime and terminal restoration. The button takes the same command as the menu and F8. See the [declaration defaults](annotations/reference.md) and [listener contract](listeners-generated.md).

## Add a document and saved settings

Pass `--report` to either launch command to open a second modeless window. The processor builds `GuideRegion` and `GuideWindow` from the guide declaration. The [viewer](document-viewer.md) owns navigation and selection. Use Alt+W to cycle windows and Alt+X to close the active window. For a persistent layout use the [workspace recipe](widgets/workspace.md).

For [preferences](widgets/preferences.md), pass `--preferences /absolute/trusted/directory/counter.settings` instead. F9 opens the settings dialog. Choose Czech for the next launch, save and restart with the same path. The parent must already exist. Keep the file dedicated to this application. If a load fails, check the reported status and path, preserve the original file and retry with a new authorized path.

## Diagnose startup failures

- Check `java -version`, `javac -version` and the build tool JVM. Select JDK 25 and save source as UTF-8.
- If CounterApplication is missing, inspect `build/generated/sources/annotationProcessor/java/main/demo` or `target/generated-sources/annotations/demo`. Check the explicit FormProcessor and both processor dependencies.
- For missing artifacts or linkage errors, check the repository path and match core, terminal and processor versions. Rebuild the external project in a fresh directory.
- For terminal errors, use a real terminal with standard input and output attached to the same TTY. An IDE output pane cannot supply interactive input.

## Where to go next

- [Forms and listeners](counter-form.md) and [application factories](applications.md) explain interactive composition.
- [Workbench](data/workbench.md) explores ten million synthetic logical records. [Data and live updates](data/index.md) covers asynchronous sources and resource budgets.
- [Theme Designer](designer.md) creates portable stylesheets. [Localization](translations.md) covers application bundles and community translations.
- [Automation](automation.md) drives input and captures SVG. [Command palette and suggestions](commands.md) shows a searchable command list and editable choices.
