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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.RecordComponentElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;
import org.egothor.savrita.annotation.*;
import static org.egothor.savrita.processor.FormProcessor.literal;

/**
 * Emits direct control construction and a canonical record constructor call.
 * The generated companion passes the validated draft values to the record constructor in declaration order.
 */
final class RecordGenerator {
    private final ProcessingEnvironment env;
    private final TypeElement model;
    private final Map<String, String> refresh = new HashMap<>();
    private final Map<String, String> pageKeys = new java.util.LinkedHashMap<>();
    private final Map<String, String> groupKeys = new java.util.LinkedHashMap<>();
    private final List<String> init = new ArrayList<>();
    private final Map<String, String> parts = new java.util.LinkedHashMap<>();
    private final List<String> reads = new ArrayList<>();
    private final Map<String, RecordComponentElement> fields = new java.util.LinkedHashMap<>();
    private final Map<String, String> values = new HashMap<>();
    private final Map<String, Set<String>> dependencies = new HashMap<>();
    private boolean valid = true;

    RecordGenerator(ProcessingEnvironment env, TypeElement model) {
        this.env = env;
        this.model = model;
    }

    private void error(Element element, String message) {
        valid = false;
        env.getMessager().printMessage(Diagnostic.Kind.ERROR, message, element);
    }

