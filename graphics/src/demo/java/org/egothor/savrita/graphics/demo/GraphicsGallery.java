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

package org.egothor.savrita.graphics.demo;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import org.egothor.savrita.graphics.DrawingCanvas;
import org.egothor.savrita.graphics.ImageView;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.adapter.GraphicsPolicy;
import org.egothor.savrita.terminal.adapter.GraphicsTrial;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.Session;
import org.egothor.savrita.ui.View;

/**
 * Displays an interactive diagram and a static image. The isolated test
 * fixture uses solid reference colors for independently measured masks.
 */
public final class GraphicsGallery {
    private final boolean fixture;
    private final DrawingCanvas[] diagrams = new DrawingCanvas[2];
    private final ImageView[] images = new ImageView[2];
    private final Root root;
    private final JLineBackend backend;
    private Rect header;
    private Rect diagram;
    private String state = "start";
    private boolean reversed;
    private boolean hidden;
    private boolean replaced;
    private boolean marked;
    private double markX = 50;
    private double markY = 50;

    private GraphicsGallery(GraphicsPolicy policy, boolean fixture) {
        this.fixture = fixture;
        backend = new JLineBackend(false, Palette.RGB, true, 150, policy);
        Node[] pages = new Node[2];
        for (int i = 0; i < pages.length; i++) {
            diagrams[i] = new DrawingCanvas(100, 100, this::draw);
            diagrams[i].onPoint(this::mark);
            images[i] = new ImageView(source(), "Green square on a blue or cyan field");
            images[i].fit(ImageView.Fit.STRETCH);
            Node canvas = Node.leaf("diagram" + i, diagrams[i]).size(1, 1, 1);
            Node image = Node.stack("slot" + i, Node.leaf("image" + i, images[i]),
                    Node.leaf("empty" + i, org.egothor.savrita.ui.Controls.label("Image hidden"))).size(1, 1, 1);
            pages[i] = (i == 0 ? Node.columns("normal", canvas, image)
                    : Node.columns("reverse", image, canvas)).size(1, 1, 1);
        }
        View title = new View() {
            @Override public void update(Rect box) {
                if (header != null && !header.equals(box)) {
                    state = "resize";
                }
                header = box;
            }

            @Override public void paint(Canvas canvas) {
                canvas.text(0, "Savrita graphics  Space mark  m dialog  r replace  v swap  h hide  q quit");
            }
        };
        Node body = Node.rows("gallery", Node.leaf("title", title).size(1, 1, 0),
                Node.stack("pages", pages).size(1, 1, 1),
                Node.leaf("status", org.egothor.savrita.ui.Controls.text(backend::graphicsStatus)).size(1, 1, 0))
                .onInput(this::command);
        root = new Root(body, "title", 20, 6, new Theme("""
                :root { background-color: #000000; color: #ffffff }
                split { separation: none }
                """));
        root.glyphs(GlyphSet.EXTENDED);
    }

