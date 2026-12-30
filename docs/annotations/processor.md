# Configure annotation processing in a separate application

The processor generates Java during compilation. The runtime needs the compiled companions and the libraries they call. The examples use Savrita 0.9.3. For development builds see [checkout setup](../development-build.md).

## Configure Gradle

Start with the [Counter project](../getting-started.md#prepare-a-separate-project). The `annotationProcessor` configuration contains both the processor and core. Explicitly select FormProcessor because the JAR has no service provider. For the core-only examples you may omit the terminal dependency. For [live bindings](live.md) add `implementation 'org.egothor:conflux:1.2.0'` to dependencies.

If declarations occur in test sources, add the same processor and core coordinates to `testAnnotationProcessor` and pass the same `-processor` arguments to `compileTestJava`. Keep the declaration and generated companion in the same compilation or make the compiled companion available to the later source set.

## Configure Maven

Use Maven 3.9 and JDK 25. Create the [Counter directory and Java file](../getting-started.md#declare-the-desktop). Save this `pom.xml` in the project root. Maven resolves the dependencies from Maven Central. Terminal brings in JLine at runtime. The compiler plugin explicitly selects the processor and its classpath.

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>demo</groupId>
  <artifactId>counter</artifactId>
  <version>1.0</version>
  <properties>
    <savrita.version>0.9.3</savrita.version>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
  </properties>
  <dependencies>
    <dependency>
      <groupId>org.egothor</groupId>
      <artifactId>savrita-core</artifactId>
      <version>${savrita.version}</version>
    </dependency>
    <dependency>
      <groupId>org.egothor</groupId>
      <artifactId>savrita-terminal</artifactId>
      <version>${savrita.version}</version>
    </dependency>
  </dependencies>
  <build>
    <plugins>
      <plugin>
        <groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-compiler-plugin</artifactId>
        <version>3.14.1</version>
        <configuration>
          <release>25</release>
          <annotationProcessors>
            <annotationProcessor>org.egothor.savrita.processor.FormProcessor</annotationProcessor>
          </annotationProcessors>
          <annotationProcessorPaths>
            <path>
              <groupId>org.egothor</groupId>
              <artifactId>savrita-processor</artifactId>
              <version>${savrita.version}</version>
            </path>
            <path>
              <groupId>org.egothor</groupId>
              <artifactId>savrita-core</artifactId>
              <version>${savrita.version}</version>
            </path>
          </annotationProcessorPaths>
        </configuration>
      </plugin>
    </plugins>
  </build>
</project>
```

For Counter, compile and launch in the attached terminal.

```sh
mvn compile org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath -Dmdep.outputFile=classpath.txt
java -cp "target/classes:$(cat classpath.txt)" demo.Counter
```

The generated sources are under `target/generated-sources/annotations/demo/`. Check that `classpath.txt` contains core, terminal and JLine but excludes the processor.

## Run a tutorial

Save a complete Java example under `src/main/java/demo/` with the filename given in its chapter. Start with [ReportDemo.java](forms.md) and run from the application directory.

```sh
gradle run -Pdemo=demo.ReportDemo
```

For another example, specify its fully qualified class name. For instance, after adding [Editor.java](bindings.md), run

```sh
gradle run -Pdemo=demo.Editor
```

The Gradle Java plugin writes generated sources under `build/generated/sources/annotationProcessor/java/main/demo/`. Look for `BudgetForm.java` after compiling `ReportDemo.java`. The generated class is package-local even though `ReportDemo` is public. Nested declarations use their simple names, so two nested records named `Budget` in the same package would compete for the same file.

## Use javac directly

See [local JARs and javac](../development-build.md#use-javac-directly) for the checkout-only workflow.

## Diagnose the first compiler error

| Symptom | Check |
| --- | --- |
| The compiler cannot find `FormProcessor` | Confirm the processor JAR is on the processor path and the fully qualified name is correct. |
| The compiler cannot load a Savrita annotation or control class while running the processor | Include the core JAR on the processor path as well as the application classpath. |
| The compiler cannot find a generated companion | Check that processing is enabled for that source set, the owner has a generating declaration, and the calling code is in the same package. |
| The compiler reports a duplicate generated type | Check for equal simple names in the same package and for generated sources copied into a handwritten source directory. |
| The compiler reports an invalid part, predicate or target | Correct the declaration named in the diagnostic before investigating downstream missing-type errors. |

The optional processor flag `-Asavrita.licenseHeader` adds the Savrita project notice to generated files. It is intended for Savrita's own build. Leave it out of an external application unless that notice applies to the generated source.
