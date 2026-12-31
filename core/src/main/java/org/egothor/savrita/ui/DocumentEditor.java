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

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Cells;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.ui.Observation.Cause;

/**
 * Edits bounded, non-confidential plain text. Logical newlines are LF.
 * A loaded document retains its UTF-8 BOM and newline convention on save.
 * Each accepted replacement is one undo transaction, including a paste.
 */
public final class DocumentEditor extends DocumentSurface {
    /**
     * Per-document admission limits. Applications can lower each ceiling.
     *
     * @param bytes maximum encoded bytes including BOM
     * @param units maximum logical UTF-16 units including LF
     * @param lines maximum logical lines including the final empty line
     * @param columns maximum UTF-16 units per line
     * @param transactions maximum retained undo and redo entries
     * @param history maximum retained inserted and deleted units
     */
    public record Limits(int bytes, int units, int lines, int columns, int transactions, int history) {
        /**
         * Checks the configured bounds against the release ceilings.
         *
         * @throws IllegalArgumentException for a nonpositive or excessive bound
         */
        public Limits {
            if (bytes < 1 || bytes > 4194304 || units < 1 || units > 1048576
                    || lines < 1 || lines > 100000 || columns < 1 || columns > 16384
                    || transactions < 1 || transactions > 128 || history < 1 || history > 524288) {
                throw new IllegalArgumentException("Invalid document limits");
            }
        }
    }

    /**
     * Reports committed content and history state without exposing text.
     *
     * @param revision monotonic mutation identity
     * @param dirty whether the current representation differs from the baseline
     * @param undo available undo transactions
     * @param redo available redo transactions
     * @param retained history units
     * @param units current logical units
     * @param bytes current encoded size
     * @param lines logical line count
     */
    public record State(long revision, boolean dirty, int undo, int redo, int retained,
                        int units, int bytes, int lines) {}

    /**
     * Describes one edit, history operation, adoption or rejection.
     *
     * @param source editor
     * @param target attachment or null before attachment
     * @param cause origin of the operation
     * @param operation fixed operation name
     * @param accepted whether the operation committed
     * @param start beginning of the affected range
     * @param removed removed units
     * @param inserted inserted units
     * @param before previous state
     * @param after committed state
     */
    public record Edit(DocumentEditor source, Observation.Target target, Cause cause, String operation,
                       boolean accepted, Position start, int removed, int inserted, State before, State after) {}

    private record Content(List<String> lines, boolean bom, boolean crlf, int units, int bytes) {}
    private record Range(int first, int from, int last, int to) {}
    private record Delta(Range range, String removed, String inserted) {
        int cost() {
            return removed.length() + inserted.length();
        }
    }

    private final Limits limits;
    private final ArrayList<String> buffer = new ArrayList<>();
    private final ArrayDeque<Delta> undo = new ArrayDeque<>();
    private final ArrayDeque<Delta> redo = new ArrayDeque<>();
    private Delivery.Signal<Edit> edits;
    private Content baseline;
    private boolean bom;
    private boolean crlf;
    private int units;
    private int bytes;
    private int retained;
    private long revision;
    private long identity;
    private int prefix;
    private int suffix;
    private boolean rejected;
    DocumentFiles files;
    boolean exportRetired;

    /**
     * Starts an empty, untitled LF document with the release limits.
     */
    public DocumentEditor() {
        this(new Limits(4194304, 1048576, 100000, 16384, 128, 524288));
    }

    /**
     * Sets the optional line-local presentation strategy. The default is plain.
     * A change of identity requests repaint without changing navigation,
     * source data or observer state. Closed views ignore the request.
     *
     * @param highlighter prompt, pure UI callback for complete visible logical
     *        lines before wrapping and tab expansion, or null for plain text.
     *        Invalid results and runtime failures leave the line plain.
     * @throws IllegalStateException for a call outside the owner thread
     */
    public void highlight(SyntaxHighlighter highlighter) {
        setHighlighter(highlighter);
    }

