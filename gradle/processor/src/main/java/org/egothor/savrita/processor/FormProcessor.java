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
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.annotation.processing.SupportedOptions;
import javax.annotation.processing.SupportedSourceVersion;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.NestingKind;
import javax.lang.model.element.RecordComponentElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.MirroredTypeException;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;
import org.egothor.savrita.annotation.BindField;
import org.egothor.savrita.annotation.BindForm;
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.annotation.Secret;
import org.egothor.savrita.annotation.Validate;

/**
 * Generates form bindings, command dispatch and live registrations from Savrita annotations.
 *
 * Configure this processor for Java 25 compilation with
 * {@code -processor org.egothor.savrita.processor.FormProcessor}. A {@link BindForm} declaration
 * requires a public, top-level, non-generic {@link Region} and a non-generic record model.
 * The processor reports invalid declarations against their source elements and emits
 * companions in the declaring package. It inspects compiler type mirrors without
 * loading application classes.
 */
@SupportedAnnotationTypes("org.egothor.savrita.annotation.*")
@SupportedOptions("savrita.licenseHeader")
@SupportedSourceVersion(SourceVersion.RELEASE_25)
public final class FormProcessor extends AbstractProcessor {
    private static final String CONTROLS = "org.egothor.savrita.ui.Controls.";

    /**
     * Creates an uninitialized processor for the Java compiler to initialize before the first round.
     * The compiler calls init before invoking the first processing round.
     */
    public FormProcessor() {}

    /**
     * Writes the optional Savrita notice and the package declaration for a generated companion.
     * Only the project's own compilation opts in to the notice. Applications using the processor
     * retain control of the licensing of their source files.
     *
     * @param environment current compiler environment with processor options
     * @param out destination for the generated source
     * @param packageName declaring package, empty for an unnamed package
     * @throws IOException if the compiler cannot write the source
     */
    static void writePreamble(javax.annotation.processing.ProcessingEnvironment environment,
                              Writer out, String packageName) throws IOException {
        if (environment.getOptions().containsKey("savrita.licenseHeader")) {
            out.write("""
                    /*
                     * Copyright (c) 2026, Leo Galambos
                     * SPDX-License-Identifier: BSD-3-Clause
                     * See LICENSE in the Savrita distribution for the full terms.
                     */

                    """);
        }
        if (!packageName.isEmpty()) {
            out.write("package " + packageName + ";\n\n");
        }
    }

