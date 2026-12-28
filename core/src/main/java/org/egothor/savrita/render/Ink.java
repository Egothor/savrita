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

package org.egothor.savrita.render;

/**
 * Describes the requested colors and attributes of a cell before palette mapping.
 * A frame maps both colors to the active palette. For a known background, it may
 * substitute black or white when the foreground is unknown or has insufficient contrast.
 *
 * @param foreground 24-bit RGB text color or -1 for the terminal default
 * @param background 24-bit RGB fill color or -1 for the terminal default
 * @param attributes bit mask of bold (1), underline (2), reverse (4), dim (8)
 * @param disabled true to use a contrast threshold of 2.0 instead of 4.5
 */
public record Ink(int foreground, int background, int attributes, boolean disabled) {
    /**
     * Creates ink for an enabled control with the standard contrast threshold.
     *
     * @param foreground 24-bit RGB text color or -1 for the terminal default
     * @param background 24-bit RGB fill color or -1 for the terminal default
     * @param attributes bit mask from 0 through 15
     * @throws IllegalArgumentException for invalid colors or flags
     */
    public Ink(int foreground, int background, int attributes) {
        this(foreground, background, attributes, false);
    }
    /**
     * Validates the color and attribute ranges.
     *
     * @param foreground 24-bit RGB text color or -1 for the terminal default
     * @param background 24-bit RGB fill color or -1 for the terminal default
     * @param attributes flags in the range 0 through 15
     * @param disabled true to allow reduced contrast for an inactive control
     * @throws IllegalArgumentException for invalid RGB values or unsupported bits
     */
    public Ink {
        if (foreground < -1 || foreground > 0xffffff || background < -1 || background > 0xffffff
                || attributes < 0 || attributes > 15) {
            throw new IllegalArgumentException("Invalid ink");
        }
    }

    /**
     * Checks reverse video.
     *
     * @return whether reverse video is requested
     */
    public boolean reverse() {
        return (attributes & 4) != 0;
    }

    Ink effective(Palette palette) {
        int fg = palette.map(foreground);
        int bg = palette.map(background);
        if (bg >= 0 && (fg < 0 || Palette.contrast(fg, bg) < (disabled ? 2.0 : 4.5))) {
            fg = Palette.contrast(0, bg) >= Palette.contrast(0xffffff, bg) ? 0 : 0xffffff;
        }
        return new Ink(fg, bg, attributes);
    }
}
