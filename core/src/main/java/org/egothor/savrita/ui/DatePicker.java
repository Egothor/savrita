/*
 * SPDX-License-Identifier: BSD-3-Clause
 *
 * BSD 3-Clause License
 *
 * Copyright (c) 2026, Leo Galambos
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. Neither the name of the copyright holder nor the names of its
 *    contributors may be used to endorse or promote products derived from
 *    this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

package org.egothor.savrita.ui;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Objects;
import java.util.Set;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Monday-first monthly calendar with keyboard and pointer selection.
 * Dates must fall between years 1 and 9999 inclusive.
 */
public class DatePicker implements View {
    final ControlEvents events = new ControlEvents();
    private Delivery.Signal<Observation.DateChange> changes;
    private LocalDate date;
    private LocalDate highlight;
    private boolean modern;
    private java.util.Locale locale = java.util.Locale.ROOT;
    private LocalDate today = LocalDate.now();

    void presentation(boolean modern) {
        this.modern = modern;
        if (!modern && !highlight.equals(date)) {
            update(date, date, marked, Observation.Cause.LAYOUT);
        }
    }

    /**
     * Reads keyboard navigation date.
     *
     * @return keyboard navigation date
     */
    public LocalDate highlight() {
        return highlight;
    }

    /**
     * Reads visible month.
     *
     * @return visible month
     */
    public YearMonth visibleMonth() {
        return YearMonth.from(highlight);
    }

    /**
     * Sets locale.
     *
     * @param locale weekday label locale
     */
    public void locale(java.util.Locale locale) {
        this.locale = Objects.requireNonNull(locale);
        invalidate.run();
    }

    /**
     * Sets today.
     *
     * @param today reference date for the today marker
     */
    public void today(LocalDate today) {
        this.today = Objects.requireNonNull(today);
        invalidate.run();
    }

    /**
     * Observes navigation, selection and marks in one coherent snapshot.
     * Changes include both the preview and committed date as well as immutable marks. Equal assignments are
     * silent. Close the registration on the owner thread. Detachment retires it.
     *
     * @param listener observer
     * @return scoped registration
     */
    public Observation.Subscription observeDate(java.util.function.Consumer<Observation.DateChange> listener) {
        if (changes == null) {
            changes = events.signal();
        }
        return changes.subscribe(listener);
    }

    private void update(LocalDate cursor, LocalDate selected, Set<LocalDate> days, Observation.Cause cause) {
        Observation.Cause prior = events.begin(cause);
        try {
            LocalDate before = date;
            LocalDate priorHighlight = highlight;
            Set<LocalDate> previous = marked;
            date = selected;
            highlight = cursor;
            marked = days;
            if (changes != null && changes.active()) {
                changes.emit(new Observation.DateChange(this, events.target(), priorHighlight, highlight,
                        before, date, previous, marked, events.cause()));
            }
            if (!Objects.equals(before, date)) {
                events.changed();
            }
            invalidate.run();
        } finally {
            events.end(prior);
        }
    }
    private Set<LocalDate> marked = Set.of();
    private Runnable invalidate = () -> {};

    /**
     * Creates a calendar with an initial date.
     *
     * @param date selected date in years 1 through 9999
     * @throws IllegalArgumentException for a date outside years 1 through 9999
     * @throws NullPointerException for a null date
     */
    public DatePicker(LocalDate date) {
        value(date);
    }

    /**
     * Reads the current value.
     *
     * @return current selection
     */
    public LocalDate value() {
        return date;
    }

    /**
     * Replaces the marked days, independently of selection and month navigation.
     *
     * @param days up to 366 dates in years 1 through 9999
     * @throws IllegalArgumentException for an excessive count or an unsupported year
     * @throws NullPointerException for a null set or date
     */
    public void marked(Set<LocalDate> days) {
        if (days.size() > 366 || days.stream().anyMatch(day -> day.getYear() < 1 || day.getYear() > 9999)) {
            throw new IllegalArgumentException("Expected up to 366 days in years 1–9999");
        }
        Set<LocalDate> copy = Set.copyOf(days);
        if (!marked.equals(copy)) {
            update(highlight, date, copy, Observation.Cause.PROGRAMMATIC);
        }
    }

    /**
     * Reads the immutable set of marked days.
     *
     * @return marked dates across all months
     */
    public Set<LocalDate> marked() {
        return marked;
    }

    /**
     * Changes the selected date and displayed month.
     *
     * @param date selected date in years 1 through 9999
     * @throws IllegalArgumentException for a date outside years 1 through 9999
     * @throws NullPointerException for a null date
     */
    public void value(LocalDate date) {
        if (date.getYear() < 1 || date.getYear() > 9999) {
            throw new IllegalArgumentException("Expected years 1–9999");
        }
        if (!date.equals(this.date) || !date.equals(highlight)) {
            update(date, date, marked, Observation.Cause.PROGRAMMATIC);
        }
    }

