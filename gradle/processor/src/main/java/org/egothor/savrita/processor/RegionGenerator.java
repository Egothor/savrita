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
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeMirror;
import javax.tools.Diagnostic;
import org.egothor.savrita.annotation.BindForm;
import org.egothor.savrita.annotation.Label;
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.ui.Compose;
import org.egothor.savrita.ui.Compose.Layout;
import org.egothor.savrita.ui.Node;
import static org.egothor.savrita.processor.FormProcessor.literal;

/**
 * Checks the declared tree before emitting typed member reads and direct layout calls.
 * Nested companions share one set of deferred changes so invalid siblings cannot
 * mutate a supplied node before the complete tree has been validated.
 */
final class RegionGenerator {
    private final ProcessingEnvironment env;
    private final TypeElement owner;
    private final Set<String> ids = new HashSet<>();
    private boolean valid = true;

    RegionGenerator(ProcessingEnvironment env, TypeElement owner) {
        this.env = env;
        this.owner = owner;
    }

    private void error(Element element, String message) {
        valid = false;
        env.getMessager().printMessage(Diagnostic.Kind.ERROR, message, element);
    }

    static List<Element> parts(TypeElement type) {
        List<Element> members = new ArrayList<>();
        for (Element member : type.getEnclosedElements()) {
            if (member.getAnnotation(Part.class) != null) {
                members.add(member);
            }
        }
        members.sort(Comparator.comparingInt(member -> member.getAnnotation(Part.class).order()));
        return members;
    }

    static TypeMirror partType(Element member) {
        return member instanceof ExecutableElement method ? method.getReturnType() : member.asType();
    }

    private boolean isView(TypeMirror type) {
        TypeElement view = env.getElementUtils().getTypeElement("org.egothor.savrita.ui.View");
        return env.getTypeUtils().isAssignable(type, view.asType());
    }

    private boolean isNode(TypeMirror type) {
        TypeElement node = env.getElementUtils().getTypeElement("org.egothor.savrita.ui.Node");
        return env.getTypeUtils().isSameType(type, node.asType());
    }

    private void checkOwner() {
        if (owner.getKind() != ElementKind.CLASS || !owner.getModifiers().contains(Modifier.PUBLIC)
                || !owner.getTypeParameters().isEmpty() || isView(owner.asType())) {
            error(owner, "Expected a public non-generic region class separate from View");
        }
        for (Element outer = owner.getEnclosingElement(); outer instanceof TypeElement type;
                outer = type.getEnclosingElement()) {
            if (type.getModifiers().contains(Modifier.PRIVATE) || !type.getTypeParameters().isEmpty()) {
                error(owner, "Region requires an accessible non-generic enclosing type");
            }
        }
        for (TypeMirror parent = owner.getSuperclass();
                env.getTypeUtils().asElement(parent) instanceof TypeElement base; parent = base.getSuperclass()) {
            if (!parts(base).isEmpty()) {
                error(owner, "Inherited and hidden parts are unsupported. Declare the parts on this region");
                break;
            }
        }
    }

    private void checkLayout(Region region) {
        Layout layout = region.layout();
        boolean named = region.areas().length > 0;
        boolean packed = layout == Layout.GRID || layout == Layout.FLOW;
        if (region.horizontal() && layout != Layout.SPLIT && layout != Layout.SCROLL
                || region.overflow() != Node.Overflow.SCROLL && layout != Layout.CANVAS
                || named && layout != Layout.GRID) {
            error(owner, "Invalid region layout options");
        }
        if (layout == Layout.GRID && !named ? region.columns() < 1 || region.columns() > 256
                : region.columns() != 0) {
            error(owner, "Invalid grid column count");
        }
        if (region.horizontalGap() < 0 || region.horizontalGap() > 256
                || region.verticalGap() < 0 || region.verticalGap() > 256
                || !packed && (region.horizontalGap() != 0 || region.verticalGap() != 0)) {
            error(owner, "Invalid layout spacing");
        }
    }

