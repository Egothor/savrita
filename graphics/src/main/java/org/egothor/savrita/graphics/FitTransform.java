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

import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Raster.Metrics;

/**
 * Fits in physical cell units before applying the raster sampling density.
 * The inverse uses the same physical rectangle even after downsampling.
 */
record FitTransform(double left, double top, double scaleX, double scaleY) {
    static FitTransform fit(Rect box, Metrics metrics, int width, int height, ImageView.Fit mode) {
        double physicalWidth = (double) box.width() * metrics.width();
        double physicalHeight = (double) box.height() * metrics.height();
        double x = physicalWidth / width;
        double y = physicalHeight / height;
        if (mode != ImageView.Fit.STRETCH) {
            x = mode == ImageView.Fit.CONTAIN ? Math.min(x, y) : Math.max(x, y);
            y = x;
        }
        return new FitTransform((physicalWidth - width * x) / 2, (physicalHeight - height * y) / 2, x, y);
    }

    double x(int column, Metrics metrics) {
        return ((column + 0.5) * metrics.width() - left) / scaleX;
    }

    double y(int row, Metrics metrics) {
        return ((row + 0.5) * metrics.height() - top) / scaleY;
    }
}
