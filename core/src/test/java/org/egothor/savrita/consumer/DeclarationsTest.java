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

import org.egothor.savrita.terminal.FunctionKey;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import org.egothor.savrita.annotation.*;

class DeclarationsTest {
    @Window(title = "Edit", x = 4, y = 2, width = 32, height = 8, focus = "name", modal = true, bar = "bar")
    static final class Panel {
        @Action(id = "save", label = "Save", button = true, defaultButton = true, context = true, menu = "Edit")
        void save() {}

        @Action(id = "cancel", label = "Cancel", cancel = true)
        void cancel() {}
    }

    record Conditions(@EnabledBy(value = "allowed", inputs = {"name", "active"}) String subject,
                      @VisibleBy(value = "shown", inputs = {"active", "subject"}) String note,
                      @Choice(source = "options") String name, boolean active) {}

    @Test
    void windowRolesAndTypedInputsAreRetained() throws NoSuchMethodException {
        Window window = Panel.class.getAnnotation(Window.class);
        assertEquals(4, window.x());
        assertTrue(window.movable());
        assertTrue(window.resizable());
        assertTrue(window.zoomable());
        assertEquals(1, window.minWidth());
        assertEquals(1, window.minHeight());
        assertEquals(65536, window.maxWidth());
        assertEquals(65536, window.maxHeight());
        assertEquals("name", window.focus());
        assertTrue(window.modal());
        assertEquals("bar", window.bar());
        Action save = Panel.class.getDeclaredMethod("save").getAnnotation(Action.class);
        assertTrue(save.button());
        assertTrue(save.defaultButton());
        assertTrue(save.context());
        assertFalse(save.cancel());
        assertEquals(FunctionKey.NONE, save.key());
        assertTrue(Panel.class.getDeclaredMethod("cancel").getAnnotation(Action.class).cancel());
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

    @Watch(key = "VALUE", targets = "name")
    void update(String value) {}

    @Every(milliseconds = 1000, targets = "clock")
    void tick() {}

    @Bind(key = "VALUE") String field;

    @Test
    void declarationsExposeDefaultsAndExplicitSettings() throws ReflectiveOperationException {
        assertEquals("VALUE", getClass().getDeclaredField("field").getAnnotation(Bind.class).key());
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
        Action action = getClass().getDeclaredMethod("save").getAnnotation(Action.class);
        assertEquals("save", action.id());
        assertEquals("Save", action.label());
        assertEquals(FunctionKey.F8, action.key());
        assertEquals("", action.menu());
        assertEquals(0, action.order());
        assertTrue(action.status());
        assertEquals("", action.enabledBy());
        Watch watch = getClass().getDeclaredMethod("update", String.class).getAnnotation(Watch.class);
        assertEquals("VALUE", watch.key());
        assertArrayEquals(new String[]{"name"}, watch.targets());
        Every timer = getClass().getDeclaredMethod("tick").getAnnotation(Every.class);
        assertEquals(1000, timer.milliseconds());
        assertArrayEquals(new String[]{"clock"}, timer.targets());
    }
}
