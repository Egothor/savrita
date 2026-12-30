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

package org.egothor.savrita.example;

import java.nio.file.Path;
import org.egothor.savrita.annotation.Listen;
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.annotation.SavritaApplication;
import org.egothor.savrita.annotation.SystemHandler;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.DocumentEditor;
import org.egothor.savrita.ui.DocumentFiles;

/**
 * Edits one document with the standard file controller and its deferred exit policy.
 */
@SavritaApplication(mode = SavritaApplication.Mode.CANVAS, focus = "editor", start = "connect")
@Region(id = "document")
public final class DocumentDesk {
    @Part(order = 0)
    final DocumentEditor editor = new DocumentEditor();

    private final Resources resources;
    private final Path directory;
    private DocumentFiles files;
    private int edits;

    DocumentDesk(Resources resources, Path directory) {
        this.resources = resources;
        this.directory = directory;
    }

    void connect(Application app) {
        files = new DocumentFiles(app.root(), resources, editor, directory);
    }

    @Listen(source = "editor", channel = "observeEdits")
    void edited(DocumentEditor.Edit event) {
        edits++;
    }

    @SystemHandler("exit")
    void exit(Application.ExitRequest request) {
        files.exit(request);
    }

    DocumentFiles files() {
        return files;
    }

    int edits() {
        return edits;
    }
}
