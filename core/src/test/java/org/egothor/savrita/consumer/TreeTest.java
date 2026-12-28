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

package org.egothor.savrita.consumer;

import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.Tree;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TreeTest {
    @Test
    void expansionKeepsParentsVisibleAndPreservesNestedState() {
        Tree.Item leaf = new Tree.Item("leaf", "Leaf", List.of());
        Tree.Item branch = new Tree.Item("branch", "Branch", List.of(leaf));
        Tree.Item root = new Tree.Item("root", "Root", List.of(branch));
        Tree tree = new Tree(List.of(root));
        tree.update(new Rect(0, 0, 12, 2));
        assertTrue(tree.expand(true));
        assertTrue(tree.handle(new Input(Key.RIGHT)));
        assertEquals(branch, tree.selected());
        assertTrue(tree.hit(1, 2));
        assertEquals(3, tree.range().total());
        tree.handle(new Input(Key.END));
        assertEquals(leaf, tree.selected());
        assertEquals(1, tree.range().position());
        tree.handle(new Input(Key.LEFT));
        tree.handle(new Input(Key.HOME));
        assertTrue(tree.expand(false));
        assertTrue(tree.expand(true));
        assertEquals(3, tree.range().total());
        tree.position(1);
        assertEquals(1, tree.range().position());
        tree.update(new Rect(0, 0, 2, 2));
        assertFalse(tree.hit(0, 2));
        assertTrue(tree.hit(0, 0));
        assertEquals(2, tree.range().total());
        assertThrows(IllegalArgumentException.class, () -> new Tree(List.of(root, leaf)));
        assertThrows(IllegalArgumentException.class, () -> new Tree(List.of()));
    }
}
