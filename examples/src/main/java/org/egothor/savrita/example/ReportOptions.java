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
import java.util.Set;
import org.egothor.savrita.annotation.*;
import org.egothor.savrita.ui.FieldError;

/**
 * Defines an editable report draft whose limits determine the available units.
 *
 * @param name required name of 1 to 32 UTF-16 units after stripping whitespace
 * @param limited whether to apply a row limit
 * @param rows row count from 0 to 100, positive when a limit is enabled
 * @param unit unit shown only for a positive enabled limit, with pages available from ten rows
 * @param format text or CSV output
 * @param columns up to two columns selected for the report
 * @param notes free-form text displayed in a three-row editor
 */
@Label("report.title")
@Form(title = "Report options", width = 50, height = 16)
record ReportOptions(
        @Page("Report") @Label(value = "report.name", page = "report.page")
        @Input(label = "Name", required = true, max = 32, trim = true) String name,
        @Page("Report") @Group("Limits") @Label(group = "report.limits", mnemonic = true)
        @Check(label = "~Limit rows", kind = CheckKind.TOGGLE) boolean limited,
        @Page("Report") @Group("Limits") @EnabledBy(value = "canLimit", inputs = {"limited", "name"}) @Range(label = "Rows", min = 0, max = 100)
        int rows,
        @Page("Report") @VisibleBy(value = "showUnit", inputs = {"limited", "rows"})
        @Label("report.unit") @Choice(source = "units", inputs = {"rows"}) String unit,
        @Page("Format") @Choice(kind = ChoiceKind.RADIO) Format format,
        @Page("Format") @Choice(kind = ChoiceKind.LIST, maximum = 2) Set<Column> columns,
        @Page("Format") @Memo(rows = 3) String notes) {

    enum Format { TEXT, CSV }
    enum Column { QUEUE, OWNER, PRIORITY }

    static boolean canLimit(boolean limited, String name) {
        return limited && !name.isBlank();
    }

    static boolean showUnit(boolean limited, int rows) {
        return limited && rows > 0;
    }

    static List<String> units(int rows) {
        return rows >= 10 ? List.of("records", "pages") : List.of("records");
    }

    @Validate
    List<FieldError> check() {
        return limited && rows == 0 ? List.of(new FieldError("rows", "Choose at least one row")) : List.of();
    }
}
