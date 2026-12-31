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

package org.egothor.savrita.terminal.adapter;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Raster;
import org.egothor.savrita.render.RasterScreen.Placement;
import org.egothor.savrita.terminal.Screen.Profile;
import static java.nio.charset.StandardCharsets.US_ASCII;

/**
 * Owner-thread state for a single alternate screen. Only a verified profile
 * may enable native transfer. A successful probe alone never establishes
 * the placement and cleanup contract.
 */
final class GraphicsTransport {
    private static final Pattern GEOMETRY = Pattern.compile("([46]);([1-9][0-9]{0,6});([1-9][0-9]{0,6})t");
    private static final Pattern DEVICE = Pattern.compile("\\?[0-9]{1,4}(;[0-9]{1,4})*c");
    private static final Pattern KITTY = Pattern.compile("Gi=([1-9][0-9]{0,9})(?:,p=1)?;([^;]*)");
    private static final int FRAME_LIMIT = 4 << 20;
    // Each previous snapshot can contain 4 MiB RGB, 1.5 MiB PNG and
    // 0.5 MiB packed cells. A pending generation belongs to its widget.
    private static final int SNAPSHOT_LIMIT = 6 << 20;
    // One encoder at a time. Kitty needs at most 1.5 MiB RGB, 2 MiB
    // base64, 2 MiB staging and 2 MiB result. The remainder covers
    // headers and temporary planes. Sixel and inline PNG need less.
    private static final int ENCODER_LIMIT = 8 << 20;
    private static final int OUTPUT_LIMIT = 12 << 20;
    private final OutputStream output;
    private final GraphicsPolicy policy;
    private final Raster.Protocol preferred;
    private final Map<Placement, Integer> resident = new LinkedHashMap<>();
    private final Map<Placement, Integer> pending = new LinkedHashMap<>();
    private final List<byte[]> prepared = new ArrayList<>();
    private final List<Integer> uncertain = new ArrayList<>();
    private final List<Skipped> skipped = new ArrayList<>();
    private boolean cellReply;
    private boolean pixelReply;

    // Avoid retaining a rejected image or repeatedly encoding the same generation.
    private record Skipped(java.lang.ref.WeakReference<Raster> image, Rect box) {
        boolean matches(Placement placement) {
            return image.get() == placement.raster() && box.equals(placement.box());
        }
    }
    private int id = ThreadLocalRandom.current().nextInt(1, 1 << 29);
    private int query;
    private long deadline;
    private long encodes;
    private long transfers;
    private long bytes;
    private int preparedBytes;
    private int scratch;
    private int outputPeak;
    private int snapshotPeak;
    private Profile profile;
    private Raster.Protocol protocol;
    private Raster.Metrics metrics;
    private Raster.Metrics cell;
    private boolean supported;
    private boolean refresh;
    private boolean retiring;
    private boolean attempted;
    private boolean failed;
    private String reason = "unverified profile";

    GraphicsTransport(OutputStream output, GraphicsPolicy policy, Map<String, String> environment) {
        this.output = output;
        this.policy = policy;
        preferred = select(policy, environment);
    }

    // Environment values only narrow the search. No protocol is admitted
    // until the active lease receives both capability and geometry evidence.
    private static Raster.Protocol select(GraphicsPolicy policy, Map<String, String> environment) {
        if (policy == GraphicsPolicy.CHARACTER_ONLY) {
            return null;
        }
        for (String name : List.of("SSH_CLIENT", "SSH_TTY", "SSH_CONNECTION", "TMUX", "STY")) {
            if (environment.containsKey(name)) {
                return null;
            }
        }
        String term = environment.get("TERM");
        if ("xterm-kitty".equals(term)) {
            return policy == GraphicsPolicy.AUTO || policy == GraphicsPolicy.KITTY ? Raster.Protocol.KITTY : null;
        }
        if (!"xterm".equals(term) && !"xterm-256color".equals(term) && !"konsole".equals(term)) {
            return null;
        }
        boolean konsole = "konsole".equals(term) || environment.containsKey("KONSOLE_VERSION")
                || environment.containsKey("KONSOLE_DBUS_SERVICE");
        if (konsole) {
            return (policy == GraphicsPolicy.AUTO || policy == GraphicsPolicy.ITERM2)
                    && "261200".equals(environment.get("KONSOLE_VERSION")) ? Raster.Protocol.ITERM2 : null;
        }
        if (policy == GraphicsPolicy.KITTY) {
            return Raster.Protocol.KITTY;
        }
        return policy == GraphicsPolicy.AUTO || policy == GraphicsPolicy.SIXEL ? Raster.Protocol.SIXEL : null;
    }

