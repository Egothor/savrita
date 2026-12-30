/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.example;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.ActionSet;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;

/**
 * Searches a small local list and exposes explicitly placed commands.
 */
public final class SearchDemo {
    private SearchDemo() {}

    /**
     * Opens an editable combo with F8 for the command palette and F2 for exit.
     *
     * @param args unused command-line arguments
     * @throws IOException for terminal failures
     */
    public static void main(String[] args) throws IOException {
        try (Resources resources = new Resources("search")) {
            Controls.Choice field = Controls.combo("City", List.of("Prague"), true);
            field.value("");
            field.suggest(resources, (query, context) -> Source.Work.direct(CompletableFuture.completedFuture(
                    List.of("Prague", "Paris", "Plzeň", "Brno").stream().filter(city -> city.startsWith(query)).toList())));
            Command clear = new Command("clear", "Clear city", () -> !field.value().isEmpty(), () -> field.value(""));
            ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(clear, FunctionKey.F3, false)),
                    new ActionSet.Layout(List.of(new ActionSet.Group("city", "City", 0, "", false)),
                            List.of(new ActionSet.Placement("clear", ActionSet.Placement.Surface.MENU,
                                    "city", 0, false, false))));
            try (Application app = Application.events(Node.leaf("city", field), "city", "Search", "1",
                    actions, ThemeCatalogue.builtIns(), List.of())) {
                app.root().mnemonic(FunctionKey.F8.mnemonic(), new Command("palette", "Commands",
                        () -> true, app.root()::palette));
                app.run(new JLineBackend(false, Palette.RGB, true).open(), resources);
            }
        }
    }
}
