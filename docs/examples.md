# Example sources

These files come directly from the Savrita checkout used to build this guide. Expand an example to read it in context. The generated companion classes appear during compilation. See [processor setup](annotations/processor.md) for the build instructions.

## ReportOptions

A record editor with dependent inputs, a dynamic list of units and a record-level validation rule.

??? example "Show ReportOptions.java"

    ```java
    --8<-- "examples/src/main/java/org/egothor/savrita/example/ReportOptions.java"
    ```

## Settings

A custom form with tabs, validation, temporary input and a confirmation callback.

??? example "Show Settings.java"

    ```java
    --8<-- "examples/src/main/java/org/egothor/savrita/example/Settings.java"
    ```

## Workbench

The example window tree and its commands, views, resource adapters and shared state.

??? example "Show Workbench.java"

    ```java
    --8<-- "examples/src/main/java/org/egothor/savrita/example/Workbench.java"
    ```

## LiveBindingsTest

Integration tests for shared values, periodic callbacks and cleanup when windows close.

??? example "Show LiveBindingsTest.java"

    ```java
    --8<-- "examples/src/test/java/org/egothor/savrita/example/LiveBindingsTest.java"
    ```
