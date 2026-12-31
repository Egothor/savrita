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

package org.egothor.savrita.graphics;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Objects;
import java.util.logging.Logger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Raster;
import org.egothor.savrita.render.Raster.Metrics;
import org.egothor.savrita.ui.View;

/**
 * Shares the owner-thread lifetime, latest-generation cache and Java 2D
 * preparation of both graphics leaves.
 */
abstract class Graphic implements View {
    private static final int MAX_AXIS = 2048;
    private static final int MAX_PIXELS = 1 << 20;
    private static final Logger LOG = Logger.getLogger(Graphic.class.getName());

    private final Thread owner = Thread.currentThread();
    final Budget budget = Budget.current();
    private Invalidation changes;
    private boolean closed;
    private boolean painting;
    private Rect allocation;
    private Key key;
    private Raster raster;
    private long retained;
    private boolean enabled;
    private FitTransform transform;

    private record Key(Rect box, Metrics metrics, int background) {}

    /**
     * Registers the redraw signal for this view's sole attachment.
     *
     * @param signal owner-thread invalidation signal
     * @throws IllegalStateException if already attached, closed or used off the owner
     * @throws NullPointerException if the signal is null
     */
    @Override
    public final void attach(Invalidation signal) {
        live();
        if (changes != null) {
            throw new IllegalStateException("Graphics view already attached");
        }
        changes = Objects.requireNonNull(signal);
    }

    /**
     * Keeps the view out of keyboard focus traversal.
     *
     * @return false
     */
    @Override
    public final boolean focusable() {
        return false;
    }

    /**
     * Retires the raster on geometry changes and when hidden.
     *
     * @param box clipped cell allocation, empty when hidden
     * @throws IllegalStateException if closed, painting or off the owner
     * @throws NullPointerException if the allocation is null
     */
    @Override
    public final void update(Rect box) {
        live();
        if (!Objects.requireNonNull(box).equals(allocation)) {
            discard();
            allocation = box;
        }
    }

    /**
     * Supplies a cached opaque snapshot for the current content allocation.
     * Failed preparation yields a placeholder until the next generation.
     *
     * @param canvas clipped drawing context during the paint callback
     * @throws IllegalStateException if closed, painting, off the owner or outside painting
     * @throws NullPointerException if the canvas is null
     */
    @Override
    public final void paint(Canvas canvas) {
        live();
        Rect box = canvas.box();
        if (changes == null || !box.equals(allocation) || box.width() == 0 || box.height() == 0) {
            return;
        }
        enabled = canvas.enabled();
        if (width() == 0) {
            canvas.text(0, placeholder());
            return;
        }
        Key next = new Key(box, canvas.metrics(), canvas.background());
        if (!next.equals(key)) {
            discard();
            key = next;
            if (canvas.exposed() || visible(canvas, box)) {
                prepare();
            }
        }
        if (raster == null) {
            canvas.text(0, placeholder());
        } else {
            canvas.raster(raster);
        }
    }

    private static boolean visible(Canvas canvas, Rect box) {
        for (int row = 0; row < box.height(); row++) {
            if (canvas.visible(row, 0, box.width())) {
                return true;
            }
        }
        return false;
    }

    private void prepare() {
        Metrics metrics = key.metrics();
        Rect box = key.box();
        long physicalWidth = (long) box.width() * metrics.width();
        long physicalHeight = (long) box.height() * metrics.height();
        double scale = Math.min(1, (double) MAX_AXIS / Math.max(physicalWidth, physicalHeight));
        scale = Math.min(scale, Math.sqrt((double) MAX_PIXELS / physicalWidth / physicalHeight));
        int width = Math.max(1, (int) (physicalWidth * scale));
        int height = Math.max(1, (int) (physicalHeight * scale));
        long pixels = (long) width * height;
        if (pixels > MAX_PIXELS) {
            return;
        }
        // The Java 2D target and immutable copy coexist during preparation.
        // Reserve three PNG buffers for the output, transfer and retained copy.
        long cells = (long) box.width() * box.height() * Long.BYTES;
        // The PNG verifier compares one filtered RGB scanline at a time.
        long pngBytes = metrics.png() ? 3L * Images.PNG_LIMIT + 1 + 3L * width : 0;
        long temporary = pixels * 8 + cells + pngBytes;
        if (!budget.reserve(temporary)) {
            return;
        }
        painting = true;
        try {
            BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            transform = FitTransform.fit(box, metrics, width(), height(), fitMode());
            draw(target, physicalWidth, physicalHeight);
            int[] rgb = ((DataBufferInt) target.getRaster().getDataBuffer()).getData();
            for (int i = 0; i < rgb.length; i++) {
                rgb[i] &= 0xffffff;
            }
            byte[] png = metrics.png() ? Images.png(target) : null;
            raster = new Raster(width, height, rgb, png);
            retained = pixels * 4 + cells + (png == null ? 0 : png.length);
            budget.converted();
        } catch (RuntimeException failure) {
            // Callback exceptions may contain application content. Report only the failure category.
            LOG.warning("Graphics preparation failed in " + getClass().getName() + " at " + box);
        } finally {
            painting = false;
            budget.release(temporary - retained);
        }
    }

    private void draw(BufferedImage target, long physicalWidth, long physicalHeight) {
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setColor(new Color(key.background()));
            graphics.fillRect(0, 0, target.getWidth(), target.getHeight());
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.scale((double) target.getWidth() / physicalWidth, (double) target.getHeight() / physicalHeight);
            graphics.translate(transform.left(), transform.top());
            graphics.scale(transform.scaleX(), transform.scaleY());
            graphics.clip(new Rectangle2D.Double(0, 0, width(), height()));
            draw(graphics, key.box(), key.background());
        } finally {
            graphics.dispose();
        }
    }

    final boolean current(int row, int column) {
        live();
        return enabled && raster != null && row >= 0 && column >= 0
                && row < key.box().height() && column < key.box().width();
    }

    final double logicalX(int column) {
        return transform.x(column, key.metrics());
    }

    final double logicalY(int row) {
        return transform.y(row, key.metrics());
    }

    final void live() {
        if (Thread.currentThread() != owner || closed || painting) {
            throw new IllegalStateException("Graphics view unavailable");
        }
    }

    final void changed() {
        discard();
        if (changes != null) {
            changes.content();
        }
    }

    private void discard() {
        key = null;
        raster = null;
        transform = null;
        budget.release(retained);
        retained = 0;
    }

    /**
     * Releases all reservations, including those of a view never attached.
     * The owner may call this repeatedly after retirement.
     *
     * @throws IllegalStateException if painting or off the owner
     */
    @Override
    public final void close() {
        if (Thread.currentThread() != owner || painting) {
            throw new IllegalStateException("Graphics view unavailable");
        }
        if (!closed) {
            closed = true;
            changes = null;
            allocation = null;
            discard();
            releaseContent();
        }
    }

    abstract int width();
    abstract int height();
    abstract ImageView.Fit fitMode();
    abstract void draw(Graphics2D graphics, Rect viewport, int background);
    abstract String placeholder();
    abstract void releaseContent();
}
