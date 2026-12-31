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

package org.egothor.savrita.example;

import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.ui.*;

/**
 * Defines delivery preferences for the workbench Display menu. The fixture supplies the controls used by
 * the interactive example.
 */
final class ReferenceForm {
    private final Root root;
    private final Controls.Field name = Controls.input("Recipient");
    private final Controls.Field token = Controls.password("Access key");
    private final Controls.Choice delivery = Controls.combo("Delivery", List.of("Inbox", "Courier", "Pickup"), false);
    private final Controls.Field address = new TextField("Address");
    private final Controls.Choice team = Controls.combo("Team", List.of("Support", "Operations"), true);
    private final Toggle notify = new Toggle("Send updates", true);
    private final Controls.NumberField copies = Controls.spinner("Copies", 1, 12, 1);
    private final Controls.NumberField priority = Controls.slider("Priority", 0, 10, 5);
    private final Controls.Field notes = Controls.multiline("Notes");
    private final InputForm rules = new InputForm().field("recipient", name, InputForm.required(32))
            .field("address", address, InputForm.required(64));
    private String feedback = "";
    private Root.Window window;

    ReferenceForm(Root root) {
        this.root = root;
        name.placeholder("Full name");
        address.placeholder("Street and number");
        address.enabled(false);
        token.placeholder("Optional");
        token.secretChanges().observeSecret(event -> feedback = "Access key changed");
        delivery.observeSelection(event -> {
            switch (event.kind()) {
                case HIGHLIGHT -> feedback = "Preview " + event.current();
                case SELECTION -> {
                    address.enabled("Courier".equals(event.current()));
                    address.validation(null);
                    feedback = "Delivery by " + event.current();
                }
                case PREVIEW_CANCELLED -> feedback = "Delivery by " + delivery.value();
                default -> { }
            }
        });
        observe(notify);
        observe(copies);
        observe(priority);
        name.textChanges().observeText(event -> feedback = "");
        address.textChanges().observeText(event -> feedback = "");
        rules.observeForm(event -> {
            if (event.kind() == Observation.FormKind.VALIDATED) {
                feedback = event.errors().isEmpty() ? "Validated" : "Check " + event.errors().getFirst();
            }
        });
    }

    private void observe(BooleanValue flag) {
        flag.observeBoolean(event -> feedback = event.current() ? "Updates enabled" : "Updates off");
    }

    private void observe(IntValue number) {
        number.observeInt(event -> feedback = "Value " + event.current());
    }

    private String help() {
        if (!feedback.isEmpty()) {
            return feedback;
        }
        return switch (root.focused()) {
            case "delivery" -> "Arrows preview, Enter selects";
            case "address" -> "Required for courier";
            case "token" -> "Local only";
            case "team" -> "Type or choose a team";
            case "notes" -> "Enter adds a line";
            case null, default -> "F8 validates delivery";
        };
    }

    private static Node line(String id, View view, int height) {
        return Node.leaf(id, view).size(height, height, 0);
    }

    Root.Window open() {
        Command validate = new Command("validate", "Validate", () -> true, () -> rules.validate(root));
        Command close = new Command("close", "Close", () -> true, () -> window.close());
        Node content = Node.canvas("reference",
                line("recipient", name, 2), line("delivery", delivery, 1), line("address", address, 2),
                line("team", team, 2), line("token", token, 2), line("notify", notify, 1),
                line("copies", copies, 1), line("priority", priority, 1), line("notes", notes, 4),
                line("actions", Controls.bar(List.of(validate, close)), 1))
                .style("split", "formSurface");
        window = root.open(content, "recipient", new Rect(8, 2, 54, 21), false)
                .title("Delivery preferences").defaultButton(validate);
        window.onDismiss(window::close);
        StatusBar.Text hint = new StatusBar.Text("deliveryHelp", this::help);
        window.statusBar(new StatusBar.Layout(List.of(hint), List.of(new StatusBar.Action(FunctionKey.F8, validate))));
        return window;
    }
}
