# Context help

Supply an ordered list of `HelpBrowser.Topic` records. Each has a stable ID, display title, [RichText](rich-text.md) body and a map from link destinations to topic IDs. Construct the browser with a fresh `RichTextViewer`. It owns the source and routing. Use the retained viewer for navigation and observation. Place the browser in a leaf or open that leaf in a modal or modeless window.

The initial page lists contents. Activate titles as links. Use **?** for contents, **[** for back, **]** for forward and **/** for search. The corresponding Alt+I, Alt+B, Alt+F and Alt+S shortcuts work where the application leaves them available. Click the corresponding header controls. Type a query, use Backspace to remove a grapheme, press Enter to search or Escape to cancel. Losing focus cancels the prompt. Search scans titles and logical text literally and case-sensitively. Results follow registry order, one per topic. An empty result page reports no matches.

Only mapped topic links navigate. Missing topics, broken mappings and unmapped destinations show a notice. Contents and results use internal topic IDs. Back and forward restore the saved logical selection and viewport where the allocation permits. Link focus follows the caret. A new page clears forward history. `replace(topics)` clears both directions and pending queries, refreshes the current topic if present and otherwise returns to contents.

![Modern Dark help with a topic open](assets/screens/documents/dark-help.webp)

## Build a topic

```java
import java.util.List;
import java.util.Map;
import org.egothor.savrita.ui.*;

RichText page = RichText.builder().paragraph("Use F8 to add an entry.").build();
HelpBrowser browser = new HelpBrowser(new RichTextViewer(page),
        List.of(new HelpBrowser.Topic("count", "Counting", page, Map.of())));
try (Observation.Subscription changes = browser.observe(event ->
        System.out.println(event.kind() + " " + event.result()))) {
    browser.open("count");
}
Node help = Node.leaf("help", browser);
```

Opening the topic reports its committed transition. The example retires the subscription before handing the leaf to the root. Use the [standalone report](rich-example.md) for a live F1 binding. The browser uses the viewer's text and link styling. Narrow screens wrap content and constrain the visible history page. The window owns focus and modal policy. Use direct Java for the topic registry.

| API | Initial setting and changes |
| --- | --- |
| `HelpBrowser(viewer, topics)` | Fresh viewer, required registry, contents page, history 32 |
| `HelpBrowser(viewer, topics, history)` | Explicit history limit, fixed at construction |
| `replace(List<Topic>)`, `current()`, `state()` | Replace registry or inspect the current ID and metadata |
| `contents()`, `open(String)`, `back()`, `forward()` | Navigate on the UI owner. Unknown IDs fail to open. |
| `beginSearch()`, `cancelSearch()`, `search(String)` | Prompt initially inactive. Search within the registry. |

<a href="../javadoc/core/org/egothor/savrita/ui/HelpBrowser.html#observe(java.util.function.Consumer)">HelpBrowser.observe</a> returns a subscription. Change supplies source, target, cause, kind, result, link offset and before and after state. State includes generation, topic, results, history counts, prompt activity and length. No replay. Nested changes queue, failures leave other listeners active and close retires the subscription. See [help events](listeners-rich.md#d12-help).

```mermaid
stateDiagram-v2
    Contents --> Topic : open known ID
    Topic --> Results : search
    Results --> Topic : choose result
    Topic --> Contents : contents
    Topic --> Topic : back or forward
```

## F1 registration

Use `browser.help(context, show, fallback)` as the command of a `StatusBar.Action(FunctionKey.F1, command)`. Resolve the current focus at invocation time. A known ID selects the topic before the application shows it. A missing ID, null or failed resolution invokes the supplied fallback. A newer operation during resolution supersedes the older request. Keep existing help bindings where no browser is configured. F1 shares the existing Alt+H input. See the [application example](rich-example.md).

## Limits

Up to 256 topics share 4 Mi UTF-16 units including IDs, titles, link mappings and document charges. IDs and titles are limited to 128 units. Each topic has up to 256 mappings. Search accepts 1–256 units and returns up to 256 results. History defaults to 32 entries with a configurable range of 1–64 across both directions. Close releases the registry, viewer, history and [subscriptions](listeners-rich.md).
