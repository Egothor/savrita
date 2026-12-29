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

import java.util.List;
import org.egothor.savrita.data.Resources;

/**
 * Shared skins and safe read-state labels for the workbench and G3 fixture.
 * The status display distinguishes a retained stale value from a successful empty string.
 */
final class Presentation {
    private Presentation() {}

    static final List<String> SKINS = List.of(
            """
            :root { color: #e0e9f2; background-color: #10151c; --main: #10151c; --side: #34495e }
            .main { background-color: var(--main) }
            .side { background-color: var(--side) }
            .info { background-color: #152534 }
            """,
            """
            :root { color: #102030; background-color: #f7fbff }
            .main { background-color: white }
            .side { background-color: #a7c7df; padding: 1 }
            .info { background-color: #e5e9ef }
            """,
            ":root { color: #f4f4f4; background-color: #161d28 } split { separation: line }");
    static final String RETRO = """
            :root { color: #ffffff; background-color: #0000aa }
            .main { background-color: #0000aa; color: #ffffff }
            .side { background-color: #00546d; color: #ffffff }
            .info { background-color: #003e9a; color: #ffffff }
            .header { color: #000000; background-color: #b8d5df; font-weight: bold }
            .menubar { color: #000000; background-color: #cccccc }
            .popup { color: #000000; background-color: #cecece; shadow: true }
            .popup:focus { reverse: false }
            .menuItem { color: #000000; background-color: #cecece }
            .menuItem:focus { color: #ffffff; background-color: #0000aa; reverse: false }
            .window { background-color: #0044bb; color: #ffffff; border-color: #ffffff; shadow: true }
            .window:disabled { color: #cccccc; border-color: #a9b5ce; dim: false }
            .caption:selected { font-weight: bold }
            .caption:disabled { color: #c4cce1; dim: false }
            .frameControl:selected { color: #00df86 }
            .dialogControl:selected { color: #006543 }
            .dialog { color: #000000; background-color: #d7d7d7; border-color: #454545; shadow: true }
            .shadow { background-color: #060c1a; color: #acb7c9 }
            .buttonShadow { background-color: black }
            .button { background-color: #006543; color: #ffffff; shadow: true }
            .button:focus { background-color: #00c472; color: #000000; font-weight: bold }
            .button:pressed { background-color: #003c29; color: #ffffff; font-weight: bold }
            .button:disabled { background-color: #536f71; color: #c9d7d7 }
            .actions { shadow: true }
            #settings { separation: adaptive; background-color: #d3e2e4; color: #000000; border-color: #001f54 }
            #General { separation: adaptive }
            #accessPage { separation: adaptive }
            .editable { background-color: #0000aa; color: #ffffff }
            .editable:focus { background-color: #003f78; color: #ffffff; reverse: false }
            .tabs { color: #003d64; font-weight: bold }
            .tab0 { background-color: #174a87; color: #ffffff }
            .tab1 { background-color: #006744; color: #ffffff }
            .tab2 { background-color: #692f7d; color: #ffffff }
            .tab3 { background-color: #873e05; color: #ffffff }
            .tab:selected { background-color: #005db5; color: #ffffff }
            .tab:focus { background-color: #003c76; color: #ffffff; reverse: false }
            .tab:disabled { background-color: #6c7d80; color: #e9eeee }
            .status { background-color: #003f78; color: #ffffff }
            .footer { background-color: #cccccc; color: #000000 }
            .shortcut { background-color: #cccccc; color: #000000; font-weight: normal }
            .shortcutKey { color: #990000; font-weight: bold }
            .shortcut:disabled { color: #666666; dim: false; font-weight: normal }
            .clock { color: #001a69; background-color: #cccccc }
            .record:focus { background-color: #00b3ac; color: #000000; reverse: false }
            .record:selected { background-color: #155761; color: #ffffff }
            .columnHeader { background-color: #c4d2da; color: #000000 }
            .option:focus { background-color: #006442; color: #ffffff; reverse: false }
            .option:selected { background-color: #0000aa; color: #ffffff }
            .toggle { background-color: #b8d5df; color: #001b36 }
            .toggle:selected { background-color: #005f46; color: #ffffff }
            .toggle:focus { background-color: #0000aa; color: #ffffff; reverse: false }
            .track { background-color: #002f67; color: #b4e1f1 }
            .thumb { color: #00dfd4; font-weight: bold }
            .error { color: #8b0000 }
            :error { color: #8b0000 }
            """;

