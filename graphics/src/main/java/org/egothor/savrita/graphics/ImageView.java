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

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Objects;
import org.egothor.savrita.layout.Rect;

/**
 * Displays a private snapshot of a caller-owned image. Construct, attach once
 * with {@code Node.leaf} and use on the session owner. Close abandoned views
 * to release reserved memory. An empty view shows its alternative text.
 */
public final class ImageView extends Graphic {
    /**
     * Determines how the source rectangle maps into the available cells.
     */
    public enum Fit {
        /**
         * Preserves aspect ratio and centers the entire image with letterboxing.
         */
        CONTAIN,
        /**
         * Preserves aspect ratio and center-crops to cover the viewport.
         */
        COVER,
        /**
         * Fills both axes independently, allowing distortion.
         */
        STRETCH
    }

    private final String alternative;
    private Fit fit = Fit.CONTAIN;
    private BufferedImage source;
    private long sourceBytes;
    private volatile long revision;

    /**
     * Captures a normalized ARGB copy if the source fits the limits.
     * Rejected input leaves an empty view.
     *
     * @param image caller-owned source, or null for an initially empty view
     * @param alt alternative text, at most 256 UTF-16 units
     * @throws IllegalArgumentException if the alternative exceeds its limit
     * @throws NullPointerException if the alternative is null
     */
    public ImageView(BufferedImage image, String alt) {
        if (alt.length() > 256) {
            throw new IllegalArgumentException("Alternative text too long");
        }
        alternative = alt.replaceAll("[\\p{Cc}\\p{Cf}\\p{Cs}\\p{Zl}\\p{Zp}]", " ");
        if (image != null) {
            set(image);
        }
    }

    /**
     * Replaces the source with a private copy. A rejected generation
     * displays alternative text and retires the preceding image.
     *
     * @param image caller-owned source, stable during this call
     * @return true if admitted, false for invalid dimensions or exhausted budget
     * @throws NullPointerException if the source is null
     * @throws IllegalStateException if closed, painting or off the owner
     */
    public boolean set(BufferedImage image) {
        live();
        Objects.requireNonNull(image);
        clear();
        int width = image.getWidth();
        int height = image.getHeight();
        if (!Images.accepts(width, height)) {
            return false;
        }
        long bytes = (long) width * height * 4;
        if (!budget.reserve(bytes)) {
            return false;
        }
        try {
            BufferedImage copy = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            int[] pixels = ((DataBufferInt) copy.getRaster().getDataBuffer()).getData();
            image.getRGB(0, 0, width, height, pixels, 0, width);
            source = copy;
            sourceBytes = bytes;
            return true;
        } finally {
            if (source == null) {
                budget.release(bytes);
            }
        }
    }

    /**
     * Discards the source and invalidates outstanding update tokens.
     *
     * @throws IllegalStateException if closed, painting or off the owner
     */
    public void clear() {
        live();
        releaseContent();
        changed();
    }

    /**
     * Changes the fit for the next visible paint.
     *
     * @param mode new fit, initially {@link Fit#CONTAIN}
     * @throws NullPointerException if the mode is null
     * @throws IllegalStateException if closed, painting or off the owner
     */
    public void fit(Fit mode) {
        live();
        if (fit != Objects.requireNonNull(mode)) {
            fit = mode;
            changed();
        }
    }

    /**
     * Retrieves the sanitized alternative for accessible descriptions.
     *
     * @return alternative text with control characters replaced by spaces
     */
    public String alternative() {
        return alternative;
    }

    /**
     * Reserves the next update before starting caller-managed decoding.
     * Deliver the completed result through the existing owner dispatch.
     *
     * @return a token invalidated by a later ticket, source change or retirement
     * @throws IllegalStateException if closed, painting or off the owner
     */
    public Update ticket() {
        live();
        long expected = ++revision;
        return image -> {
            return revision == expected && set(image);
        };
    }

    /**
     * Accepts a completed caller-owned image only for the current request.
     */
    @FunctionalInterface
    public interface Update {
        /**
         * Offers a result once on the view owner, rejecting stale results
         * without copying or changing the view.
         *
         * @param image decoded image stable for this call
         * @return true if this request is current and the image was admitted
         * @throws NullPointerException if a current image is null
         * @throws IllegalStateException for a current request off the owner or during paint
         */
        boolean apply(BufferedImage image);
    }

    @Override
    int width() {
        return source == null ? 0 : source.getWidth();
    }

    @Override
    int height() {
        return source == null ? 0 : source.getHeight();
    }

    @Override
    Fit fitMode() {
        return fit;
    }

    @Override
    void draw(Graphics2D graphics, Rect viewport, int background) {
        graphics.drawImage(source, 0, 0, null);
    }

    @Override
    String placeholder() {
        return alternative;
    }

    @Override
    void releaseContent() {
        revision++;
        source = null;
        budget.release(sourceBytes);
        sourceBytes = 0;
    }
}
