/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.terminal.adapter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Renderer;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.TerminalBackend;
import org.jline.terminal.Terminal;

/**
 * Passive xterm main-buffer output. The cursor rests at column one below
 * the fixed display. The owner must start on a fresh line with normal margins
 * and keep all other writers silent. No input, alternate buffer or raw mode
 * is used. Detected resize ends the lease because reflow can move old rows.
 */
public final class InlineDisplay implements TerminalBackend.Lease {
    private static final int LIMIT = 4096;
    private static final String RESET = "\033[0m";
    private static final String NEWLINE = "\r\n";
    private final Thread owner = Thread.currentThread();
    private final Terminal terminal;
    private final Screen.Profile profile;
    private final Renderer renderer;
    private final AtomicBoolean resized = new AtomicBoolean();
    private final int height;
    private final int columns;
    private boolean closed;
    private int above;
    private int outputRows;
    private List<String> status = List.of();

    static InlineDisplay open(int rows, boolean ascii, Palette palette) throws IOException {
        if (rows < 1 || rows > 8) {
            throw new IllegalArgumentException("Expected 1–8 rows");
        }
        JLineBackend.requireTerminal();
        String type = System.getenv("TERM");
        if (!"xterm".equals(type) && !"xterm-256color".equals(type)) {
            throw new IOException("Unsupported inline terminal");
        }
        JLineBackend.claim();
        Terminal terminal;
        try {
            // TerminalBuilder probes input capabilities. Passive output must not
            // solicit replies that could become input to the caller's shell.
            terminal = org.jline.terminal.spi.TerminalProvider.load("exec").sysTerminal(
                    "savrita-inline", type, false, StandardCharsets.UTF_8, StandardCharsets.UTF_8,
                    StandardCharsets.UTF_8, true, Terminal.SignalHandler.SIG_DFL, false,
                    org.jline.terminal.spi.SystemStream.Output);
        } catch (IOException | RuntimeException | Error failure) {
            JLineBackend.release();
            throw failure;
        }
        try {
            return new InlineDisplay(terminal, rows, ascii, palette);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                terminal.close();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            } finally {
                JLineBackend.release();
            }
            throw failure;
        }
    }

    private InlineDisplay(Terminal terminal, int rows, boolean ascii, Palette palette) throws IOException {
        this.terminal = terminal;
        height = terminal.getHeight();
        columns = terminal.getWidth();
        if (!List.of("xterm", "xterm-256color").contains(terminal.getType())
                || height < rows + 2 || columns < 2 || columns > LIMIT) {
            throw new IOException("Unsupported inline terminal or size");
        }
        terminal.handle(Terminal.Signal.WINCH, signal -> resized.set(true));
        profile = new Screen.Profile(columns - 1, rows, ascii, palette);
        outputRows = rows;
        renderer = new Renderer(new Output());
        output(NEWLINE.repeat(rows));
        terminal.output().flush();
    }

    /**
     * Replaces the display. Omitted rows are blank. Each line is clipped to
     * the usable width, with a reserved final column to avoid wrapping.
     *
     * @param lines at most the configured height, each up to 4096 UTF-16 units
     * @throws IllegalArgumentException for excess rows or text
     * @throws IllegalStateException for wrong-thread or closed use
     * @throws IOException on resize or output failure, ending the lease
     */
    public void show(List<String> lines) throws IOException {
        check();
        if (lines.size() > profile.rows()) {
            throw new IllegalArgumentException("Too many status rows");
        }
        List<String> copy = List.copyOf(lines);
        Frame frame = renderer.nextFrame(profile);
        for (int row = 0; row < copy.size(); row++) {
            paint(frame, row, copy.get(row));
        }
        present(frame);
        status = copy;
    }

    /**
     * Writes one clipped log line above the display and restores the current
     * status without retaining the log. The line remains in ordinary scrollback.
     *
     * @param text one line of at most 4096 UTF-16 units
     * @throws IllegalArgumentException for excess text
     * @throws IllegalStateException for wrong-thread or closed use
     * @throws IOException on resize or output failure, ending the lease
     */
    public void line(String text) throws IOException {
        check();
        Frame log = new Frame(new Screen.Profile(profile.columns(), 1, profile.ascii(), profile.palette()));
        paint(log, 0, text);
        try {
            output(NEWLINE);
            outputRows = profile.rows() + 1;
            above = outputRows;
            output("\033[" + above + "A\r\033[2K");
            // The one-row profile forces a full log write and then a full status restore.
            renderer.present(log);
            outputRows = profile.rows();
            show(status);
        } catch (IOException failure) {
            fail(failure);
        }
    }

    private void paint(Frame frame, int row, String text) {
        frame.text(new Rect(0, row, profile.columns(), 1), 0, clean(text), new Ink(-1, -1, 0));
    }

    /**
     * Sends one escape-free line to an explicitly chosen plain destination.
     * The caller owns the destination and its flushing policy.
     *
     * @param destination output accepting ordinary text
     * @param text at most 4096 UTF-16 units
     * @throws IOException for destination errors
     * @throws IllegalArgumentException for excess text
     */
    public static void plain(Appendable destination, String text) throws IOException {
        destination.append(clean(text)).append('\n');
    }

    private static String clean(String text) {
        if (text.length() > LIMIT) {
            throw new IllegalArgumentException("Line exceeds 4096 units");
        }
        StringBuilder safe = new StringBuilder(text.length());
        text.codePoints().forEach(cp -> {
            int type = Character.getType(cp);
            safe.appendCodePoint(Character.isISOControl(cp) || type == Character.FORMAT
                    || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR
                    || type == Character.SURROGATE ? ' ' : cp);
        });
        return safe.toString();
    }

    private void present(Frame frame) throws IOException {
        try {
            renderer.present(frame);
        } catch (IOException failure) {
            fail(failure);
        }
    }

    private void check() throws IOException {
        if (Thread.currentThread() != owner || closed) {
            throw new IllegalStateException("Unavailable inline lease");
        }
        if (resized.get() || terminal.getWidth() != columns || terminal.getHeight() != height) {
            resized.set(true);
            fail(new IOException("Inline region resized"));
        }
    }

    private void fail(IOException failure) throws IOException {
        try {
            close();
        } catch (IOException cleanup) {
            failure.addSuppressed(cleanup);
        }
        throw failure;
    }

    private void output(String text) throws IOException {
        terminal.output().write(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Leaves the cursor below the display and releases the terminal. After
     * resize, advances to a fresh line without addressing the old region.
     *
     * @throws IOException if cleanup fails
     * @throws IllegalStateException on another thread
     */
    @Override public void close() throws IOException {
        if (Thread.currentThread() != owner) {
            throw new IllegalStateException("Wrong lease owner");
        }
        if (!closed) {
            closed = true;
            try (Terminal acquired = terminal) {
                if (resized.get() || terminal.getWidth() != columns || terminal.getHeight() != height) {
                    output(RESET + NEWLINE);
                } else if (above > 0) {
                    output(RESET + "\033[" + above + "B\r");
                }
                acquired.output().flush();
            } finally {
                JLineBackend.release();
            }
        }
    }

    private final class Output implements Screen {
        @Override public Profile profile() {
            return profile;
        }

        @Override public Input read() {
            throw new UnsupportedOperationException("Passive display");
        }

        @Override public void write(Frame.Run run) throws IOException {
            int target = outputRows - run.y();
            int delta = target - above;
            if (delta != 0) {
                output("\033[" + Math.abs(delta) + (delta > 0 ? "A" : "B"));
                above = target;
            }
            output("\r" + (run.x() == 0 ? "" : "\033[" + run.x() + "C") + run.text());
        }

        @Override public void flush() throws IOException {
            if (above != 0) {
                output("\033[" + above + "B\r");
                above = 0;
            }
            terminal.output().flush();
        }

        @Override public void close() throws IOException {
            InlineDisplay.this.close();
        }
    }
}
