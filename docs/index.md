---
template: home.html
title: Savrita
description: A terminal-native Java 25 framework for inline CLI progress and interactive applications with bounded asynchronous data access.
search:
  exclude: true
---

<section class="sv-hero" aria-labelledby="intro">
  <div class="sv-wrap sv-split">
    <div class="sv-copy">
      <p class="sv-kicker">Savrita · Java 25 terminal framework</p>
      <h1 id="intro">From inline progress to data-intensive terminal applications.</h1>
      <p>Add live status to an existing CLI or build a desktop with windows and dialogs. Compose it in Java or generate bindings at compile time. Load data asynchronously within explicit resource limits.</p>
      <div class="sv-links">
        <a href="getting-started/">Getting Started</a>
        <a href="examples/">Explore examples</a>
      </div>
      <div class="sv-more">
        <a href="inline/">Inline output →</a>
        <a href="designer/">Theme Designer →</a>
      </div>
    </div>
    <figure>
      <a href="assets/presentation/desktop.webp"><img src="assets/presentation/desktop.webp" alt="Savrita Workbench with the live inspector and a line chart open over three linked collections" width="1800" height="1008" fetchpriority="high"></a>
      <figcaption>Workbench · Live inspector and chart windows over a shared selection. Savrita renderer capture.</figcaption>
    </figure>
  </div>
</section>
<section class="sv-wrap sv-pair" aria-label="Two ways to use Savrita">
  <article>
    <h2>Keep your CLI in control</h2>
    <p>Update progress in the main terminal buffer. Insert log lines above it, then close the display and resume ordinary output. Choose plain text for redirection.</p>
    <figure class="sv-trace">
      <pre><samp>Starting file check
Checking 1 / 2   Waiting
Read report.txt
Checking 1 / 2   Waiting
…ed 2 / 2        Done
Back to the CLI</samp></pre>
      <figcaption>PTY output trace · Text fragments in write order. The log restores the status. The last update sends only changed cells.</figcaption>
    </figure>
    <a href="inline/">Run the inline example →</a>
  </article>
  <article>
    <h2>Give operators a desktop</h2>
    <p>Keep a chart and an inspector open while a modal asks for a decision. Savrita routes keyboard and mouse input to the active window.</p>
    <figure>
      <a href="assets/presentation/modal.webp"><img src="assets/presentation/modal.webp" alt="Report ready message with an OK button over the Workbench chart and inspector" width="1800" height="1008" loading="lazy"></a>
      <figcaption>Workbench · Modal message over two open windows.</figcaption>
    </figure>
    <a href="applications/">Choose an interactive application →</a>
  </article>
</section>
<section class="sv-band" aria-labelledby="data">
  <div class="sv-wrap sv-split sv-visual-first">
    <figure>
      <a href="assets/presentation/records.webp"><img src="assets/presentation/records.webp" alt="Workbench table with record R1 selected in the indexed table, cursor list and tree" width="1800" height="1008" loading="lazy"></a>
      <figcaption>Workbench · Ten million synthetic logical records, generated on demand. This fixture measures neither throughput nor storage capacity.</figcaption>
    </figure>
    <div>
      <h2 id="data">Browse ten million records by page</h2>
      <p>Jump to the last seven rows without building a ten-million-element list. An indexed table, cursor list and tree share a selection. Asynchronous sources load pages within bounded worker, queue and result budgets.</p>
      <a href="data/workbench/">Run the large-data Workbench →</a>
      <p>Browse directories as entries arrive. Use temporary compressed storage and external sorting for larger collections.</p>
      <div class="sv-more">
        <a href="data/resources/">Resource lifecycle</a>
        <a href="spill-store/">Temporary storage</a>
        <a href="data/spill-records/">External sorting</a>
        <a href="data/">Data guides</a>
        <a href="assets/screens/directory/dark-details.webp">Directory capture</a>
      </div>
    </div>
  </div>
