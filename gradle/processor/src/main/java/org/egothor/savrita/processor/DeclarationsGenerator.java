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

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;
import org.egothor.savrita.annotation.*;
import static org.egothor.savrita.processor.FormProcessor.literal;

/**
 * Generates typed commands and live registrations without runtime discovery.
 * The processor inspects methods and fields in each source type, including nested declarations.
 */
final class DeclarationsGenerator {
    private final ProcessingEnvironment env;

    DeclarationsGenerator(ProcessingEnvironment env) {
        this.env = env;
    }

    void process(RoundEnvironment round) {
        ArrayDeque<TypeElement> types = new ArrayDeque<>(ElementFilter.typesIn(round.getRootElements()));
        while (!types.isEmpty()) {
            TypeElement type = types.removeFirst();
            types.addAll(ElementFilter.typesIn(type.getEnclosedElements()));
            List<ExecutableElement> methods = ElementFilter.methodsIn(type.getEnclosedElements());
            List<VariableElement> fields = ElementFilter.fieldsIn(type.getEnclosedElements());
            List<ExecutableElement> actions = methods.stream().filter(m -> m.getAnnotation(Action.class) != null).toList();
            if (!actions.isEmpty()) {
                actions(type, actions, methods);
            }
            if (type.getAnnotation(Window.class) != null) {
                window(type, actions);
            }
            if (methods.stream().anyMatch(m -> m.getAnnotation(Watch.class) != null || m.getAnnotation(Every.class) != null)
                    || fields.stream().anyMatch(f -> f.getAnnotation(Bind.class) != null)) {
                live(type, methods, fields);
            }
            if (type.getAnnotation(Form.class) != null) {
                new RecordGenerator(env, type).generate();
            }
        }
    }

    private void error(Element element, String message) {
        env.getMessager().printMessage(Diagnostic.Kind.ERROR, message, element);
    }

    private boolean callable(ExecutableElement method) {
        return !method.getModifiers().contains(Modifier.PRIVATE) && !method.getModifiers().contains(Modifier.STATIC)
                && method.getReturnType().getKind() == TypeKind.VOID && method.getThrownTypes().isEmpty();
    }

    /**
     * Collects part IDs that can be resolved before the application builds its view tree.
     *
     * @param region region to inspect, including nested regions
     * @param ids destination for the discovered IDs
     * @param path active region types used to detect recursive declarations
     * @param focus whether to include containers that can receive focus
     * @return true if every ID is known, or false for recursion or a supplied runtime node
     */
    private boolean collectParts(TypeElement region, Set<String> ids, Set<TypeElement> path, boolean focus) {
        if (!path.add(region)) {
            error(region, "Recursive region");
            return false;
        }
        boolean complete = true;
        for (VariableElement field : ElementFilter.fieldsIn(region.getEnclosedElements())) {
            Part part = field.getAnnotation(Part.class);
            if (part == null) {
                continue;
            }
            Element declared = env.getTypeUtils().asElement(field.asType());
            if (declared instanceof TypeElement nested && nested.getAnnotation(Region.class) != null) {
                Region nestedRegion = nested.getAnnotation(Region.class);
                if (focus && focusContainer(nestedRegion)) {
                    ids.add(nestedRegion.id());
                }
                complete &= collectParts(nested, ids, path, focus);
            } else if (field.asType().toString().equals("org.egothor.savrita.ui.Node")) {
                complete = false;
            } else {
                ids.add(part.id().isEmpty() ? field.getSimpleName().toString() : part.id());
            }
        }
        path.remove(region);
        return complete;
    }

    private boolean focusContainer(Region region) {
        return switch (region.layout()) {
            case TABS, SCROLL, CANVAS -> true;
            default -> false;
        };
    }

