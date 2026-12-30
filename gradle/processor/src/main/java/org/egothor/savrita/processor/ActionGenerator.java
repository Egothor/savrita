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

package org.egothor.savrita.processor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeKind;
import javax.tools.Diagnostic;
import org.egothor.savrita.annotation.Action;
import org.egothor.savrita.annotation.Label;
import org.egothor.savrita.annotation.MenuGroup;
import org.egothor.savrita.annotation.Place;
import org.egothor.savrita.annotation.SavritaApplication;
import org.egothor.savrita.annotation.SavritaApplication.Mode;
import org.egothor.savrita.annotation.StatusText;
import org.egothor.savrita.annotation.Window;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.ui.ActionSet;
import org.egothor.savrita.ui.Application;
import static org.egothor.savrita.processor.FormProcessor.literal;

/**
 * Checks one owner's action methods and layout. The same layout rules apply
 * to compiled declarations and directly supplied command presentations.
 */
final class ActionGenerator {
    private final ProcessingEnvironment env;
    private final TypeElement owner;
    private final List<ExecutableElement> methods;
    private final SavritaApplication app;
    private final boolean system;
    private final boolean window;
    private final Set<String> ids = new HashSet<>();
    private final Set<FunctionKey> keys = EnumSet.noneOf(FunctionKey.class);
    private final List<ActionSet.Group> groups = new ArrayList<>();
    private final List<ActionSet.Placement> placements = new ArrayList<>();
    private final List<String> entries = new ArrayList<>();
    private final List<String> headings = new ArrayList<>();
    private final List<String> items = new ArrayList<>();
    private boolean cancel;
    private boolean failed;

    ActionGenerator(ProcessingEnvironment env, TypeElement owner, List<ExecutableElement> methods) {
        this.env = env;
        this.owner = owner;
        this.methods = methods;
        app = owner.getAnnotation(SavritaApplication.class);
        system = app != null && (app.mode() == Mode.DESKTOP || app.system());
        window = owner.getAnnotation(Window.class) != null;
    }

    static boolean button(Action action) {
        for (Place place : action.place()) {
            if (place.surface() == Place.Surface.BUTTON) {
                return true;
            }
        }
        return false;
    }

    private void error(Element element, String message) {
        failed = true;
        env.getMessager().printMessage(Diagnostic.Kind.ERROR, message, element);
    }

    private boolean callable(ExecutableElement method, TypeKind result) {
        return !method.getModifiers().contains(Modifier.PRIVATE)
                && !method.getModifiers().contains(Modifier.STATIC)
                && method.getTypeParameters().isEmpty() && method.getParameters().isEmpty()
                && method.getReturnType().getKind() == result && method.getThrownTypes().isEmpty()
                && methods.stream().filter(m -> m.getSimpleName().equals(method.getSimpleName())).count() == 1;
    }

    private boolean shellAllowsMenu() {
        return app == null || app.mode() == Mode.DESKTOP || app.mode() == Mode.EVENTS;
    }

    private void group(MenuGroup group) {
        if (!shellAllowsMenu() || group.context() && !window) {
            error(owner, "Menu group is incompatible with the owning shell: " + group.id());
            return;
        }
        try {
            groups.add(new ActionSet.Group(group.id(), group.label(), group.order(), group.parent(), group.context(),
                    group.mnemonic()));
        } catch (IllegalArgumentException invalid) {
            error(owner, invalid.getMessage());
            return;
        }
        String label = group.resource().isEmpty() ? literal(group.label())
                : "ui.text(" + literal(group.resource()) + ", " + literal(group.label()) + ")";
        headings.add("new ActionSet.Group(" + literal(group.id()) + ", " + label + ", " + group.order()
                + ", " + literal(group.parent()) + ", " + group.context()
                + (group.mnemonic() == 0 ? "" : ", '" + group.mnemonic() + "'") + ")");
    }

    private void placement(ExecutableElement method, Action action, Place place) {
        boolean allowed = switch (place.surface()) {
            case MENU -> shellAllowsMenu();
            case BUTTON -> app == null;
            case STATUS -> shellAllowsMenu() && action.key() != FunctionKey.NONE
                    && methods.stream().map(m -> m.getAnnotation(StatusText.class))
                        .noneMatch(text -> text != null && text.id().equals(action.id()));
        };
        if (!allowed) {
            error(method, "Invalid placement, status shortcut or item ID for " + action.id());
            return;
        }
        ActionSet.Placement.Surface surface = ActionSet.Placement.Surface.valueOf(place.surface().name());
        try {
            placements.add(new ActionSet.Placement(action.id(), surface, place.group(), place.order(),
                    place.separator(), place.primary()));
        } catch (IllegalArgumentException invalid) {
            error(method, invalid.getMessage());
            return;
        }
        items.add("new ActionSet.Placement(" + literal(action.id()) + ", ActionSet.Placement.Surface." + surface
                + ", " + literal(place.group()) + ", " + place.order() + ", " + place.separator()
                + ", " + place.primary() + ")");
    }

