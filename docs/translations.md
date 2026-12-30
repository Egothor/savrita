# Localization and translation contributions

Choose a locale once when creating the application. English is the base. Czech uses `cs`. Bundle lookup uses the JDK candidate sequence, including script and region, and per-key fallback to the English base. An unrelated JVM locale does not participate.

![Czech Counter form showing Název, Uložit and Zrušit, with F3 Přidat on the status line](assets/presentation/czech.webp)

Savrita renderer capture of the Czech starter after F3 and F9. The application's own status text remains literal.

The starter uses application captions in `src/main/resources/demo/messages.properties` and `messages_cs.properties`. Its menu uses `@MenuGroup.resource`, and `@Label` identifies command and form captions. A literal remains literal. Stable command IDs are independent of labels. The direct example reads the same bundle.

```java
--8<-- "examples/starter/src/main/java/demo/LocalizedCounter.java"
```

Use the complete `examples/starter` directory for the [interactive starter build](getting-started.md#run-counter). If you copied only the tutorial files, add the Java class above as `src/main/java/demo/LocalizedCounter.java` and the following three properties files under `src/main/resources/demo/` before building.

??? example "messages.properties"

    ```properties
    --8<-- "examples/starter/src/main/resources/demo/messages.properties"
    ```

??? example "messages_cs.properties"

    ```properties
    --8<-- "examples/starter/src/main/resources/demo/messages_cs.properties"
    ```

??? example "messages_fr.properties"

    ```properties
    --8<-- "examples/starter/src/main/resources/demo/messages_fr.properties"
    ```

In a terminal, run

```sh
java -cp 'target/counter-1.0.jar:target/lib/*' demo.LocalizedCounter cs-CZ
```

F3 adds one entry. F9 opens the form. Use the same command with a final stylesheet path to [import an exported theme](designer.md). For Gradle use `build/install/counter/lib/*` as the classpath.

## Contribute a language

Copy the English `messages.properties` in the owning package to `messages_fr.properties` or the appropriate JDK locale suffix. The framework bundle is under `core/src/main/resources/org/egothor/savrita/ui`. The Designer bundle is under `designer/src/main/resources/org/egothor/savrita/designer`. Translate values only. Keep keys, app IDs, shortcuts and placeholders intact. Use native UTF-8. In properties syntax escape a leading space or a literal backslash. A trailing backslash continues the logical line. Plain strings keep apostrophes and braces literally. In declared MessageFormat patterns double a literal apostrophe and preserve argument indices and types.

Run `./gradlew validateTranslations`. English and Czech require complete coverage. A partial volunteer bundle reports missing keys and uses English fallback. The check rejects unknown keys, decoded duplicates, malformed UTF-8 or escapes, unsafe controls and incompatible message arguments. Submit the properties files in an ordinary pull request. No locale registration or Java changes are required.

Keep captions short. Renderer clipping, combining characters and CJK cell widths follow the selected terminal profile. Bidirectional layout, complex shaping and font coverage depend on the terminal. Use JDK NumberFormat and DateTimeFormatter with the application locale for application data.
