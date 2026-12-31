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

package org.egothor.savrita.style;

import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import org.egothor.savrita.style.Theme.Node;
import org.egothor.savrita.style.Theme.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ThemeTest {
    private static final Node ROOT = new Node("app", "", "", Set.of());

    @Test
    void rootVariablesResolveBeforeUseAndOnlyTextAndTransparentFillInherit() {
        Theme theme = new Theme("""
                surface.main { background-color: var(--main); color: var(--fg); }
                :root { --main:var(--base); --base:#10151c; --fg:#d8e2ed;
                        color:red; reverse:true; dim:true; font-weight:bold; underline:true;
                        padding:3; border-style:line; border-color:yellow; separation:space; gap:4 }
                row { background-color: transparent; dim:false; font-weight:normal }
                row:disabled { background-color:default; color:default; reverse:false }
                """);
        Theme.Style root = theme.resolve(ROOT, null);
        assertEquals(new Style(0xff0000, -2, -1, 15, 3, "space", 4, true, 0xffff00), root);
        Theme.Style main = theme.resolve(new Node("surface", "", "main", Set.of()), root);
        assertEquals(new Style(0xd8e2ed, 0x10151c, 0x10151c, 15, 0, "auto", 1, false, -1), main);
        Theme.Style row = theme.resolve(new Node("row", "", "", Set.of()), main);
        assertEquals(new Style(0xd8e2ed, -2, 0x10151c, 6, 0, "auto", 1, false, -1), row);
        Theme.Style disabled = theme.resolve(new Node("row", "", "", Set.of("disabled")), main);
        assertEquals(new Style(-1, -1, -1, 2, 0, "auto", 1, false, -1, false, true), disabled);
    }

    @Test
    void cascadeUsesIdThenClassAndStateThenTypeThenDeclarationOrder() {
        Theme theme = new Theme("""
                #main { color:blue }
                row.a:focus { background-color: red }
                .a:focus { background-color: blue }
                .a { underline:true }
                :selected { underline:false }
                row.a:focus:selected:disabled:loading:error:stale { color:white }
                .a.b { dim:true }
                row { dim:false; border-color:green; border-color:cyan }
                #main { color:black }
                """);
        Set<String> states = Set.of("focus", "selected", "disabled", "loading", "error", "stale");
        Theme.Style style = theme.resolve(new Node("row", "main", "b a", states), null);
        assertEquals(new Style(0, 0xff0000, 0xff0000, 8, 0, "auto", 1, false, 0x00ffff, false, true), style);
        assertEquals(0xffffff, theme.resolve(new Node("row", "", "a", states), null).foreground());
        assertEquals(2, theme.resolve(new Node("row", "", "a", Set.of()), null).attributes());
    }

    @Test
    void transientRecolorKeepsStructuralGeometry() {
        Theme theme = new Theme("""
                split { separation:space; gap:0; padding:2; border-style:line }
                split:focus { background-color:magenta; border-color:blue }
                """);
        Theme.Style base = theme.resolve(new Node("split", "", "", Set.of()), null);
        Theme.Style focused = theme.resolve(new Node("split", "", "", Set.of("focus")), null);
        assertEquals(new Style(-1, -2, -1, 0, 2, "space", 0, true, -1), base);
        assertEquals(new Style(-1, 0xff00ff, 0xff00ff, 0, 2, "space", 0, true, 255), focused);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "row,split {}", "* {}", "row split {}", "row>split {}", "row:hover {}",
            "row:focus {padding:0}", "row:loading {gap:0;separation:space}",
            "row:selected {separation:line}", "row:error {border-style:none}",
            "row {gap:1}", "row {separation:line;gap:1}", "row {gap:-1;separation:space}",
            "row {color:transparent}", "row {color:#123}", "row {border-color:transparent}",
            "row {padding:1px}", "row {padding:65537}", "row {padding:-1}",
            "row {font-weight:strong}", "row {underline:yes}", "row {reverse:1}",
            "row {background-extent:invalid}", "row {dim:on}", "row {border-style:solid}", "row {separation:grid}",
            "row {display:flex}", "row {color:red;;}", "row {color:red", "row {color:red} }",
            "row {color:var(--undefined)}", ":root {--a:var(--b);--b:var(--a)}",
            ":root {--a:var(--a)}", ":root {--a:var(--missing)}", "row {--a:red}",
            ":root {--x:1} row {color:var(--x)}", "row {color:var(--x,red)}",
            "@import 'x';", "@media all {row{color:red}}", "row {color:url(x)}"
    })
    void rejectsUnsupportedGrammarAndValuesEvenForUnmatchedRules(String css) {
        assertThrows(IllegalArgumentException.class, () -> new Theme(css));
    }

    @Test
    void enforcesExactSizeRuleAndSelectorBounds() {
        assertDoesNotThrow(() -> new Theme(" ".repeat(16384)));
        assertThrows(IllegalArgumentException.class, () -> new Theme(" ".repeat(16385)));
        assertThrows(IllegalArgumentException.class, () -> new Theme("\u3000".repeat(5462)));
        assertDoesNotThrow(() -> new Theme("row{}".repeat(128)));
        assertThrows(IllegalArgumentException.class, () -> new Theme("row{}".repeat(129)));
        assertDoesNotThrow(() -> new Theme("a".repeat(128) + "{}"));
        assertThrows(IllegalArgumentException.class, () -> new Theme("a".repeat(129) + "{}"));
        assertDoesNotThrow(() -> new Theme(".a".repeat(8) + "{}"));
        assertThrows(IllegalArgumentException.class, () -> new Theme(".a".repeat(9) + "{}"));
    }

    @Test
    void boundsReferenceDepthEvenWhenIntermediateVariablesAreAlreadyResolved() {
        StringBuilder css = new StringBuilder(":root {--x0:red;");
        for (int i = 1; i < 16; i++) {
            css.append("--x").append(i).append(":var(--x").append(i - 1).append(");");
        }
        Theme theme = new Theme(css + "} app {color:var(--x15)}");
        assertEquals(0xff0000, theme.resolve(ROOT, null).foreground());
        assertThrows(IllegalArgumentException.class,
                () -> new Theme(css + "--x16:var(--x15)} app {color:var(--x16)}"));
    }

    @Test
    void semanticCacheRetainsBoundedKeysAndDistinguishesInheritedStyles() {
        Theme theme = new Theme(":root {color:blue}");
        Theme.Style root = theme.resolve(ROOT, null);
        assertSame(root, theme.resolve(ROOT, null));
        for (int i = 0; i < 300; i++) {
            Theme.Node node = new Node("row", "row" + i, "", Set.of());
            assertEquals(255, theme.resolve(node, root).foreground());
            assertEquals(Math.min(256, i + 2), theme.cacheSize());
        }
        assertEquals(root, theme.resolve(ROOT, null));
        Theme.Style parent = new Theme("app {color:white}").resolve(ROOT, null);
        assertEquals(0xffffff, theme.resolve(new Node("row", "row299", "", Set.of()), parent).foreground());
        assertThrows(IllegalArgumentException.class, () -> new Node("row", "", "", Set.of("hover")));
        assertThrows(IllegalArgumentException.class, () -> new Node("row", "a".repeat(129), "", Set.of()));
    }

    @Test
    void collectionRolesKeepPreviewAndCommitDistinct() {
        for (Theme theme : List.of(Theme.modernDark(), Theme.modernLight())) {
            assertFalse(theme.name().isBlank());
            Style parent = theme.resolve(ROOT, null);
            Style active = theme.resolve(new Node("surface", "", "record", Set.of("selected")), parent);
            Style preview = theme.resolve(new Node("surface", "", "record optionPreview", Set.of("focus")), parent);
            assertNotEquals(active.fill(), preview.fill());
            assertNotEquals(active.fill(), parent.fill());
        }
    }
}