    private void window(TypeElement owner, List<ExecutableElement> actions) {
        Window spec = owner.getAnnotation(Window.class);
        Region region = owner.getAnnotation(Region.class);
        if (region == null || !owner.getModifiers().contains(Modifier.PUBLIC)
                || spec.title().isBlank() || spec.title().length() > 128 || spec.width() < 1 || spec.height() < 1
                || spec.minWidth() < 1 || spec.minHeight() < 1 || spec.maxWidth() > 65536 || spec.maxHeight() > 65536
                || spec.width() < spec.minWidth() || spec.width() > spec.maxWidth()
                || spec.height() < spec.minHeight() || spec.height() > spec.maxHeight()
                || (long) spec.width() * spec.height() > 65536 || spec.x() < 0 || spec.y() < 0
                || (long) spec.x() + spec.width() > 65536 || (long) spec.y() + spec.height() > 65536
                || spec.bar().isBlank() || spec.bar().length() > 124 || spec.footer().length() > 128) {
            error(owner, "Expected a public @Region with valid window geometry and captions");
            return;
        }
        Set<String> ids = new HashSet<>();
        boolean known = collectParts(owner, ids, new HashSet<>(), true);
        if (focusContainer(region)) {
            ids.add(region.id());
        }
        boolean buttons = actions.stream().map(method -> method.getAnnotation(Action.class))
                .anyMatch(action -> action.button() || action.defaultButton());
        if (buttons && (region.horizontal() || region.layout() != org.egothor.savrita.ui.Compose.Layout.SPLIT
                || !ids.add(spec.bar()) || !ids.add(spec.bar() + "-gap"))) {
            error(owner, "Window action bar requires a vertical split and unique IDs");
            return;
        }
        if (known && !spec.focus().isEmpty() && !ids.contains(spec.focus())) {
            error(owner, "Unknown window focus: " + spec.focus());
            return;
        }
        String type = owner.getQualifiedName().toString();
        String open = actions.isEmpty()
                ? "root.open(Compose.build(owner, ui), " + (spec.focus().isEmpty() ? "null" : literal(spec.focus()))
                    + ", new org.egothor.savrita.layout.Rect(" + spec.x() + ", " + spec.y() + ", "
                    + spec.width() + ", " + spec.height() + "), " + spec.modal() + ").title("
                    + caption(owner, spec.title(), Label::value) + ").footer(" + caption(owner, spec.footer(), Label::footer) + ")"
                    + ".limits(" + spec.minWidth() + ", " + spec.minHeight() + ", " + spec.maxWidth() + ", "
                    + spec.maxHeight() + ").movable(" + spec.movable() + ").resizable(" + spec.resizable()
                    + ").zoomable(" + spec.zoomable() + ")"
                : owner.getSimpleName() + "Actions.create(owner, ui).open(root, owner, ui)";
        List<ExecutableElement> methods = ElementFilter.methodsIn(owner.getEnclosedElements());
        List<VariableElement> fields = ElementFilter.fieldsIn(owner.getEnclosedElements());
        boolean live = methods.stream().anyMatch(method -> method.getAnnotation(Watch.class) != null
                || method.getAnnotation(Every.class) != null)
                || fields.stream().anyMatch(field -> field.getAnnotation(Bind.class) != null);
        String parameters = live ? ", org.egothor.savrita.data.Resources resources" : "";
        String arguments = live ? ", resources" : "";
        if (live && fields.stream().anyMatch(field -> field.getAnnotation(Shared.class) != null)) {
            parameters += ", conflux.shared.SharedContext context";
            arguments += ", context";
        }
        String docs = """
                /**
                 * Opens the declared window on the root owner thread. The window uses
                 * the supplied instance for its controls and any declared actions.
                 *
                 * @param root owner of the window stack
                 * @param owner application instance supplying the controls
                """;
        if (live) {
            docs += " * @param resources controller for live updates\n";
        }
        if (arguments.contains("context")) {
            docs += " * @param context source of shared values\n";
        }
        String result = " * @return the window attached to the root\n */\n";
        String body = (docs + result).indent(4)
                + "    static Root.Window open(Root root, " + type + " owner" + parameters + ") {\n";
        body += "        return open(root, owner" + arguments + ", UiOptions.DEFAULT);\n    }\n\n"
                + (docs + " * @param ui presentation and shortcut settings\n" + result).indent(4)
                + "    static Root.Window open(Root root, " + type + " owner" + parameters + ", UiOptions ui) {\n";
        if (live) {
            body += "        Root.Window window = " + open + ";\n"
                    + "        try {\n            " + owner.getSimpleName() + "Live.attach(owner, root" + arguments
                    + ");\n            return window;\n"
                    + "        } catch (RuntimeException | Error failure) {\n"
                    + "            try { window.close(); } catch (RuntimeException | Error cleanup) {\n"
                    + "                failure.addSuppressed(cleanup);\n            }\n"
                    + "            throw failure;\n        }\n";
        } else {
            body += "        return " + open + ";\n";
        }
        write(owner, "Window", body + "    }\n");
    }