    private void action(ExecutableElement method) {
        Action action = method.getAnnotation(Action.class);
        FunctionKey key = action.key();
        boolean reserved = system && (Application.reservedId(action.id()) || key == FunctionKey.F2)
                || app != null && (action.id().equals("exit") || action.id().startsWith("clipboard."));
        if (!callable(method, TypeKind.VOID) || action.id().isBlank() || action.id().length() > 128
                || action.label().isBlank() || action.label().length() > 128
                || !ids.add(action.id()) || reserved
                || key != FunctionKey.NONE && (!keys.add(key) || "mrx".indexOf(key.mnemonic()) >= 0)) {
            error(method, "Invalid action, reserved or duplicate ID, gesture or signature: " + action.id());
            return;
        }
        if (action.cancel() && (cancel || app != null)) {
            error(method, "Duplicate or unsupported cancel action");
            return;
        }
        cancel |= action.cancel();
        String condition = action.enabledBy();
        if (!condition.isEmpty() && methods.stream().noneMatch(m -> m.getSimpleName().contentEquals(condition)
                && callable(m, TypeKind.BOOLEAN))) {
            error(method, "Expected an accessible boolean predicate: " + condition);
            return;
        }
        for (Place place : action.place()) {
            placement(method, action, place);
        }
        String enabled = condition.isEmpty() ? "() -> true" : "owner::" + condition;
        String label = DeclarationsGenerator.caption(method, action.label(), Label::value);
        entries.add("new ActionSet.Entry(new Command(" + literal(action.id()) + ", " + label + ", "
                + enabled + ", owner::" + method.getSimpleName() + "), FunctionKey." + key
                + ", " + action.cancel() + ")");
    }

    private static String list(List<String> values) {
        return values.isEmpty() ? "java.util.List.of()" : "java.util.List.of(\n                "
                + String.join(",\n                ", values) + ")";
    }

    String generate(List<ExecutableElement> actions) {
        if (!owner.getTypeParameters().isEmpty() || owner.getModifiers().contains(Modifier.PRIVATE)) {
            error(owner, "Expected an accessible action owner without type parameters");
        }
        for (MenuGroup group : owner.getAnnotationsByType(MenuGroup.class)) {
            group(group);
        }
        actions.stream().sorted(Comparator.comparing(method -> method.getAnnotation(Action.class).id()))
                .forEach(this::action);
        try {
            new ActionSet.Layout(groups, placements);
        } catch (IllegalArgumentException invalid) {
            error(owner, invalid.getMessage());
        }
        if (failed) {
            return "";
        }
        String docs = """
                /**
                 * Binds the declared commands to the supplied instance on the UI owner thread.
                 * Availability and execution are evaluated when the actions are used.
                 *
                 * @param owner application instance receiving the command calls
                """;
        String result = " * @return a fresh set of commands and their surface bindings\n */\n";
        String type = owner.getQualifiedName().toString();
        return (docs + result).indent(4)
                + "    static ActionSet create(" + type + " owner) {\n"
                + "        return create(owner, UiOptions.DEFAULT);\n    }\n\n"
                + (docs + " * @param ui presentation and shortcut settings\n" + result).indent(4)
                + "    static ActionSet create(" + type + " owner, UiOptions ui) {\n"
                + "        java.util.Objects.requireNonNull(owner);\n"
                + "        if (!java.util.Set.of(" + ids.stream().sorted().map(FormProcessor::literal)
                .collect(java.util.stream.Collectors.joining(", ")) + ").containsAll(ui.shortcuts().keySet())) {\n"
                + "            throw new IllegalArgumentException(\"Unknown shortcut command\");\n        }\n"
                + "        return new ActionSet(" + list(entries) + ",\n"
                + "            new ActionSet.Layout(" + list(headings) + ", " + list(items) + "), ui.messages()).withOverrides(ui);\n    }\n";
    }
}