    static final String WORKBENCH = """
            :root { color: #e1edf9; background-color: #101b31; --main: #122541; --side: #155561 }
            .main { background-color: var(--main) }
            .side { background-color: var(--side) }
            .info { background-color: #344f70 }
            .main:focus { background-extent: box; background-color: var(--main); color: #e1edf9; font-weight: normal }
            .info:focus { background-extent: box; background-color: #344f70; color: #e1edf9; font-weight: normal }
            .side:focus { background-extent: box; background-color: var(--side); color: #e1edf9; font-weight: normal }
            .header { color: #ffffff; background-color: #17469a; font-weight: bold }
            .menubar { color: #052034; background-color: #0c828d }
            .popup { color: #e4faff; background-color: #215570 }
            .popup:focus { background-extent: box; color: #e4faff; background-color: #215570; font-weight: normal }
            .menuItem { color: #e4faff; background-color: #215570; font-weight: normal }
            .window { background-color: #243855; border-style: line; border-color: #6588ac }
            .window:selected { color: #172f49; background-color: #fff7e2; border-color: #526880; font-weight: normal }
            .caption:selected { color: #172f49; font-weight: bold }
            .caption:disabled { color: #c9d6ec; dim: false }
            .frameControl:selected { color: #006a57 }
            .window:disabled { border-color: #7185a6; dim: false }
            .dialog { color: #34284b; background-color: #fff3d3; border-style: line; border-color: #715629 }
            .footer { color: #e4ecfc; background-color: #203d60 }
            .bar { color: #155467; background-color: #83d8c8 }
            .secondaryBar { color: #b56122; background-color: #ffda8b }
            .markedDay { background-color: #ffe4a0; color: #753b14; font-weight: bold }
            .markedDay:focus { background-extent: box; background-color: #63d8ca; color: #122541 }
            .markedDay:selected { background-color: #17668a; color: #ffffff }
            .day:focus { background-extent: box; color: #122541; background-color: #63d8ca }
            .day:selected { color: #ffffff; background-color: #17668a }
            .logo { color: #17668a; font-weight: bold }
            .clock { color: #ffe39c; background-color: #203d60; font-weight: bold }
            .shortcut { color: #e4ecfc; background-color: #203d60; font-weight: normal }
            .shortcutKey { color: #ffcc62; font-weight: bold }
            .shortcut:disabled { color: #8b9bb1; dim: true; font-weight: normal }
            .button { background-color: #17668a; color: #ffffff; font-weight: bold }
            .button:focus { background-extent: box; background-color: #ffcc62; color: #162640 }
            .button:pressed { background-color: #a05513; color: #ffffff; font-weight: bold }
            .button:disabled { background-color: #34495e; color: #8f9daa }
            .columnHeader { background-color: #234465; color: #ecf5ff; font-weight: bold }
            .record { font-weight: normal }
            .record:focus { background-extent: box; color: #071d2c; background-color: #65e2cf; font-weight: bold }
            .record:selected { background-color: #37648d; color: #ffffff }
            .option { background-color: transparent; font-weight: normal }
            .option:focus { background-extent: text; background-color: #67dfcc; color: #071d2c }
            .option:selected { background-extent: text; background-color: #355879; color: #ffde93 }
            .menuItem:focus { background-extent: box; background-color: #fbd477; color: #172941 }
            .toggle { background-color: #dceaf2; color: #183c50 }
            .toggle:selected { background-color: #17668a; color: #ffffff; font-weight: bold }
            .toggle:focus { background-extent: box; background-color: #ffcc62; color: #162640; font-weight: bold }
            .toggle:disabled { background-color: #dae0e5; color: #536579 }
            .track { background-color: #172942; color: #7999b6 }
            .thumb { color: #63e3e3; font-weight: bold }
            .editable { background-extent: text; background-color: #dceaf2; color: #183c50 }
            .disabled { color: #8dabc4; dim: true }
            .notice { color: #78ebcd }
            .warning { color: #ffcd67 }
            .error { color: #9c1733 }
            :error { color: #9c1733 }
            .success { color: #79e7b5 }
            .status { background-color: #17364b; color: #8bdacf }
            .tabs { color: #17668a; font-weight: bold }
            .tab0 { background-color: #184676; color: #ffffff }
            .tab1 { background-color: #20675d; color: #ffffff }
            .tab2 { background-color: #644784; color: #ffffff }
            .tab3 { background-color: #874720; color: #ffffff }
            .tab:selected { background-color: #17668a; color: #ffffff }
            .tab:focus { background-extent: box; background-color: #172f49; color: #ffffff }
            .tab:disabled { color: #657f98; dim: true }
            .editable:focus { background-extent: text; color: #11233d; background-color: #74dfdd; reverse: false; font-weight: bold }
            .fieldValue.part:focus { background-extent: text; color: #11233d; background-color: #74dfdd; reverse: false; font-weight: bold }
            .memo.part:focus { background-extent: text; color: #11233d; background-color: #74dfdd; reverse: false; font-weight: bold }
            :selected { color: #ffda8b }
            :disabled { color: #8dabc4 }
            """;
    private static final String DISPLAY = """
            .source { background-color: #122541; color: #e1edf9 }
            .source:focus { background-extent: box; background-color: #122541; color: #e1edf9; font-weight: normal }
            .syntaxKeyword { color: #5bdbe5; font-weight: bold }
            .syntaxString { color: #ffce65 }
            .syntaxNumber { color: #e787fa }
            .syntaxComment { color: #84cc88 }
            .waveSlope { color: #004958; background-color: #b7e9ed; font-weight: bold }
            .wavePeak { color: #122541; background-color: #ffcc62; font-weight: bold }
            """;
    static final String FOCUS = """
            .fieldValue.part:focus { reverse: true }
            .memo.part:focus { reverse: true }
            .record:focus { reverse: true }
            .option:focus { reverse: true }
            .menuItem:focus { reverse: true }
            .tab:focus { reverse: true }
            .button:focus { reverse: true }
            .day:focus { reverse: true }
            .markedDay:focus { reverse: true }
            """;
    static final String STATES = DISPLAY + """
            .comboArrow { background-color: #175a79; color: #ffffff; reverse: false }
            .comboArrow:focus { background-extent: box; background-color: #ffcc62; color: #162640; reverse: false }
            :pressed { reverse: true; font-weight: bold }
            :selected { font-weight: bold }
            :disabled { dim: true }
            :loading { font-weight: bold }
            :error { font-weight: bold }
            :stale { dim: true }
            """;

    static String display(Resources.Snapshot<String> snapshot) {
        String text = snapshot.state().name();
        if (snapshot.problem() != null) {
            text += " " + snapshot.problem();
        }
        if (snapshot.value() != null) {
            text += snapshot.stale() ? " (stale) " : " ";
            text += snapshot.value().isEmpty() ? "(empty)" : snapshot.value();
        }
        return text;
    }
}
