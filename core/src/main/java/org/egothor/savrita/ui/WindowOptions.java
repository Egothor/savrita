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

import org.egothor.savrita.layout.Rect;

/**
 * Supplies the geometry, chrome and action bar settings for an action window.
 * The caller resolves captions before opening the window. The window manager
 * validates the supplied bounds, limits and focus against the current root.
 *
 * @param title public window caption
 * @param footer footer caption or an empty string
 * @param bounds initial position and size in terminal cells
 * @param focus initial focus ID or an empty string for normal traversal
 * @param modal whether this window blocks input to its owner
 * @param minWidth minimum width in cells
 * @param minHeight minimum height in rows
 * @param maxWidth maximum width in cells
 * @param maxHeight maximum height in rows
 * @param movable whether the user may move the window
 * @param resizable whether the user may resize it
 * @param zoomable whether the user may maximize it
 * @param bar action bar ID, unique with its derived gap and row IDs
 * @param barOrientation placement of the action buttons
 */
public record WindowOptions(String title, String footer, Rect bounds, String focus, boolean modal,
                            int minWidth, int minHeight, int maxWidth, int maxHeight,
                            boolean movable, boolean resizable, boolean zoomable,
                            String bar, Controls.Orientation barOrientation) {}