</section>
<section class="sv-wrap sv-pair" aria-label="Application composition and commands">
  <article>
    <h2>Bind a form to a Java record</h2>
    <p>Generate typed forms, shared commands and typed listeners at compile time. Validate changes before applying a record. Use ordinary Java APIs for hand-built views.</p>
    <figure>
      <a href="assets/screens/annotations/report.webp"><img src="assets/screens/annotations/report.webp" alt="Generated Report options form with a unit selector, a row limit and Save and Cancel buttons" width="1440" height="864" loading="lazy"></a>
      <figcaption>Report options · A generated form with dependent fields.</figcaption>
    </figure>
    <div class="sv-more">
      <a href="annotations/forms/">Generate a form</a>
      <a href="annotations/listeners/">Typed listeners</a>
      <a href="direct/">Direct Java</a>
    </div>
  </article>
  <article>
    <h2>Find a command by name or key</h2>
    <p>Use one action from the menu, status line or palette. Set shortcuts at startup. Offer asynchronous suggestions in editable fields and commit only an explicit choice.</p>
    <figure>
      <a href="assets/presentation/palette.webp"><img src="assets/presentation/palette.webp" alt="Czech command palette with search input and F3 Přidat and F9 Nastavení" width="1260" height="648" loading="lazy"></a>
      <figcaption>Localized Counter · F3 replaces the default Add shortcut.</figcaption>
    </figure>
    <a href="commands/">Try commands and suggestions →</a>
  </article>
</section>
<section class="sv-band" aria-labelledby="documents">
  <div class="sv-wrap sv-split">
    <div>
      <h2 id="documents">Read, edit and explain the data</h2>
      <p>Plot a trend beside the records behind it. Edit a document, follow a log or preview Markdown. Offer contextual help and a session clipboard without leaving the application.</p>
      <div class="sv-more">
        <a href="documents/">Document workflow</a>
        <a href="rich-example/">Report and help</a>
        <a href="gallery/">Chart and widget gallery</a>
        <a href="graphics/#visual-graphics-gallery">Graphics rendering comparison</a>
        <a href="assets/screens/chart-2.webp">Line chart</a>
        <a href="document-clipboard/">Clipboard</a>
      </div>
    </div>
    <figure>
      <a href="assets/screens/documents/dark-rich.webp"><img src="assets/screens/documents/dark-rich.webp" alt="Workbench document editor with a formatted report, headings and highlighted text in a preview window" width="1800" height="900" loading="lazy"></a>
      <figcaption>Workbench · Formatted report over the document editor.</figcaption>
    </figure>
  </div>
</section>
<section class="sv-wrap sv-split sv-visual-first" aria-labelledby="themes">
  <figure>
    <a href="assets/presentation/preview-0.webp"><img src="assets/presentation/preview-0.webp" alt="Theme Designer showing focused and disabled fields, a checkbox, table and progress bar over the stylesheet" width="1800" height="1152" loading="lazy"></a>
    <figcaption>Theme Designer · True color preview over a saved stylesheet.</figcaption>
  </figure>
  <div>
    <h2 id="themes">Design a theme in the terminal</h2>
    <p>Use the standalone Theme Designer to edit roles and states. Preview true color, ANSI colors and monochrome with ASCII glyphs. Export a stylesheet and load it in another application without recompiling.</p>
    <a href="designer/">Build and run Theme Designer →</a>
    <div class="sv-more">
      <a href="assets/presentation/editing.webp">View the editor</a>
      <a href="assets/presentation/role.webp">Edit a role</a>
      <a href="assets/presentation/preview-2.webp">Monochrome preview</a>
    </div>
  </div>
</section>
<section class="sv-band" aria-label="Localization and testing">
  <div class="sv-wrap sv-pair">
    <article>
      <h2>Translate the interface</h2>
      <p>Choose a locale per application. English and Czech bundles cover the framework and Designer. Contribute another language with UTF-8 properties files and a validation command.</p>
      <figure>
        <a href="assets/presentation/czech.webp"><img src="assets/presentation/czech.webp" alt="Czech name form with save and cancel actions and localized shortcuts" width="1260" height="648" loading="lazy"></a>
        <figcaption>Localized Counter · Czech form and system actions.</figcaption>
      </figure>
      <div class="sv-more">
        <a href="translations/">Run a localized app</a>
        <a href="translations/#contribute-a-language">Contribute a translation</a>
      </div>
    </article>
    <article>
      <h2>Test the same input paths</h2>
      <p>Drive keys, clicks, resize and controlled completions without a TTY. Assert the resulting state and capture the actual rendered frame as SVG for review.</p>
      <figure>
        <a href="assets/screens/automation/confirm.webp"><img src="assets/screens/automation/confirm.webp" alt="Shift handover confirmation with Operations selected and Confirm focused" width="1080" height="576" loading="lazy"></a>
        <figcaption>Automation · A deterministic handover confirmation.</figcaption>
      </figure>
      <div class="sv-more">
        <a href="automation/">Test a session</a>
        <a href="automation/#capture-the-current-frame">Capture SVG</a>
      </div>
    </article>
  </div>
</section>
