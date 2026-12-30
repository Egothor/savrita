# Build your first application

Build Counter, a terminal desktop with a Count menu. Press F8 to add one entry, read the total in the status line and press F2 to exit. You will write the action once and let the Java compiler generate the menu, shortcut, status and application factory.

## Prepare a separate project

Use JDK 25 (`java -version` and `javac -version`), Gradle 9 on PATH and a Linux UTF-8 xterm-compatible terminal. Use a true-color terminal for this example. Keep both standard streams connected to the same TTY or PTY. Use at least 65 columns and 16 rows because the adapter reserves the final column.

Use Savrita 0.9.3 from Maven Central. For a local source build see the [contributor guide](development-build.md).

Create a project in a new directory.

```sh
mkdir -p counter/src/main/java/demo
cd counter
```

Save `settings.gradle` in this directory.

```groovy
rootProject.name = 'counter'
```

Save `build.gradle` beside it. Core supplies the API. Terminal supplies JLineBackend and brings in JLine at runtime. The processor needs core on its own path. Explicit selection enables processing on modern javac.

```groovy
plugins {
    id 'application'
}

repositories {
    mavenCentral()
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

dependencies {
    implementation 'org.egothor:savrita-core:0.9.3'
    implementation 'org.egothor:savrita-terminal:0.9.3'
    annotationProcessor 'org.egothor:savrita-processor:0.9.3'
    annotationProcessor 'org.egothor:savrita-core:0.9.3'
}

tasks.withType(JavaCompile).configureEach {
    options.release = 25
    options.encoding = 'UTF-8'
    options.compilerArgs.addAll(['-processor', 'org.egothor.savrita.processor.FormProcessor'])
}

application {
    mainClass = providers.gradleProperty('demo').orElse('demo.Counter')
}
```

For Maven, replace both Gradle files with the [complete pom.xml](annotations/processor.md#configure-maven). For ordinary Java alone, follow [Direct Java](direct.md).

## Declare the desktop

Save `src/main/java/demo/Counter.java`. The controller owns the count. The default application mode supplies a desktop with a system menu and status bar. The group ID connects the action to the Count menu. The second placement puts the same command on the status line.

```java
package demo;

import java.io.IOException;
import org.egothor.savrita.annotation.Action;
import org.egothor.savrita.annotation.MenuGroup;
import org.egothor.savrita.annotation.Place;
import org.egothor.savrita.annotation.SavritaApplication;
import org.egothor.savrita.annotation.StatusText;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.adapter.JLineBackend;

@SavritaApplication(name = "Counter", about = "Count accepted entries")
@MenuGroup(id = "count", label = "Count", order = 0)
public final class Counter {
    private int count;

    @Action(id = "add", label = "Add", key = FunctionKey.F8,
            place = {@Place(group = "count", order = 0),
                     @Place(surface = Place.Surface.STATUS, order = 0)})
    void add() {
        count++;
    }

    @StatusText(id = "total", order = 0)
    String total() {
        return " | Total " + count;
    }

    public static void main(String[] args) throws IOException {
        CounterApplication.run(new Counter(), new JLineBackend(false, Palette.RGB, true).open());
    }
}
```

## Run and exit

```sh
gradle installDist
./build/install/counter/bin/counter
```

For Maven use the [Maven launch commands](annotations/processor.md#configure-maven) instead. Gradle runs FormProcessor during compilation. Inspect `build/generated/sources/annotationProcessor/java/main/demo/CounterApplication.java` and `CounterActions.java` in the same directory. The generated run method creates the application and runs the session. The application owns the Root, which manages focus and windows. The Session reads input and sends changed cells to the terminal. The installed launcher needs the compiled companions, core, terminal and JLine. The processor stays on the compiler path.

1. Check that the status reads **Total 0**. Press **F8** twice. The status supplier now reads **Total 2**.
2. Press **Ctrl+G** to open Count. Select **Add** with Enter. The same method runs and the total becomes three.
3. Press **F2** to exit. The session closes the terminal lease and returns control to the shell.

![CounterDesktop, Modern Dark RGB, Count menu open after two additions](assets/screens/annotations/counter-dark.webp)

The repository CounterDesktop fixture uses the same menu and status and limits the count to ten.

Continue with [a typed listener and a generated form](counter-form.md), compare [direct Java](direct.md), or [choose a different application configuration](applications.md). For a tour of the repository programs see [Example and Workbench](examples.md#explore-the-demonstration).