    private void actions(TypeElement owner, List<ExecutableElement> actions, List<ExecutableElement> methods) {
        Set<String> ids = new HashSet<>();
        Set<Character> keys = new HashSet<>();
        Set<List<Object>> positions = new HashSet<>();
        List<String> entries = new ArrayList<>();
        boolean defaultButton = false;
        boolean cancel = false;
        for (ExecutableElement method : actions.stream().sorted(
                Comparator.comparingInt(m -> m.getAnnotation(Action.class).order())).toList()) {
            Action action = method.getAnnotation(Action.class);
            boolean assigned = action.key() != org.egothor.savrita.terminal.FunctionKey.NONE;
            char key = assigned ? action.key().mnemonic() : 0;
            if (action.defaultButton() && defaultButton || action.cancel() && cancel) {
                error(method, "Duplicate default button or cancel action");
                return;
            }
            defaultButton |= action.defaultButton();
            cancel |= action.cancel();
            String condition = action.enabledBy();
            if (!callable(method) || !method.getParameters().isEmpty() || action.id().isBlank()
                    || action.id().length() > 128 || action.label().isBlank() || action.label().length() > 128
                    || !ids.add(action.id()) || assigned && (!keys.add(key) || "mrx".indexOf(key) >= 0)
                    || action.context() && action.menu().isBlank() || action.order() < 0
                    || !action.menu().isEmpty() && !positions.add(List.of(action.menu(), action.order()))) {
                error(method, "Invalid action, duplicate ID, gesture or menu position");
                return;
            }
            if (!condition.isEmpty() && methods.stream().noneMatch(m -> m.getSimpleName().contentEquals(condition)
                    && !m.getModifiers().contains(Modifier.PRIVATE) && m.getParameters().isEmpty()
                    && m.getReturnType().getKind() == TypeKind.BOOLEAN && m.getThrownTypes().isEmpty())) {
                error(method, "Expected an accessible boolean predicate: " + condition);
                return;
            }
            String enabled = condition.isEmpty() ? "() -> true" : "owner::" + condition;
            entries.add("new ActionSet.Entry(new Command(" + literal(action.id()) + ", " + caption(method, action.label(), Label::value)
                    + ", " + enabled + ", owner::" + method.getSimpleName() + "), ui.shortcut(" + literal(action.id()) + ", FunctionKey." + action.key() + ")"
                    + ", " + caption(method, action.menu(), Label::menu) + ", " + action.status() + ", " + action.button()
                    + ", " + action.defaultButton() + ", " + action.context() + ", " + action.cancel() + ")");
        }
        String docs = """
                /**
                 * Binds the declared commands to the supplied instance on the UI owner thread.
                 * Availability and execution are evaluated when the actions are used.
                 *
                 * @param owner application instance receiving the command calls
                """;
        String result = " * @return a fresh set of commands and their surface bindings\n */\n";
        write(owner, "Actions", (docs + result).indent(4)
                + "    static ActionSet create(" + owner.getQualifiedName() + " owner) {\n"
                + "        return create(owner, UiOptions.DEFAULT);\n    }\n\n"
                + (docs + " * @param ui presentation and shortcut settings\n" + result).indent(4)
                + "    static ActionSet create(" + owner.getQualifiedName() + " owner, UiOptions ui) {\n"
                + "        return new ActionSet(java.util.List.of(\n                "
                + String.join(",\n                ", entries) + "));\n    }\n");
    }

