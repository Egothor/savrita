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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;
import org.egothor.savrita.annotation.Action;
import org.egothor.savrita.annotation.MenuGroup;
import org.egothor.savrita.annotation.Place;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.annotation.SavritaApplication;
import org.egothor.savrita.annotation.SavritaApplication.Mode;
import org.egothor.savrita.annotation.StatusText;
import org.egothor.savrita.annotation.SystemHandler;
import org.egothor.savrita.annotation.Window;

import static org.egothor.savrita.processor.FormProcessor.literal;

/**
 * Maps one controller to the existing shell factories and their owner-thread hooks.
 */
final class ApplicationGenerator {
    private static final String UI = "org.egothor.savrita.ui.";
    private static final String APP = UI + "Application";
    private static final Set<String> SYSTEM = Set.of("about", "nextWindow", "previousWindow",
            "maximize", "restoreWindow", "closeWindow", "theme-modernDark", "theme-modernLight",
            "glyph-modern", "glyph-basic", "glyph-extended", "glyph-ascii", "glyph-legacy");

    private static final Set<String> WORKSPACE = Set.of("workspace-solid", "workspace-light",
            "workspace-medium", "workspace-dark");

    private final ProcessingEnvironment env;
    private final TypeElement owner;
    private final List<ExecutableElement> methods;
    private final SavritaApplication spec;
    private final boolean system;
    private boolean failed;

    ApplicationGenerator(ProcessingEnvironment env, TypeElement owner) {
        this.env = env;
        this.owner = owner;
        methods = ElementFilter.methodsIn(owner.getEnclosedElements());
        spec = owner.getAnnotation(SavritaApplication.class);
        system = spec != null && (spec.mode() == Mode.DESKTOP || spec.system());
    }

    private void error(Element element, String message) {
        failed = true;
        env.getMessager().printMessage(Diagnostic.Kind.ERROR, message, element);
    }

    private boolean callable(ExecutableElement method, String result, String parameter) {
        return !method.getModifiers().contains(Modifier.PRIVATE)
                && !method.getModifiers().contains(Modifier.STATIC)
                && method.getThrownTypes().isEmpty() && method.getTypeParameters().isEmpty()
                && method.getReturnType().toString().equals(result)
                && (parameter.isEmpty() ? method.getParameters().isEmpty()
                : method.getParameters().size() == 1
                && method.getParameters().getFirst().asType().toString().equals(parameter));
    }

    private boolean unique(ExecutableElement method) {
        return methods.stream().filter(m -> m.getSimpleName().equals(method.getSimpleName())).count() == 1;
    }

    private void checkMethod(String name, String result, String parameter) {
        List<ExecutableElement> candidates = methods.stream()
                .filter(m -> m.getSimpleName().contentEquals(name)).toList();
        if (candidates.size() != 1 || !callable(candidates.getFirst(), result, parameter)) {
            error(owner, "Expected one accessible application method " + name + " with result " + result);
        }
    }

    private String status() {
        List<ExecutableElement> items = methods.stream().filter(m -> m.getAnnotation(StatusText.class) != null)
                .sorted(Comparator.comparingInt(m -> m.getAnnotation(StatusText.class).order())).toList();
        List<String> entries = new ArrayList<>();
        long shortcuts = methods.stream().map(m -> m.getAnnotation(Action.class))
                .filter(java.util.Objects::nonNull).flatMap(action -> java.util.Arrays.stream(action.place()))
                .filter(place -> place.surface() == Place.Surface.STATUS).count();
        if (items.size() + shortcuts + (system ? 2 : 0) > 64) {
            error(owner, "Too many status items");
        }
        Set<String> ids = new HashSet<>();
        Set<Integer> orders = new HashSet<>();
        for (ExecutableElement method : items) {
            StatusText item = method.getAnnotation(StatusText.class);
            if (spec.mode() != Mode.DESKTOP && spec.mode() != Mode.EVENTS
                    || item.id().isBlank() || item.id().length() > 128 || Set.of("theme", "exit").contains(item.id())
                    || !ids.add(item.id()) || item.order() < 0 || !orders.add(item.order())
                    || !unique(method) || !callable(method, "java.lang.String", "")) {
                error(method, "Expected a unique ordered status text method returning String in a menu shell");
            }
            entries.add("new StatusBar.Text(" + literal(item.id()) + ", owner::" + method.getSimpleName() + ")");
        }
        return "java.util.List.of(" + String.join(", ", entries) + ")";
    }

    private String policies() {
        Set<String> ids = new HashSet<>();
        StringBuilder calls = new StringBuilder();
        for (ExecutableElement method : methods) {
            SystemHandler handler = method.getAnnotation(SystemHandler.class);
            if (handler == null) {
                continue;
            }
            String id = handler.value();
            boolean exit = id.equals("exit");
            boolean available = system && SYSTEM.contains(id)
                    || spec.mode() == Mode.DESKTOP && WORKSPACE.contains(id);
            if (!ids.add(id) || !exit && !available || !unique(method)
                    || !callable(method, "void", exit ? APP + ".ExitRequest" : APP)) {
                error(method, "Invalid or duplicate system handler for " + id);
                continue;
            }
            String prefix = exit ? "app.onExit(" : "app.onSystem(" + literal(id) + ", ";
            calls.append("            ").append(prefix).append("owner::").append(method.getSimpleName())
                    .append(");\n");
        }
        return calls.toString();
    }