    /**
     * Processes the current round and reports invalid bindings as compiler errors.
     *
     * The processor scans root types for commands and live declarations, then checks each
     * {@link BindForm} declaration before generating its binding companion.
     *
     * @param annotations supported annotation types present in this round
     * @param round compiler view of the current declarations, including generated sources
     * @return true to claim the supported annotations, including rounds with diagnostics
     */
    @Override public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
        new DeclarationsGenerator(processingEnv).process(round);
        Set<Element> temporary = new HashSet<>();
        for (Element element : round.getElementsAnnotatedWith(BindForm.class)) {
            TypeElement form = (TypeElement) element;
            if (!form.getModifiers().contains(Modifier.PUBLIC) || form.getAnnotation(Region.class) == null
                    || form.getNestingKind() != NestingKind.TOP_LEVEL
                    || !form.getTypeParameters().isEmpty()) {
                error(form, "BindForm requires a public top-level, non-generic Region");
                continue;
            }
            TypeElement model = model(form);
            if (model == null || model.getKind() != ElementKind.RECORD || !model.getTypeParameters().isEmpty()) {
                error(form, "Expected a non-generic record model");
                continue;
            }
            new BindingPlan(form, model, temporary).generate();
        }
        for (Element secret : round.getElementsAnnotatedWith(Secret.class)) {
            if (!temporary.contains(secret)) {
                error(secret, "Secret requires a temporary TextField part in a BindForm");
            }
        }
        return true;
    }

    private TypeElement model(TypeElement form) {
        try {
            form.getAnnotation(BindForm.class).model();
            throw new IllegalStateException("Expected a compiler type mirror");
        } catch (MirroredTypeException mirror) {
            return (TypeElement) processingEnv.getTypeUtils().asElement(mirror.getTypeMirror());
        }
    }

    private void error(Element element, String message) {
        processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, message, element);
    }

    private boolean accepts(TypeMirror type, String name) {
        Types types = processingEnv.getTypeUtils();
        return types.isAssignable(type, processingEnv.getElementUtils().getTypeElement(name).asType());
    }

    private record Access(String getter, String setter) {}

    private Access access(TypeMirror field, TypeMirror component) {
        if (component.getKind() == TypeKind.BOOLEAN && accepts(field, CONTROLS + "Check")) {
            return new Access("checked", "checked");
        }
        if (component.getKind() == TypeKind.INT) {
            if (accepts(field, CONTROLS + "NumberField")) {
                return new Access("value", "value");
            }
            if (accepts(field, CONTROLS + "Choice")) {
                return new Access("committedIndex", "select");
            }
        }
        if (accepts(component, "java.lang.String")) {
            if (accepts(field, CONTROLS + "Field")) {
                return new Access("value", "value");
            }
            if (accepts(field, CONTROLS + "Choice")) {
                return new Access("value", "loadText");
            }
        }
        if (accepts(field, CONTROLS + "Choice")) {
            Types types = processingEnv.getTypeUtils();
            TypeMirror set = types.getDeclaredType(processingEnv.getElementUtils().getTypeElement("java.util.Set"),
                    processingEnv.getElementUtils().getTypeElement("java.lang.Integer").asType());
            if (types.isSameType(component, set)) {
                return new Access("selected", "selected");
            }
        }
        return null;
    }

    private final class BindingPlan {
        private final TypeElement form;
        private final TypeElement model;
        private final Map<String, RecordComponentElement> components = new HashMap<>();
        private final Set<String> declared = new HashSet<>();
        private final Map<String, String> reads = new HashMap<>();
        private final List<String> checks = new ArrayList<>();
        private final List<String> writes = new ArrayList<>();
        private final List<String> validation = new ArrayList<>();
        private final Set<String> ids = new HashSet<>();
        private boolean valid = true;

        private final Set<Element> temporary;

        BindingPlan(TypeElement form, TypeElement model, Set<Element> temporary) {
            this.temporary = temporary;
            this.form = form;
            this.model = model;
            for (RecordComponentElement component : model.getRecordComponents()) {
                components.put(component.getSimpleName().toString(), component);
            }
        }

        private void reject(Element element, String message) {
            valid = false;
            error(element, message);
        }

        private void inspect(TypeElement region, String path, Set<TypeElement> ancestors) {
            if (ancestors.size() >= 32 || !ancestors.add(region)) {
                reject(region, "Recursive or excessively deep form");
                return;
            }
            String regionId = region.getAnnotation(Region.class).id();
            if (!region.getModifiers().contains(Modifier.PUBLIC)) {
                reject(region, "Expected a public region");
            }
            if (!ids.add(regionId)) {
                reject(region, "Duplicate region ID: " + regionId);
            }
            Set<Integer> positions = new HashSet<>();
            List<VariableElement> fields = new ArrayList<>(ElementFilter.fieldsIn(region.getEnclosedElements()));
            fields.sort(Comparator.comparingInt(field -> {
                Part part = field.getAnnotation(Part.class);
                return part == null ? Integer.MAX_VALUE : part.order();
            }));
            for (VariableElement field : fields) {
                Part part = field.getAnnotation(Part.class);
                BindField binding = field.getAnnotation(BindField.class);
                Validate rule = field.getAnnotation(Validate.class);
                if (field.getAnnotation(Secret.class) != null
                        && (binding != null || part == null || !accepts(field.asType(), "org.egothor.savrita.ui.TextField"))) {
                    reject(field, "Secret requires a temporary TextField part");
                }
                if (part == null) {
                    if (binding != null || rule != null) {
                        reject(field, "Binding requires @Part");
                    }
                    continue;
                }
                if (!field.getModifiers().contains(Modifier.PUBLIC) || field.getModifiers().contains(Modifier.STATIC)) {
                    reject(field, "Expected a public instance part");
                    continue;
                }
                if (part.order() < 0 || !positions.add(part.order())) {
                    reject(field, "Expected a unique nonnegative part order: " + part.order());
                }
                String name = field.getSimpleName().toString();
                String target = path + "." + name;
                if (field.getAnnotation(Secret.class) != null) {
                    temporary.add(field);
                    checks.add("if (!" + target + ".masked()) {");
                    checks.add("    throw new IllegalArgumentException(\"Secret requires a masked field\");");
                    checks.add("}");
                }
                Element type = processingEnv.getTypeUtils().asElement(field.asType());
                boolean leaf = accepts(field.asType(), "org.egothor.savrita.ui.View");
                if (type instanceof TypeElement nested && nested.getAnnotation(Region.class) != null) {
                    if (leaf || !part.id().isEmpty() || part.tab() != -1) {
                        reject(field, "Nested region must supply its own ID and cannot be a view");
                    }
                    if (binding != null || rule != null) {
                        reject(field, "Bind individual controls inside a region");
                    }
                    inspect(nested, target, ancestors);
                    continue;
                }
                if (!leaf) {
                    if (!accepts(field.asType(), "org.egothor.savrita.ui.Node")) {
                        reject(field, "Expected View, Node or @Region part");
                    } else if (binding != null || rule != null || !part.id().isEmpty()
                            || part.tab() != -1 || !part.style().isEmpty()) {
                        reject(field, "A Node part supplies its own ID and style and cannot be bound");
                    }
                    continue;
                }
                String id = part.id().isEmpty() ? name : part.id();
                if (!ids.add(id)) {
                    reject(field, "Duplicate leaf ID: " + id);
                }
                if (binding != null) {
                    bind(field, target, binding.value().isEmpty() ? name : binding.value(), binding.trim());
                }
                if (rule != null) {
                    validate(field, target, id, rule);
                }
            }
            ancestors.remove(region);
        }

        private void bind(VariableElement field, String target, String name, boolean trim) {
            RecordComponentElement component = components.get(name);
            if (component == null) {
                reject(field, "Unknown model component: " + name);
                return;
            }
            if (!declared.add(name)) {
                reject(field, "Duplicate binding: " + name);
                return;
            }
            Access methods = access(field.asType(), component.asType());
            if (methods == null || trim && !accepts(component.asType(), "java.lang.String")) {
                reject(field, "Incompatible binding for " + name + ": " + component.asType());
                return;
            }
            String read = target + "." + methods.getter() + "()" + (trim ? ".strip()" : "");
            reads.put(name, read);
            if (accepts(field.asType(), CONTROLS + "Choice")) {
                if (methods.getter().equals("committedIndex")) {
                    checks.add(target + ".committedIndex();");
                } else {
                    String condition = methods.getter().equals("selected") ? "!" : "";
                    checks.add("if (" + condition + target + ".listMode()) {");
                    checks.add("    throw new IllegalArgumentException(\"Invalid choice mode for " + name + "\");");
                    checks.add("}");
                }
            }
            writes.add(target + "." + methods.setter() + "(model." + name + "());");
        }

        private void validate(VariableElement field, String target, String id, Validate rule) {
            String pattern = rule.template();
            int required = rule.required();
            if (!accepts(field.asType(), CONTROLS + "Field") || required < 0 || required > 128
                    || required == 0 && pattern.isEmpty() || rule.optional() && required != 0
                    || pattern.length() > 112 || pattern.chars().anyMatch(ch -> ch < 32 || ch > 126)) {
                reject(field, "Invalid text validation rule");
                return;
            }
            List<String> rules = new ArrayList<>();
            if (required != 0) {
                rules.add("InputForm.required(" + required + ")");
            }
            if (!pattern.isEmpty()) {
                String template = "InputForm.template(" + literal(pattern) + ")";
                rules.add(rule.optional() ? "InputForm.optional(" + template + ")" : template);
            }
            validation.add("rules.field(" + literal(id) + ", " + target + ", " + String.join(", ", rules) + ");");
        }

        private void generate() {
            inspect(form, "form", new HashSet<>());
            List<String> args = new ArrayList<>();
            for (RecordComponentElement component : model.getRecordComponents()) {
                String name = component.getSimpleName().toString();
                if (!declared.contains(name)) {
                    reject(form, "Missing binding: " + name);
                }
                args.add(reads.get(name));
            }
            if (!valid) {
                return;
            }
            String pkg = processingEnv.getElementUtils().getPackageOf(form).getQualifiedName().toString();
            String companion = form.getSimpleName() + "Bindings";
            String prefix = pkg.isEmpty() ? "" : pkg + ".";
            String type = form.getQualifiedName().toString();
            String record = model.getQualifiedName().toString();
            try (Writer out = processingEnv.getFiler().createSourceFile(prefix + companion, form, model).openWriter()) {
                writePreamble(processingEnv, out, pkg);
                out.write("import org.egothor.savrita.ui.InputForm;\n\n");
                out.write("""
                        /**
                         * Transfers values between a declared region and its record on the UI owner thread.
                         * Loading checks the controls before assignment. Reading a record does not
                         * perform validation or include temporary confidential fields.
                         */
                        """);
                out.write("final class " + companion + " {\n");
                out.write("    private " + companion + "() {}\n\n");
                out.write("""
                        /**
                         * Checks the configured controls before assigning record values.
                         * Temporary confidential fields remain independent of the model.
                         *
                         * @param form region owned by the caller
                         * @param model source record
                         */
                        """.indent(4));
                out.write("    static void load(" + type + " form, " + record + " model) {\n");
                statements(out, checks);
                statements(out, writes);
                out.write("    }\n\n");
                out.write("""
                        /**
                         * Reads the current bound controls in record order. This operation
                         * does not validate or include any temporary confidential value.
                         *
                         * @param form region to read on the owner thread
                         * @return a fresh record
                         */
                        """.indent(4));
                out.write("    static " + record + " read(" + type + " form) {\n");
                out.write("        return new " + record + "(" + String.join(",\n                ", args) + ");\n");
                out.write("    }\n\n");
                out.write("""
                        /**
                         * Registers declared rules, including safe checks for temporary fields.
                         * The caller owns the form until it is transferred to a draft or closed.
                         *
                         * @param form region containing the registered fields
                         * @return validation and baseline owner
                         */
                        """.indent(4));
                out.write("    static InputForm validation(" + type + " form) {\n");
                out.write("        InputForm rules = new InputForm();\n");
                statements(out, validation);
                out.write("        return rules;\n    }\n}\n");
            } catch (IOException failure) {
                reject(form, "Cannot generate " + companion + ": " + failure.getMessage());
            }
        }
    }

    private static void statements(Writer out, List<String> lines) throws IOException {
        for (String line : lines) {
            out.write("        " + line + "\n");
        }
    }

    static String literal(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }
}
