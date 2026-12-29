# Build and verify the documentation

The site uses MkDocs 1.6.1 and Material for MkDocs 9.7.1. The root `mkdocs.yml` defines navigation, syntax highlighting, search, light and dark modes and Mermaid fences. Markdown pages and static assets live in `docs/`. The custom homepage template lives in `mkdocs-theme/`.

## Build locally

From the project directory, create a Python virtual environment and install the pinned site tools.

```sh
python3 -m venv build/docs-venv
. build/docs-venv/bin/activate
python -m pip install -r requirements-docs.txt
./gradlew javadoc processorJavadoc --no-daemon
SAVRITA_API_DOCS=true python -m mkdocs build --strict
cp -R build/docs/javadoc build/mkdocs-site/javadoc
python -m mkdocs serve --dev-addr 127.0.0.1:8000
```

The static output is in `build/mkdocs-site/`. Run the site through HTTP so navigation and search resolve correctly. For a Markdown-only preview, omit the Gradle and copy commands and run `python -m mkdocs build --strict` without enabling API links. If you also run `./gradlew clean`, recreate the virtual environment before the next documentation build.

Set `MKDOCS_SITE_URL` to the final base URL, including its path prefix and trailing slash, when building for deployment. Keep the generated directory structure intact. Mermaid diagrams render in the browser through Material's Mermaid integration.

## Verify a change

1. Run `./gradlew clean build processorJar` to compile the libraries, run the tests and check the API documentation and PMD rules.
2. Build the site with `--strict`. Fix missing pages, broken Markdown links and navigation warnings before publishing.
3. Check the home page at narrow and wide viewport sizes. Follow each route into the guides and return using the header.
4. Switch the documentation palette and inspect diagrams, code blocks and tables. The gallery's theme tabs are independent of this palette.
5. Compile the examples in a separate application. Exercise the [handover check](automation.md#exercise-a-form-without-a-tty) and an interactive terminal session. Confirm that exit restores the terminal.

Run `./gradlew javadoc processorJavadoc` to generate the three API references under `build/docs/javadoc/`. Open `core/index.html`, `terminal/index.html` or `processor/index.html` within that directory. Keep the three directories together so links from the terminal adapter and processor resolve to the matching core API. The Pages workflow checks each module's entry point, introduction and copyright and rejects unresolved references. Serve the assembled site at its root and follow the footer links to each module.

## Refresh screenshots

Follow [Generate the documentation captures](automation.md#generate-the-documentation-captures) for the automated gallery and guide exports. The manifest includes the cell rectangle and source SVG digest for each image. Review the rendered pages and the complete screenshots before accepting a new set.
