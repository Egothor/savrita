# Widget gallery

Compare Java 2D drawings and images in the [visual graphics gallery](graphics.md#visual-graphics-gallery). The [interactive example](graphics.md#try-the-gallery) also supports headless capture.

Launch [Example](examples.md#explore-the-demonstration) from the checkout. Its Workbench opens WidgetGallery through **Display → Widget gallery**. These captures come from that session. The main gallery images show the same 64 × 18-cell window at different scroll positions. Savrita produced the SVG with the production frame exporter. The images here are lossless raster exports of that output.

Use **Dark** (Modern Dark), **Light** (Modern Light) or **Retro** to compare palettes. **ASCII** uses Modern Dark with the ASCII character policy. The typography belongs to the screenshot renderer. A physical terminal supplies its own font and palette.

To reproduce the examples, [run the workbench](examples.md#explore-the-demonstration), open **Display → Widget gallery**, then use Tab, Space and Page Up or Page Down. Press Alt+Y and open **Appearance** to change the theme and glyph catalogue. See [control states](widgets/states.md) for before-and-after comparisons. Use the [widget reference](widgets/index.md) for the controls and configuration behind each example.

## Documents

Open **Display → Documents**. The editor marks the unsaved change and the log highlights a literal match. See the [editing and file guide](documents.md).

=== "Modern Dark"

    ![Editor selection and log search](assets/screens/documents/dark-selection.webp){ loading=lazy }

    ![Following the log](assets/screens/documents/dark-follow.webp){ loading=lazy }

    ![Open a file](assets/screens/documents/dark-open.webp){ loading=lazy }

    ![Choose a destination](assets/screens/documents/dark-save-as.webp){ loading=lazy }

    ![Overwrite confirmation](assets/screens/documents/dark-overwrite.webp){ loading=lazy }

    ![Save, discard or cancel](assets/screens/documents/dark-dirty.webp){ loading=lazy }

    ![Invalid filename](assets/screens/documents/dark-invalid.webp){ loading=lazy }

    ![Document ruler with left, center and right tab stops](assets/screens/documents/dark-ruler.webp){ loading=lazy }

=== "Modern Light"

    ![Editor selection and log search](assets/screens/documents/light-selection.webp){ loading=lazy }

    ![Following the log](assets/screens/documents/light-follow.webp){ loading=lazy }

    ![Open a file](assets/screens/documents/light-open.webp){ loading=lazy }

    ![Choose a destination](assets/screens/documents/light-save-as.webp){ loading=lazy }

    ![Overwrite confirmation](assets/screens/documents/light-overwrite.webp){ loading=lazy }

    ![Save, discard or cancel](assets/screens/documents/light-dirty.webp){ loading=lazy }

    ![Invalid filename](assets/screens/documents/light-invalid.webp){ loading=lazy }

    ![Document ruler with left, center and right tab stops](assets/screens/documents/light-ruler.webp){ loading=lazy }

=== "Retro"

    ![Editor selection and log search](assets/screens/documents/retro-selection.webp){ loading=lazy }

    ![Following the log](assets/screens/documents/retro-follow.webp){ loading=lazy }

    ![Open a file](assets/screens/documents/retro-open.webp){ loading=lazy }

    ![Choose a destination](assets/screens/documents/retro-save-as.webp){ loading=lazy }

    ![Overwrite confirmation](assets/screens/documents/retro-overwrite.webp){ loading=lazy }

    ![Save, discard or cancel](assets/screens/documents/retro-dirty.webp){ loading=lazy }

    ![Invalid filename](assets/screens/documents/retro-invalid.webp){ loading=lazy }

    ![Document ruler with left, center and right tab stops](assets/screens/documents/retro-ruler.webp){ loading=lazy }

=== "ASCII and mono"

    ![Editor selection and log search](assets/screens/documents/ascii-selection.webp){ loading=lazy }

    ![Following the log](assets/screens/documents/ascii-follow.webp){ loading=lazy }

    ![Open a file](assets/screens/documents/ascii-open.webp){ loading=lazy }

    ![Choose a destination](assets/screens/documents/ascii-save-as.webp){ loading=lazy }

    ![Overwrite confirmation](assets/screens/documents/ascii-overwrite.webp){ loading=lazy }

    ![Save, discard or cancel](assets/screens/documents/ascii-dirty.webp){ loading=lazy }

    ![Invalid filename](assets/screens/documents/ascii-invalid.webp){ loading=lazy }

    ![Document ruler with left, center and right tab stops](assets/screens/documents/ascii-ruler.webp){ loading=lazy }

![Narrow document window](assets/screens/documents/dark-narrow.webp){ loading=lazy }

## Rich text, preview and help

Open **Display → Documents**. Press **F8** to preview the current source, or choose **Edit → Markdown preview**. Escape returns to the editor. Press **F1** for context help. Type **/** to search and **[** or **]** to revisit topics. The [standalone report example](rich-example.md) shows how the application supplies content and handles links.

=== "Modern Dark"

    ![Programmatic report with a focused link](assets/screens/documents/dark-rich.webp){ loading=lazy }

    ![Markdown preview over the plain text source](assets/screens/documents/dark-preview.webp){ loading=lazy }

    ![Contextual help for the editor](assets/screens/documents/dark-help.webp){ loading=lazy }

    ![Help search results for report](assets/screens/documents/dark-results.webp){ loading=lazy }

    ![Report log topic reached through a link](assets/screens/documents/dark-history.webp){ loading=lazy }

=== "Modern Light"

    ![Programmatic report with a focused link](assets/screens/documents/light-rich.webp){ loading=lazy }

    ![Markdown preview over the plain text source](assets/screens/documents/light-preview.webp){ loading=lazy }

    ![Contextual help for the editor](assets/screens/documents/light-help.webp){ loading=lazy }

    ![Help search results for report](assets/screens/documents/light-results.webp){ loading=lazy }

    ![Report log topic reached through a link](assets/screens/documents/light-history.webp){ loading=lazy }

=== "Retro"

    ![Programmatic report with a focused link](assets/screens/documents/retro-rich.webp){ loading=lazy }

    ![Markdown preview over the plain text source](assets/screens/documents/retro-preview.webp){ loading=lazy }

    ![Contextual help for the editor](assets/screens/documents/retro-help.webp){ loading=lazy }

    ![Help search results for report](assets/screens/documents/retro-results.webp){ loading=lazy }

    ![Report log topic reached through a link](assets/screens/documents/retro-history.webp){ loading=lazy }

=== "ASCII and mono"

    ![Programmatic report with a focused link](assets/screens/documents/ascii-rich.webp){ loading=lazy }

    ![Markdown preview over the plain text source](assets/screens/documents/ascii-preview.webp){ loading=lazy }

    ![Contextual help for the editor](assets/screens/documents/ascii-help.webp){ loading=lazy }

    ![Help search results for report](assets/screens/documents/ascii-results.webp){ loading=lazy }

    ![Report log topic reached through a link](assets/screens/documents/ascii-history.webp){ loading=lazy }

![A narrow preview with wrapped text and a table](assets/screens/documents/dark-narrow-preview.webp){ loading=lazy }

## Workbench and windows

Open the system heading with **Alt+Y**. Choose a theme in **Appearance** or open **Glyph set** within it to change the symbols independently. Next and Previous follow window creation order. Maximize and Restore act on the current window when available. Close and Exit request confirmation. A modal prevents interaction with underlying windows.

=== "System menu"

    ![System commands in the workbench](assets/screens/parts/system.webp){ loading=lazy }

=== "System clipboard"

    ![The enabled system clipboard command and its shortcut](assets/screens/parts/host-clipboard-dark.webp){ loading=lazy }

=== "Appearance"

    ![Theme and glyph choices in the nested menu](assets/screens/parts/system-appearance.webp){ loading=lazy }

=== "Windows"

    ![Modeless windows with active and inactive captions](assets/screens/parts/reference-windows.webp){ loading=lazy }

=== "Modal"

    ![A modal dialog over the workbench](assets/screens/parts/reference-modal.webp){ loading=lazy }

### Delivery preferences

Choose **Display → Reference form**. Enter a recipient and move to Delivery. Preview Courier to see the amber highlight while Inbox remains committed in green. Press Enter to enable Address. Validate the empty address with F8, then fill it in and validate again. The optional key reports a change without disclosing its contents. See the [walkthrough](examples.md#reference-form).

=== "Form"

    ![Aligned delivery form with dependent address and optional access key](assets/screens/parts/reference.webp){ loading=lazy }

=== "Preview"

    ![Courier preview with Inbox still selected](assets/screens/parts/reference-preview.webp){ loading=lazy }

=== "Commit"

    ![Courier selected and address available](assets/screens/parts/reference-commit.webp){ loading=lazy }

=== "Validation"

    ![Missing address highlighted for correction](assets/screens/parts/reference-validation.webp){ loading=lazy }

=== "Generated"

    ![Generated report options form](assets/screens/parts/reference-generated.webp){ loading=lazy }

=== "Settings"

    ![Settings on the Access page](assets/screens/parts/reference-access.webp){ loading=lazy }

=== "Disabled"

    ![Disabled form controls](assets/screens/parts/reference-disabled.webp){ loading=lazy }

## Commands and switches

The primary Count button has focus. Reset is disabled until the count becomes positive. The checkbox and toggle both start on. Change Include archived or Notifications to see the new state in contextual help. Move between Count and Reset in the action bar to preview the effect without changing the counter. [Button](widgets/button.md) · [Action bar](widgets/actions.md) · [Check box](widgets/check.md) · [Toggle](widgets/toggle.md)

=== "Dark"

    ![Commands and switches in Dark mode](assets/screens/dark-0.webp){ loading=lazy }

=== "Light"

    ![Commands and switches in Light mode](assets/screens/light-0.webp){ loading=lazy }

=== "Retro"

    ![Commands and switches in Retro mode](assets/screens/retro-0.webp){ loading=lazy }

=== "ASCII"

    ![Commands and switches in ASCII mode](assets/screens/ascii-0.webp){ loading=lazy }

### Partial selection

The mixed state represents a partial selection. Activate it to check the control. A second activation clears it. [Three-state check](widgets/check.md)

![All queues in the mixed state](assets/screens/parts/mixed.webp)

## Text and passwords

The Name field contains Operations. The password shows four masking characters for a synthetic value. Editing the field reports **Token changed** without exposing its contents or length in the event. The multiline editor has more text than its viewport and shows scroll tracks. [Text field](widgets/input.md) · [Password](widgets/password.md) · [Multiline editor](widgets/memo.md)

=== "Dark"

    ![Text and passwords in Dark mode](assets/screens/dark-16.webp){ loading=lazy }

=== "Light"

    ![Text and passwords in Light mode](assets/screens/light-16.webp){ loading=lazy }

=== "Retro"

    ![Text and passwords in Retro mode](assets/screens/retro-16.webp){ loading=lazy }

=== "ASCII"

    ![Text and passwords in ASCII mode](assets/screens/ascii-16.webp){ loading=lazy }

### Read-only and disabled fields

The read-only report remains available for navigation. The disabled destination is skipped by Tab.

=== "Read only"

    ![Read-only report name](assets/screens/parts/summary.webp)

=== "Disabled"

    ![Disabled destination](assets/screens/parts/disabled.webp)

## Choice controls

Radio buttons select one period. The list retains Daily and Monthly together. The combo boxes share the same options, but only the editable variant accepts free text. [Radio buttons](widgets/radio.md) · [Multiple selection](widgets/list.md) · [Combo box](widgets/combo.md) · [Editable combo](widgets/editable.md)

=== "Dark"

    ![Choice controls in Dark mode](assets/screens/dark-30.webp){ loading=lazy }

=== "Light"

    ![Choice controls in Light mode](assets/screens/light-30.webp){ loading=lazy }

=== "Retro"

    ![Choice controls in Retro mode](assets/screens/retro-30.webp){ loading=lazy }

=== "ASCII"

    ![Choice controls in ASCII mode](assets/screens/ascii-30.webp){ loading=lazy }

## Selection and numeric input

Select presents a single choice. Retries starts at 2 in a range of 0 to 10. Volume starts at 65 in a range of 0 to 100. The progress bar reads the slider value. [Select](widgets/select.md) · [Number spinner](widgets/number.md) · [Slider](widgets/slider.md) · [Progress bar](widgets/progress.md)

=== "Dark"

    ![Selection and numeric input in Dark mode](assets/screens/dark-44.webp){ loading=lazy }

=== "Light"

    ![Selection and numeric input in Light mode](assets/screens/light-44.webp){ loading=lazy }

=== "Retro"

    ![Selection and numeric input in Retro mode](assets/screens/retro-44.webp){ loading=lazy }

=== "ASCII"

    ![Selection and numeric input in ASCII mode](assets/screens/ascii-44.webp){ loading=lazy }

### Gauge styles

Adjust Volume, then scroll to the end of the gallery. The five line gauges read the same slider value. Compare BLOCKS, SHADED, LINE, MARKER and HASH. [Gauge formats](widgets/gauge.md#format-and-style)

![Five gauge styles linked to Volume](assets/screens/parts/formats.webp)

## Calendar

The date picker displays a month grid with Monday in the first column. These captures use December 29, 2026. The interactive gallery uses the local date. [Date picker](widgets/calendar.md)

=== "Dark"

    ![Calendar in Dark mode](assets/screens/dark-52.webp){ loading=lazy }

=== "Light"

    ![Calendar in Light mode](assets/screens/light-52.webp){ loading=lazy }

=== "Retro"

    ![Calendar in Retro mode](assets/screens/retro-52.webp){ loading=lazy }

=== "ASCII"

    ![Calendar in ASCII mode](assets/screens/ascii-52.webp){ loading=lazy }

## Tables and trees

The table uses two 16-cell columns. The Reports branch is expanded and its vertical track indicates more rows. The file picker shows the first result of its directory request. [Table](widgets/table.md) · [Tree](widgets/tree.md) · [File picker](widgets/file.md)

=== "Dark"

    ![Tables and trees in Dark mode](assets/screens/dark-66.webp){ loading=lazy }

=== "Light"

    ![Tables and trees in Light mode](assets/screens/light-66.webp){ loading=lazy }

=== "Retro"

    ![Tables and trees in Retro mode](assets/screens/retro-66.webp){ loading=lazy }

=== "ASCII"

    ![Tables and trees in ASCII mode](assets/screens/ascii-66.webp){ loading=lazy }

## File selection and virtual lists

The selected file is reported separately from the directory listing. Before confirmation, the status reads “No file selected”. The list below it uses cursor navigation. [File selection status](widgets/selection.md) · [Virtual list](widgets/virtual-list.md)

=== "Dark"

    ![File selection and virtual lists in Dark mode](assets/screens/dark-76.webp){ loading=lazy }

=== "Light"

    ![File selection and virtual lists in Light mode](assets/screens/light-76.webp){ loading=lazy }

=== "Retro"

    ![File selection and virtual lists in Retro mode](assets/screens/retro-76.webp){ loading=lazy }

=== "ASCII"

    ![File selection and virtual lists in ASCII mode](assets/screens/ascii-76.webp){ loading=lazy }

### Progressive directory listing

The picker shows the number of discovered entries. The first report is selectable while the spinner runs. The completed listing places the folder first. Details shows typed sizes and UTC timestamps. The next view sorts the files by size. A narrow window keeps the name column.

=== "Dark"

    ![Loading with zero discoveries](assets/screens/directory/dark-loading.webp){ loading=lazy }

    ![One report available during discovery](assets/screens/directory/dark-partial.webp){ loading=lazy }

    ![Completed directory with three entries](assets/screens/directory/dark-ready.webp){ loading=lazy }

    ![Narrow directory view](assets/screens/directory/dark-narrow.webp){ loading=lazy }

    ![Files ordered by descending size](assets/screens/directory/dark-sorted.webp){ loading=lazy }

    ![Sorting the captured records](assets/screens/directory/dark-sorting.webp){ loading=lazy }

    ![Details with size and modification time](assets/screens/directory/dark-details.webp){ loading=lazy }

=== "Light"

    ![Loading with zero discoveries](assets/screens/directory/light-loading.webp){ loading=lazy }

    ![One report available during discovery](assets/screens/directory/light-partial.webp){ loading=lazy }

    ![Completed directory with three entries](assets/screens/directory/light-ready.webp){ loading=lazy }

    ![Narrow directory view](assets/screens/directory/light-narrow.webp){ loading=lazy }

    ![Files ordered by descending size](assets/screens/directory/light-sorted.webp){ loading=lazy }

    ![Sorting the captured records](assets/screens/directory/light-sorting.webp){ loading=lazy }

    ![Details with size and modification time](assets/screens/directory/light-details.webp){ loading=lazy }

=== "Retro"

    ![Loading with zero discoveries](assets/screens/directory/retro-loading.webp){ loading=lazy }

    ![One report available during discovery](assets/screens/directory/retro-partial.webp){ loading=lazy }

    ![Completed directory with three entries](assets/screens/directory/retro-ready.webp){ loading=lazy }

    ![Narrow directory view](assets/screens/directory/retro-narrow.webp){ loading=lazy }

    ![Files ordered by descending size](assets/screens/directory/retro-sorted.webp){ loading=lazy }

    ![Sorting the captured records](assets/screens/directory/retro-sorting.webp){ loading=lazy }

    ![Details with size and modification time](assets/screens/directory/retro-details.webp){ loading=lazy }

=== "ASCII"

    ![Loading with zero discoveries](assets/screens/directory/ascii-loading.webp){ loading=lazy }

    ![One report available during discovery](assets/screens/directory/ascii-partial.webp){ loading=lazy }

    ![Completed directory with three entries](assets/screens/directory/ascii-ready.webp){ loading=lazy }

    ![Narrow directory view](assets/screens/directory/ascii-narrow.webp){ loading=lazy }

    ![Files ordered by descending size](assets/screens/directory/ascii-sorted.webp){ loading=lazy }

    ![Sorting the captured records](assets/screens/directory/ascii-sorting.webp){ loading=lazy }

    ![Details with size and modification time](assets/screens/directory/ascii-details.webp){ loading=lazy }

## Paged records

The indexed table shows the current position and the known total. The tree shows its current depth and cursor availability. Both share a selection with the list. [Virtual table](widgets/virtual-table.md) · [Virtual tree](widgets/virtual-tree.md)

=== "Dark"

    ![Paged records in Dark mode](assets/screens/dark-92.webp){ loading=lazy }

=== "Light"

    ![Paged records in Light mode](assets/screens/light-92.webp){ loading=lazy }

=== "Retro"

    ![Paged records in Retro mode](assets/screens/retro-92.webp){ loading=lazy }

=== "ASCII"

    ![Paged records in ASCII mode](assets/screens/ascii-92.webp){ loading=lazy }

## Charts and gauges

Trend compares hourly import and export load from 08:00 through 19:00. The stored gauge shows 70% archive usage and the line gauge shows 46% network usage. The separate sparkline summarizes six hourly readings from 08:00 through 13:00. Both trend indicators use a 0–100% scale and omit axes to fit a compact row. [Tabs](widgets/tabs.md) · [Trend chart](widgets/chart-trend.md) · [Gauges](widgets/gauge.md) · [Sparkline](widgets/spark.md)

=== "Dark"

    ![Charts and gauges in Dark mode](assets/screens/dark-100.webp){ loading=lazy }

=== "Light"

    ![Charts and gauges in Light mode](assets/screens/light-100.webp){ loading=lazy }

=== "Retro"

    ![Charts and gauges in Retro mode](assets/screens/retro-100.webp){ loading=lazy }

=== "ASCII"

    ![Charts and gauges in ASCII mode](assets/screens/ascii-100.webp){ loading=lazy }

### Chart tabs

The gallery shows the trend, percentages and gauges in the same allocation across themes.

=== "Modern Dark"

    ![Trend and gauges in Modern Dark](assets/screens/parts/charts.webp)

=== "Modern Light"

    ![Trend and gauges in Modern Light](assets/screens/parts/charts-light.webp)

=== "Retro"

    ![Trend and gauges in Retro](assets/screens/parts/charts-retro.webp)


Choose **Display → Text charts** for the separate chart window. Move between pages with the arrows. The fixture uses twelve hourly readings from 08:00 through 19:00. The plots show load as a percentage of capacity.

- **Trend** uses A for imports and B for exports. Read the rows as a quick comparison of shapes.
- **Bars** compares capacity used in Inbox (20%), Pending (40%) and Archive (95%). Each track starts at 0% and ends at 100%.
- **Line** connects import readings. **Scatter** marks independent export readings. The vertical scale runs from 0% to 100%. The time labels identify the first and last sample.
- **Columns** shows the import series rising from zero. **Mirror** uses the same import series above the center and exports below. The center is zero, with 100% at either extreme. A downward column represents positive export load.

Braille line and scatter plots each accept one series. Each cell has a 2×4 grid and one foreground. Points projected onto the same dot merge without a count. ASCII, Basic and Legacy use cell plots. Compare the detailed and restricted examples on the [line](widgets/chart-line.md) and [scatter](widgets/chart-scatter.md) pages.

=== "Trend"

    [Trend chart](widgets/chart-trend.md)

    ![Trend tab in the chart gallery](assets/screens/chart-0.webp){ loading=lazy }

=== "Bars"

    [Bars chart](widgets/chart-bars.md)

    ![Bars tab in the chart gallery](assets/screens/chart-1.webp){ loading=lazy }

=== "Line"

    [Line chart](widgets/chart-line.md)

    ![Line tab in the chart gallery](assets/screens/chart-2.webp){ loading=lazy }

=== "Scatter"

    [Scatter chart](widgets/chart-scatter.md)

    ![Scatter tab in the chart gallery](assets/screens/chart-3.webp){ loading=lazy }

=== "Columns"

    [Columns chart](widgets/chart-columns.md)

    ![Columns tab in the chart gallery](assets/screens/chart-4.webp){ loading=lazy }

=== "Mirror"

    [Mirror chart](widgets/chart-mirror.md)

    ![Mirror tab in the chart gallery](assets/screens/chart-5.webp){ loading=lazy }

## Horizontal scrolling

A fixed-width label extends beyond the window. Its scroll region has a horizontal track. Move the thumb to the right to reveal the end of the label. [Horizontal scrolling](widgets/horizontal.md)

=== "Dark"

    ![Horizontal scrolling in Dark mode](assets/screens/dark-118.webp){ loading=lazy }

=== "Light"

    ![Horizontal scrolling in Light mode](assets/screens/light-118.webp){ loading=lazy }

=== "Retro"

    ![Horizontal scrolling in Retro mode](assets/screens/retro-118.webp){ loading=lazy }

=== "ASCII"

    ![Horizontal scrolling in ASCII mode](assets/screens/ascii-118.webp){ loading=lazy }

At offset 36, the first visible character is the final letter of “beyond”. The thumb moves along the track while the window stays fixed.

![Horizontal scroll after moving 36 cells to the right](assets/screens/parts/horizontal-shift.webp)

## Text, syntax and errors

The paragraph wraps to the current allocation. The highlighted example distinguishes a Java keyword, number, quoted string and comment. A separate diagnostic shows a safe summary and details. [Paragraph](widgets/paragraph.md) · [Syntax highlighter](widgets/syntax.md) · [Error display](widgets/error.md)

=== "Dark"

    ![Text, syntax and errors in Dark mode](assets/screens/dark-120.webp){ loading=lazy }

=== "Light"

    ![Text, syntax and errors in Light mode](assets/screens/light-120.webp){ loading=lazy }

=== "Retro"

    ![Text, syntax and errors in Retro mode](assets/screens/retro-120.webp){ loading=lazy }

=== "ASCII"

    ![Text, syntax and errors in ASCII mode](assets/screens/ascii-120.webp){ loading=lazy }

## Animation and branding

The spinner changes its leading glyph. Scroll to the end of the modern gallery to compare BRAILLE, CIRCLE, QUARTERS, BLOCKS and LINE frame families. The wave moves a highlighted cell across the caption. The logo stays fixed. [Spinner](widgets/spinner.md) · [Wave text](widgets/wave.md) · [Logo](widgets/logo.md)

![Five spinner styles in the gallery](assets/screens/parts/indicators.webp){ loading=lazy }

??? info "Play the two-second animation"
    The capture advances the clock in 100 ms intervals. The spinner steps every 100 ms and the wave every 160 ms. Close this panel to stop viewing the loop.

    ![The spinner changes shape beside Loading while a highlight travels across Savrita](assets/screens/activity.png)

=== "Dark"

    ![Animation and branding in Dark mode](assets/screens/dark-136.webp){ loading=lazy }

=== "Light"

    ![Animation and branding in Light mode](assets/screens/light-136.webp){ loading=lazy }

=== "Retro"

    ![Animation and branding in Retro mode](assets/screens/retro-136.webp){ loading=lazy }

=== "ASCII"

    ![Animation and branding in ASCII mode](assets/screens/ascii-136.webp){ loading=lazy }

### Activity and stale data

The busy indicator marks ongoing work. The stale status identifies a last known state. In the [data workbench](data/workbench.md#observe-read-failures), try a successful probe followed by an unavailable response.

=== "Busy"

    ![Checking files](assets/screens/parts/busy.webp)

=== "Stale"

    ![Last known queue capacity marked stale](assets/screens/parts/stale.webp)

## Status bar and menu

A separator divides content from command surfaces. The status bar shows a shortcut label and the menu groups commands under Actions. Use Count to enable Reset. Press F8 or click Reset in the contextual status bar to clear the counter. Move the highlight to read its help before activating it. [Separator](widgets/separator.md) · [Status bar](widgets/statusbar.md) · [Menu](widgets/menu.md)

=== "Dark"

    ![Status bar and menu in Dark mode](assets/screens/dark-150.webp){ loading=lazy }

=== "Light"

    ![Status bar and menu in Light mode](assets/screens/light-150.webp){ loading=lazy }

=== "Retro"

    ![Status bar and menu in Retro mode](assets/screens/retro-150.webp){ loading=lazy }

=== "ASCII"

    ![Status bar and menu in ASCII mode](assets/screens/ascii-150.webp){ loading=lazy }

## Declared applications

The [generated counter](annotations/applications.md) has two accepted additions. Its open menu and status line share F8. F2 still follows the application exit policy.

=== "Modern Dark"

    ![Count menu in Modern Dark](assets/screens/annotations/counter-dark.webp)

=== "Modern Light"

    ![Count menu in Modern Light](assets/screens/annotations/counter-light.webp)

=== "Retro"

    ![Count menu with retro borders](assets/screens/annotations/counter-retro.webp)

=== "ASCII"

    ![Monochrome counter with ASCII borders](assets/screens/annotations/counter-ascii.webp)

The [report example](examples.md#declared-applications) opens a generated draft. Turning on the limit exposes the unit selector. Closing the draft reveals the listener's message in the underlying status line.

=== "Report options"

    ![Conditional report controls with the limit enabled](assets/screens/annotations/report.webp)

=== "Narrow"

    ![The same form in a narrow terminal](assets/screens/annotations/report-narrow.webp)

=== "Listener"

    ![Limit changed in the report status line](assets/screens/annotations/report-listener.webp)