    static String caption(Element element, String fallback, java.util.function.Function<Label, String> key) {
        Label label = element.getAnnotation(Label.class);
        if (label == null || fallback.isEmpty() || key.apply(label).isEmpty()) {
            return literal(fallback);
        }
        return "ui.text(" + literal(key.apply(label)) + ", " + literal(fallback) + ")";
    }

    private String targets(TypeElement owner, Element method, String[] targets) {
        Set<String> ids = new HashSet<>();
        if (targets.length == 0 || targets.length > 256) {
            error(method, "Expected 1–256 targets");
        }
        for (String id : targets) {
            if (id.isBlank() || id.length() > 128 || !ids.add(id)) {
                error(method, "Invalid or duplicate target: " + id);
            }
        }
        if (owner.getAnnotation(Region.class) != null) {
            Set<String> leaves = new HashSet<>();
            if (collectParts(owner, leaves, new HashSet<>(), false)) {
                Window spec = owner.getAnnotation(Window.class);
                if (spec != null && ElementFilter.methodsIn(owner.getEnclosedElements()).stream()
                        .map(member -> member.getAnnotation(Action.class)).filter(java.util.Objects::nonNull)
                        .anyMatch(action -> action.button() || action.defaultButton())) {
                    leaves.add(spec.bar());
                }
                for (String id : ids) {
                    if (!leaves.contains(id)) {
                        error(method, "Unknown update target: " + id);
                    }
                }
            }
        }
        return String.join(", ", ids.stream().sorted().map(FormProcessor::literal).toList());
    }

    private void live(TypeElement owner, List<ExecutableElement> methods, List<VariableElement> fields) {
        Map<String, TypeMirror> keys = new HashMap<>();
        for (VariableElement field : fields) {
            if (field.getAnnotation(Shared.class) == null) {
                continue;
            }
            if (!field.getModifiers().containsAll(Set.of(Modifier.STATIC, Modifier.FINAL))
                    || field.getModifiers().contains(Modifier.PRIVATE)
                    || !(field.asType() instanceof DeclaredType type)
                    || !type.asElement().toString().equals("conflux.Key") || type.getTypeArguments().size() != 1) {
                error(field, "Expected an accessible static final conflux.Key<T>");
                return;
            }
            keys.put(field.getSimpleName().toString(), type.getTypeArguments().getFirst());
        }
        List<String> calls = new ArrayList<>();
        for (ExecutableElement method : methods) {
            Watch watch = method.getAnnotation(Watch.class);
            Every every = method.getAnnotation(Every.class);
            if (watch == null && every == null) {
                continue;
            }
            if (!callable(method) || watch != null && every != null) {
                error(method, "Expected an accessible void callback");
                return;
            }
            if (every != null) {
                if (!method.getParameters().isEmpty() || every.milliseconds() < 1 || every.milliseconds() > 86400000) {
                    error(method, "Invalid periodic callback");
                    return;
                }
                String ids = every.targets().length == 0 ? "" : ", " + targets(owner, method, every.targets());
                calls.add("live.every(" + every.milliseconds() + "L, owner::" + method.getSimpleName()
                        + ids + ");");
            } else {
                TypeMirror value = keys.get(watch.key());
                if (value == null || method.getParameters().size() != 1
                        || !env.getTypeUtils().isSameType(value, method.getParameters().getFirst().asType())) {
                    error(method, "Unknown key or incompatible watch parameter: " + watch.key());
                    return;
                }
                calls.add(watch(owner, value, watch.key(), "owner::" + method.getSimpleName(),
                        "org.egothor.savrita.annotation.UpdateKind." + watch.update() + ", "
                                + targets(owner, method, watch.targets())));
            }
        }
        for (VariableElement field : fields) {
            Bind bind = field.getAnnotation(Bind.class);
            if (bind == null) {
                continue;
            }
            TypeMirror value = keys.get(bind.key());
            if (value == null || field.getModifiers().contains(Modifier.PRIVATE)
                    || field.getModifiers().contains(Modifier.STATIC) || field.getAnnotation(Secret.class) != null) {
                error(field, "Bind requires a shared key and an accessible non-secret field");
                return;
            }
            String name = field.getSimpleName().toString();
            String id = literal(name);
            Part part = field.getAnnotation(Part.class);
            if (part != null && !part.id().isEmpty()) {
                id = literal(part.id());
            }
            String callback;
            if (value.toString().equals("java.lang.String") && control(field, "Field")) {
                calls.add("owner." + name + ".readOnly(true);");
                callback = "value -> owner." + name + ".value(value == null ? \"\" : value)";
            } else if (value.toString().equals("java.lang.Boolean") && control(field, "Check")) {
                calls.add("owner." + name + ".enabled(false);");
                callback = "value -> owner." + name + ".checked(Boolean.TRUE.equals(value))";
            } else if (value.toString().equals("java.lang.Integer") && control(field, "NumberField")) {
                calls.add("root.enabled(" + id + ", false);");
                callback = "value -> { if (value != null) owner." + name + ".value(value); }";
            } else {
                error(field, "Incompatible shared key and control: " + bind.key());
                return;
            }
            calls.add(watch(owner, value, bind.key(), callback,
                    "org.egothor.savrita.annotation.UpdateKind.CONTENT, " + id));
        }
        String context = keys.isEmpty() ? "" : ", conflux.shared.SharedContext context";
        String docs = """
                /**
                 * Registers the declared live bindings on the root owner thread.
                 * A failed setup closes the partially installed registrations.
                 *
                 * @param owner application instance receiving updates
                 * @param root owner of the affected views
                 * @param resources controller for scheduling updates
                """;
        if (!context.isEmpty()) {
            docs += " * @param context source of shared values\n";
        }
        docs += " * @return a live scope that can be closed to release the registrations\n */\n";
        write(owner, "Live", docs.indent(4) + "    static Live attach(" + owner.getQualifiedName()
                + " owner, Root root, org.egothor.savrita.data.Resources resources" + context + ") {\n"
                + "        Live live = Live.attach(root, resources);\n        try {\n            "
                + String.join("\n            ", calls) + "\n            return live;\n"
                + "        } catch (RuntimeException | Error failure) {\n            live.close();\n            throw failure;\n        }\n    }\n");
    }

