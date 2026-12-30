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

import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.ActionSet;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.TextField;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import org.egothor.savrita.annotation.*;

class DeclarationsTest {
    @Region(id = "editPanel")
    @MenuGroup(id = "edit", label = "Edit", order = 0, context = true)
    @Window(title = "Edit", x = 4, y = 2, width = 32, height = 8, focus = "name", modal = true, bar = "bar")
    public static final class EditPanel {
        /**
         * Supplies the initial focus target for the modal editor.
         */
        @Part(order = 0)
        public final TextField name = new TextField("Name");

        @Action(id = "save", label = "Save", place = {
                @Place(group = "edit", order = 0), @Place(surface = Place.Surface.BUTTON, order = 0, primary = true)})
        void save() {}

        @Action(id = "cancel", label = "Cancel", cancel = true)
        void cancel() {}
    }

    record Conditions(@EnabledBy(value = "allowed", inputs = {"name", "active"}) String subject,
                      @VisibleBy(value = "shown", inputs = {"active", "subject"}) String note,
                      @Choice(source = "options") String name, boolean active) {}

    @Test
    void windowRolesAndTypedInputsAreRetained() {
        try (Root root = new Root(Node.leaf("base", new TextField("Base")), "base", 1, 1, new Theme(""))) {
            Root.Window window = EditPanelWindow.open(root, new EditPanel());
            assertEquals(new Rect(4, 2, 32, 8), window.bounds());
            assertTrue(root.activeScope().modal());
            assertEquals("name", window.focused());
            assertEquals("save", window.actionBar("bar").selected().orElseThrow().id());
        }
        ActionSet actions = EditPanelActions.create(new EditPanel());
        assertSame(actions.command("save"), actions.buttons().getFirst());
        assertSame(actions.command("save"), actions.group("edit").getFirst());
        assertTrue(actions.handle(new Screen.Input(Screen.Key.ESCAPE)));
        java.lang.reflect.RecordComponent[] fields = Conditions.class.getRecordComponents();
        assertArrayEquals(new String[]{"name", "active"}, fields[0].getAnnotation(EnabledBy.class).inputs());
        assertArrayEquals(new String[]{"active", "subject"}, fields[1].getAnnotation(VisibleBy.class).inputs());
        assertEquals("options", fields[2].getAnnotation(Choice.class).source());
    }

    @Form(title = "Preferences")
    record Model(@Input(required = true, trim = true, template = "AA") String name,
                 @Page("Main") @Group("Text") @Memo String notes, @Check boolean active,
                 @EnabledBy("active") @VisibleBy("active") @Range(min = 0, max = 10) int limit,
                 @Choice FunctionKey choice) {}

    @Action(id = "save", label = "Save", key = FunctionKey.F8)
    void save() {}

    @Every(milliseconds = 1000, targets = "clock")
    void tick() {}

    @Test
    void declarationsExposeDefaultsAndExplicitSettings() throws ReflectiveOperationException {
        Form form = Model.class.getAnnotation(Form.class);
        assertEquals("Preferences", form.title());
        assertEquals(54, form.width());
        assertEquals(18, form.height());
        Input input = Model.class.getRecordComponents()[0].getAnnotation(Input.class);
        assertTrue(input.required());
        assertTrue(input.trim());
        assertEquals(128, input.max());
        assertEquals("AA", input.template());
        assertEquals("", input.label());
        assertEquals(3, Model.class.getRecordComponents()[1].getAnnotation(Memo.class).rows());
        assertEquals(CheckKind.CHECKBOX, Model.class.getRecordComponents()[2].getAnnotation(Check.class).kind());
        assertEquals("Main", Model.class.getRecordComponents()[1].getAnnotation(Page.class).value());
        assertEquals("Text", Model.class.getRecordComponents()[1].getAnnotation(Group.class).value());
        assertEquals("active", Model.class.getRecordComponents()[3].getAnnotation(EnabledBy.class).value());
        assertEquals("active", Model.class.getRecordComponents()[3].getAnnotation(VisibleBy.class).value());
        Range range = Model.class.getRecordComponents()[3].getAnnotation(Range.class);
        assertEquals(0, range.min());
        assertEquals(10, range.max());
        assertEquals(RangeKind.SPINNER, range.kind());
        assertEquals(1, Model.class.getRecordComponents()[4].getAnnotation(Choice.class).maximum());
        ActionSet actions = DeclarationsTestActions.create(this);
        assertEquals("Save", actions.command("save").label());
        assertEquals("F8", actions.shortcuts().label(actions.command("save")));
        assertTrue(actions.statusItems().isEmpty());
        Every timer = getClass().getDeclaredMethod("tick").getAnnotation(Every.class);
        assertEquals(1000, timer.milliseconds());
        assertArrayEquals(new String[]{"clock"}, timer.targets());
    }
}
