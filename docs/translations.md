# Localization and translation contributions

Choose a locale once when creating the application. To change language, launch again or create a new session with new messages and captions. Existing trees keep their language. The JVM default locale stays untouched. English is the base. Czech uses `cs`. Bundle lookup uses the JDK candidate sequence, including script and region, and per-key fallback to the English base. An unrelated JVM locale does not participate.

![Czech Counter form showing Název, Uložit and Zrušit, with F3 Přidat on the status line](assets/presentation/czech.webp)

Savrita renderer capture of the Czech starter after F3 and F9. The application's own status text remains literal.

![Czech Counter at 70 × 18 cells with Alt+P, Přidat and the effective F3 assignment](assets/presentation/gb1-count.webp)

![The same Counter with Alt+V on the disabled Vynulování počítadla row](assets/presentation/gb1-reset.webp)

The stable `count` and `reset` IDs survive localization. English uses `Cou~nt` and `R~eset` for Alt+N and Alt+E. Czech uses `~Počítání` and `~Vynulování počítadla` for Alt+P and Alt+V. The marker belongs to the group resource. Command captions remain plain text. The disabled marker appears until the first addition.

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

Resolve group captions through the selected bundle and its fallback before checking marked letters. Use `~` before an eligible standalone ASCII letter and `~~` for a literal tilde. Check the combined set for duplicate letters, especially when a partial translation inherits English groups. The translation validator checks bundle syntax and message arguments. Construct the actual application to check menu collisions. [Runtime assignments](commands.md#change-bindings-in-a-running-application) use the resolved caption and stable group ID.

Keep captions short. Renderer clipping, combining characters and CJK cell widths follow the selected terminal profile. Bidirectional layout, complex shaping and font coverage depend on the terminal. Use JDK NumberFormat and DateTimeFormatter with the application locale for application data.