    private String factory(String actions) {
        Mode mode = spec.mode();
        boolean content = mode == Mode.CANVAS || mode == Mode.EVENTS;
        if (mode == Mode.EVENTS && owner.getAnnotationsByType(MenuGroup.class).length == 0) {
            error(owner, "An event application requires at least one menu group");
        }
        if (owner.getAnnotation(Window.class) != null
                || spec.system() && mode != Mode.EVENTS
                || !content && (!spec.content().isEmpty() || !spec.focus().isEmpty())
                || !system && (!spec.name().isEmpty() || !spec.about().isEmpty() || !spec.theme().isEmpty())
                || !spec.theme().isEmpty() && !Set.of("modernDark", "modernLight").contains(spec.theme())
                || spec.name().length() > 128 || spec.about().length() > 128
                || !spec.name().isEmpty() && spec.name().isBlank()) {
            error(owner, "Unsupported application shell settings");
        }
        String name = spec.name().isEmpty() ? owner.getSimpleName().toString() : spec.name();
        String metadata = literal(name) + ", " + literal(spec.about()) + ", ";
        String catalogue = "ui.catalogue()";
        String status = status();
        if (mode == Mode.DESKTOP) {
            return "Application.desktop(" + metadata + actions + ", " + catalogue + ", " + status + ")";
        }
        if (mode == Mode.DIALOGS) {
            return "Application.dialogs(" + actions + ")";
        }
        String tree;
        if (!spec.content().isEmpty()) {
            checkMethod(spec.content(), UI + "Node", "");
            tree = "owner." + spec.content() + "()";
        } else {
            Region region = owner.getAnnotation(Region.class);
            if (region == null) {
                error(owner, "Expected a region or Node factory for application content");
            } else if (!spec.focus().isEmpty()) {
                DeclarationsGenerator declarations = new DeclarationsGenerator(env);
                Set<String> ids = new HashSet<>();
                if (declarations.focusContainer(region)) {
                    ids.add(region.id());
                }
                if (declarations.collectParts(owner, ids, new HashSet<>(), true) && !ids.contains(spec.focus())) {
                    error(owner, "Unknown application focus: " + spec.focus());
                }
            }
            tree = owner.getSimpleName() + "Region.build(owner)";
        }
        String args = tree + ", " + (spec.focus().isEmpty() ? "null" : literal(spec.focus())) + ", ";
        if (mode == Mode.CANVAS) {
            return "Application.canvas(" + args + actions + ")";
        }
        return system
                ? "Application.events(" + args + metadata + actions + ", " + catalogue + ", " + status + ")"
                : "Application.events(" + args + actions + ", " + status + ")";
    }

    String generate(boolean actions, boolean listeners) {
        if (spec == null) {
            for (ExecutableElement method : methods) {
                if (method.getAnnotation(SystemHandler.class) != null || method.getAnnotation(StatusText.class) != null) {
                    error(method, "Expected @SavritaApplication for a shell declaration");
                }
            }
            return "";
        }
        if (!owner.getTypeParameters().isEmpty() || owner.getModifiers().contains(Modifier.PRIVATE)) {
            error(owner, "Expected an accessible application controller without type parameters");
        }
        String type = owner.getQualifiedName().toString();
        String name = owner.getSimpleName().toString();
        String factory = factory(actions ? name + "Actions.create(owner, ui)" : "new ActionSet(java.util.List.of(), new ActionSet.Layout(java.util.List.of(), java.util.List.of()), ui.messages())");
        String setup = policies();
        if (!spec.theme().isEmpty()) {
            setup += "            app.selectTheme(" + literal(spec.theme()) + ");\n";
        }
        if (listeners) {
            setup += "            app.root().own(" + name + "Listeners.bind(owner, app));\n";
        }
        if (!spec.start().isEmpty()) {
            checkMethod(spec.start(), "void", APP);
            setup += "            owner." + spec.start() + "(app);\n";
        }
        if (failed) {
            return "";
        }
        return """
                /**
                 * Creates the shell, registers observers and runs the optional startup hook.
                 *
                 * @param owner supplied application controller
                 * @return application owned by the caller on the creating thread
                 */
                static Application create(%s owner) {
                    return create(owner, org.egothor.savrita.ui.UiOptions.DEFAULT);
                }

                /**
                 * Constructs the application with startup presentation overrides.
                 *
                 * @param owner supplied application controller
                 * @param ui application labels, shortcuts and framework messages
                 * @return owner-thread application
                 * @throws IllegalArgumentException for invalid bindings
                 * @throws NullPointerException for null arguments
                 */
                static Application create(%s owner, org.egothor.savrita.ui.UiOptions ui) {
                    java.util.Objects.requireNonNull(owner);
                    Application app = %s;
                    try {
                %s        return app;
                    } catch (RuntimeException | Error failure) {
                        try {
                            app.close();
                        } catch (RuntimeException | Error cleanup) {
                            if (failure != cleanup) {
                                failure.addSuppressed(cleanup);
                            }
                        }
                        throw failure;
                    }
                }

                /**
                 * Runs the ordinary session with the supplied terminal.
                 *
                 * @param owner application controller
                 * @param screen terminal transferred to the session
                 * @throws java.io.IOException on terminal failure
                 */
                static void run(%s owner, org.egothor.savrita.terminal.Screen screen) throws java.io.IOException {
                    try (Application app = create(owner)) {
                        app.run(screen);
                    }
                }

                /**
                 * Runs the ordinary timed session with explicit resources.
                 *
                 * @param owner application controller
                 * @param screen terminal transferred to the session
                 * @param resources resources transferred to the session
                 * @throws java.io.IOException on terminal failure
                 */
                static void run(%s owner, org.egothor.savrita.terminal.Screen.Timed screen,
                                org.egothor.savrita.data.Resources resources) throws java.io.IOException {
                    try (Application app = create(owner)) {
                        app.run(screen, resources);
                    }
                }
                """.formatted(type, type, factory, setup.indent(-4), type, type).indent(4);
    }
}
