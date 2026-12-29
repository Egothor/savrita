# Scrolling, charts and activity

[Event catalogue](listeners.md#event-catalogue) · [Delivery and lifetime](listeners.md#delivery-and-lifetime) · [Component matrix](listeners-matrix.md)

## Scroll bars and linked models

A plain model reports RANGE through the initiating bar only after a confirmed move. A linked ObservableModel owns the range and reports changes from any source. Subscribe once to that model for shared movement. A bar still reports DRAG_STARTED, DRAG_FINISHED and DRAG_CANCELLED. Range carries total, visible page and position. Clamping to an unchanged position is silent. Tree.scrollModel(), Paragraph.observableModel() and ErrorDisplay.observableModel() expose the shared interface.

- `Observation.Subscription ScrollBar.observe(Consumer<ScrollBar.Change> listener)`
- `Observation.Subscription ScrollBar.ObservableModel.observeRange(Consumer<ScrollBar.RangeChange> listener)`

Payload components in declaration order

- `ScrollBar.Change(Observation.Target target, Axis axis, Kind kind, Range before, Range after, Observation.Cause cause)`
- `ScrollBar.RangeChange(Range before, Range after, Observation.Cause cause, Observation.Target target)`
- `ScrollBar.Range(int total, int page, int position)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveRange {
    static void observeScrollBar(ScrollBar source, Consumer<ScrollBar.Change> listener, Runnable operation) {
        try (var subscription = source.observe(listener)) {
            operation.run();
        }
    }

    static void observeRangeObservableModel(ScrollBar.ObservableModel source, Consumer<ScrollBar.RangeChange> listener, Runnable operation) {
        try (var subscription = source.observeRange(listener)) {
            operation.run();
        }
    }
}
```

## Charts and stored gauges

One replacement produces one event after the series is copied. DataChanged reports a revision, series number, prior and current counts and a half-open changed interval. It excludes the samples. Only DUAL and MIRROR accept second(). LINE and SCATTER also report changed endpoint labels and requested Braille preference. The effective profile does not change that preference. GAUGE reports ValueChanged or FormatChanged instead. Equivalent samples and equivalent formats are silent.

- `Observation.Subscription TextChart.observeChart(Consumer<TextChart.Change> listener)`

Payload components in declaration order

- `TextChart.DataChanged(Observation.Target target, Observation.Cause cause, long generation, int series, int previousCount, int count, int from, int to)`
- `TextChart.ValueChanged(Observation.Target target, Observation.Cause cause, int previous, int current)`
- `TextChart.RenderModeChanged(Observation.Target target, Observation.Cause cause, boolean braille)`
- `TextChart.AxesChanged(Observation.Target target, Observation.Cause cause, String start, String end)`
- `TextChart.FormatChanged(Observation.Target target, Observation.Cause cause, GaugeFormat previous, GaugeFormat current)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveChart {
    static void observeChartTextChart(TextChart source, Consumer<TextChart.Change> listener, Runnable operation) {
        try (var subscription = source.observeChart(listener)) {
            operation.run();
        }
    }
}
```

## Paragraph and error disclosure

Paragraph reports a setting and revision with old and current UTF-16 lengths. Changes in wrapping or position use the observable range. A syntax strategy has no token listener. ErrorDisplay switches its body and resets the position before reporting the expanded flag. A changed range can precede disclosure. No summary, diagnostic text, token or source line is included.

- `Observation.Subscription Paragraph.observeParagraph(Consumer<Paragraph.Change> listener)`
- `Observation.Subscription ErrorDisplay.observeDetails(Consumer<ErrorDisplay.DetailsChanged> listener)`

Payload components in declaration order

- `Paragraph.Change(Observation.Target target, Observation.Cause cause, Setting setting, long revision, int previousLength, int length)`
- `ErrorDisplay.DetailsChanged(Observation.Target target, Observation.Cause cause, boolean expanded)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveParagraph {
    static void observeParagraphParagraph(Paragraph source, Consumer<Paragraph.Change> listener, Runnable operation) {
        try (var subscription = source.observeParagraph(listener)) {
            operation.run();
        }
    }

    static void observeDetailsErrorDisplay(ErrorDisplay source, Consumer<ErrorDisplay.DetailsChanged> listener, Runnable operation) {
        try (var subscription = source.observeDetails(listener)) {
            operation.run();
        }
    }
}
```

## Animation scheduling

Spinner and WaveText inherit this final registration. Changing pause, resume or interval reports the old and new scheduling state. An equal setting is silent. The application owns the active predicate. Sampling it, advancing a frame and painting do not produce activity events.

- `Observation.Subscription AnimatedView.observeActivity(Consumer<AnimatedView.ActivityStateChanged> listener)`

Payload components in declaration order

- `AnimatedView.State(boolean paused, int intervalMillis)`
- `AnimatedView.ActivityStateChanged(Observation.Target target, Observation.Cause cause, State previous, State current)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveActivity {
    static void observeActivityAnimatedView(AnimatedView source, Consumer<AnimatedView.ActivityStateChanged> listener, Runnable operation) {
        try (var subscription = source.observeActivity(listener)) {
            operation.run();
        }
    }
}
```