    private boolean control(VariableElement field, String name) {
        return env.getTypeUtils().isAssignable(field.asType(),
                env.getElementUtils().getTypeElement("org.egothor.savrita.ui.Controls." + name).asType());
    }

    private String watch(TypeElement owner, TypeMirror type, String key, String callback, String ids) {
        return "live.<" + type + ">watchManaged(receive -> context.subscribe(" + owner.getQualifiedName() + "." + key
                + ", snapshot -> receive.accept(snapshot.value().orElse(null))), " + callback + ", " + ids + ");";
    }

    private void write(TypeElement owner, String suffix, String body) {
        String pkg = env.getElementUtils().getPackageOf(owner).getQualifiedName().toString();
        String name = owner.getSimpleName() + suffix;
        String prefix = pkg.isEmpty() ? "" : pkg + ".";
        try (Writer out = env.getFiler().createSourceFile(prefix + name, owner).openWriter()) {
            FormProcessor.writePreamble(env, out, pkg);
            out.write("import org.egothor.savrita.ui.*;\nimport org.egothor.savrita.terminal.FunctionKey;\n\n");
            out.write("""
                    /**
                     * Composes the declared " + suffix + " capabilities on the UI owner thread.
                     * The generated operations use the supplied application instance and its
                     * declared controls. The application retains ownership of that instance.
                     */
                    """);
            out.write("final class " + name + " {\n");
            out.write("""
                    /**
                     * Creates an empty companion for package-local callers.
                     * Construction alone does not attach controls or register actions.
                     */
                    """.indent(4));
            out.write("    " + name + "() {}\n\n" + body + "}\n");
        } catch (IOException failure) {
            error(owner, "Cannot generate " + name + ": " + failure.getMessage());
        }
    }
}