    void generate() {
        Form form = model.getAnnotation(Form.class);
        if (model.getKind() != ElementKind.RECORD || !model.getTypeParameters().isEmpty()
                || model.getModifiers().contains(Modifier.PRIVATE) || model.getRecordComponents().isEmpty()
                || model.getRecordComponents().size() > 128 || form.title().isBlank() || form.title().length() > 128
                || form.width() < 12 || form.width() > 256 || form.height() < 5 || form.height() > 256) {
            error(model, "Expected an accessible record with 1–128 fields and valid form dimensions");
            return;
        }
        for (javax.lang.model.element.VariableElement field : ElementFilter.fieldsIn(model.getEnclosedElements())) {
            if (field.getAnnotation(Secret.class) != null) {
                error(field, "Secret is a temporary BindForm part and cannot be a record component");
                return;
            }
        }
        for (RecordComponentElement field : model.getRecordComponents()) {
            fields.put(field.getSimpleName().toString(), field);
        }
        for (RecordComponentElement field : model.getRecordComponents()) {
            field(field);
        }
        for (RecordComponentElement field : model.getRecordComponents()) {
            conditions(field);
            dynamicChoice(field);
        }
        checkCycles();
        List<String> dynamic = new ArrayList<>();
        List<String> ordered = new ArrayList<>();
        Set<String> ready = new HashSet<>();
        for (String id : fields.keySet()) {
            initialize(id, ready, dynamic, ordered);
        }
        String validation = "candidate -> java.util.List.of()";
        boolean checked = false;
        for (ExecutableElement method : ElementFilter.methodsIn(model.getEnclosedElements())) {
            if (method.getAnnotation(Validate.class) != null) {
                if (checked || method.getModifiers().contains(Modifier.PRIVATE)
                        || method.getModifiers().contains(Modifier.STATIC) || !method.getParameters().isEmpty()
                        || !method.getThrownTypes().isEmpty()
                        || !method.getReturnType().toString().equals("java.util.List<org.egothor.savrita.ui.FieldError>")) {
                    error(method, "Expected one accessible List<FieldError> validation method without arguments");
                }
                checked = true;
                validation = "candidate -> candidate." + method.getSimpleName() + "()";
            }
        }
        if (!valid) {
            return;
        }
        String pkg = env.getElementUtils().getPackageOf(model).getQualifiedName().toString();
        String name = model.getSimpleName() + "Form";
        String type = model.getQualifiedName().toString();
        String prefix = pkg.isEmpty() ? "" : pkg + ".";
        try (Writer out = env.getFiler().createSourceFile(prefix + name, model).openWriter()) {
            FormProcessor.writePreamble(env, out, pkg);
            out.write("import org.egothor.savrita.ui.*;\n\n");
            out.write("""
                    /**
                     * Builds a fresh draft from a record on the root owner thread.
                     * Each opening owns its controls and validation state. Only a
                     * confirmed candidate reaches the application callback.
                     */
                    """);
            out.write("final class " + name + " {\n");
            out.write("""
                    /**
                     * Creates an empty companion for package-local callers.
                     * Only an open operation allocates controls or a window.
                     */
                    """.indent(4));
            out.write("    " + name + "() {}\n\n");
            out.write("""
                    /**
                     * Opens a draft with default presentation and no external options.
                     * Use the overload accepting choice lists when a field needs them.
                     *
                     * @param root owner of the draft window
                     * @param current initial record to edit
                     * @param apply owner-thread callback for a confirmed candidate
                     * @return the new draft, which can be cancelled without applying changes
                     */
                    """.indent(4));
            out.write("    static Draft<" + type + "> open(Root root, " + type
                    + " current, java.util.function.Consumer<" + type + "> apply) {\n");
            out.write("        return open(root, current, apply, java.util.Map.of());\n    }\n\n");
            out.write("""
                    /**
                     * Opens a draft with application-supplied choices and default presentation.
                     * The callback receives a candidate only after validation and confirmation.
                     *
                     * @param root owner of the draft window
                     * @param current initial record to edit
                     * @param apply owner-thread callback for a confirmed candidate
                     * @param options choice lists indexed by field identifier
                     * @return the new draft with independent editing controls
                     */
                    """.indent(4));
            out.write("    static Draft<" + type + "> open(Root root, " + type
                    + " current, java.util.function.Consumer<" + type
                    + "> apply, java.util.Map<String, java.util.List<String>> options) {\n");
            out.write("        return open(root, current, apply, options, UiOptions.DEFAULT);\n    }\n\n");
            out.write("""
                    /**
                     * Builds fresh controls from the current record. The draft validates
                     * the candidate and asks for confirmation before calling apply.
                     *
                     * @param root owner of the new window
                     * @param current initial record
                     * @param apply owner-thread action for the confirmed record
                     * @param options application choice lists
                     * @param ui presentation settings
                     * @return the active draft
                     */
                    """.indent(4));
            out.write("    static Draft<" + type + "> open(Root root, " + type
                    + " current, java.util.function.Consumer<" + type
                    + "> apply, java.util.Map<String, java.util.List<String>> options, UiOptions ui) {\n");
            out.write("        InputForm rules = new InputForm();\n");
            for (String line : init) {
                out.write("        " + line + "\n");
            }
            for (String line : dynamic) {
                out.write("        " + line + "\n");
            }
            String title = DeclarationsGenerator.caption(model, form.title(), Label::value);
            out.write("        return new Draft<>(root, " + title + ", " + form.width() + ", "
                    + form.height() + ", java.util.List.of(\n                " + String.join(",\n                ", parts.values())
                    + "), rules,\n                () -> new " + type + "(" + String.join(", ", reads)
                    + "),\n                " + validation + ", apply, ui, " + captions(pageKeys) + ", " + captions(groupKeys)
                    + ", java.util.List.of(" + String.join(", ", ordered) + "));\n    }\n}\n");
        } catch (IOException failure) {
            error(model, "Cannot generate form: " + failure.getMessage());
        }
    }

    private void initialize(String id, Set<String> ready, List<String> dynamic, List<String> ordered) {
        if (ready.add(id)) {
            for (String dependency : dependencies.getOrDefault(id, Set.of())) {
                initialize(dependency, ready, dynamic, ordered);
            }
            if (refresh.containsKey(id)) {
                dynamic.add(refresh.get(id));
                ordered.add("control_" + id);
            }
        }
    }

    private void checkCycles() {
        Set<String> complete = new HashSet<>();
        for (String id : dependencies.keySet()) {
            if (cycle(id, new HashSet<>(), complete)) {
                error(fields.get(id), "Cyclic form dependency: " + id);
                return;
            }
        }
    }

    private boolean cycle(String id, Set<String> path, Set<String> complete) {
        if (complete.contains(id)) {
            return false;
        }
        if (!path.add(id)) {
            return true;
        }
        for (String dependency : dependencies.getOrDefault(id, Set.of())) {
            if (cycle(dependency, path, complete)) {
                return true;
            }
        }
        path.remove(id);
        complete.add(id);
        return false;
    }