    private void checkStyle(Element element, String style) {
        try {
            new Theme.Node("surface", "", style, Set.of());
        } catch (IllegalArgumentException invalid) {
            error(element, "Invalid part or region style");
        }
    }

    private void checkMember(Element member, Part part, Region region, Set<Integer> orders, Set<Node.Dock> docks) {
        if (member.getModifiers().contains(Modifier.PRIVATE) || member.getModifiers().contains(Modifier.STATIC)) {
            error(member, "Expected an accessible instance part");
        }
        if (member instanceof ExecutableElement method && (!method.getParameters().isEmpty()
                || !method.getTypeParameters().isEmpty() || !method.getThrownTypes().isEmpty()
                || owner.getAnnotation(BindForm.class) != null)) {
            error(member, "Expected a non-generic, no-argument part accessor without declared exceptions outside BindForm");
        }
        if (part.order() < 0 || !orders.add(part.order())) {
            error(member, "Expected a unique nonnegative part order: " + part.order());
        }
        if (region.layout() == Layout.DOCK ? !docks.add(part.dock()) : part.dock() != Node.Dock.CENTER) {
            error(member, "Invalid or duplicate dock position");
        }
        if (part.tab() < -1 || part.cells() < 0 || part.cells() > 65536
                || !isView(partType(member)) && (!part.id().isEmpty() || part.tab() != -1)) {
            error(member, "Invalid part ID, tab rank or allocation");
        }
        if (isNode(partType(member)) && !part.style().isEmpty()) {
            error(member, "Style the supplied node directly");
        }
        checkStyle(member, part.style());
        if (!part.label().isEmpty() && !caption(part.label())) {
            error(member, "Invalid group caption");
        }
        Label label = member.getAnnotation(Label.class);
        if ((!part.tabCaption().isEmpty() || label != null && !label.page().isEmpty())
                && (region.layout() != Layout.TABS || !part.tabCaption().isEmpty()
                && (!caption(part.tabCaption()) || part.tabCaption().contains("\n") || part.tabCaption().contains("\r")))) {
            error(member, "Invalid tab caption");
        }
    }

    private static boolean caption(String text) {
        return !text.isBlank() && text.length() <= 128;
    }

    private boolean addId(Element member, String id) {
        if (!ids.add(id)) {
            error(member, "Duplicate " + (member instanceof TypeElement ? "region" : "leaf") + " ID: " + id);
            return false;
        }
        if (!caption(id) || ids.size() > 256) {
            error(member, "Invalid or excessive region ID: " + id);
            return false;
        }
        try {
            new Theme.Node("surface", id, id, Set.of());
        } catch (IllegalArgumentException invalid) {
            error(member, "Invalid region or part ID: " + id);
            return false;
        }
        return true;
    }

    private static boolean grouped(Element member) {
        Label label = member.getAnnotation(Label.class);
        return !member.getAnnotation(Part.class).label().isEmpty() || label != null && !label.value().isEmpty();
    }

    private static String leafId(Element member) {
        String id = member.getAnnotation(Part.class).id();
        return id.isEmpty() ? member.getSimpleName().toString() : id;
    }

    private String inspectPart(Element member, Set<TypeElement> path, int depth) {
        TypeMirror type = partType(member);
        Element declared = env.getTypeUtils().asElement(type);
        String id;
        if (declared instanceof TypeElement nested && nested.getAnnotation(Region.class) != null) {
            if (!env.getElementUtils().getPackageOf(owner).equals(env.getElementUtils().getPackageOf(nested))) {
                error(member, "Use a supplied Node for a region from another package");
                return "";
            }
            id = nested.getAnnotation(Region.class).id();
            inspect(nested, path, depth);
        } else if (isView(type)) {
            id = leafId(member);
            addId(member, id);
        } else {
            if (!isNode(type)) {
                error(member, "Expected View, Node or @Region part");
            }
            return "";
        }
        if (grouped(member)) {
            id += "-group";
            addId(member, id);
        }
        return id;
    }

