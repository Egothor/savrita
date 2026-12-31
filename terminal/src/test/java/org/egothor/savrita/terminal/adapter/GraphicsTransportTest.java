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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Raster;
import org.egothor.savrita.render.RasterScreen.Placement;
import org.egothor.savrita.terminal.Screen;
import org.junit.jupiter.api.Test;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.*;

class GraphicsTransportTest {
    private final ByteArrayOutputStream wire = new ByteArrayOutputStream();
    private final KeyDecoder decoder = new KeyDecoder(true);
    private final Screen.Profile profile = new Screen.Profile(79, 24, false, Palette.RGB);
    private final Rect box = new Rect(2, 1, 1, 1);
    private final Raster image = new Raster(10, 20, new int[200], null);
    private final Placement placement = new Placement(image, box);

    private GraphicsTransport start(GraphicsPolicy policy, Map<String, String> environment) {
        GraphicsTransport transport = new GraphicsTransport(wire, policy, environment);
        transport.initialize(profile);
        decoder.graphics(transport);
        assertNull(transport.metrics());
        return transport;
    }

    private String query() {
        Matcher id = Pattern.compile("a=q,i=([0-9]+)").matcher(wire.toString(US_ASCII));
        assertTrue(id.find());
        return "\033_Gi=" + id.group(1) + ";OK\033\\";
    }

    private void reply(String sequence) {
        for (char ch : sequence.toCharArray()) {
            assertNull(decoder.accept(ch));
        }
    }

    private void input(String sequence, Screen.Input expected) {
        List<Screen.Input> events = new ArrayList<>();
        for (char unit : sequence.toCharArray()) {
            Screen.Input event = decoder.accept(unit);
            if (event != null) {
                events.add(event);
            }
        }
        assertEquals(List.of(expected), events);
    }

    @Test
    void incompleteEvidenceTimesOutWithoutRetryOrLatePromotion() {
        for (String partial : List.of("\033[6;20;10t", "\033[4;480;800t", "")) {
            wire.reset();
            GraphicsTransport transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
            int sent = wire.size();
            reply(query() + partial);
            assertNull(transport.metrics());
            long deadline = transport.probeDeadline();
            transport.expire(deadline - 1);
            assertEquals(1, transport.remaining(deadline - 1));
            transport.expire(deadline);
            assertTrue(transport.status().contains("timeout"));
            reply(query() + "\033[6;20;10t\033[4;480;800t");
            assertNull(transport.metrics());
            assertFalse(transport.refresh());
            assertEquals(sent, wire.size());
        }
    }

    @Test
    void ignoresUnsolicitedReportsWithoutQueryingOrDispatchingCommands() {
        GraphicsTransport transport = new GraphicsTransport(wire, GraphicsPolicy.AUTO,
                Map.of("TERM", "xterm-256color"));
        transport.initialize(profile);
        decoder.graphics(transport);
        reply("\033[?63;1;2;4;6;9;15;17;22;28c\033[6;20;10t\033[4;480;800t");
        reply("\033_Gi=1;OK\033\\");
        input("\033[11~", new Screen.Input(Screen.Key.FUNCTION, "F1"));
        assertEquals(0, wire.size());
        assertFalse(transport.refresh());
        assertNull(transport.metrics());
    }