    private boolean matches(ExecutableElement method, String name, List<TypeMirror> parameters) {
        if (!method.getSimpleName().contentEquals(name) || !method.getModifiers().contains(Modifier.STATIC)
                || method.getModifiers().contains(Modifier.PRIVATE) || !method.getThrownTypes().isEmpty()
                || method.getParameters().size() != parameters.size() || !method.getTypeParameters().isEmpty()) {
            return false;
        }
        for (int i = 0; i < parameters.size(); i++) {
            if (!env.getTypeUtils().isSameType(parameters.get(i), method.getParameters().get(i).asType())) {
                return false;
            }
        }
        return true;
    }

    private String condition(RecordComponentElement field, String name, String[] inputs) {
        String id = field.getSimpleName().toString();
        Set<String> edges = dependencies.computeIfAbsent(id, ignored -> new HashSet<>());
        if (inputs.length == 0) {
            RecordComponentElement source = fields.get(name);
            if (source == null || source == field || source.asType().getKind() != TypeKind.BOOLEAN) {
                error(field, "Expected a different boolean component: " + name);
                return "null";
            }
            edges.add(name);
            return "() -> " + values.get(name);
        }
        List<TypeMirror> parameters = new ArrayList<>();
        List<String> arguments = new ArrayList<>();
        Set<String> unique = new HashSet<>();
        for (String input : inputs) {
            RecordComponentElement source = fields.get(input);
            if (source == null || source == field || !unique.add(input)) {
                error(field, "Invalid predicate input: " + input);
                return "null";
            }
            edges.add(input);
            parameters.add(source.asType());
            arguments.add(values.get(input));
        }
        if (ElementFilter.methodsIn(model.getEnclosedElements()).stream().noneMatch(method ->
                matches(method, name, parameters) && method.getReturnType().getKind() == TypeKind.BOOLEAN)) {
            error(field, "Expected a static boolean predicate with matching inputs: " + name);
            return "null";
        }
        return "() -> " + model.getQualifiedName() + "." + name + "(" + String.join(", ", arguments) + ")";
    }

    private void conditions(RecordComponentElement field) {
        String name = field.getSimpleName().toString();
        if (!values.containsKey(name)) {
            return;
        }
        EnabledBy enabled = field.getAnnotation(EnabledBy.class);
        VisibleBy visible = field.getAnnotation(VisibleBy.class);
        String active = field.getAnnotation(ReadOnly.class) != null ? "() -> false"
                : enabled == null ? "null" : condition(field, enabled.value(), enabled.inputs());
        String shown = visible == null ? "null" : condition(field, visible.value(), visible.inputs());
        parts.put(name, parts.get(name) + active + ", " + shown + ")");
    }

