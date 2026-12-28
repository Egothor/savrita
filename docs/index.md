---
template: home.html
title: Savrita
description: A Java 25 library for developers building interactive console applications.
---

<section class="sv-hero" aria-labelledby="intro">
  <img src="assets/images/terminal.webp" alt="" width="1984" height="794" fetchpriority="high">
  <div class="sv-wrap">
    <div class="sv-copy">
      <p class="sv-kicker">Java 25 console application library</p>
      <h1 id="intro">Savrita</h1>
      <p>Build your own console application in Java. Compose controls, handle keyboard input and update the interface as data arrives.</p>
      <div class="sv-links">
        <a href="getting-started/">Build your first app</a>
        <a href="widgets/">Widget reference</a>
      </div>
    </div>
  </div>
</section>
<section class="sv-wrap sv-example" aria-labelledby="example">
  <div>
    <h2 id="example">Ask for confirmation in Java</h2>
    <p>Capture a validated value, then open a modal dialog. Savrita restores focus when the dialog closes. Your callback runs only when the user confirms.</p>
    <pre><code>String name = team.value().strip();
Rect bounds = new Rect(3, 5, 38, 6);
String prompt = "Accept " + name + "?";
root.confirm(bounds, prompt, () -&gt; {
    accepted = "Accepted: " + name;
    root.invalidate();
});</code></pre>
    <a href="getting-started/">Build and run this form →</a>
  </div>
  <a href="forms/"><img src="assets/screens/handover.webp" alt="The handover application asking the operator to confirm the team name" width="828" height="468"></a>
</section>
<section class="sv-wrap sv-paths" aria-label="Documentation">
  <a href="widgets/"><h2>Widgets</h2><p>Choose controls, compare themes and tune the way a view handles input.</p></a>
  <a href="annotations/"><h2>Annotations</h2><p>Generate an editor from a record or bind a custom form to a model.</p></a>
  <a href="data/"><h2>Data and updates</h2><p>Connect a source, page through records and reconcile uncertain writes.</p></a>
  <a href="automation/"><h2>Automation</h2><p>Send input in memory and capture a frame without opening a terminal.</p></a>
</section>
