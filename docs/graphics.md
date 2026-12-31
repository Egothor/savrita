# Graphics installation and terminal compatibility

[DrawingCanvas](widgets/drawing-canvas.md) and [ImageView](widgets/image-view.md) use offscreen Java 2D and the same session, keyboard and layout as ordinary views. The local 0.9.6 candidate presents graphics as cells on unqualified terminals. A direct terminal connection and a compatible emulator are prerequisites for native presentation.

[Compare rendering methods](#visual-graphics-gallery) · [Known terminal limitations](#known-terminal-limitations) · [Install the graphics module](#application-runtime)

## Application runtime

Use Java 25 with the standard `java.desktop` module. On Fedora 44 or later install the runtime or select the development package when compiling.

```sh
sudo dnf install java-25-openjdk
java --list-modules | grep '^java.desktop@'
```

For development use `sudo dnf install java-25-openjdk-devel`. The module includes Java 2D and ImageIO. Offscreen drawing works with `-Djava.awt.headless=true` without a display server, window system or extra graphics library. A text-only Savrita application keeps its existing runtime requirements. [Java 25 desktop module](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/module-summary.html) · [Fedora OpenJDK](https://packages.fedoraproject.org/pkgs/java-25-openjdk/java-25-openjdk/)

Use a local repository containing the candidate. Keep all Savrita versions aligned. The following **local 0.9.6 coordinates** require a repository supplied with the candidate. The graphics artifact brings in core. Include terminal for interactive TTY or PTY use. Omit it for an in-memory application.

=== "Gradle"

    ```groovy
    repositories {
        maven { url = uri(System.getenv('REPO')) }
        mavenCentral()
    }
    dependencies {
        implementation 'org.egothor:savrita-graphics:0.9.6'
        implementation 'org.egothor:savrita-terminal:0.9.6'
    }
    ```

=== "Maven"

    ```xml
    <repositories>
      <repository>
        <id>savrita-candidate</id>
        <url>file://${env.REPO}</url>
      </repository>
    </repositories>
    <dependencies>
      <dependency>
        <groupId>org.egothor</groupId>
        <artifactId>savrita-graphics</artifactId>
        <version>0.9.6</version>
      </dependency>
      <dependency>
        <groupId>org.egothor</groupId>
        <artifactId>savrita-terminal</artifactId>
        <version>0.9.6</version>
      </dependency>
    </dependencies>
    ```

Set `REPO` to the absolute directory containing `org/egothor`. Use [processor setup](annotations/processor.md) only for generated composition. The processor remains compile-only.

## Try the gallery

From the candidate source checkout, use the gallery class path to capture a character frame without a terminal, then launch it in an interactive terminal.

```sh
cp=$(./gradlew -q :graphics:demoClasspath)
java -Djava.awt.headless=true -cp "$cp" org.egothor.savrita.graphics.demo.GraphicsGallery headless
java -Djava.awt.headless=true -cp "$cp" org.egothor.savrita.graphics.demo.GraphicsGallery CHARACTER_ONLY
```

The headless output is a logical cell capture. In the interactive gallery, use Space for keyboard marking, `r` for replacement, `m` for a modal overlay, Escape to dismiss, `h` to hide or restore the image, `v` to move the views and `q` to quit. Resize the terminal to exercise fitting. Use the same command with `AUTO` to inspect the effective presentation.

## Visual graphics gallery

The framed **Report preview** window places a Java 2D [DrawingCanvas](widgets/drawing-canvas.md) beside an [ImageView](widgets/image-view.md) showing a [Savrita desktop](assets/presentation/desktop.webp). The canvas draws a gradient, a translucent square and a white line with a circled A. The image preserves its aspect ratio inside the available space. The window sits inside a 79 × 24 cell workspace. It has a title bar, a 28 × 15 cell chart, a 43 × 15 cell image, labels and an **Inspect** button. A second window covers only part of the image. Open any screenshot for its original size.

[Kitty](#kitty-graphics) · [Sixel](#sixel) · [OSC 1337](#iterm2-osc-1337) · [Character rendering](#headless-character-rendering) · [XTerm resizing](#known-terminal-limitations)

### Native rendering and overlap

These are real terminal screenshots from Fedora 45. Each native profile displayed both unobstructed views as images. Pressing **m** opened the modal **Report ready** message over the right-hand image. The chart remained unobstructed. While the modal was open, Savrita retired both native placements and rendered the visible portions of both views as cells. The dialog and its OK button then occupied ordinary cells above the graphics. Pressing **Escape** restored both native placements. Each restored capture matched its initial image byte for byte.

The captures use explicit protocol preferences. The [interactive example](#try-the-gallery) uses the same drawing and image widgets in a simpler layout. [Automatic selection](#automatic-protocol-selection) uses the same rendering path after the adapter verifies the profile.

### Kitty graphics

Kitty used 10 × 19 pixel cells. The fine line and small desktop labels stay distinct. The dialog caused Savrita to delete both owned Kitty images. Dismissal sent two fresh placements.

**Kitty 0.48.2 · Kitty graphics · Fully visible**

[![Kitty 0.48.2 · Kitty graphics showing the smooth red and blue gradient, white line and detailed desktop](assets/graphics/kitty-initial.png)](assets/graphics/kitty-initial.png)

**Kitty 0.48.2 · Kitty graphics · Partially obscured**

[![Kitty 0.48.2 · Kitty graphics showing a framed Report dialog over the desktop and a stepped line to its left](assets/graphics/kitty-modal.png)](assets/graphics/kitty-modal.png)

The fine line and small labels return at native resolution.

??? example "Kitty 0.48.2 · Kitty graphics · Restored"

    [![Kitty 0.48.2 · Kitty graphics after dismissal with the smooth red and blue gradient, white line and detailed desktop](assets/graphics/kitty-initial.png)](assets/graphics/kitty-initial.png)

### Sixel

XTerm used 10 × 20 pixel cells. Its 64-color Sixel output turns the gradient into diagonal bands. The desktop retains fine outlines with fewer colors. During overlap the half blocks can use RGB again, so the gradient looks smoother while the line loses detail.

**XTerm 411 VT340 · Sixel · Fully visible**

[![XTerm 411 VT340 · Sixel showing diagonal red, purple and blue bands beside a quantized desktop](assets/graphics/sixel-initial.png)](assets/graphics/sixel-initial.png)

**XTerm 411 VT340 · Sixel · Partially obscured**

[![XTerm 411 VT340 · Sixel showing the Report dialog over RGB half blocks with a broken white line](assets/graphics/sixel-modal.png)](assets/graphics/sixel-modal.png)

Dismissal restores the original Sixel bands and desktop outlines.

??? example "XTerm 411 VT340 · Sixel · Restored"

    [![XTerm 411 VT340 · Sixel after dismissal with diagonal red, purple and blue bands beside a quantized desktop](assets/graphics/sixel-initial.png)](assets/graphics/sixel-initial.png)

### iTerm2 OSC 1337

Konsole used 7 × 14 pixel cells. Its smaller pixel grid leaves less space for the desktop text. The adapter sends one inline PNG per exposed view. It clears old footprints through cell writes when the dialog opens and sends both images again on dismissal.

**Konsole 26.12.0 · OSC 1337 · Fully visible**

[![Konsole 26.12.0 · OSC 1337 showing the drawing and desktop below the Konsole toolbar](assets/graphics/iterm2-initial.png)](assets/graphics/iterm2-initial.png)

**Konsole 26.12.0 · OSC 1337 · Partially obscured**

[![Konsole 26.12.0 · OSC 1337 showing the message window over the desktop with both views rendered as cells](assets/graphics/iterm2-modal.png)](assets/graphics/iterm2-modal.png)

The original inline images return at the same size.

??? example "Konsole 26.12.0 · OSC 1337 · Restored"

    [![Konsole 26.12.0 · OSC 1337 after dismissal with the drawing and desktop below the Konsole toolbar](assets/graphics/iterm2-initial.png)](assets/graphics/iterm2-initial.png)

### Headless character rendering

These captures come from Savrita's in-memory renderer and SVG export, rasterized at twice the export size for readability. They show the actual cell choices without a terminal emulator. The same character path works on a text terminal without an image protocol. The modal covers only its own cells in the image. The chart remains visible beside it. Dismissing it restores the original cell frame.

[RGB](#rgb-half-blocks) · [ANSI256](#ansi-256-half-blocks) · [ANSI16](#ansi-16-half-blocks) · [Braille](#monochrome-braille) · [ASCII](#ascii-and-basic)

#### RGB half blocks

Each `▀` carries one color above and one below. The 28 × 15 cell canvas therefore has 28 × 30 color samples. The gradient survives, but a very thin line can fall between sample centers. Use a monospace font with a single-width upper half block.

**Headless · RGB half blocks · Fully visible**

[![Headless · RGB half blocks showing a smooth gradient with a stepped white line and coarse desktop](assets/graphics/rgb-initial.png)](assets/graphics/rgb-initial.png)

**Headless · RGB half blocks · Partially obscured**

[![Headless · RGB half blocks showing the Report dialog covering the center of the desktop image](assets/graphics/rgb-modal.png)](assets/graphics/rgb-modal.png)

The same two-color cells return beneath the dismissed dialog.

??? example "Headless · RGB half blocks · Restored"

    [![Headless · RGB half blocks after dismissal with a smooth gradient with a stepped white line and coarse desktop](assets/graphics/rgb-initial.png)](assets/graphics/rgb-initial.png)

#### ANSI 256 half blocks

The sampling grid stays the same. The nearest indexed color replaces each RGB sample. The gradient has wider steps and some desktop shades merge.

**Headless · ANSI256 half blocks · Fully visible**

[![Headless · ANSI256 half blocks showing a stepped red and blue gradient and a dark indexed desktop](assets/graphics/ansi256-initial.png)](assets/graphics/ansi256-initial.png)

**Headless · ANSI256 half blocks · Partially obscured**

[![Headless · ANSI256 half blocks showing the message window over the indexed desktop](assets/graphics/ansi256-modal.png)](assets/graphics/ansi256-modal.png)

Both views return with the same indexed colors.

??? example "Headless · ANSI256 half blocks · Restored"

    [![Headless · ANSI256 half blocks after dismissal with a stepped red and blue gradient and a dark indexed desktop](assets/graphics/ansi256-initial.png)](assets/graphics/ansi256-initial.png)

#### ANSI 16 half blocks

The first 16 ANSI colors produce larger flat regions. The desktop's similar dark tones collapse together. A terminal's configured palette can change the appearance of the same indices.

**Headless · ANSI16 half blocks · Fully visible**

[![Headless · ANSI16 half blocks showing large red, magenta and blue regions beside a mostly black desktop](assets/graphics/ansi16-initial.png)](assets/graphics/ansi16-initial.png)

**Headless · ANSI16 half blocks · Partially obscured**

[![Headless · ANSI16 half blocks showing the message window over the limited-color desktop](assets/graphics/ansi16-modal.png)](assets/graphics/ansi16-modal.png)

The original color regions return after dismissal.

??? example "Headless · ANSI16 half blocks · Restored"

    [![Headless · ANSI16 half blocks after dismissal with large red, magenta and blue regions beside a mostly black desktop](assets/graphics/ansi16-initial.png)](assets/graphics/ansi16-initial.png)

#### Monochrome Braille

Each cell carries a 2 × 4 dot mask in one foreground color. The 28 × 15 canvas has 56 × 60 possible dot positions. A dot appears when the luminance difference from the background reaches 64. Dark details can disappear. Use a font with single-width Braille glyphs.

**Headless · monochrome Braille · Fully visible**

[![Headless · monochrome Braille showing a light dot pattern outlining the diagram and sparse desktop details](assets/graphics/mono-initial.png)](assets/graphics/mono-initial.png)

**Headless · monochrome Braille · Partially obscured**

[![Headless · monochrome Braille showing a framed dialog against the monochrome dotted drawing](assets/graphics/mono-modal.png)](assets/graphics/mono-modal.png)

The original dot pattern returns without a color palette.

??? example "Headless · monochrome Braille · Restored"

    [![Headless · monochrome Braille after dismissal with a light dot pattern outlining the diagram and sparse desktop details](assets/graphics/mono-initial.png)](assets/graphics/mono-initial.png)

#### ASCII and Basic

The ASCII example uses one luminance sample per cell and a ten-character ramp. Basic uses the same raster sampling with its own interface decorations. The 28 × 15 canvas has 28 × 15 samples. The ramp needs only ordinary printable characters. Keep essential information in text because fine lines and color distinctions can disappear.

**Headless · ASCII · Fully visible**

[![Headless · ASCII showing punctuation and symbols tracing the diagram and desktop](assets/graphics/ascii-initial.png)](assets/graphics/ascii-initial.png)

**Headless · ASCII · Partially obscured**

[![Headless · ASCII showing an ASCII message frame with an OK button over the luminance ramp](assets/graphics/ascii-modal.png)](assets/graphics/ascii-modal.png)

After dismissal the original character ramp fills the exposed cells.

??? example "Headless · ASCII · Restored"

    [![Headless · ASCII after dismissal with punctuation and symbols tracing the diagram and desktop](assets/graphics/ascii-initial.png)](assets/graphics/ascii-initial.png)

### Known terminal limitations

These XTerm 411 screenshots show the main screen before launch and after shrinking from 80 × 24 to 72 × 22 and returning to 80 × 24. The original launch used a two-pixel border and default resize gravity. Its first line disappeared even in the independent control without Savrita.

| XTerm 411 profile | Before | After resizing |
| --- | --- | --- |
| Original launch with Savrita | [![Original XTerm screen with the prior text and cursor](assets/graphics/xterm-legacy-before.png)](assets/graphics/xterm-legacy-before.png) | [![Original XTerm after Savrita exits with the prior line gone and the cursor lower](assets/graphics/xterm-legacy-after.png)](assets/graphics/xterm-legacy-after.png) |
| Original launch without Savrita | [![Independent control with the same prior text and cursor](assets/graphics/xterm-legacy-before.png)](assets/graphics/xterm-legacy-before.png) | [![Independent control after resizing with the line gone and cursor lower](assets/graphics/xterm-control-after.png)](assets/graphics/xterm-control-after.png) |
| Qualified launch with Savrita | [![Qualified XTerm with the original text at the top](assets/graphics/xterm-qualified-before.png)](assets/graphics/xterm-qualified-before.png) | [![Qualified XTerm after resizing with the original text and cursor intact](assets/graphics/xterm-qualified-before.png)](assets/graphics/xterm-qualified-before.png) |

The independent control establishes an emulator limitation. The two original runs ended with different cursor offsets. Each emitted the same output stream as its successful qualified counterpart. The traces show no separate Savrita restoration defect. The character fallback under a dialog is intentional and concerns the active application screen.

Savrita restores the modes and attributes it controls, leaves the alternate screen and releases its graphics resources. Exact preservation during resizing depends on the emulator retaining the main screen. Savrita cannot reconstruct terminal contents that the emulator discarded.

For exact restoration during resizing, we recommend the following XTerm configuration. Ordinary Savrita use does not require these options. Add `-ti 340` for the tested Sixel profile.

```bash
xterm -b 0 -xrm 'XTerm*vt100.resizeGravity: NorthWest'
```

The qualified run used DejaVu Sans Mono at size 12. Its original screen and cursor survived the tested sequence. Other resize sequences and configurations can behave differently.

## Terminal compatibility

Use your existing terminal under GNOME or Wayland. Open a UTF-8 session with attached input and output and the [supported terminal profile](sessions.md#choose-a-terminal-profile). The gallery uses alternate-screen cursor addressing and reserves the final column. Text-capable terminals without an eligible native profile use cells.

The optional packages below are individual choices for investigating a protocol on Fedora 44 or later. Install only the terminal you want to use. Launch the gallery from the resulting shell.

| Terminal | Install and launch | Native status for this candidate |
| --- | --- | --- |
| Kitty | `sudo dnf install kitty` then `kitty` | Kitty 0.48.2 passed the isolated graphics trials with 10 × 19 pixel cells. A direct Kitty session requires a correlated positive query and valid geometry. [Fedora](https://packages.fedoraproject.org/pkgs/kitty/kitty/) · [Protocol](https://sw.kovidgoyal.net/kitty/graphics-protocol/) |
| XTerm | `sudo dnf install xterm` then use the [VT340 launch](#known-terminal-limitations) | XTerm 411 passed the isolated Sixel trials with VT340, 10 × 20 pixel cells, no interior border and NorthWest resize gravity. Ordinary XTerm can use cells. [Fedora](https://packages.fedoraproject.org/pkgs/xterm/xterm/) · [Controls](https://invisible-island.net/xterm/ctlseqs/ctlseqs.html) |
| Konsole | `sudo dnf install konsole` then `konsole` | Konsole 26.12.0 passed the isolated OSC 1337 trials with its built-in profile and 7 × 14 pixel cells. The adapter requires a matching version hint and corroborating device and geometry replies. [Fedora](https://packages.fedoraproject.org/pkgs/konsole/konsole/) · [Images](https://iterm2.com/documentation-images.html) · [Options](https://docs.kde.org/stable_kf6/en/konsole/konsole/command-line-options.html) |

The 0.9.6 trials ran on Fedora 45 under private Xvfb with DejaVu Sans Mono. Each of the five configurations passed an independent probe, normal session, controlled failure and paired resize checks. The two XTerm fallback configurations sent zero image transfers. Kitty, VT340 XTerm and Konsole passed with `AUTO`. Konsole also passed with explicit `ITERM2`. These results apply only to the tested profiles on Fedora 45. Fedora 44 and other platforms have no qualification result from this run.

Protocol support in an emulator, a successful query or a byte-level fixture alone cannot establish safe display and removal. The Konsole target is Linux protocol compatibility. macOS iTerm2, Windows, other emulators, SSH and multiplexers remain unqualified for native transfers.

Use the adapter policy on a fullscreen session. The usual direct `Root` starts with legacy decorations. Select a glyph repertoire and palette that your terminal and font support.

```java
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.adapter.GraphicsPolicy;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.Session;

root.glyphs(GlyphSet.EXTENDED);
JLineBackend backend = new JLineBackend(false, Palette.RGB, true, 150, GraphicsPolicy.AUTO);
Session.run(backend.open(), root);
```

### Automatic protocol selection

Enable mouse input only for a terminal with SGR mouse reporting. `AUTO` uses the session identity to select a single candidate protocol in Kitty, iTerm2, Sixel order. It falls back to cells when the probe fails or the profile is unknown. `KITTY`, `ITERM2` and `SIXEL` request a particular protocol. `CHARACTER_ONLY` suppresses image probes and transfers. Inspect `backend.graphicsStatus()` for the effective status. A preference cannot override profile verification, geometry, visibility, color or resource checks.

For Kitty and Sixel, the adapter needs positive protocol evidence and usable cell geometry. Both cell and window pixel measurements must agree within the 300 ms probe window. The VT340 check uses the exact device attributes observed in the tested XTerm profile. For Konsole the adapter checks `KONSOLE_VERSION=261200`, the observed device attributes and both cell and window pixel metrics. The inline PNG path requires a verified direct profile with dependable erase and cursor handling. [Feature reporting](https://iterm2.com/feature-reporting/) alone cannot establish that contract. A clipped or obstructed drawing stays in the ordinary cell composition. The renderer repairs retired footprints before presenting new placements. The session attempts restoration on exit and controlled errors. Loss of the connection or forced termination can prevent cleanup.

If a drawing appears as characters, first check the effective status, the selected [theme and glyph set](themes.md) and whether a popup covers the drawing. Confirm a direct connection and the configured color policy. For missing block glyphs, try a known monospace font such as DejaVu Sans Mono or select ASCII. On Fedora use `sudo dnf install dejavu-sans-mono-fonts` if needed. [Fedora font package](https://packages.fedoraproject.org/pkgs/dejavu-fonts/dejavu-sans-mono-fonts/)

## Character output

When geometry is unknown, the renderer assumes a cell twice as high as it is wide. Each sample uses the center of the relevant subcell, scaled into the raster and rounded down to a pixel index. This rule also covers one-cell allocations.

| Profile | Output |
| --- | --- |
| Modern or Extended with RGB, ANSI256 or ANSI16 | Upper half block `▀` uses the top sample as foreground and the bottom sample as background. Indexed palettes use the nearest xterm color by squared RGB distance, with ties going to the lower index. |
| Modern or Extended with MONO | One Braille mask uses two columns and four rows. A dot is on when the absolute luminance difference from the background is at least 64. Dots 1, 2, 3, 7 run down the left and 4, 5, 6, 8 down the right. An empty mask is a space. |
| ASCII, Basic, Legacy or unknown palette | One center sample selects a character from ` .:-=+*#%@` at index `floor(luminance × 10 / 256)`. |

Luminance is `floor((299R + 587G + 114B) / 1000)` for channels from 0 to 255. The background comes from the effective style, with black for an unknown default. Use text labels and keyboard actions for essential information.

## Limits and lifetime

Widget sources, retained rasters, preparation buffers and the one active decoder share a 28 MiB allowance across owners. The decoder reserves 16 MiB before reading and releases it on success or failure. A busy decoder or insufficient space raises `IOException` before reading. A source copy costs four bytes per pixel. Preparation reserves eight bytes per raster pixel for the drawing target and immutable copy, plus three 1.5 MiB buffers and one filtered scanline when a PNG is needed. The retained raster costs four bytes per pixel plus any PNG derivative and eight bytes per cell for its cached character representation. `Images.usage()` reports the owner thread's current reservations, high-water mark and successful conversions. These figures exclude caller-owned images and JDK internal allocations.

The transport may retain four preceding snapshots of up to 6 MiB each during a transition. A session reserves up to 12 MiB for output, with 4 MiB for prepared operations and 8 MiB for one encoder including staging, base64, planes and result. The combined limit is 64 MiB. Each raster is limited to 2048 pixels per axis and 1,048,576 pixels overall. Oversized physical allocations use reduced sampling. Native placement requires exact geometry. The transport admits at most four placements, 2 MiB per operation and 4 MiB per frame. Inline PNG has a tighter 1 MiB operation cap. Only a fresh derivative of normalized pixels may enter that path. The raster checks each RGB8 scanline against its own opaque samples, rejecting incorrect colors, damaged compression and excess data before presentation. Source metadata and filenames never form terminal commands.

The view caches its current generation across unchanged paints. Invalidate explicitly when content changes. Resize, effective geometry or background changes can require a new conversion. Hidden allocations release the raster. Removal and session closure release owned sources. No idle animation or file polling is required. The limits govern admission and framework buffers. Trusted painters and JDK decoders can still consume application CPU and heap. [ImageReader](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/javax/imageio/ImageReader.html)

## Graphics catalogue

| Element and construction | Configuration and observation | Production fixture and capture |
| --- | --- | --- |
| [DrawingCanvas](widgets/drawing-canvas.md#direct-construction) through `Node.leaf` | `DrawingCanvas.Painter`, `Context`, `replace`, `invalidate`, optional `onPoint` | `DrawingCanvasTest.clipsFitsAndRetiresOnlyOnRelevantChanges` checks the clipped red and blue half blocks. [Gallery](#try-the-gallery) shows the drawing. |
| [ImageView](widgets/image-view.md#direct-construction) through `Node.leaf` | `ImageView.Fit`, `set`, `clear`, `ticket`, passive display | `ImageViewTest.isolatesSourceAndCompositesOntoBackground` checks the alpha blend and source isolation. [Gallery](#try-the-gallery) shows the image. |

## Maintainer qualification only

These packages support the independent test display on Fedora 44 or later. They are separate from application runtime requirements. Use official Fedora release and update repositories. The test display uses private Xvfb authentication and XTEST automation without changing the existing GNOME or Wayland session. Mesa software rendering supports the isolated Kitty check. Konsole runs with private D-Bus and X11 settings. ImageMagick supplies captures for comparison. [Fedora package index](https://packages.fedoraproject.org/)

```sh
sudo dnf install java-25-openjdk java-25-openjdk-devel \
    xterm kitty konsole xorg-x11-server-Xvfb xorg-x11-xauth \
    xdotool ImageMagick fontconfig dejavu-sans-mono-fonts \
    mesa-dri-drivers mesa-libGL mesa-libEGL glx-utils \
    xdpyinfo xwininfo xprop dbus-daemon
rpm -q python3 coreutils util-linux
```

For a software rendering diagnostic, run the following in a fresh display. A successful result establishes only the renderer configuration.

```sh
xvfb-run -a -s "-screen 0 1280x800x24" \
    env LIBGL_ALWAYS_SOFTWARE=1 glxinfo -B
```

Use the separately supplied qualification bundle with its matching candidate archives. From the bundle directory run `bash run-graphics-qualification.sh`. The runner checks its inputs and reports individual emulator outcomes. The Fedora 45 run passed all 26 mandatory scenarios. Two diagnostic replays with the original XTerm launch failed outside the qualified preservation guarantee. The raw result remains 26 PASS, 2 FAIL, 0 BLOCKED, exit 1. Use `--konsole-only` to repeat just the six Konsole checks. Exit 0 requires all cases to pass. Exit 1 indicates an observed failure and exit 2 indicates missing or unverified evidence. Keep the results with the candidate. The [documentation verification guide](documentation.md) covers the public site checks.
