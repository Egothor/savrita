# Configure annotation processing in a separate application

The processor generates Java during compilation. The runtime needs the compiled companions and the libraries they call. The examples use Savrita 0.9.5. For development builds see [checkout setup](../development-build.md).

## Configure Gradle

Start with the [Counter project](../getting-started.md#prepare-a-separate-project). The `annotationProcessor` configuration contains both the processor and core. Explicitly select FormProcessor because the JAR has no service provider. For the core-only examples you may omit the terminal dependency. For [live bindings](live.md) add `implementation 'org.egothor:conflux:1.2.0'` to dependencies.

If declarations occur in test sources, add the same processor and core coordinates to `testAnnotationProcessor` and pass the same `-processor` arguments to `compileTestJava`. Keep the declaration and generated companion in the same compilation or make the compiled companion available to the later source set.

## Configure Maven

Use the [starter POM](../getting-started.md#pomxml) and the [Maven package command](../getting-started.md#run-counter). The compiler plugin explicitly selects the processor and its classpath.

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