    /**
     * Starts an untitled document with application limits.
     *
     * @param limits validated admission policy
     */
    public DocumentEditor(Limits limits) {
        this.limits = Objects.requireNonNull(limits);
        buffer.add("");
        baseline = new Content(List.of(""), false, false, 0, 0);
        prefix = suffix = 1;
    }

    /**
     * Registers an owner-scoped edit observer without replay.
     *
     * @param listener immutable edit consumer
     * @return removable subscription
     * @throws IllegalStateException if the editor is retired
     */
    public Observation.Subscription observeEdits(Consumer<Edit> listener) {
        events.delivery().check();
        if (closed()) {
            throw new IllegalStateException("Document editor retired");
        }
        if (edits == null) {
            edits = events.signal();
        }
        return edits.subscribe(listener);
    }

    /**
     * Reads the current bounded metadata without scanning the buffer.
     *
     * @return content and history state
     */
    public State state() {
        events.delivery().check();
        return new State(revision, dirty(), undo.size(), redo.size(), retained, units, bytes, buffer.size());
    }

    /**
     * Identifies the current content mutation, including undo and redo.
     *
     * @return revision
     */
    public long revision() {
        events.delivery().check();
        return revision;
    }

    /**
     * Compares the exact write representation with the last adopted baseline.
     *
     * @return true if the content differs
     */
    public boolean dirty() {
        events.delivery().check();
        return bom != baseline.bom || (crlf != baseline.crlf && buffer.size() > 1) || buffer.size() != baseline.lines.size()
                || prefix + suffix < buffer.size();
    }

    /**
     * Copies the logical document on explicit demand.
     *
     * @return LF text without the encoding marker
     */
    public String text() {
        events.delivery().check();
        return String.join("\n", buffer);
    }

    /**
     * Captures a bounded, independently owned save image.
     *
     * @return exact UTF-8 bytes for the current revision
     */
    public byte[] snapshot() {
        String logical = text();
        String encoded = crlf ? logical.replace("\n", "\r\n") : logical;
        return (bom ? "\ufeff" + encoded : encoded).getBytes(StandardCharsets.UTF_8);
    }

