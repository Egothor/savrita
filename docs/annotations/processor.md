# Configure annotation processing in a separate application

The processor runs inside the Java compiler. The application runs with the generated classes and the libraries those classes use. This example uses a Java 25 JDK, Gradle and local JAR files. The Java examples in this guide need no physical terminal.

## Build the local artifacts

From the Savrita project root, run

```sh
./gradlew :core:jar processorJar
version=$(./gradlew -q printVersion)
```

For a release build, use the same `-PreleaseVersion=MAJOR.MINOR.PATCH` in both Gradle commands. Create a separate application directory. In the following POSIX shell commands, set `APP` to an absolute path for that directory.

```sh
APP="$HOME/savrita-demo"
mkdir -p "$APP/libs" "$APP/src/main/java/demo"
cp core/build/libs/savrita-core-"$version".jar "$APP/libs/savrita-core.jar"
cp build/libs/savrita-processor-"$version".jar "$APP/libs/savrita-processor.jar"
```

The [live example](live.md) also requires Conflux. Obtain the `org.egothor:conflux:1.2.0` artifact used by the Savrita examples and place `conflux-1.2.0.jar` in the same `libs` directory. Include any runtime dependencies required by your Conflux distribution. The remaining tutorials use only the two Savrita artifacts.

## Configure Gradle

In the application directory, create `settings.gradle` with the following content.

```groovy
rootProject.name = 'savrita-demo'
```

Create `build.gradle` alongside it.

```groovy
plugins {
    id 'application'
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

def coreJar = files('libs/savrita-core.jar')

dependencies {
    implementation coreJar
    annotationProcessor coreJar
    annotationProcessor files('libs/savrita-processor.jar')
    // Required for LiveDemo. Remove this line if no code uses Conflux.
    implementation files('libs/conflux-1.2.0.jar')
}

tasks.named('compileJava', JavaCompile) {
    options.release = 25
    options.encoding = 'UTF-8'
    options.compilerArgs.addAll([
        '-processor', 'org.egothor.savrita.processor.FormProcessor'
    ])
}

application {
    mainClass = providers.gradleProperty('demo').orElse('demo.ReportDemo')
}
```

The compiler loads the processor and core from the annotation processor path. Core also belongs on the application's compile and runtime classpaths. Keep the processor JAR off the runtime classpath. Specify the processor explicitly because the JAR does not register a service provider.

If declarations occur in test sources, add the same processor and core JARs to `testAnnotationProcessor` and pass the same `-processor` arguments to `compileTestJava`. Keep each declaration and its generated companion in the same compilation or make the compiled companion available to the later source set.

## Run a tutorial

Save a complete Java example under `src/main/java/demo/` with the filename given in its chapter. Start with [ReportDemo.java](forms.md) and run from the application directory.

```sh
gradle clean run
```

For another example, specify its fully qualified class name. For instance, after adding [Editor.java](bindings.md), run

```sh
gradle run -Pdemo=demo.Editor
```

The Gradle Java plugin writes generated sources under `build/generated/sources/annotationProcessor/java/main/demo/`. Look for `BudgetForm.java` after compiling `ReportDemo.java`. The generated class is package-local even though `ReportDemo` is public. Nested declarations use their simple names, so two nested records named `Budget` in the same package would compete for the same file.

## Use javac directly

For the record tutorial alone, run the following from the application directory on a POSIX shell. Use the same Java 25 installation for compilation and execution.

```sh
core=libs/savrita-core.jar
processor=libs/savrita-processor.jar
mkdir -p out generated
javac --release 25 -encoding UTF-8 \
  -classpath "$core" \
  -processorpath "$processor:$core" \
  -processor org.egothor.savrita.processor.FormProcessor \
  -s generated -d out src/main/java/demo/ReportDemo.java
java -classpath "out:$core" demo.ReportDemo
```

For `LiveDemo`, add Conflux to the application classpath in both commands. On Windows, use a semicolon between classpath entries.

## Diagnose the first compiler error

| Symptom | Check |
| --- | --- |
| The compiler cannot find `FormProcessor` | Confirm the processor JAR is on the processor path and the fully qualified name is correct. |
| The compiler cannot load a Savrita annotation or control class while running the processor | Include the core JAR on the processor path as well as the application classpath. |
| The compiler cannot find a generated companion | Check that processing is enabled for that source set, the owner has a generating declaration, and the calling code is in the same package. |
| The compiler reports a duplicate generated type | Check for equal simple names in the same package and for generated sources copied into a handwritten source directory. |
| The compiler reports an invalid part, predicate or target | Correct the declaration named in the diagnostic before investigating downstream missing-type errors. |

The optional processor flag `-Asavrita.licenseHeader` adds the Savrita project notice to generated files. It is intended for Savrita's own build. Leave it out of an external application unless that notice applies to the generated source.
