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

import java.util.function.Consumer;
import org.egothor.savrita.ui.Observation.Subscription;

/**
 * Coordinates observations for shared editors. Confidential changes use a separate redacted path and never
 * create a text snapshot.
 */
final class EditEvents {
    private final ControlEvents owner;
    private final Editor editor;
    private final boolean confidential;
    private Delivery.Signal<Observation.TextChange> text;
    private Delivery.Signal<Observation.SecretChange> secret;
    private Delivery.Signal<Observation.Validation> validation;
    private TextChanges ordinary;
    private SecretChanges redacted;

    EditEvents(ControlEvents owner, Editor editor, boolean confidential) {
        this.owner = owner;
        this.editor = editor;
        this.confidential = confidential;
    }

    TextChanges ordinary() {
        if (confidential || editor == null) {
            throw new IllegalStateException("Expected ordinary editable text");
        }
        if (ordinary == null) {
            ordinary = new TextChanges() {
                @Override public String text() {
                    return editor.value;
                }

                @Override public Subscription observeText(Consumer<Observation.TextChange> listener) {
                    if (text == null) {
                        text = owner.signal();
                    }
                    return text.subscribe(listener);
                }
            };
        }
        return ordinary;
    }

    SecretChanges redacted() {
        if (!confidential) {
            throw new IllegalStateException("Expected confidential input");
        }
        if (redacted == null) {
            redacted = listener -> {
                if (secret == null) {
                    secret = owner.signal();
                }
                return secret.subscribe(listener);
            };
        }
        return redacted;
    }

    Subscription validation(Consumer<Observation.Validation> listener) {
        if (validation == null) {
            validation = owner.signal();
        }
        return validation.subscribe(listener);
    }

    record Before(String value, int caret, int top, int left) {}

    Before before(int top, int left) {
        if (confidential || text == null || !text.active()) {
            return null;
        }
        return new Before(editor.value, editor.caret(), top, left);
    }

    void after(Before before, boolean changed, int top, int left) {
        if (confidential) {
            if (changed && secret != null && secret.active()) {
                secret.emit(new Observation.SecretChange(redacted, owner.target(), owner.cause()));
            }
        } else if (before != null && (changed || before.caret() != editor.caret()
                || top != before.top() || left != before.left())) {
            text.emit(new Observation.TextChange(ordinary, owner.target(), before.value(), editor.value,
                    before.caret(), editor.caret(), before.top(), top, before.left(), left, owner.cause()));
        }
        if (changed) {
            owner.changed();
        }
    }

    void validate(boolean invalid, boolean rejected) {
        if (validation != null && validation.active()) {
            validation.emit(new Observation.Validation(owner.target(), invalid, rejected, owner.cause()));
        }
    }
}