    private Content decode(byte[] input) {
        if (input.length > limits.bytes) {
            return null;
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(input)).toString();
        } catch (CharacterCodingException invalid) {
            return null;
        }
        boolean marker = text.startsWith("\ufeff");
        if (marker) {
            text = text.substring(1);
        }
        boolean windows = text.contains("\r\n");
        if (windows) {
            if (text.replace("\r\n", "").contains("\n")) {
                return null;
            }
            text = text.replace("\r\n", "\n");
        }
        if (text.length() > limits.units || !valid(text)) {
            return null;
        }
        List<String> rows = Arrays.asList(text.split("\n", -1));
        if (rows.size() > limits.lines || rows.stream().anyMatch(line -> line.length() > limits.columns)) {
            return null;
        }
        return new Content(List.copyOf(rows), marker, windows, text.length(), input.length);
    }

    private static boolean valid(String text) {
        return text.codePoints().noneMatch(cp -> cp >= 0xd800 && cp <= 0xdfff
                || Character.isISOControl(cp) && cp != '\t' && cp != '\n');
    }

    /**
     * Adopts strict UTF-8 atomically, clearing history only on success.
     * Mixed newline conventions, bare CR and control characters are rejected.
     *
     * @param input encoded file image
     * @return whether the document was adopted
     */
    public boolean load(byte[] input) {
        return adopt(decode(input), "load");
    }

    /**
     * Starts a new untitled document. The application is responsible for
     * confirming a destructive transition before calling this method.
     */
    public void reset() {
        adopt(new Content(List.of(""), false, false, 0, 0), "new");
    }

    private boolean adopt(Content content, String action) {
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            State before = state();
            if (content == null || closed()) {
                return report(action, false, before, 0, 0, 0, 0);
            }
            buffer.clear();
            buffer.addAll(content.lines);
            exportRetired = false;
            baseline = content;
            bom = content.bom;
            crlf = content.crlf;
            units = content.units;
            bytes = content.bytes;
            prefix = suffix = buffer.size();
            undo.clear();
            redo.clear();
            retained = 0;
            row = column = anchorRow = anchorColumn = top = left = 0;
            revision++;
            identity++;
            if (files != null) {
                files.resetBinding();
            }
            return report(action, true, before, 0, 0, before.units, units);
        } finally {
            events.end(prior);
        }
    }

    void saved(byte[] snapshot) {
        Cause prior = events.begin(Cause.BINDING);
        try {
            State before = state();
            baseline = Objects.requireNonNull(decode(snapshot));
            prefix = suffix = 0;
            reconcile();
            report("saved", true, before, 0, 0, 0, 0);
        } finally {
            events.end(prior);
        }
    }

    // A clean buffer proves both ends in full. An edit trims those proofs
    // to the unchanged prefix and suffix before checking the affected lines.
    private void reconcile() {
        int common = Math.min(buffer.size(), baseline.lines.size());
        while (prefix + suffix < common && buffer.get(prefix).equals(baseline.lines.get(prefix))) {
            prefix++;
        }
        while (prefix + suffix < common && buffer.get(buffer.size() - 1 - suffix)
                .equals(baseline.lines.get(baseline.lines.size() - 1 - suffix))) {
            suffix++;
        }
        if (prefix + suffix >= common && buffer.size() == baseline.lines.size()) {
            prefix = suffix = common;
        }
    }

    private boolean report(String action, boolean accepted, State before, int start, int offset,
                           int removed, int inserted) {
        if (closed()) {
            return false;
        }
        rejected = !accepted;
        changed();
        if (edits != null && edits.active()) {
            edits.emit(new Edit(this, events.target(), events.cause(), action, accepted,
                    new Position(start, offset), removed, inserted, before, state()));
        }
        return accepted;
    }

    private Range selection() {
        return compare(anchorRow, anchorColumn, row, column) <= 0
                ? new Range(anchorRow, anchorColumn, row, column)
                : new Range(row, column, anchorRow, anchorColumn);
    }

    private String slice(Range range) {
        StringBuilder result = new StringBuilder();
        for (int i = range.first; i <= range.last; i++) {
            String line = buffer.get(i);
            result.append(line, i == range.first ? range.from : 0, i == range.last ? range.to : line.length());
            if (i < range.last) {
                result.append('\n');
            }
        }
        return result.toString();
    }

    private int encodedSize(String text) {
        int size = text.getBytes(StandardCharsets.UTF_8).length;
        if (crlf) {
            size += (int) text.chars().filter(c -> c == '\n').count();
        }
        return size;
    }

    private static Range inserted(Range range, String text) {
        int newlines = (int) text.chars().filter(c -> c == '\n').count();
        int end = newlines == 0 ? range.from + text.length() : text.length() - text.lastIndexOf('\n') - 1;
        return new Range(range.first, range.from, range.first + newlines, end);
    }

    private boolean apply(Range range, String removed, String inserted) {
        int nextUnits = units - removed.length() + inserted.length();
        int nextBytes = bytes - encodedSize(removed) + encodedSize(inserted);
        if (nextUnits > limits.units || nextBytes > limits.bytes) {
            return false;
        }
        String joined = buffer.get(range.first).substring(0, range.from) + inserted
                + buffer.get(range.last).substring(range.to);
        List<String> replacement = Arrays.asList(joined.split("\n", -1));
        int count = buffer.size() - (range.last - range.first + 1) + replacement.size();
        if (!bom && range.first == 0 && joined.startsWith("\ufeff")) {
            return false;
        }
        if (count > limits.lines || replacement.stream().anyMatch(line -> line.length() > limits.columns)) {
            return false;
        }
        prefix = Math.min(prefix, range.first);
        suffix = Math.min(suffix, buffer.size() - range.last - 1);
        if (range.first == range.last && replacement.size() == 1) {
            buffer.set(range.first, joined);
        } else {
            buffer.subList(range.first, range.last + 1).clear();
            buffer.addAll(range.first, replacement);
        }
        units = nextUnits;
        bytes = nextBytes;
        Range end = inserted(range, inserted);
        row = anchorRow = end.last;
        column = end.to;
        if (!boundary(line(row), column)) {
            column = next(line(row), column);
        }
        anchorColumn = column;
        revision++;
        reconcile();
        return true;
    }

    private boolean change(String operation, Range range, String text) {
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            State before = state();
            if (closed() || text.length() > limits.history || !valid(text)) {
                return report(operation, false, before, range.first, range.from, 0, 0);
            }
            String removed = slice(range);
            if (removed.equals(text)) {
                return false;
            }
            Delta delta = new Delta(range, removed, text);
            if (delta.cost() > limits.history || !apply(range, removed, text)) {
                return report(operation, false, before, range.first, range.from, 0, 0);
            }
            while (!redo.isEmpty()) {
                retained -= redo.removeLast().cost();
            }
            while (undo.size() >= limits.transactions || retained + delta.cost() > limits.history) {
                retained -= undo.removeFirst().cost();
            }
            undo.addLast(delta);
            retained += delta.cost();
            return report(operation, true, before, range.first, range.from, removed.length(), text.length());
        } finally {
            events.end(prior);
        }
    }

    /**
     * Replaces the selection or inserts at the caret. A transaction exceeding
     * the history budget is rejected before any content is changed.
     *
     * @param text logical text with LF separators
     * @return whether a mutation committed
     */
    public boolean insert(String text) {
        return change("insert", selection(), text);
    }

    @Override boolean paste(String text) {
        return change("paste", selection(), text);
    }

    @Override boolean cut() {
        return hasSelection() && change("cut", selection(), "");
    }

    @Override boolean writable() {
        return !closed();
    }

    /**
     * Restores the preceding transaction, even across a successful save.
     *
     * @return whether an undo committed
     */
    public boolean undo() {
        return replay(false);
    }

    /**
     * Reapplies the newest undone transaction.
     *
     * @return whether a redo committed
     */
    public boolean redo() {
        return replay(true);
    }

    private boolean replay(boolean forward) {
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            ArrayDeque<Delta> source = forward ? redo : undo;
            if (source.isEmpty()) {
                return false;
            }
            State before = state();
            Delta delta = source.removeLast();
            Range range = forward ? delta.range : inserted(delta.range, delta.inserted);
            String removed = forward ? delta.removed : delta.inserted;
            String text = forward ? delta.inserted : delta.removed;
            if (!apply(range, removed, text)) {
                throw new IllegalStateException("Invalid history");
            }
            (forward ? undo : redo).addLast(delta);
            return report(forward ? "redo" : "undo", true, before, range.first, range.from,
                    removed.length(), text.length());
        } finally {
            events.end(prior);
        }
    }

    @Override boolean edit(Input input) {
        switch (input.key()) {
            case TEXT, PASTE_TEXT -> insert(input.text());
            case ENTER -> insert("\n");
            case BACKSPACE, DELETE -> erase(input.key() == org.egothor.savrita.terminal.Screen.Key.BACKSPACE);
            case PASTE_LIMIT -> report("paste", false, state(), row, column, 0, 0);
            default -> {
                return false;
            }
        }
        return true;
    }

    private void erase(boolean backwards) {
        Range range = selection();
        if (!hasSelection()) {
            if (backwards) {
                if (column > 0) {
                    range = new Range(row, previous(line(row), column), row, column);
                } else if (row > 0) {
                    range = new Range(row - 1, line(row - 1).length(), row, 0);
                }
            } else if (column < line(row).length()) {
                range = new Range(row, column, row, next(line(row), column));
            } else if (row + 1 < lines()) {
                range = new Range(row, column, row + 1, 0);
            }
        }
        change("delete", range, "");
    }

    @Override public void jump(long line) {
        events.delivery().check();
        if (line < 0 || line >= lines()) {
            notifyChange("jump", "unavailable", revision, 0);
        } else {
            select((int) line, 0, (int) line, 0);
        }
    }

    static boolean query(String query) {
        return !query.isEmpty() && query.length() <= 256 && valid(query);
    }

    private int absolute(int index, int offset) {
        int result = offset;
        for (int i = 0; i < index; i++) {
            result += line(i).length() + 1;
        }
        return result;
    }

    private Position position(int offset) {
        int index = 0;
        while (offset > line(index).length()) {
            offset -= line(index++).length() + 1;
        }
        return new Position(index, offset);
    }

    static BitSet boundaries(String text) {
        BitSet result = new BitSet(text.length() + 1);
        result.set(0);
        Matcher matcher = Cells.clusters(text);
        while (matcher.find()) {
            result.set(matcher.end());
        }
        return result;
    }

    static int match(String text, String query, int start, boolean backwards, BitSet boundaries) {
        int at = backwards ? text.lastIndexOf(query, start - query.length()) : text.indexOf(query, start);
        while (at >= 0 && (!boundaries.get(at) || !boundaries.get(at + query.length()))) {
            at = backwards ? text.lastIndexOf(query, at - 1) : text.indexOf(query, at + 1);
        }
        return at;
    }

    @Override public boolean search(String query, boolean backwards) {
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            if (closed() || !query(query)) {
                notifyChange("search", "rejected", revision, 0);
                return false;
            }
            notifyChange("search", "started", revision, 0);
            Range range = selection();
            int start = backwards ? absolute(range.first, range.from) : absolute(range.last, range.to);
            String text = text();
            int found = match(text, query, start, backwards, boundaries(text));
            if (found < 0) {
                notifyChange("search", "missing", revision, 0);
                return false;
            }
            Position a = position(found);
            Position b = position(found + query.length());
            select((int) a.row(), a.column(), (int) b.row(), b.column());
            notifyChange("search", "match", revision, found);
            return true;
        } finally {
            events.end(prior);
        }
    }

    /**
     * Replaces the next literal match in one transaction. Failure leaves
     * the original selection intact.
     *
     * @param query literal of one to 256 units
     * @param replacement logical replacement
     * @return whether content changed
     */
    public boolean replaceNext(String query, String replacement) {
        events.delivery().check();
        if (!query(query) || closed()) {
            return false;
        }
        Range current = selection();
        String text = text();
        int index = match(text, query, absolute(current.first, current.from), false, boundaries(text));
        if (index < 0) {
            return false;
        }
        Position start = position(index);
        Position end = position(index + query.length());
        return change("replace", new Range((int) start.row(), start.column(), (int) end.row(), end.column()),
                replacement);
    }

    /**
     * Replaces non-overlapping literal occurrences atomically. The affected
     * interval must fit the combined history budget.
     *
     * @param query literal of one to 256 units
     * @param replacement logical replacement
     * @return whether content changed
     */
    public boolean replaceAll(String query, String replacement) {
        events.delivery().check();
        if (!query(query) || closed() || replacement.length() > limits.history || !valid(replacement)) {
            return false;
        }
        String text = text();
        BitSet boundaries = boundaries(text);
        int first = match(text, query, 0, false, boundaries);
        if (first < 0) {
            return false;
        }
        StringBuilder result = new StringBuilder();
        int end = first;
        for (int index = first; index >= 0; index = match(text, query, end, false, boundaries)) {
            if ((long) result.length() + index - end + replacement.length() > limits.history) {
                return false;
            }
            result.append(text, end, index).append(replacement);
            end = index + query.length();
        }
        Position start = position(first);
        Position stop = position(end);
        return change("replaceAll", new Range((int) start.row(), start.column(), (int) stop.row(), stop.column()),
                result.toString());
    }

    /**
     * Reflows the current plain prose paragraph as one undoable edit.
     * Blank lines delimit paragraphs. All lines must have the same space
     * indentation. Words are never split, even when they exceed the margin.
     * The caller explicitly chooses prose rather than source or markup.
     *
     * @return true when new text was committed
     */
    public boolean reflowParagraph() {
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            if (closed()) {
                return false;
            }
            int first = row;
            int last = row;
            if (line(row).isBlank()) {
                notifyChange("reflow", "unchanged", revision, 0);
                return false;
            }
            while (first > 0 && !line(first - 1).isBlank()) {
                first--;
            }
            while (last + 1 < lines() && !line(last + 1).isBlank()) {
                last++;
            }
            Range range = new Range(first, 0, last, line(last).length());
            String result = reflow(first, last);
            if (result == null) {
                return report("reflow", false, state(), first, 0, 0, 0);
            }
            if (result.equals(slice(range))) {
                notifyChange("reflow", "unchanged", revision, 0);
                return false;
            }
            return change("reflow", range, result);
        } finally {
            events.end(prior);
        }
    }

    private String reflow(int first, int last) {
        String indent = line(first).substring(0, line(first).length() - line(first).stripLeading().length());
        if (indent.length() >= presentation().margin()
                || indent.chars().anyMatch(c -> c != ' ')) {
            return null;
        }
        StringBuilder result = new StringBuilder(indent);
        int used = indent.length();
        int original = last - first;
        for (int index = first; index <= last; index++) {
            String text = line(index);
            original += text.length();
            if (original > limits.history || !text.startsWith(indent) || text.charAt(indent.length()) == ' '
                    || text.indexOf('\t') >= 0) {
                return null;
            }
            String prose = text.substring(indent.length()).stripTrailing();
            if (prose.isEmpty() || prose.matches("(?:[#>|~`].*|[-+*] .*|[0-9]+[.)] .*)")) {
                return null;
            }
            for (String word : prose.split(" +")) {
                int width = Cells.width(word, restricted());
                if (used > indent.length()) {
                    if (used + 1 + width > presentation().margin()) {
                        result.append('\n').append(indent);
                        used = indent.length();
                    } else {
                        result.append(' ');
                        used++;
                    }
                }
                result.append(word);
                used += width;
                if (result.length() + original > limits.history) {
                    return null;
                }
            }
        }
        return result.toString();
    }

    @Override public void update(Rect box) {
        if (files != null) {
            files.update();
        }
        super.update(box);
    }

    @Override int lines() {
        return buffer.size();
    }

    @Override String line(int index) {
        return buffer.get(index);
    }

    @Override long firstLine() {
        return 0;
    }

    long identity() {
        return identity;
    }

    @Override long generation() {
        return revision;
    }

    @Override boolean complete(int index) {
        return true;
    }

    @Override void moved(int direction) {}

    @Override void navigated() {}

    @Override String encoding() {
        return (bom ? "UTF-8 BOM " : "UTF-8 ") + (crlf ? "CRLF" : "LF");
    }

    @Override String status() {
        String mode = rejected ? events.messages.text("editor.rejected") : events.messages.text("editor.edit");
        if (files != null) {
            mode = switch (files.state().phase()) {
                case WRITING -> events.messages.text("editor.saving");
                case CANCELLING -> events.messages.text("editor.cancelling");
                case FAILED, CONFLICT -> events.messages.text("editor.failed");
                case UNKNOWN -> events.messages.text("editor.unknown");
                default -> mode;
            };
        }
        return (dirty() ? "* " : "") + mode;
    }

    @Override void dispose() {
        if (files != null) {
            files.close();
        }
        buffer.clear();
        undo.clear();
        redo.clear();
        retained = units = bytes = prefix = suffix = 0;
        baseline = new Content(List.of(), false, false, 0, 0);
        bom = crlf = false;
    }
}