    private void inspect(TypeElement type, Set<TypeElement> path, int depth) {
        if (depth > 32 || !path.add(type)) {
            error(type, "Recursive region or more than 32 levels");
            return;
        }
        Region region = type.getAnnotation(Region.class);
        if (!addId(type, region.id())) {
            path.remove(type);
            return;
        }
        List<Element> members = parts(type);
        if (members.isEmpty() || members.size() > 255) {
            error(type, "Expected 1–255 parts");
        }
        Set<Integer> orders = new HashSet<>();
        Set<Node.Dock> docks = EnumSet.noneOf(Node.Dock.class);
        List<String> children = new ArrayList<>();
        for (Element member : members) {
            Part part = member.getAnnotation(Part.class);
            if (type.equals(owner)) {
                checkMember(member, part, region, orders, docks);
            }
            int childDepth = depth + (grouped(member) ? 2 : 1);
            if (childDepth > 32) {
                error(member, "Region exceeds 32 levels");
            }
            children.add(inspectPart(member, path, childDepth));
        }
        if (type.equals(owner) && region.layout() == Layout.DOCK && !docks.contains(Node.Dock.CENTER)) {
            error(owner, "Dock requires a center part");
        }
        if (region.areas().length > 0 && !children.contains("")) {
            try {
                Compose.validateGrid(region.areas(), children);
            } catch (IllegalArgumentException invalid) {
                error(type, "Invalid named grid: " + invalid.getMessage());
            }
        }
        path.remove(type);
    }

    private static String captionExpression(String fallback, String key, String child) {
        if (key.isEmpty()) {
            return literal(fallback);
        }
        String text = fallback.isEmpty() ? child + ".id()" : literal(fallback);
        return "ui.text(" + literal(key) + ", " + text + ")";
    }

    private void emitPart(Writer out, Element member, String child) throws IOException {
        Part part = member.getAnnotation(Part.class);
        Label label = member.getAnnotation(Label.class);
        String value = child + "Value";
        String access = "owner." + member.getSimpleName() + (member instanceof ExecutableElement ? "()" : "");
        TypeMirror type = partType(member);
        String valueType = isView(type) ? "org.egothor.savrita.ui.View" : type.toString();
        out.write("        " + valueType + " " + value + " = " + access + ";\n");
        out.write("        if (" + value + " == null) {\n"
                + "            throw new IllegalArgumentException(" + literal("Null part: " + member.getSimpleName()) + ");\n"
                + "        }\n");
        String expression;
        if (isView(type)) {
            expression = "Node.leaf(" + literal(leafId(member)) + ", " + value + ")";
            if (part.tab() >= 0) {
                expression += ".tabOrder(" + part.tab() + ")";
            }
        } else if (isNode(type)) {
            expression = value;
        } else {
            Element nested = env.getTypeUtils().asElement(type);
            expression = nested.getSimpleName() + "Region.compose(" + value + ", ui, pending)";
        }
        if (!part.style().isEmpty()) {
            expression += ".style(" + literal(isView(type) ? "surface" : "split") + ", " + literal(part.style()) + ")";
        }
        out.write("        Node " + child + " = " + expression + ";\n");
        if (grouped(member)) {
            String caption = captionExpression(part.label(), label == null ? "" : label.value(), child);
            out.write("        " + child + " = Node.group(" + child + ".id() + \"-group\", " + caption + ", " + child + ");\n");
        }
        if (!part.tabCaption().isEmpty() || label != null && !label.page().isEmpty()) {
            String caption = captionExpression(part.tabCaption(), label == null ? "" : label.page(), child);
            out.write("        pending.caption(" + child + ", " + caption + ");\n");
        }
        if (part.cells() > 0) {
            out.write("        pending.allocate(" + child + ", " + part.cells() + ");\n");
        }
    }

