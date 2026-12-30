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
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;
import org.egothor.savrita.annotation.Action;
import org.egothor.savrita.annotation.Choice;
import org.egothor.savrita.annotation.Form;
import org.egothor.savrita.annotation.Listen;
import org.egothor.savrita.annotation.Place;
import org.egothor.savrita.annotation.SavritaApplication;
import org.egothor.savrita.annotation.Secret;
import org.egothor.savrita.annotation.StatusText;

import static org.egothor.savrita.processor.FormProcessor.literal;

/**
 * Resolves the declared observation method on each actual source type. The event type
 * comes from its Consumer parameter after generic substitution.
 */
final class ListenerGenerator {
    private static final String UI = "org.egothor.savrita.ui.";
    private static final String ROOT = UI + "Root";
    private static final String DRAFT = UI + "Draft";
    private static final String SUBSCRIPTION = UI + "Observation.Subscription";

    private record Registration(ExecutableElement method, Listen declaration) {}

    private record Source(DeclaredType type, String reference, boolean confidential) {}

    private final ProcessingEnvironment env;
    private final Types types;
    private final TypeElement owner;
    private final List<ExecutableElement> methods;
    private final Set<String> links = new HashSet<>();
    private boolean failed;

    ListenerGenerator(ProcessingEnvironment env, TypeElement owner) {
        this.env = env;
        types = env.getTypeUtils();
        this.owner = owner;
        methods = ElementFilter.methodsIn(owner.getEnclosedElements());
    }

    private void error(Registration registration, String message) {
        failed = true;
        for (AnnotationMirror annotation : registration.method().getAnnotationMirrors()) {
            String name = annotation.getAnnotationType().toString();
            if (name.equals(Listen.class.getCanonicalName()) || name.equals(Listen.Many.class.getCanonicalName())) {
                env.getMessager().printMessage(Diagnostic.Kind.ERROR, message, registration.method(), annotation);
                return;
            }
        }
        env.getMessager().printMessage(Diagnostic.Kind.ERROR, message, registration.method());
    }

    private DeclaredType type(String name) {
        return (DeclaredType) env.getElementUtils().getTypeElement(name).asType();
    }

    private boolean accessible(Element member) {
        Set<Modifier> modifiers = member.getModifiers();
        return !modifiers.contains(Modifier.PRIVATE) && !modifiers.contains(Modifier.STATIC)
                && (modifiers.contains(Modifier.PUBLIC)
                || env.getElementUtils().getPackageOf(owner).equals(env.getElementUtils().getPackageOf(member)));
    }

    private boolean callable(ExecutableElement method) {
        return accessible(method) && method.getTypeParameters().isEmpty() && method.getThrownTypes().isEmpty();
    }

    private boolean hasStatus() {
        return methods.stream().anyMatch(method -> {
            Action action = method.getAnnotation(Action.class);
            return method.getAnnotation(StatusText.class) != null || action != null
                    && java.util.Arrays.stream(action.place()).anyMatch(place -> place.surface() == Place.Surface.STATUS);
        });
    }

    private Source source(Registration registration) {
        String name = registration.declaration().source();
        if (name.isEmpty()) {
            return new Source(type(ROOT), "root", false);
        }
        SavritaApplication app = owner.getAnnotation(SavritaApplication.class);
        if (app != null && (name.equals("app.statusBar") || name.equals("app.menu"))) {
            if (app.mode() != SavritaApplication.Mode.DESKTOP && (app.mode() != SavritaApplication.Mode.EVENTS
                    || name.equals("app.statusBar") && !hasStatus())) {
                error(registration, "No menu or status source in this shell");
                return null;
            }
            String target = name.endsWith("menu") ? "Controls.Menu" : "StatusBar";
            return new Source(type(UI + target), name + "()", false);
        }
        List<? extends Element> candidates = env.getElementUtils().getAllMembers(owner).stream()
                .filter(m -> m.getSimpleName().contentEquals(name))
                .filter(m -> m.getKind() == ElementKind.FIELD || m.getKind() == ElementKind.METHOD)
                .toList();
        if (candidates.size() == 1 && accessible(candidates.getFirst())) {
            Element member = candidates.getFirst();
            TypeMirror resolved = types.asMemberOf((DeclaredType) owner.asType(), member);
            if (member instanceof VariableElement && resolved instanceof DeclaredType field) {
                return new Source(field, "owner." + name, member.getAnnotation(Secret.class) != null);
            }
            if (member instanceof ExecutableElement method && callable(method) && method.getParameters().isEmpty()
                    && ((ExecutableType) resolved).getReturnType() instanceof DeclaredType result) {
                return new Source(result, "owner." + name + "()", false);
            }
        }
        error(registration, "Expected one accessible typed source field or parameterless accessor: " + name);
        return null;
    }

