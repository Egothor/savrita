/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.designer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.stream.Stream;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.DesignerStore;
import org.egothor.savrita.ui.DesignerStore.Fault;
import org.egothor.savrita.ui.DocumentFiles.Phase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecoveryTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(100, 32, false, Palette.RGB, true);
    private static final String ORIGINAL = ".window { color: white }";
    private static final String NEWER = ".button:focus { color: #2355AE }\n";

    private static void send(Automation ui, Screen.Key key) {
        ui.send(new Screen.Input(key));
    }

    private static void save(Automation ui, String name, boolean overwrite) {
        ui.send(FunctionKey.F4.input());
        assertTrue(ui.settle(3000));
        ui.send(new Screen.Input(Screen.Key.TEXT, name));
        send(ui, Screen.Key.ENTER);
        assertTrue(ui.settle(3000));
        if (overwrite) {
            send(ui, Screen.Key.ENTER);
            assertTrue(ui.settle(3000));
        }
    }

    private static void reconcile(Automation ui) {
        ui.send(new Screen.Input(Screen.Key.CLICK, 5, 0));
        ui.send(new Screen.Input(Screen.Key.RELEASE, 5, 0));
        send(ui, Screen.Key.END);
        send(ui, Screen.Key.ENTER);
        assertTrue(ui.settle(3000));
    }

    private static void noStage(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            assertFalse(files.anyMatch(path -> path.getFileName().toString().startsWith(".savrita-")));
        }
    }

    @Test
    void failureAndExternalChangePreserveDraftAndDestination(@TempDir Path grant) throws IOException {
        for (Fault fault : new Fault[]{Fault.FAILED, Fault.EXTERNAL, Fault.BEFORE}) {
            Path file = Files.writeString(grant.resolve(fault.name() + ".css"), ORIGINAL);
            try (Resources resources = new Resources("recovery")) {
                DesignerStore store = new DesignerStore(grant, resources, fault);
                Designer designer = new Designer(Locale.ENGLISH, store);
                try (Application app = designer.application;
                     Automation ui = new Automation(PROFILE, resources, app.root(), Automation.Capture.INTERNAL)) {
                    designer.editor.insert(NEWER);
                    String draft = designer.editor.text();
                    save(ui, file.getFileName().toString(), true);
                    if (fault == Fault.BEFORE) {
                        assertEquals(Phase.UNKNOWN, designer.files.state().phase());
                        assertEquals(1, resources.metrics().guards());
                        reconcile(ui);
                    }
                    assertEquals(fault == Fault.EXTERNAL ? Phase.CONFLICT : Phase.FAILED,
                            designer.files.state().phase());
                    assertEquals(fault == Fault.EXTERNAL ? ".window { color: red }" : ORIGINAL,
                            Files.readString(file));
                    assertEquals(draft, designer.editor.text());
                    assertTrue(designer.editor.dirty());
                    assertTrue(designer.files.path().isEmpty());
                    assertEquals(0, resources.metrics().guards());
                    assertEquals(fault == Fault.BEFORE ? 1 : 0, store.attempts());
                    assertNotEquals("Saved", designer.status);
                    noStage(grant);
                }
            }
        }
    }

    @Test
    void lostAcknowledgementAdoptsOnlyVerifiedSnapshot(@TempDir Path grant) throws IOException {
        for (Fault fault : new Fault[]{Fault.DURING, Fault.AFTER}) {
            Path file = Files.writeString(grant.resolve(fault.name() + ".css"), ORIGINAL);
            try (Resources resources = new Resources("recovery")) {
                DesignerStore store = new DesignerStore(grant, resources, fault);
                Designer designer = new Designer(Locale.ENGLISH, store);
                try (Application app = designer.application;
                     Automation ui = new Automation(PROFILE, resources, app.root(), Automation.Capture.INTERNAL)) {
                    designer.editor.insert(NEWER);
                    String captured = designer.editor.text();
                    save(ui, file.getFileName().toString(), true);
                    assertEquals(Phase.UNKNOWN, designer.files.state().phase());
                    assertEquals(captured, Files.readString(file));
                    assertTrue(designer.editor.dirty());
                    assertTrue(designer.files.path().isEmpty());
                    assertThrows(IllegalStateException.class, designer.files::save);
                    designer.editor.insert(".option:selected { color: red }\n");
                    String newer = designer.editor.text();
                    reconcile(ui);
                    assertEquals(Phase.COMMITTED, designer.files.state().phase());
                    assertEquals("Newer edits remain", designer.status);
                    assertEquals(newer, designer.editor.text());
                    assertTrue(designer.editor.dirty());
                    assertEquals(file, designer.files.path().orElseThrow());
                    assertEquals(captured, Files.readString(file));
                    assertEquals(0, resources.metrics().guards());
                    assertEquals(1, store.attempts());
                    noStage(grant);
                    ui.send(FunctionKey.F10.input());
                    send(ui, Screen.Key.ENTER);
                    assertEquals(captured, designer.editor.text());
                }
            }
        }
    }

    @Test
    void replacementBeforeInspectionCannotBecomeSuccessfulSave(@TempDir Path grant) throws IOException {
        Path file = Files.writeString(grant.resolve("changed.css"), ORIGINAL);
        try (Resources resources = new Resources("recovery")) {
            DesignerStore store = new DesignerStore(grant, resources, Fault.REPLACED);
            Designer designer = new Designer(Locale.ENGLISH, store);
            try (Application app = designer.application;
                 Automation ui = new Automation(PROFILE, resources, app.root(), Automation.Capture.INTERNAL)) {
                designer.editor.insert(NEWER);
                String draft = designer.editor.text();
                save(ui, file.getFileName().toString(), true);
                assertEquals(Phase.UNKNOWN, designer.files.state().phase());
                reconcile(ui);
                assertEquals(Phase.CONFLICT, designer.files.state().phase());
                assertEquals(".window { color: red }", Files.readString(file));
                assertEquals(draft, designer.editor.text());
                assertTrue(designer.editor.dirty());
                assertTrue(designer.files.path().isEmpty());
                assertEquals(1, store.attempts());
                noStage(grant);
            }
        }
    }

    @Test
    void conflictingContentRequiresExplicitRecoveryAndNoRetry(@TempDir Path grant) throws IOException {
        Path file = Files.writeString(grant.resolve("conflict.css"), ORIGINAL);
        try (Resources resources = new Resources("recovery")) {
            DesignerStore store = new DesignerStore(grant, resources, Fault.AFTER);
            Designer designer = new Designer(Locale.ENGLISH, store);
            try (Application app = designer.application;
                 Automation ui = new Automation(PROFILE, resources, app.root(), Automation.Capture.INTERNAL)) {
                designer.editor.insert(NEWER);
                save(ui, file.getFileName().toString(), true);
                assertEquals(Phase.UNKNOWN, designer.files.state().phase());
                designer.editor.select(0, 0, 0, 0);
                designer.editor.insert(".windowTitle { color: red }\n");
                assertTrue(designer.valid, designer.editor.text().substring(0, 120));
                String draft = designer.editor.text();
                String conflict = Theme.modernLight().source();
                Files.writeString(file, conflict);
                reconcile(ui);
                assertEquals(Phase.CONFLICT, designer.files.state().phase());
                assertTrue(designer.files.verificationConflict());
                assertEquals(1, resources.metrics().guards());
                assertThrows(IllegalStateException.class, () -> designer.files.reconcile(true));
                assertTrue(designer.editor.dirty());
                assertEquals(draft, designer.editor.text());
                assertEquals(conflict, Files.readString(file));
                assertEquals(1, store.attempts());
                reconcile(ui);
                assertTrue(app.root().activeScope().modal());
                send(ui, Screen.Key.ESCAPE);
                assertTrue(designer.files.verificationConflict());
                reconcile(ui);
                send(ui, Screen.Key.ENTER);
                assertFalse(designer.files.busy());
                assertEquals(0, resources.metrics().guards());
                assertTrue(designer.editor.dirty());
                assertEquals(draft, designer.editor.text());
                assertEquals(1, store.attempts());
                assertTrue(designer.valid);
                ui.send(FunctionKey.F4.input());
                assertTrue(ui.settle(3000));
                assertEquals("name", app.root().focused(), designer.files.state().toString());
                ui.send(new Screen.Input(Screen.Key.TEXT, "recovered.css"));
                send(ui, Screen.Key.ENTER);
                assertTrue(ui.settle(3000));
                assertTrue(designer.valid);
                assertEquals(Phase.COMMITTED, designer.files.state().phase());
                assertEquals(draft, Files.readString(grant.resolve("recovered.css")));
                assertEquals(conflict, Files.readString(file));
                assertEquals(2, store.attempts());
                noStage(grant);
            }
        }
    }
}