    private static String layout(Region region, List<String> children) {
        String id = literal(region.id());
        String items = String.join(", ", children);
        String spacing = region.horizontalGap() + ", " + region.verticalGap() + ", ";
        String grid = region.areas().length == 0 ? Integer.toString(region.columns())
                : "new String[]{" + String.join(", ", Arrays.stream(region.areas()).map(FormProcessor::literal).toList()) + "}";
        return switch (region.layout()) {
            case SPLIT -> (region.horizontal() ? "Node.columns" : "Node.rows") + "(" + id + ", " + items + ")";
            case TABS -> "Node.tabs(" + id + ", " + items + ")";
            case STACK -> "Node.stack(" + id + ", " + items + ")";
            case SCROLL -> "Node.scroll(" + id + ", " + region.horizontal() + ", " + items + ")";
            case CANVAS -> "Node.canvas(" + id + ", Node.Overflow." + region.overflow().name() + ", " + items + ")";
            case FLOW -> "Node.flow(" + id + ", " + spacing + items + ")";
            case GRID -> "Node.grid(" + id + ", " + grid + ", " + spacing + items + ")";
            case DOCK -> "Node.dock(" + id + ", positions)";
        };
    }

    private void emitComposition(Writer out, Region region) throws IOException {
        List<String> children = new ArrayList<>();
        if (region.layout() == Layout.DOCK) {
            out.write("        java.util.EnumMap<Node.Dock, Node> positions = new java.util.EnumMap<>(Node.Dock.class);\n");
        }
        for (Element member : parts(owner)) {
            String child = "part" + children.size();
            emitPart(out, member, child);
            children.add(child);
            if (region.layout() == Layout.DOCK) {
                out.write("        positions.put(Node.Dock." + member.getAnnotation(Part.class).dock().name()
                        + ", " + child + ");\n");
            }
        }
        String style = region.style().isEmpty() ? "" : ".style(\"split\", " + literal(region.style()) + ")";
        out.write("        return " + layout(region, children) + style + ";\n    }\n}\n");
    }

    Set<String> knownIds() {
        return Set.copyOf(ids);
    }

    boolean generate() {
        Region region = owner.getAnnotation(Region.class);
        checkOwner();
        checkLayout(region);
        checkStyle(owner, region.style());
        inspect(owner, new HashSet<>(), 1);
        if (!valid) {
            return false;
        }
        String pkg = env.getElementUtils().getPackageOf(owner).getQualifiedName().toString();
        String name = owner.getSimpleName() + "Region";
        String qualified = pkg.isEmpty() ? name : pkg + "." + name;
        String type = owner.getQualifiedName().toString();
        try (Writer out = env.getFiler().createSourceFile(qualified, owner).openWriter()) {
            FormProcessor.writePreamble(env, out, pkg);
            out.write("""
                    import org.egothor.savrita.ui.Compose;
                    import org.egothor.savrita.ui.Node;
                    import org.egothor.savrita.ui.UiOptions;

                    /**
                     * Builds the detached tree of the supplied region on the UI owner thread.
                     */
                    final class %s {
                        private %s() {}

                        /**
                         * Builds the tree with the declared captions.
                         *
                         * @param owner instance supplying fresh controls
                         * @return detached tree
                         * @throws IllegalArgumentException for null, reused, owned or conflicting parts
                         */
                        static Node build(%s owner) {
                            return build(owner, UiOptions.DEFAULT);
                        }

                        /**
                         * Builds the tree with translated group and tab captions.
                         *
                         * @param owner instance supplying fresh controls
                         * @param ui presentation overrides
                         * @return detached tree
                         * @throws IllegalArgumentException for null, reused, owned or conflicting parts
                         */
                        static Node build(%s owner, UiOptions ui) {
                            if (owner == null || ui == null) {
                                throw new IllegalArgumentException("Expected a region owner and presentation options");
                            }
                            Compose.Pending pending = new Compose.Pending();
                            return pending.finish(compose(owner, ui, pending));
                        }

                        static Node compose(%s owner, UiOptions ui, Compose.Pending pending) {
                    """.formatted(name, name, type, type, type));
            emitComposition(out, region);
        } catch (IOException failure) {
            error(owner, "Cannot generate " + name + ": " + failure.getMessage());
        }
        return valid;
    }
}
