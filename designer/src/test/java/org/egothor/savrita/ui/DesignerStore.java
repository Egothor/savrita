/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import org.egothor.savrita.data.Resources;

/**
 * Exercises the actual GD1 store with one fault at the selected publication boundary.
 */
public final class DesignerStore extends LocalDocumentStore implements BiFunction<Application, DocumentEditor, DocumentFiles> {
    /**
     * Fault injection locations for the next save.
     */
    public enum Fault {
        /**
         * Reject before the atomic operation.
         */
        FAILED,
        /**
         * Change the destination after consent and before its final version check.
         */
        EXTERNAL,
        /**
         * Lose the result before publication.
         */
        BEFORE,
        /**
         * Lose the result after publication and before recording its identity.
         */
        DURING,
        /**
         * Replace the published file before its first inspection.
         */
        REPLACED,
        /**
         * Lose a successful acknowledgement.
         */
        AFTER
    }

    private final Path grant;
    private final Resources resources;
    private final AtomicInteger writes = new AtomicInteger();
    private Fault fault;

    /**
     * Sets up a single fault in a temporary directory.
     *
     * @param grant authorized directory
     * @param resources session resource controller
     * @param fault failure injected only once
     */
    public DesignerStore(Path grant, Resources resources, Fault fault) {
        super(grant);
        this.grant = grant;
        this.resources = resources;
        this.fault = fault;
    }

    @Override public DocumentFiles apply(Application app, DocumentEditor editor) {
        return new DocumentFiles(app.root(), resources, editor, grant, ".css", this);
    }

    /**
     * Counts actual publication attempts, excluding preflight failures.
     *
     * @return count of calls to the GD1 publication seam
     */
    public int attempts() {
        return writes.get();
    }

    @Override void beforePublish(Path temp, Path target) throws IOException {
        if (fault == Fault.FAILED) {
            fault = null;
            throw new IOException("Injected staging failure");
        }
        if (fault == Fault.EXTERNAL) {
            fault = null;
            Files.writeString(target, ".window { color: red }");
        }
    }

    @Override void publish(Path temp, Path target, boolean replace) throws IOException {
        writes.incrementAndGet();
        if (fault == Fault.BEFORE) {
            fault = null;
            throw new IOException("Lost result before publication");
        }
        super.publish(temp, target, replace);
        if (fault == Fault.REPLACED) {
            fault = null;
            Path external = Files.writeString(temp.resolveSibling("external.css"), ".window { color: red }");
            Files.move(external, target, StandardCopyOption.REPLACE_EXISTING);
        }
        if (fault == Fault.DURING) {
            fault = null;
            throw new IOException("Lost result after atomic move");
        }
    }

    @Override void afterPublish(Path target) throws IOException {
        if (fault == Fault.AFTER) {
            fault = null;
            throw new IOException("Lost acknowledgement");
        }
    }
}