    private Source control(Registration registration, Source source) {
        String id = registration.declaration().control();
        if (id.isEmpty() || types.isSameType(source.type(), type(ROOT))) {
            return source;
        }
        if (types.isSameType(types.erasure(source.type()), types.erasure(type(DRAFT)))
                && source.type().getTypeArguments().size() == 1
                && types.asElement(source.type().getTypeArguments().getFirst()) instanceof TypeElement model
                && model.getAnnotation(Form.class) != null) {
            for (Element component : model.getRecordComponents()) {
                if (!component.getSimpleName().contentEquals(id)) {
                    continue;
                }
                if (registration.declaration().channel().equals("observeSecret")) {
                    error(registration, "Generated record controls do not expose confidential input");
                    return null;
                }
                TypeMirror field = component.asType();
                String capability;
                if (field.getKind() == TypeKind.BOOLEAN) {
                    capability = "Check";
                } else if (field.getKind() == TypeKind.INT) {
                    capability = "NumberField";
                } else if (component.getAnnotation(Choice.class) != null || !field.toString().equals("java.lang.String")) {
                    capability = "Choice";
                } else {
                    capability = "Field";
                }
                String name = UI + "Controls." + capability;
                return new Source(type(name), source.reference() + ".control(" + literal(id) + ", " + name
                        + ".class)", false);
            }
        }
        error(registration, "Unknown generated draft control or unsupported source: " + id);
        return null;
    }

    private boolean matches(ExecutableElement method, DeclaredType target, TypeMirror event, boolean layout) {
        if (!method.getModifiers().contains(Modifier.PUBLIC) || !callable(method)) {
            return false;
        }
        ExecutableType signature = (ExecutableType) types.asMemberOf(target, method);
        List<? extends TypeMirror> parameters = signature.getParameterTypes();
        if (!types.isSameType(signature.getReturnType(), type(SUBSCRIPTION))
                || parameters.size() != (layout ? 2 : 1)
                || layout && !types.isSameType(parameters.getFirst(), type("java.lang.String"))) {
            return false;
        }
        TypeMirror callback = parameters.getLast();
        return callback instanceof DeclaredType consumer
                && types.isSameType(types.erasure(consumer), types.erasure(type("java.util.function.Consumer")))
                && consumer.getTypeArguments().size() == 1
                && types.isSameType(consumer.getTypeArguments().getFirst(), event);
    }

