# Build and verify the documentation

The site uses MkDocs 1.6.1 and Material for MkDocs 9.7.1. The root `mkdocs.yml` defines navigation, syntax highlighting, search, light and dark modes and Mermaid fences. Markdown pages and static assets live in `docs/`. The custom homepage template lives in `mkdocs-theme/`.

## Build locally

From the project directory, create a Python virtual environment and install the pinned site tools.

```sh
python3 -m venv build/docs-venv
. build/docs-venv/bin/activate
python -m pip install 'mkdocs==1.6.1' 'mkdocs-material==9.7.1'
python -m mkdocs build --strict
python -m mkdocs serve --dev-addr 127.0.0.1:8000
```

The static output is in `build/mkdocs-site/`. Run the site through HTTP so navigation and search resolve correctly. The documentation build is independent of Java compilation. If you also run `./gradlew clean`, recreate the virtual environment before the next documentation build.

Set `MKDOCS_SITE_URL` to the final base URL, including its path prefix and trailing slash, when building for deployment. Keep the generated directory structure intact. Mermaid diagrams render in the browser through Material's Mermaid integration.

## Verify a change

1. Run `./gradlew clean build processorJar` to compile the libraries, run the tests and check the API documentation and PMD rules.
2. Build the site with `--strict`. Fix missing pages, broken Markdown links and navigation warnings before publishing.
3. Check the home page at narrow and wide viewport sizes. Follow each route into the guides and return using the header.
4. Switch the documentation palette and inspect diagrams, code blocks and tables. The gallery's theme tabs are independent of this palette.
5. Compile the examples in a separate application. Exercise the [handover check](automation.md#exercise-a-form-without-a-tty) and an interactive terminal session. Confirm that exit restores the terminal.

Run `./gradlew javadoc processorJavadoc` to generate the three API references under `build/docs/javadoc/`. Open `core/index.html`, `terminal/index.html` or `processor/index.html` within that directory. Keep the three directories together so links from the terminal adapter and processor resolve to the matching core API. The Pages workflow copies the complete tree into the site and enables the API links in the footer.

## Refresh screenshots

The gallery uses captures of the actual example, not illustrations of individual controls. The workbench runs on a 100 × 25 virtual screen with direct RGB and mouse input enabled. The gallery occupies 58 × 18 cells at column 6, row 5. Capture the full workbench before opening the gallery. Select a theme, open **Display → Widget gallery** and wait for pending data to settle.

Use `root.scroll("gallery", offset)` after initial layout and call `driver.tick()` before taking a screenshot. The file names identify the theme and requested offset. The scroll region clamps requests beyond its last row. For chart variants, focus the chart strip and call `root.select("charts", index)` for indices 0 through 5.

Use `Automation.screenshot()` to obtain the composed SVG. The gallery images show the window at twice the SVG's native resolution. For example, render a saved frame with these commands.

```sh
rsvg-convert -z 2 --page-width 1044 --page-height 648 \
  --left=-108 --top=-180 -o gallery.png frame.svg
cwebp -lossless -quiet gallery.png -o gallery.webp
```

Keep sensitive data out of captures. The calendar date and animation phase can change between runs. Check visible names, selections and style differences before replacing an image.

## Capture motion

Scroll the gallery to row 135 and focus the button outside the visible region. The first five rows of the gallery body now contain the spinner and wave caption. Capture a sequence of frames from the same driver. The session clock determines when each view advances.

```java
root.focus("button");
driver.tick();
root.scroll("gallery", 135);
driver.tick();
for (int i = 0; i < 20; i++) {
    Thread.sleep(100);
    driver.tick();
    java.nio.file.Files.writeString(java.nio.file.Path.of("activity-%02d.svg".formatted(i)),
                                    driver.screenshot());
}
```

In a directory containing those SVG files, render the 14 × 5 region starting at column 7, row 6. Assemble the frames into an animated PNG. Keep the static theme previews for readers who prefer a still image.

```sh
for frame in activity-*.svg; do
  rsvg-convert -z 2 --page-width 252 --page-height 180 \
    --left=-126 --top=-216 -o "${frame%.svg}.png" "$frame"
done
ffmpeg -framerate 10 -i activity-%02d.png -plays 0 -f apng activity.png
```
