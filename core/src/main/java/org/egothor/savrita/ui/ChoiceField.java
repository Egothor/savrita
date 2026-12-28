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

/**
 * Presents a bounded set of options as a radio group, list or dropdown.
 * Lists start empty. Other modes select the first option. A dropdown preview
 * does not change the committed selection until the user accepts it.
 */
public class ChoiceField extends Controls.Choice {
    /**
     * Selection presentation.
     * The mode determines whether a control accepts multiple values or free text.
     */
    public enum Kind {
        /**
         * Selects exactly one option from a visible radio group.
         * Moving the highlight commits the new choice.
         */
        RADIO,
        /**
         * Allows up to the configured number of selections in a list.
         * Use the configured maximum to bound the number of selected indices.
         */
        LIST,
        /**
         * Restricts selection to the supplied dropdown options.
         * The highlighted entry remains a preview until accepted.
         */
        COMBO,
        /**
         * Accepts a dropdown option or a manually entered value.
         * The text may differ from every option caption.
         */
        EDITABLE
    }

    /**
     * Creates a choice control with independent local state.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @param options one to 256 unique captions
     * @param kind presentation and interaction mode
     * @param maximum selection limit, one except for lists, where it may reach the option count
     * @throws IllegalArgumentException for an invalid limit or options
     * @throws NullPointerException for a null caption, option list, option or mode
     */
    public ChoiceField(String label, List<String> options, Kind kind, int maximum) {
        super(label, options, maximum, mode(kind));
        if (kind != Kind.LIST && maximum != 1) {
            throw new IllegalArgumentException("Only lists support multiple selections");
        }
    }

    private static Controls.Mode mode(Kind kind) {
        return switch (kind) {
            case RADIO -> Controls.Mode.RADIO;
            case LIST -> Controls.Mode.LIST;
            case COMBO -> Controls.Mode.COMBO;
            case EDITABLE -> Controls.Mode.EDITABLE;
        };
    }
}