    private void field(RecordComponentElement field) {
        String name = field.getSimpleName().toString();
        String control = "control_" + name;
        String original = "current." + name + "()";
        String id = literal(name);
        TypeMirror type = field.asType();
        Input input = field.getAnnotation(Input.class);
        Memo memo = field.getAnnotation(Memo.class);
        Check check = field.getAnnotation(Check.class);
        Range range = field.getAnnotation(Range.class);
        Choice choice = field.getAnnotation(Choice.class);
        Page page = field.getAnnotation(Page.class);
        Group group = field.getAnnotation(Group.class);
        EnabledBy enabled = field.getAnnotation(EnabledBy.class);
        boolean readOnly = field.getAnnotation(ReadOnly.class) != null;
        int count = (input == null ? 0 : 1) + (memo == null ? 0 : 1) + (check == null ? 0 : 1)
                + (range == null ? 0 : 1) + (choice == null ? 0 : 1);
        if (count > 1 || readOnly && enabled != null || !name.matches("[a-zA-Z][a-zA-Z0-9_]*")) {
            error(field, "Conflicting form declarations");
            return;
        }
        String caption = input != null ? input.label() : memo != null ? memo.label() : check != null ? check.label()
                : range != null ? range.label() : choice != null ? choice.label() : "";
        String label = DeclarationsGenerator.caption(field, caption.isEmpty() ? name : caption, Label::value);
        if (caption.length() > 128 || !caption.isEmpty() && caption.isBlank()
                || page != null && (page.value().isBlank() || page.value().length() > 128)
                || group != null && (group.value().isBlank() || group.value().length() > 128)) {
            error(field, "Invalid form caption");
            return;
        }
        String read;
        int rows = 1;
        if (type.toString().equals("java.lang.String") && check == null && range == null && choice == null) {
            rows = memo == null ? 2 : memo.rows();
            if (rows < 1 || rows > 128) {
                error(field, "Invalid memo height");
                return;
            }
            init.add("Controls.Field " + control + " = Controls." + (memo == null ? "input" : "multiline") + "(" + label + ");");
            init.add(control + ".value(" + original + ");");
            read = control + ".value()" + (input != null && input.trim() ? ".strip()" : "");
            if (input != null) {
                textRule(field, input, id, control);
            }
        } else if (type.getKind() == TypeKind.BOOLEAN && (check != null || count == 0)) {
            String factory = check != null && check.kind() == CheckKind.TOGGLE ? "new Toggle" : "Controls.checkbox";
            init.add("Controls.Check " + control + " = " + factory + "(" + label + ", " + original + ");");
            read = control + ".checked()";
        } else if (type.getKind() == TypeKind.INT && range != null && range.min() <= range.max()) {
            if (range.step() <= 0 || range.kind() == RangeKind.SLIDER && range.step() != 1) {
                error(field, "Expected a positive spinner step or the default slider step");
                return;
            }
            String factory = range.kind() == RangeKind.SLIDER ? "slider" : "spinner";
            String step = range.step() == 1 ? "" : ", " + range.step();
            init.add("Controls.NumberField " + control + " = Controls." + factory + "(" + label + ", "
                    + range.min() + ", " + range.max() + ", " + original + step + ");");
            read = control + ".value()";
        } else if (choice != null || count == 0 && isEnum(type)) {
            read = choice(field, choice, control, label, original);
            rows = choice != null && choice.kind() == ChoiceKind.LIST ? 4 : 1;
        } else {
            error(field, "Incompatible form type or missing range: " + type);
            return;
        }
        reads.add(readOnly ? original : read);
        values.put(name, readOnly ? original : read);
        Label translation = field.getAnnotation(Label.class);
        if (translation != null) {
            if (translation.mnemonic()) {
                init.add("Controls.mnemonic(" + control + ");");
            }
            registerKey(field, pageKeys, page == null ? "" : page.value(), translation.page());
            registerKey(field, groupKeys, group == null ? "" : group.value(), translation.group());
        }
        parts.put(name, "new Draft.Part(Node.leaf(" + id + ", " + control + ").size(" + rows + ", " + rows + ", 0), "
                + literal(page == null ? "" : page.value()) + ", " + literal(group == null ? "" : group.value())
                + ", ");
    }

    private void registerKey(RecordComponentElement field, Map<String, String> keys, String id, String key) {
        if (!key.isEmpty() && (id.isEmpty() || !keys.computeIfAbsent(id, ignored -> key).equals(key))) {
            error(field, "Missing or conflicting group or page label: " + id);
        }
    }

    private String captions(Map<String, String> keys) {
        return "java.util.Map.ofEntries(" + keys.entrySet().stream()
                .map(entry -> "java.util.Map.entry(" + literal(entry.getKey()) + ", ui.text("
                        + literal(entry.getValue()) + ", " + literal(entry.getKey()) + "))")
                .collect(java.util.stream.Collectors.joining(", ")) + ")";
    }

    private void textRule(RecordComponentElement field, Input input, String id, String control) {
        if (input.max() < 1 || input.max() > 128 || input.template().length() > 112
                || input.template().chars().anyMatch(ch -> ch < 32 || ch > 126)) {
            error(field, "Invalid input limit or template");
            return;
        }
        List<String> rules = new ArrayList<>();
        if (input.required()) {
            rules.add("InputForm.required(" + input.max() + ")");
        } else if (input.max() < 128) {
            rules.add("value -> value.length() > " + input.max() + " ? ui.messages().text(\"editor.long\") : null");
        }
        if (!input.template().isEmpty()) {
            String rule = "InputForm.template(" + literal(input.template()) + ")";
            rules.add(input.required() ? rule : "InputForm.optional(" + rule + ")");
        }
        if (!rules.isEmpty()) {
            init.add("rules.field(" + id + ", " + control + ", " + String.join(", ", rules) + ");");
        }
    }

    private boolean isEnum(TypeMirror type) {
        return type instanceof DeclaredType declared && declared.asElement().getKind() == ElementKind.ENUM;
    }

