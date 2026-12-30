# Test a development checkout

Use this contributor workflow to try local Savrita changes before publication. The [starter](getting-started.md) supports a local candidate repository and Maven Central. Keep your test project outside the checkout. Use JDK 25 and Gradle 9.

## Build the local artifacts

From the checkout root, run

```sh
./gradlew :core:jar :terminal:jar processorJar
version=$(./gradlew -q printVersion)
APP="$HOME/counter-dev"
mkdir -p "$APP/libs" "$APP/src/main/java/demo"
cp core/build/libs/savrita-core-"$version".jar "$APP/libs/savrita-core.jar"
cp terminal/build/libs/savrita-terminal-"$version".jar "$APP/libs/savrita-terminal.jar"
cp build/libs/savrita-processor-"$version".jar "$APP/libs/savrita-processor.jar"
cd "$APP"
```

Use the [Counter project files](getting-started.md#prepare-a-separate-project) and remove the exclusiveContent block and replace the dependencies block in build.gradle.

```groovy
dependencies {
    implementation files('libs/savrita-core.jar', 'libs/savrita-terminal.jar')
    implementation 'org.jline:jline-terminal:4.7.1'
    annotationProcessor files('libs/savrita-processor.jar', 'libs/savrita-core.jar')
}
```

Run `gradle installDist` and launch `./build/install/counter/bin/counter` in a terminal. The checkout version names the local files and does not imply publication. For the repository demos use [Example and Workbench](examples.md#explore-the-demonstration).

## Use javac directly

For the core-only [record tutorial](annotations/forms.md), save ReportDemo.java under src/main/java/demo and run these commands from the development project.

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