    @Test
    void interleavesLegitimateInputWithMalformedOversizedAndDuplicateResponses() {
        GraphicsTransport transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        String query = query();
        String oversized = query.replace("OK", "X".repeat(129) + "\021\033q");
        reply(oversized);
        input("\033OP", new Screen.Input(Screen.Key.FUNCTION, "F1"));
        reply("\033[6;" + "9".repeat(40) + "t\033[4;0;800t");
        input("\033m", new Screen.Input(Screen.Key.MNEMONIC, "m"));
        reply("\033_Gi=99999999999;OK\033\\\033[6;20;10t\033[6;20;10t");
        input("\033[<0;2;3M", new Screen.Input(Screen.Key.CLICK, 1, 2));
        input("\033[<0;2;3m", new Screen.Input(Screen.Key.RELEASE, 1, 2));
        reply("\033[4;480;800t");
        input("\033[200~alpha\021beta\033[201~", new Screen.Input(Screen.Key.PASTE_TEXT, "alpha?beta"));
        assertNull(transport.metrics());
        input("\007", new Screen.Input(Screen.Key.CONTROL, "g"));
        reply(query + query);
        assertEquals(new Raster.Metrics(10, 20, false), transport.metrics());
        assertTrue(transport.refresh());
        reply(query + "\033[4;480;800t");
        assertFalse(transport.refresh());
        assertNull(decoder.accept('\033', 0));
        assertEquals(new Screen.Input(Screen.Key.ESCAPE), decoder.expire(150_000_000L));
        assertNull(decoder.expire(150_000_000L));
    }

    @Test
    void treatsApparentRepliesInsideBracketedPasteAsTextOnly() {
        GraphicsTransport transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        String controls = query() + "\033[6;20;10t\033[4;480;800t";
        input("\033[200~" + controls + "\033[201~",
                new Screen.Input(Screen.Key.PASTE_TEXT, controls.replace('\033', '?')));
        assertNull(transport.metrics());
        assertFalse(transport.refresh());
        reply(controls);
        assertEquals(new Raster.Metrics(10, 20, false), transport.metrics());
    }

    @Test
    void ignoresMismatchedResponseEnvelopesAndRejectsNegativeEvidence() {
        GraphicsTransport transport = start(GraphicsPolicy.AUTO, Map.of("TERM", "xterm-256color"));
        String device = "?63;1;2;4;6;9;15;17;22;28c";
        reply("\033_" + device + "\033\\\033[6;20;10t\033[4;480;800t");
        assertNull(transport.metrics());
        reply("\033[" + device);
        assertNotNull(transport.metrics());
        wire.reset();
        transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        String query = query();
        reply(query + "\033_6;20;10t\033\\\033_4;480;800t\033\\");
        assertNull(transport.metrics());
        reply(query.replace("OK", "EINVAL") + "\033[6;20;10t\033[4;480;800t");
        assertNull(transport.metrics());
        assertTrue(transport.status().contains("rejected"));
    }

    @Test
    void handlesFragmentationWithinDeadlineAndSuppressesLateSuffixes() {
        GraphicsTransport transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        long deadline = transport.probeDeadline();
        long early = deadline - 280_000_000L;
        for (char unit : "\033[6;".toCharArray()) {
            assertNull(decoder.accept(unit, early));
        }
        long later = deadline - 20_000_000L;
        assertNull(decoder.expire(later));
        for (char unit : ("20;10t" + query() + "\033[4;480;800t").toCharArray()) {
            assertNull(decoder.accept(unit, later));
        }
        assertEquals(new Raster.Metrics(10, 20, false), transport.metrics());
        reply("\033[4;480;");
        assertNull(decoder.expire(System.nanoTime() + 200_000_000L));
        reply("800t");
        reply("\033_Gi=42;");
        assertNull(decoder.expire(System.nanoTime() + 6_000_000_000L));
        reply("OK\033\\");
        input("\033OP", new Screen.Input(Screen.Key.FUNCTION, "F1"));
    }

    @Test
    void preservesTheNextControlSequenceAfterAnAbandonedReply() {
        GraphicsTransport transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        reply("\033[6;20;");
        input("\033OP", new Screen.Input(Screen.Key.FUNCTION, "F1"));
        reply("\033[4;480;");
        assertNull(decoder.expire(transport.probeDeadline() + 200_000_000L));
        input("\033[200~text\033[201~", new Screen.Input(Screen.Key.PASTE_TEXT, "text"));
        assertNull(transport.metrics());
        reply("\033[?63;");
        input("\033x", new Screen.Input(Screen.Key.MNEMONIC, "x"));
        reply("\033[4;480;");
        reply("\033[6;20;10t\033[4;480;800t" + query());
        assertNotNull(transport.metrics());
    }