    private void dynamicChoice(RecordComponentElement field) {
        Choice choice = field.getAnnotation(Choice.class);
        if (choice == null || choice.inputs().length == 0) {
            return;
        }
        String id = field.getSimpleName().toString();
        Set<String> edges = dependencies.computeIfAbsent(id, ignored -> new HashSet<>());
        List<TypeMirror> types = new ArrayList<>();
        List<String> args = new ArrayList<>();
        Set<String> unique = new HashSet<>();
        for (String input : choice.inputs()) {
            RecordComponentElement source = fields.get(input);
            if (source == null || source == field || !unique.add(input) || !values.containsKey(input)) {
                error(field, "Invalid choice input: " + input);
                return;
            }
            types.add(source.asType());
            args.add(values.get(input));
            edges.add(input);
        }
        if (!field.asType().toString().equals("java.lang.String") || choice.source().isEmpty()
                || ElementFilter.methodsIn(model.getEnclosedElements()).stream().noneMatch(method ->
                        matches(method, choice.source(), types)
                        && method.getReturnType().toString().equals("java.util.List<java.lang.String>"))) {
            error(field, "Expected a static List<String> options method matching the choice inputs");
            return;
        }
        String arguments = String.join(", ", args);
        String control = "control_" + id;
        String source = model.getQualifiedName() + "." + choice.source() + "(" + arguments + ")";
        refresh.put(id, "ChoiceField " + control + " = new ChoiceField("
                + DeclarationsGenerator.caption(field, choice.label().isEmpty() ? id : choice.label(), Label::value)
                + ", " + source + ", ChoiceField.Kind." + choice.kind() + ", 1);\n        "
                + control + ".loadText(current." + id + "());\n        "
                + control + ".refreshOn(() -> java.util.List.of(" + arguments + "), () -> " + source + ");");
    }

    private String choice(RecordComponentElement field, Choice choice, String control, String label, String original) {
        TypeMirror type = field.asType();
        ChoiceKind kind = choice == null ? ChoiceKind.COMBO : choice.kind();
        int maximum = choice == null ? 1 : choice.maximum();
        boolean multiple = type instanceof DeclaredType declared && declared.asElement().toString().equals("java.util.Set")
                && declared.getTypeArguments().size() == 1 && isEnum(declared.getTypeArguments().getFirst());
        boolean text = type.toString().equals("java.lang.String");
        if (!multiple && !text && !isEnum(type) || multiple && kind != ChoiceKind.LIST
                || !text && kind == ChoiceKind.EDITABLE || text && kind == ChoiceKind.LIST
                || maximum < 1 || maximum > 256 || !multiple && maximum != 1) {
            error(field, "Incompatible choice type, mode or maximum");
            return "";
        }
        String enumType = multiple ? ((DeclaredType) type).getTypeArguments().getFirst().toString() : type.toString();
        String options = text ? "options.get(" + literal(field.getSimpleName().toString()) + ")"
                : "java.util.Arrays.stream(" + enumType + ".values()).map(Enum::name).toList()";
        if (choice != null && choice.inputs().length > 0) {
            return control + ".value()";
        } else if (choice != null && !choice.source().isEmpty()) {
            String methodName = choice.source();
            if (!text || ElementFilter.methodsIn(model.getEnclosedElements()).stream().noneMatch(method ->
                    matches(method, methodName, List.of())
                            && method.getReturnType().toString().equals("java.util.List<java.lang.String>"))) {
                error(field, "Expected a static List<String> options method for a string choice: " + methodName);
                return "";
            }
            options = model.getQualifiedName() + "." + methodName + "()";
        }
        init.add("ChoiceField " + control + " = new ChoiceField(" + label + ", " + options
                + ", ChoiceField.Kind." + kind + ", " + maximum + ");");
        if (multiple) {
            init.add(control + ".selected(" + original + ".stream().map(Enum::ordinal).collect(java.util.stream.Collectors.toSet()));");
            return "Draft.selected(" + enumType + ".values(), " + control + ".selected())";
        }
        if (text) {
            init.add(control + ".loadText(" + original + ");");
            return control + ".value()";
        }
        init.add(control + ".select(" + original + ".ordinal());");
        return enumType + ".values()[" + control + ".committedIndex()]";
    }
}