    void initialize(Profile initial) {
        profile = initial;
    }

    void reset(Profile next) throws IOException {
        if (profile != null) {
            retire();
        }
        profile = next;
        deadline = 0;
        metrics = null;
        cell = null;
        cellReply = false;
        pixelReply = false;
        skipped.clear();
        supported = false;
        attempted = false;
        refresh = false;
        protocol = null;
    }

    Raster.Metrics metrics() {
        if (!attempted && !failed) {
            attempted = true;
            if (policy == GraphicsPolicy.CHARACTER_ONLY) {
                reason = "restricted session";
            } else if (preferred != null) {
                probe();
            }
        }
        return metrics;
    }

    private void probe() {
        protocol = preferred;
        query = ++id;
        String request = switch (protocol) {
            case KITTY -> "\033_Ga=q,i=" + query + ",s=1,v=1,f=24,t=d;AAAA\033\\";
            case SIXEL, ITERM2 -> "\033[c";
        };
        supported = false;
        reason = "awaiting capability";
        deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(300);
        try {
            output.write((request + "\033[16t\033[14t").getBytes(US_ASCII));
            output.flush();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    long remaining(long now) {
        return deadline == 0 ? Long.MAX_VALUE : Math.max(0, deadline - now);
    }

    long probeDeadline() {
        return deadline;
    }

    void expire(long now) {
        if (remaining(now) == 0) {
            deadline = 0;
            reason = "capability timeout";
        }
    }

    void reply(String value, long arrival, boolean apc) {
        expire(arrival);
        // A payload in an unrelated control string must never satisfy a CSI
        // probe. Kitty acknowledgements are carried exclusively in APC.
        if (apc) {
            kittyReply(value);
        } else if (deadline != 0 && protocol != Raster.Protocol.KITTY && DEVICE.matcher(value).matches()) {
            // Match the exact device responses measured on the qualified
            // XTerm VT340 and Konsole profiles, including Sixel bit 4.
            supported = protocol == Raster.Protocol.SIXEL
                    ? value.equals("?63;1;2;4;6;9;15;17;22;28c")
                    : value.equals("?62;1;4c");
            if (!supported) {
                reject("unverified device response");
            }
        } else if (deadline != 0) {
            Matcher geometry = GEOMETRY.matcher(value);
            if (geometry.matches()) {
                geometry(geometry);
            }
        }
        if (deadline != 0 && supported && cell != null && cellReply && pixelReply) {
            accept();
        }
    }

    private void kittyReply(String value) {
        if (protocol != Raster.Protocol.KITTY) {
            return;
        }
        Matcher kitty = KITTY.matcher(value);
        if (!kitty.matches()) {
            return;
        }
        String identity = kitty.group(1);
        boolean ok = kitty.group(2).equals("OK");
        if (deadline != 0 && Integer.toString(query).equals(identity)) {
            supported = ok;
            if (!supported) {
                reject("query rejected");
            }
        } else if (!ok) {
            for (int owned : resident.values()) {
                if (Integer.toString(owned).equals(identity)) {
                    reject("placement rejected");
                    break;
                }
            }
        }
    }

    private void accept() {
        deadline = 0;
        metrics = cell;
        refresh = true;
        reason = "ready";
    }

    private void geometry(Matcher geometry) {
        int height = Integer.parseInt(geometry.group(2));
        int width = Integer.parseInt(geometry.group(3));
        if (geometry.group(1).equals("4")) {
            pixelReply = true;
            if (height % profile.rows() != 0 || width % (profile.columns() + 1) != 0) {
                reject("inexact geometry");
                return;
            }
            height /= profile.rows();
            width /= profile.columns() + 1;
        } else {
            cellReply = true;
        }
        if (width > 256 || height > 256 || cell != null && (cell.width() != width || cell.height() != height)) {
            reject("invalid geometry");
            return;
        }
        cell = new Raster.Metrics(width, height, protocol == Raster.Protocol.ITERM2);
    }

    private void reject(String message) {
        reason = message;
        deadline = 0;
        metrics = null;
        refresh = true;
        failed = true;
    }

    boolean refresh() {
        boolean result = refresh;
        refresh = false;
        return result;
    }

    String status() {
        return resident.isEmpty() ? "CHARACTER_ONLY: " + reason : protocol.name();
    }

    List<Rect> reconcile(List<Placement> proposed) throws IOException {
        if (proposed.size() > 4) {
            throw new IllegalArgumentException("Excess native placements");
        }
        List<Rect> dirty = new ArrayList<>();
        skipped.removeIf(item -> proposed.stream().noneMatch(item::matches));
        pending.clear();
        clearPrepared();
        int remaining = FRAME_LIMIT;
        for (Map.Entry<Placement, Integer> entry : resident.entrySet()) {
            if (metrics != null && proposed.contains(entry.getKey())) {
                pending.put(entry.getKey(), entry.getValue());
            } else {
                remove(entry.getValue());
                if (protocol != Raster.Protocol.KITTY) {
                    erase(entry.getKey().box());
                }
                dirty.add(entry.getKey().box());
            }
        }
        if (metrics != null) {
            for (Placement placement : proposed) {
                if (pending.containsKey(placement) || skipped.stream().anyMatch(item -> item.matches(placement))) {
                    continue;
                }
                Rect box = placement.box();
                if (box.y() + box.height() >= profile.rows() || box.x() + box.width() > profile.columns()
                        || (long) box.width() * metrics.width() != placement.raster().width()
                        || (long) box.height() * metrics.height() != placement.raster().height()
                        || id == Integer.MAX_VALUE) {
                    reason = "unsafe edge or identifier limit";
                    continue;
                }
                encodes++;
                byte[] operation = encode(placement);
                if (operation == null || operation.length > remaining) {
                    reason = "operation limit";
                    skipped.add(new Skipped(new java.lang.ref.WeakReference<>(placement.raster()), box));
                    continue;
                }
                remaining -= operation.length;
                prepared.add(operation);
                preparedBytes += operation.length;
                pending.put(placement, id);
            }
        }
        retiring = !dirty.isEmpty();
        return List.copyOf(dirty);
    }

    private byte[] encode(Placement placement) {
        if (preparedBytes > OUTPUT_LIMIT - ENCODER_LIMIT) {
            return null;
        }
        scratch = ENCODER_LIMIT;
        outputPeak = Math.max(outputPeak, preparedBytes + scratch);
        try {
            return GraphicsEncoder.encode(protocol, placement.raster(), placement.box(), ++id);
        } finally {
            scratch = 0;
        }
    }

    private void clearPrepared() {
        prepared.clear();
        preparedBytes = 0;
    }

    int snapshotBytes() {
        return resident.size() * SNAPSHOT_LIMIT;
    }

    int snapshotPeak() {
        return snapshotPeak;
    }

    int outputBytes() {
        return preparedBytes + scratch;
    }

    int outputPeak() {
        return outputPeak;
    }

    private void erase(Rect box) throws IOException {
        // Only a verified alternate-screen profile can rely on overwrite removal.
        output.write("\033[0m".getBytes(US_ASCII));
        for (int y = box.y(); y < box.y() + box.height(); y++) {
            String row = "\033[" + (y + 1) + ";" + (box.x() + 1) + "H" + " ".repeat(box.width());
            output.write(row.getBytes(US_ASCII));
        }
    }

    private void remove(int owned) throws IOException {
        if (protocol == Raster.Protocol.KITTY) {
            output.write(GraphicsEncoder.delete(owned));
        }
    }

    boolean place() throws IOException {
        for (byte[] operation : prepared) {
            output.write(operation);
            transfers++;
            bytes += operation.length;
        }
        if (prepared.isEmpty() && resident.equals(pending)) {
            pending.clear();
        }
        return !prepared.isEmpty();
    }

    void commit() {
        if (pending.isEmpty() && prepared.isEmpty() && !resident.isEmpty() && !retiring) {
            return;
        }
        retiring = false;
        resident.clear();
        resident.putAll(pending);
        snapshotPeak = Math.max(snapshotPeak, snapshotBytes());
        pending.clear();
        clearPrepared();
    }

    void retire() throws IOException {
        retiring = false;
        uncertain.clear();
        uncertain.addAll(resident.values());
        for (int owned : pending.values()) {
            if (!uncertain.contains(owned)) {
                uncertain.add(owned);
            }
        }
        try {
            for (int owned : uncertain) {
                remove(owned);
            }
        } finally {
            resident.clear();
            pending.clear();
            clearPrepared();
            skipped.clear();
            uncertain.clear();
        }
    }

    long encodes() {
        return encodes;
    }

    long transfers() {
        return transfers;
    }

    long bytes() {
        return bytes;
    }
}