    @Test
    void rejectsStaleQueryAfterGeometryGenerationChanges() throws IOException {
        GraphicsTransport transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        String previous = query();
        transport.reset(new Screen.Profile(71, 22, false, Palette.RGB));
        wire.reset();
        assertNull(transport.metrics());
        String current = query();
        assertNotEquals(previous, current);
        reply(previous + "\033[6;20;10t\033[4;440;720t");
        assertNull(transport.metrics());
        reply(current);
        assertEquals(new Raster.Metrics(10, 20, false), transport.metrics());
    }

    @Test
    void suppressesProbesWithoutVerifiedProfileOrWithCharacterOnly() {
        start(GraphicsPolicy.CHARACTER_ONLY, Map.of("TERM", "xterm-kitty"));
        start(GraphicsPolicy.AUTO, Map.of());
        start(GraphicsPolicy.ITERM2, Map.of("TERM", "xterm-256color"));
        start(GraphicsPolicy.AUTO, Map.of("TERM", "xterm-kitty", "TMUX", "session"));
        start(GraphicsPolicy.AUTO, Map.of("TERM", "xterm-kitty", "SSH_CONNECTION", "remote"));
        start(GraphicsPolicy.ITERM2, Map.of("TERM", "xterm-256color", "KONSOLE_VERSION", "250400"));
        assertEquals(0, wire.size());
    }

    @Test
    void selectsQualifiedProfilesOnlyAfterPositiveEvidence() {
        GraphicsTransport kitty = start(GraphicsPolicy.AUTO, Map.of("TERM", "xterm-kitty"));
        reply("\033[6;20;10t\033[4;480;800t");
        assertNull(kitty.metrics());
        reply(query());
        assertEquals(new Raster.Metrics(10, 20, false), kitty.metrics());
        wire.reset();
        GraphicsTransport sixel = start(GraphicsPolicy.AUTO, Map.of("TERM", "xterm-256color"));
        reply("\033[?63;1;2;4;6;9;15;17;22;28c\033[6;20;10t\033[4;480;800t");
        assertEquals(new Raster.Metrics(10, 20, false), sixel.metrics());
        wire.reset();
        Map<String, String> konsole = Map.of("TERM", "xterm-256color", "KONSOLE_VERSION", "261200");
        GraphicsTransport inline = start(GraphicsPolicy.AUTO, konsole);
        reply("\033[6;14;7t\033[4;336;560t");
        assertNull(inline.metrics());
        reply("\033[?62;1;4c");
        assertEquals(new Raster.Metrics(7, 14, true), inline.metrics());
        wire.reset();
        GraphicsTransport unknown = start(GraphicsPolicy.ITERM2, konsole);
        reply("\033[?63;1;2;4;6;9;15;17;22;28c\033[6;14;7t\033[4;336;560t");
        assertNull(unknown.metrics());
        assertTrue(unknown.status().contains("unverified"));
    }

    @Test
    void correlatesFragmentedKittyAndRejectsLateAndInconsistentReplies() {
        GraphicsTransport transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        String query = query();
        reply("\033_Gi=0;OK\033\\\033[6;20;10t\033[4;480;800t");
        assertNull(transport.metrics());
        reply(query);
        assertEquals(new Raster.Metrics(10, 20, false), transport.metrics());
        assertTrue(transport.refresh());
        reply(query);
        assertFalse(transport.refresh());
        wire.reset();
        transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        reply(query());
        reply("\033[6;20;10t\033[4;480;880t");
        assertNull(transport.metrics());
        wire.reset();
        transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        transport.expire(System.nanoTime() + 400_000_000L);
        reply(query());
        reply("\033[6;20;10t\033[4;480;800t");
        assertNull(transport.metrics());
    }

