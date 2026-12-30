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
      <p>Build interactive tools for a real terminal. Generate menus, actions, listeners and record forms at compile time, or compose them in Java. Theme the interface and load large data sets in bounded pages as work completes.</p>
      <div class="sv-links">
        <a href="getting-started/">Build your first app</a>
        <a href="widgets/">Widget reference</a>
      </div>
    </div>
  </div>
</section>
<section class="sv-wrap sv-example" aria-labelledby="example">
  <div>
    <h2 id="example">Count entries with one action</h2>
    <p>The Counter desktop shares one command between the Count menu and F8. The status line shows the total after each addition.</p>
    <pre><code>@Action(id = "add", label = "Add", key = FunctionKey.F8,
        place = {@Place(group = "count", order = 0),
                 @Place(surface = Place.Surface.STATUS, order = 0)})
void add() {
    count++;
}</code></pre>
    <a href="getting-started/">Build and run Counter →</a>
  </div>
  <a href="getting-started/"><img src="assets/screens/annotations/counter-dark.webp" alt="CounterDesktop in Modern Dark, RGB, with Count open and Total 2" width="1152" height="576"></a>
</section>
