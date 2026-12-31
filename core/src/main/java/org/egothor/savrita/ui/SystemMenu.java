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

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.style.Theme;

/**
 * Builds optional application commands for a leading menu heading.
 * The supplier resolves the existing root when the menu is used, allowing
 * the heading to be included in the initial tree. A root accepts one system heading in its base tree.
 * Its default shortcut is configurable through {@link Root#builtinMnemonics(java.util.Map)}.
 */
public final class SystemMenu {
    private final Supplier<Root> owner;
    private final Messages messages;

    /**
     * Creates a command factory.
     *
     * @param owner supplier of the current application root
     * @throws NullPointerException for a null supplier
     */
    public SystemMenu(Supplier<Root> owner) {
        this(owner, UiOptions.DEFAULT.messages());
    }

    SystemMenu(Supplier<Root> owner, Messages messages) {
        this.owner = Objects.requireNonNull(owner);
        this.messages = messages;
    }

    /**
     * Creates a normal menu with a compact system heading. Order and membership
     * are entirely application-defined. Use the existing menu API for submenus,
     * marks and shortcut hints. Place the returned menu first in the main bar.
     *
     * @param entries one to 64 distinct commands, including any application exit action
     * @return fresh menu using the system-menu glyph
     * @throws IllegalArgumentException for invalid count or duplicate IDs
     * @throws NullPointerException for a null list or entry
     */
    public Controls.Menu menu(List<Command> entries) {
        return Controls.menu(messages.text("system.menu"), List.of(new Controls.Group(messages.text("system.menu"), entries)))
                .systemHeading().showGroups(false).belowHeading();
    }

    /**
     * Creates an application-supplied About dialog command.
     * The message uses public application metadata supplied by the caller. The command opens an ordinary
     * modal when available.
     *
     * @param identity application name
     * @param metadata short public description
     * @param bounds requested dialog rectangle
     * @return command for the ordinary message dialog
     * @throws IllegalArgumentException for an invalid or oversized caption
     * @throws NullPointerException for a null argument
     */
    public Command about(String identity, String metadata, Rect bounds) {
        String text = Controls.caption(identity) + " " + Controls.caption(metadata);
        Controls.caption("Message: " + text);
        Objects.requireNonNull(bounds);
        return new Command("about", messages.text("system.about"), this::available, () -> owner.get().message(bounds, text, false));
    }

    /**
     * Creates a runtime appearance choice.
     * The command applies the supplied theme factory and glyph policy together on the owner thread.
     *
     * @param id unique command ID
     * @param label visible choice
     * @param theme factory for a validated theme on the UI thread
     * @param glyphs immutable decoration policy
     * @return command applying both choices
     * @throws NullPointerException for a null argument
     * @throws IllegalArgumentException for invalid command text
     */
    public Command appearance(String id, String label, Supplier<Theme> theme, GlyphSet glyphs) {
        Objects.requireNonNull(theme);
        Objects.requireNonNull(glyphs);
        return new Command(id, label, this::available, () -> {
            Root root = owner.get();
            root.theme(theme.get());
            root.glyphs(glyphs);
        });
    }

    private boolean available() {
        Root root = owner.get();
        return root != null && !root.activeScope().modal();
    }

    /**
     * Creates a forward window traversal command.
     * The command is available only for traversable windows outside a modal. Invocation uses the root window
     * order.
     *
     * @return command available with an unblocked floating window
     */
    public Command next() {
        return traversal(true);
    }

    /**
     * Creates a reverse window traversal command.
     * The command follows the same window order in reverse. A modal prevents traversal.
     *
     * @return command available with an unblocked floating window
     */
    public Command previous() {
        return traversal(false);
    }

    private Command traversal(boolean forward) {
        return new Command(forward ? "nextWindow" : "previousWindow",
                forward ? messages.text("system.next") : messages.text("system.previous"),
                () -> available() && owner.get().windows() > 1, () -> owner.get().traverseWindows(forward));
    }

    /**
     * Creates a maximize command.
     * Availability follows the active window’s zoom permission and current state. The action uses the root
     * zoom area.
     *
     * @return command for an eligible unzoomed floating window
     */
    public Command maximize() {
        return new Command("maximize", messages.text("system.maximize"), () -> available()
                && owner.get().activeWindow().filter(w -> w.canZoom() && !w.zoomed()).isPresent(),
                () -> owner.get().activeWindow().orElseThrow().zoom());
    }

    /**
     * Creates a restore command.
     * Only a zoomed and eligible window can restore the saved rectangle.
     *
     * @return command for an eligible zoomed floating window
     */
    public Command restore() {
        return new Command("restoreWindow", messages.text("system.restore"), () -> available()
                && owner.get().activeWindow().filter(w -> w.canZoom() && w.zoomed()).isPresent(),
                () -> owner.get().activeWindow().orElseThrow().unzoom());
    }

    /**
     * Delegates closure to the application, which may confirm, save or decline.
     * The application decides whether to close the active window. A modal or a nonclosable window disables
     * the command.
     *
     * @param request application close policy for the active window
     * @return command for a closable unblocked floating window
     * @throws NullPointerException for a null policy
     */
    public Command close(Consumer<Root.Window> request) {
        Objects.requireNonNull(request);
        return new Command("closeWindow", messages.text("system.close"), () -> available()
                && owner.get().activeWindow().filter(Root.Window::canClose).isPresent(),
                () -> request.accept(owner.get().activeWindow().orElseThrow()));
    }
}