    @Test
    void preservesKeysAndContainsLateCapabilitySuffixes() {
        GraphicsTransport transport = start(GraphicsPolicy.SIXEL, Map.of("TERM", "xterm-256color"));
        reply("\033[?63;1;2;4;6;9;15;17;22;28c\033[6;20;10t\033[4;480;800t");
        assertEquals(new Raster.Metrics(10, 20, false), transport.metrics());
        reply("\033[6;");
        assertNull(decoder.expire(System.nanoTime() + 200_000_000L));
        reply("20;10t");
        reply("\033_G" + "a".repeat(300) + "\033\\");
        reply("\033O");
        assertEquals(Screen.Key.FUNCTION, decoder.accept('P').key());
        reply("\033");
        assertEquals(Screen.Key.MNEMONIC, decoder.accept('m').key());
        assertEquals(Screen.Key.CONTROL, decoder.accept((char) 7).key());
        reply("\033[<0;2;3");
        assertEquals(Screen.Key.CLICK, decoder.accept('M').key());
    }

    @Test
    void retiresOwnedPlacementsAndSkipsUnchangedTransfers() throws IOException {
        GraphicsTransport transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        reply(query());
        reply("\033[6;20;10t\033[4;480;800t");
        wire.reset();
        assertTrue(transport.reconcile(List.of(placement)).isEmpty());
        assertTrue(transport.place());
        transport.commit();
        int placed = wire.size();
        assertTrue(transport.reconcile(List.of(placement)).isEmpty());
        assertFalse(transport.place());
        assertEquals(placed, wire.size());
        assertEquals(1, transport.encodes());
        assertEquals(1, transport.transfers());
        assertEquals(placed, transport.bytes());
        assertEquals(List.of(box), transport.reconcile(List.of()));
        assertFalse(transport.place());
        transport.commit();
        assertTrue(wire.toString(US_ASCII).contains("a=d,d=I,i="));
        assertThrows(IllegalArgumentException.class, () -> transport.reconcile(
                List.of(placement, placement, placement, placement, placement)));
    }

    @Test
    void enforcesAggregateAllowanceAndRetiresOnlyOwnedIds() throws IOException {
        GraphicsTransport transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        reply(query());
        reply("\033[6;40;40t\033[4;960;3200t");
        Raster large = new Raster(800, 400, new int[320_000], null);
        List<Placement> images = List.of(
                new Placement(large, new Rect(0, 0, 20, 10)),
                new Placement(large, new Rect(20, 0, 20, 10)),
                new Placement(large, new Rect(40, 0, 20, 10)),
                new Placement(large, new Rect(0, 10, 20, 10)));
        wire.reset();
        transport.reconcile(images);
        assertTrue(transport.place());
        transport.commit();
        assertEquals(3, transport.transfers());
        assertTrue(transport.bytes() <= 4L << 20);
        assertTrue(transport.reconcile(images).isEmpty());
        assertFalse(transport.place());
        assertEquals(4, transport.encodes());
        assertEquals(3, transport.reconcile(List.of()).size());
        transport.commit();
        assertEquals(3, wire.toString(US_ASCII).split("a=d,d=I", -1).length - 1);
    }