    private BufferedImage source() {
        BufferedImage image = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(replaced ? Color.CYAN : Color.BLUE);
            graphics.fillRect(0, 0, 100, 100);
            graphics.setColor(Color.GREEN);
            graphics.fillRect(25, 25, 50, 50);
            if (!fixture) {
                graphics.setColor(new Color(255, 255, 255, 128));
                graphics.fillOval(30, 30, 40, 40);
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private void draw(Graphics2D graphics, DrawingCanvas.Context context) {
        diagram = context.viewport();
        Color field = replaced ? Color.YELLOW : Color.RED;
        graphics.setColor(field);
        if (!fixture) {
            graphics.setPaint(new GradientPaint(0, 0, field, 100, 100, Color.BLUE));
        }
        graphics.fillRect(0, 0, 100, 100);
        graphics.setColor(Color.GREEN);
        graphics.fillRect(25, 25, 50, 50);
        if (!fixture) {
            graphics.setColor(Color.WHITE);
            graphics.drawLine(10, 10, 10, 90);
            graphics.drawLine(10, 90, 90, 90);
            graphics.drawPolyline(new int[]{10, 25, 60, 90}, new int[]{80, 55, 60, 15}, 4);
            graphics.drawOval(42, 42, 16, 16);
            graphics.drawString("A", 44, 54);
        }
        if (marked) {
            graphics.setColor(Color.WHITE);
            graphics.fillRect((int) markX - 4, (int) markY - 4, 8, 8);
        }
    }

    private void mark(double x, double y) {
        marked = true;
        markX = x;
        markY = y;
        for (DrawingCanvas canvas : diagrams) {
            canvas.invalidate();
        }
    }

    private boolean command(Screen.Input input) {
        if (input.key() != Screen.Key.TEXT) {
            return false;
        }
        state = input.text();
        switch (state) {
            case " " -> {
                state = "space";
                mark(50, 50);
            }
            case "r" -> {
                replaced = !replaced;
                for (int i = 0; i < diagrams.length; i++) {
                    diagrams[i].invalidate();
                    images[i].set(source());
                }
            }
            case "v" -> {
                reversed = !reversed;
                root.select("pages", reversed ? 1 : 0);
                root.select("slot" + (reversed ? 1 : 0), hidden ? 1 : 0);
            }
            case "h" -> {
                hidden = !hidden;
                root.select("slot" + (reversed ? 1 : 0), hidden ? 1 : 0);
            }
            case "m" -> {
                Root.Window window = root.message(new Rect(header.width() / 2 - 10, 5, 20, 5),
                        "Diagram and image", false);
                window.onDismiss(() -> {
                    state = "Escape";
                    window.close();
                });
            }
            case "q" -> root.requestExit();
            case "e" -> {
                if (fixture) {
                    throw new IllegalStateException("Controlled qualification error");
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private String scene() {
        int imageX = reversed ? 0 : diagram.x() + diagram.width();
        int imageWidth = header.width() - diagram.width();
        return header.width() + " " + (diagram.y() + diagram.height() + 1) + " "
                + diagram.x() + " " + diagram.y() + " " + diagram.width() + " " + diagram.height()
                + " " + imageX + " " + diagram.y() + " " + imageWidth + " " + diagram.height() + " " + state;
    }

    /**
     * Runs the gallery with a policy name or prints the headless SVG capture.
     * The isolated test runner supplies a second argument for its scene log.
     *
     * @param args headless or a graphics policy, optionally followed by the test log
     * @throws IOException if acquisition, presentation or logging fails
     */
    public static void main(String[] args) throws IOException {
        boolean headless = args.length == 1 && args[0].equals("headless");
        GraphicsPolicy policy = headless || args.length == 0 ? GraphicsPolicy.AUTO : GraphicsPolicy.valueOf(args[0]);
        boolean trial = args.length == 2 && "isolated".equals(System.getenv("SAVRITA_GC2_TRIAL"));
        if (args.length > 1 && !trial) {
            throw new IllegalArgumentException("Expected one gallery mode");
        }
        GraphicsGallery gallery = new GraphicsGallery(policy, trial);
        try (Root root = gallery.root) {
            if (headless) {
                try (Automation automation = new Automation(new Screen.Profile(79, 24, false, Palette.RGB), root)) {
                    System.out.println(automation.screenshot());
                }
            } else if (gallery.fixture) {
                try (PrintWriter log = new PrintWriter(Files.newBufferedWriter(Path.of(args[1])), true)) {
                    try {
                        Session.run(new GraphicsTrial(policy, gallery::scene, log), root);
                        log.println("NORMAL_EXIT");
                    } catch (IllegalStateException failure) {
                        log.println("CONTROLLED_FAILURE");
                        throw failure;
                    }
                }
            } else {
                Session.run(gallery.backend.open(), root);
                System.out.println(gallery.backend.graphicsStatus());
            }
        }
    }
}
