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
    private LocalDate date;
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
            marked = copy;
            invalidate.run();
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
        if (!date.equals(this.date)) {
            this.date = date;
            invalidate.run();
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
        YearMonth month = YearMonth.from(date);
        canvas.text(0, "<      " + month + "       >");
        canvas.text(1, " Mo Tu We Th Fr Sa Su");
        int first = month.atDay(1).getDayOfWeek().getValue() - 1;
        for (int day = 1; day <= month.lengthOfMonth(); day++) {
            int cell = first + day - 1;
            int row = 2 + cell / 7;
            int x = cell % 7 * 3;
            if (canvas.visible(row, x, 3)) {
                boolean chosen = day == date.getDayOfMonth();
                boolean special = marked.contains(month.atDay(day));
                String state = chosen ? canvas.focused() ? "focus" : "selected" : "";
                View.Canvas target = canvas.strip(row, x, 3, special ? "markedDay" : "day", state);
                String marker = chosen ? special ? "+" : ">" : special ? "*" : " ";
                target.text(0, marker + (day < 10 ? " " : "") + day);
            }
        }
    }

    /**
     * Moves the selection by a day, week or month, or to the first or last day of the month.
     *
     * @param input focused keyboard event
     * @return true if the navigation key was consumed
     */
    @Override public boolean handle(Input input) {
        LocalDate next = switch (input.key()) {
            case LEFT -> date.minusDays(1);
            case RIGHT -> date.plusDays(1);
            case UP -> date.minusWeeks(1);
            case DOWN -> date.plusWeeks(1);
            case PAGE_UP -> date.minusMonths(1);
            case PAGE_DOWN -> date.plusMonths(1);
            case HOME -> date.withDayOfMonth(1);
            case END -> date.withDayOfMonth(date.lengthOfMonth());
            default -> null;
        };
        if (next == null || next.getYear() < 1 || next.getYear() > 9999) {
            return false;
        }
        value(next);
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
            return handle(new Input(column == 0 ? Key.PAGE_UP
                    : Key.PAGE_DOWN));
        }
        if (row < 2 || row > 7 || column < 0 || column >= 21) {
            return false;
        }
        int day = (row - 2) * 7 + column / 3 + 2 - date.withDayOfMonth(1).getDayOfWeek().getValue();
        if (day < 1 || day > date.lengthOfMonth()) {
            return false;
        }
        value(date.withDayOfMonth(day));
        return true;
    }
}