    @Test
    void boundsFourPrecedingSnapshotsAndReplacementScratchBeforeFlush() throws IOException {
        GraphicsTransport transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        reply(query());
        reply("\033[6;40;40t\033[4;960;3200t");
        List<Placement> previous = new ArrayList<>();
        List<Placement> replacement = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            previous.add(new Placement(new Raster(400, 400, new int[160_000], null),
                    new Rect(10 * i, 0, 10, 10)));
            replacement.add(new Placement(new Raster(800, 400, new int[320_000], null),
                    new Rect(20 * i % 60, i == 3 ? 0 : 10, 20, 10)));
        }
        transport.reconcile(previous);
        assertTrue(transport.place());
        transport.commit();
        assertEquals(24 << 20, transport.snapshotBytes());
        assertEquals(0, transport.outputBytes());
        assertEquals(4, transport.reconcile(replacement).size());
        assertEquals(24 << 20, transport.snapshotBytes());
        assertTrue(transport.outputBytes() > 3 << 20);
        assertTrue(transport.outputBytes() <= 4 << 20);
        assertEquals(8, transport.encodes());
        assertEquals(transport.outputBytes() + (8 << 20), transport.outputPeak());
        assertTrue(transport.outputPeak() <= 12 << 20);
        assertTrue(transport.place());
        transport.commit();
        assertEquals(18 << 20, transport.snapshotBytes());
        assertEquals(24 << 20, transport.snapshotPeak());
        assertEquals(0, transport.outputBytes());
        transport.retire();
        assertEquals(0, transport.snapshotBytes());
        assertEquals(0, transport.outputBytes());
    }

    @Test
    void dropsReservationsEvenWhenPlacementAndCleanupBothFail() throws IOException {
        class FailingOutput extends java.io.OutputStream {
            boolean fail;

            @Override
            public void write(int value) throws IOException {
                if (fail) {
                    throw new IOException("Synthetic transport failure");
                }
                wire.write(value);
            }
        }
        FailingOutput output = new FailingOutput();
        GraphicsTransport transport = new GraphicsTransport(output, GraphicsPolicy.KITTY,
                Map.of("TERM", "xterm-kitty"));
        transport.initialize(profile);
        decoder.graphics(transport);
        transport.metrics();
        reply(query());
        reply("\033[6;20;10t\033[4;480;800t");
        transport.reconcile(List.of(placement));
        transport.place();
        transport.commit();
        Placement other = new Placement(image, new Rect(3, 1, 1, 1));
        transport.reconcile(List.of(placement, other));
        output.fail = true;
        assertThrows(IOException.class, transport::place);
        assertTrue(transport.outputBytes() > 0);
        assertEquals(6 << 20, transport.snapshotBytes());
        assertThrows(IOException.class, transport::retire);
        assertEquals(0, transport.snapshotBytes());
        assertEquals(0, transport.outputBytes());
    }

    @Test
    void handlesPlacementRejectionAndIgnoresUnownedErrors() throws IOException {
        GraphicsTransport transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        reply(query());
        reply("\033[6;20;10t\033[4;480;800t");
        transport.reconcile(List.of(placement));
        transport.place();
        transport.commit();
        Matcher id = Pattern.compile("a=T,[^;]*,i=([0-9]+)").matcher(wire.toString(US_ASCII));
        assertTrue(id.find());
        reply("\033_Gi=0;EINVAL\033\\");
        assertNotNull(transport.metrics());
        reply("\033_Gi=" + id.group(1) + ",p=1;EINVAL\033\\");
        assertNull(transport.metrics());
        assertTrue(transport.refresh());
        assertEquals(List.of(box), transport.reconcile(List.of()));
        transport.commit();
        assertTrue(transport.status().contains("rejected"));
    }

    @Test
    void rejectsUnboundedAndUnfitOperationsBeforeWriting() throws IOException {
        GraphicsTransport transport = start(GraphicsPolicy.KITTY, Map.of("TERM", "xterm-kitty"));
        reply(query());
        reply("\033[6;40;40t\033[4;960;3200t");
        wire.reset();
        Placement large = new Placement(new Raster(1600, 400, new int[640_000], null),
                new Rect(0, 0, 40, 10));
        transport.reconcile(List.of(large, placement));
        assertFalse(transport.place());
        transport.reconcile(List.of(large, placement));
        assertFalse(transport.place());
        assertEquals(1, transport.encodes());
        assertEquals(0, wire.size());
    }
}