    private String register(Registration registration, int index) {
        ExecutableElement handler = registration.method();
        Listen declaration = registration.declaration();
        String channel = declaration.channel();
        if (!callable(handler) || handler.getReturnType().getKind() != TypeKind.VOID
                || handler.getParameters().size() != 1
                || methods.stream().filter(m -> m.getSimpleName().equals(handler.getSimpleName())).count() != 1) {
            error(registration, "Expected an unambiguous accessible void handler with one event and no throws");
            return "";
        }
        Source source = source(registration);
        if (source == null) {
            return "";
        }
        source = control(registration, source);
        if (source == null) {
            return "";
        }
        boolean layout = types.isSameType(source.type(), type(ROOT)) && !declaration.control().isEmpty();
        if (layout && declaration.control().isBlank()) {
            error(registration, "Expected a nonblank layout ID");
            return "";
        }
        DeclaredType target = source.type();
        String adapter = "";
        if (channel.equals("observeText") && (types.isAssignable(target, type(UI + "Controls.Field"))
                || types.isAssignable(target, type(UI + "Controls.Choice")))) {
            if (source.confidential()) {
                error(registration, "Confidential source requires observeSecret");
                return "";
            }
            target = type(UI + "TextChanges");
            adapter = ".textChanges()";
        } else if (channel.equals("observeSecret") && types.isAssignable(target, type(UI + "Controls.Field"))) {
            target = type(UI + "SecretChanges");
            adapter = ".secretChanges()";
        }
        TypeMirror event = handler.getParameters().getFirst().asType();
        DeclaredType capability = target;
        long count = ElementFilter.methodsIn(env.getElementUtils().getAllMembers((TypeElement) target.asElement()))
                .stream().filter(m -> m.getSimpleName().contentEquals(channel))
                .filter(m -> matches(m, capability, event, layout)).count();
        if (!channel.startsWith("observe") || count != 1) {
            error(registration, "Expected one observation channel " + channel + " for event " + event);
            return "";
        }
        String id = layout ? literal(declaration.control()) + ", " : "";
        String local = "source" + index;
        String call = local + adapter + "." + channel + "(" + id + "owner::" + handler.getSimpleName() + ")";
        if (types.isAssignable(source.type(), type(UI + "View"))) {
            call = "root.own(" + local + ", () -> " + call + ")";
        }
        return "            " + source.type() + " " + local + " = " + source.reference() + ";\n"
                + "            bindings.add(" + call + ");\n";
    }

    String generate() {
        List<Registration> registrations = new ArrayList<>();
        for (ExecutableElement method : methods) {
            for (Listen declaration : method.getAnnotationsByType(Listen.class)) {
                registrations.add(new Registration(method, declaration));
            }
        }
        if (registrations.isEmpty()) {
            return "";
        }
        if (!owner.getTypeParameters().isEmpty() || owner.getModifiers().contains(Modifier.PRIVATE)) {
            error(registrations.getFirst(), "Expected an accessible non-generic listener controller");
            return "";
        }
        registrations.sort(Comparator.comparingInt(r -> r.declaration().order()));
        StringBuilder body = new StringBuilder();
        int previous = -1;
        for (Registration registration : registrations) {
            Listen declaration = registration.declaration();
            String link = registration.method().getSimpleName() + ":" + declaration.source() + ":"
                    + declaration.control() + ":" + declaration.channel();
            if (declaration.order() <= previous || !links.add(link)) {
                error(registration, "Expected distinct registrations with unique nonnegative listener order");
                continue;
            }
            previous = declaration.order();
            body.append(register(registration, declaration.order()));
        }
        if (failed) {
            return "";
        }
        boolean app = owner.getAnnotation(SavritaApplication.class) != null;
        return """
                /**
                 * Registers the declared observations after the sources are attached.
                 *
                 * @param owner application callbacks and sources
                 * @param %s live owner on the calling thread
                 * @return handle for early removal of the registrations
                 */
                static Observation.Subscription bind(%s owner, %s) {
                    java.util.Objects.requireNonNull(owner);
                    %s
                    Subscriptions bindings = new Subscriptions();
                    try {
                %s        return bindings;
                    } catch (RuntimeException | Error failure) {
                        try {
                            bindings.close();
                        } catch (RuntimeException | Error cleanup) {
                            if (failure != cleanup) {
                                failure.addSuppressed(cleanup);
                            }
                        }
                        throw failure;
                    }
                }
                """.formatted(app ? "app" : "root", owner.getQualifiedName(), app ? "Application app" : "Root root",
                app ? "Root root = app.root();" : "root.activeScope();", body.toString().indent(-4)).indent(4);
    }
}
