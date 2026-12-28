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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.junit.jupiter.api.Test;

class TraversalTest {
    @Test
    void tabMovementAndScrollReuseOrderUntilEligibilityChanges() {
        AtomicInteger checks = new AtomicInteger();
        Node[] children = new Node[64];
        for (int i = 0; i < children.length; i++) {
            children[i] = Node.leaf("item" + i, new View() {
                @Override
                public boolean focusable() {
                    checks.incrementAndGet();
                    return true;
                }

                @Override
                public void paint(Canvas canvas) {}
            });
        }
        Node tree = Node.scroll("items", false, children);
        Rect box = new Rect(0, 0, 16, 3);
        try (Root root = new Root(tree, "item0", 1, 1, new Theme("split { separation: none }"))) {
            root.update(box, Palette.MONO);
            assertEquals(1, root.traversalBuilds());
            checks.set(0);
            for (int i = 0; i < 100; i++) {
                root.handle(new Screen.Input(Screen.Key.NEXT));
                root.update(box, Palette.MONO);
            }
            assertEquals("item36", root.focused());
            assertEquals(1, root.traversalBuilds());
            assertEquals(300, checks.get());
            root.enabled("item37", false);
            root.update(box, Palette.MONO);
            assertEquals(2, root.traversalBuilds());
            root.handle(new Screen.Input(Screen.Key.NEXT));
            root.update(box, Palette.MONO);
            assertEquals("item38", root.focused());
            root.theme(new Theme("split { separation: none }"));
            root.update(box, Palette.MONO);
            assertEquals(2, root.traversalBuilds());
        }
    }
}