    /**
     * Registers the redraw callback for changes to dates or markings.
     *
     * @param invalidate owner-thread invalidation signal
     * @throws NullPointerException for a null signal
     */
    @Override public void attached(Runnable invalidate) {
        this.invalidate = Objects.requireNonNull(invalidate);
    }

    /**
     * Draws the selected month with a Monday-first calendar and marked dates.
     *
     * @param canvas drawing target valid for this paint call only
     */
    @Override public void paint(Canvas canvas) {
        modern = !canvas.legacy();
        YearMonth month = visibleMonth();
        if (modern) {
            canvas.text(0, canvas.glyph(org.egothor.savrita.render.GlyphSet.Role.PREVIOUS)
                    + "      " + month + "       " + canvas.glyph(org.egothor.savrita.render.GlyphSet.Role.NEXT));
            for (int i = 0; i < 7; i++) {
                String name = java.time.DayOfWeek.of(i + 1).getDisplayName(java.time.format.TextStyle.SHORT, locale);
                canvas.text(1, 1 + i * 3, 2, name);
            }
        } else {
            canvas.text(0, "<      " + month + "       >");
            canvas.text(1, " Mo Tu We Th Fr Sa Su");
        }
        int first = month.atDay(1).getDayOfWeek().getValue() - 1;
        for (int day = 1; day <= month.lengthOfMonth(); day++) {
            int cell = first + day - 1;
            int row = 2 + cell / 7;
            int x = cell % 7 * 3;
            if (canvas.visible(row, x, 3)) {
                LocalDate current = month.atDay(day);
                boolean chosen = date.equals(current);
                boolean special = marked.contains(current);
                boolean focused = canvas.focused() && highlight.equals(current);
                String state = focused ? modern && chosen ? "focus selected" : "focus" : chosen ? "selected" : "";
                String role = special ? "markedDay" : "day";
                if (modern && current.equals(today)) {
                    role += " today";
                }
                View.Canvas target = canvas.strip(row, x, 3, role, state);
                String marker = chosen ? special ? "+" : ">" : special ? "*" : " ";
                if (modern && !chosen) {
                    marker = focused ? special ? "!" : "^" : special ? "*" : current.equals(today) ? "." : " ";
                }
                target.text(0, marker + (day < 10 ? " " : "") + day);
            }
        }
    }

    /**
     * Navigates by day, week or month. Modern mode commits on selection.
     * Legacy navigation updates the selected day immediately.
     *
     * @param input focused keyboard event
     * @return true if the navigation key was consumed
     */
    @Override public boolean handle(Input input) {
        if (!input.standard()) {
            return false;
        }
        if (modern && (input.key() == Key.ENTER || input.space())) {
            if (!date.equals(highlight)) {
                update(highlight, highlight, marked, Observation.Cause.KEYBOARD);
            }
            return true;
        }
        LocalDate next = switch (input.key()) {
            case LEFT -> highlight.minusDays(1);
            case RIGHT -> highlight.plusDays(1);
            case UP -> highlight.minusWeeks(1);
            case DOWN -> highlight.plusWeeks(1);
            case PAGE_UP -> highlight.minusMonths(1);
            case PAGE_DOWN -> highlight.plusMonths(1);
            case HOME -> highlight.withDayOfMonth(1);
            case END -> highlight.withDayOfMonth(highlight.lengthOfMonth());
            default -> null;
        };
        if (next == null || next.getYear() < 1 || next.getYear() > 9999) {
            return false;
        }
        if (!next.equals(highlight)) {
            update(next, modern ? date : next, marked, Observation.Cause.KEYBOARD);
        }
        return true;
    }

    /**
     * Selects the indicated day or uses a header arrow to change months.
     *
     * @param row row relative to the content origin
     * @param column column relative to the content origin
     * @return true for a valid date cell or successful month change
     */
    @Override public boolean hit(int row, int column) {
        if (row == 0 && (column == 0 || column == 21)) {
            Observation.Cause prior = events.begin(Observation.Cause.POINTER);
            try {
                return handle(new Input(column == 0 ? Key.PAGE_UP : Key.PAGE_DOWN));
            } finally {
                events.end(prior);
            }
        }
        if (row < 2 || row > 7 || column < 0 || column >= 21) {
            return false;
        }
        int day = (row - 2) * 7 + column / 3 + 2 - highlight.withDayOfMonth(1).getDayOfWeek().getValue();
        if (day < 1 || day > highlight.lengthOfMonth()) {
            return false;
        }
        LocalDate next = highlight.withDayOfMonth(day);
        if (!next.equals(date) || !next.equals(highlight)) {
            update(next, next, marked, Observation.Cause.POINTER);
        }
        return true;
    }
}
