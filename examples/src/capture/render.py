# Copyright (c) 2026, Leo Galambos
# SPDX-License-Identifier: BSD-3-Clause
"""Compile the workbench and published examples, render production SVG and install lossless captures."""

import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET

ROOT = Path("build/doc-frames")
ASSETS = Path("docs/assets/screens")
CAPTURE = Path("examples/src/capture")
CLASSES = ROOT / "classes"
EXAMPLES = {
    "Handover": "handover", "ReportDemo": "annotations/forms",
    "Monitoring": "data/monitoring", "Control": "data/control", "Crud": "data/crud",
    "LiveBurst": "data/live", "Records": "data/collections", "Browse": "data/collections",
}


def run(*args):
    """Run a local tool from the project root.

    Args:
        *args: Executable and separate arguments, without a shell.
    Returns:
        Standard output as bytes.
    Raises:
        OSError: The program could not be started.
        subprocess.CalledProcessError: The program returned a failure status.
    """
    return subprocess.run(args, check=True, stdout=subprocess.PIPE).stdout


def source(name):
    """Read the Java block containing a named type.

    Args:
        name: Type listed in EXAMPLES.
    Returns:
        The Java source text from the guide.
    Raises:
        KeyError: The type is unmapped.
        StopIteration: No complete block declares the type.
        OSError: The guide could not be read.
    """
    text = Path("docs", EXAMPLES[name] + ".md").read_text()
    blocks = re.findall(r"^\x60\x60\x60java\n(.*?)^\x60\x60\x60$", text, re.M | re.S)
    return next(block for block in blocks if "class " + name + " " in block)


def capture_source(name, insertions):
    """Insert capture calls in a temporary copy of a documented scenario.

    Args:
        name: Type listed in EXAMPLES.
        insertions: Pairs of unique source statements and Java snippets to append.
    Returns:
        Java text with capture calls inserted in order.
    Raises:
        ValueError: A marker is missing or ambiguous.
    """
    text = source(name)
    for marker, action in insertions:
        if text.count(marker) != 1:
            raise ValueError(f"Expected a unique action in {name}: {marker}")
        text = text.replace(marker, marker + "\n" + action)
    return text


def write_svg(name, driver="driver"):
    """Build a Java statement that exports the current composed frame.

    Args:
        name: Relative capture path without its extension.
        driver: Java variable containing the automation driver.
    Returns:
        Source text that writes a production screenshot or propagates an I/O failure.
    """
    return (f'try {{ java.nio.file.Files.writeString(java.nio.file.Path.of("{ROOT}/{name}.svg"), '
            f'{driver}.screenshot()); }} catch (java.io.IOException error) '
            '{ throw new java.io.UncheckedIOException(error); }')


def compile_examples():
    """Compile the guide sources and capture helpers against the Gradle example classpath.

    Returns:
        The classpath for the compiled fixtures and runtime libraries.
    Raises:
        subprocess.CalledProcessError: Compilation or dependency resolution failed.
    """
    classpath = run("./gradlew", *sys.argv[1:], "-q", ":terminal:exampleClasspath").decode().splitlines()[-1]
    sources = {}
    for name in EXAMPLES:
        sources[name] = source(name)
    sources["ReportDemo"] = capture_source("ReportDemo", [
        ("invalid.save();", "session.tick();\n" + write_svg("budget-validation", "session")),
    ])
    sources["Control"] = capture_source("Control", [
        ('Monitoring.key(driver, "a");', write_svg("parts/acknowledge")),
        # A worker may retire after the last paint. Resample availability on the
        # owner thread once the receipt is known and no job is active.
        ("Monitoring.settle(driver);", 'console.root.invalidate();\ndriver.tick();\n'
         + write_svg("control") + '\nMonitoring.key(driver, "c");\n'
         + write_svg("parts/reconciled")),
    ])
    sources["Crud"] = capture_source("Crud", [
        ('Monitoring.key(driver, "u");', write_svg("crud") + '''
        editor.key.value("R31");
        Monitoring.key(driver, "l");
        editor.name.value("East dock");
        Monitoring.key(driver, "c");
        Monitoring.key(driver, "c");
        ''' + write_svg("parts/duplicate") + '\nMonitoring.key(driver, "d");\n' + write_svg("parts/delete")),
    ])
    files = list(CAPTURE.rglob("*.java"))
    for name, text in sources.items():
        path = ROOT / (name + ".java")
        path.write_text(text)
        files.append(path)
    processor = "build/savrita-processor/classes:core/build/classes/java/main"
    run("javac", "--release", "25", "-cp", classpath, "-processorpath", processor,
        "-processor", "org.egothor.savrita.processor.FormProcessor", "-d", CLASSES, *files)
    return str(CLASSES) + ":" + classpath


def generate(classpath):
    """Run in-memory scenarios with fixed fixtures.

    Args:
        classpath: Runtime classpath from compile_examples.
    Raises:
        subprocess.CalledProcessError: A fixture failed.
        OSError: A frame could not be stored.
    """
    for name in ("ReportDemo", "Monitoring", "Crud", "Control", "LiveBurst", "Browse",
                 "org.egothor.savrita.example.DocumentationFrames"):
        qualified = name if name == "Browse" or "." in name else "demo." + name
        output = run("java", "-cp", classpath, qualified)
        if name in ("Monitoring", "LiveBurst", "Browse"):
            asset = {"Monitoring": "monitoring", "LiveBurst": "live", "Browse": "parts/browse"}[name]
            (ROOT / (asset + ".svg")).write_bytes(output)
    for name in ("duplicate", "reconciled"):
        shutil.copyfile(ROOT / "parts" / (name + ".svg"), ROOT / "parts" / (name + "-status.svg"))


def geometry(path, name):
    """Read one frame's screen and crop geometry.

    Args:
        path: Production SVG path.
        name: Relative asset path without its extension.
    Returns:
        Screen dimensions, crop rectangle and fixture description.
    Raises:
        ValueError: The geometry is malformed or the crop extends past the screen.
    """
    svg = ET.parse(path).getroot()
    screen = [int(svg.attrib["width"]) // 9, int(svg.attrib["height"]) // 18]
    crop = [0, 0, *screen]
    fixture = "Published example"
    if path.with_suffix(".txt").exists():
        fixture, bounds = path.with_suffix(".txt").read_text().splitlines()
        values = list(map(int, bounds.split()))
        if values[2]:
            crop = values
    elif name == "budget-validation":
        crop = [1, 1, 42, 12]
    elif name in ("parts/acknowledge", "parts/delete"):
        crop = [12, 6, 58, 6]
    elif name in ("parts/duplicate", "parts/reconciled"):
        crop = [0, 0, 84, 12 if name == "parts/duplicate" else 8]
    elif name.endswith("-status"):
        crop = [0, 49, 84, 1]
    if crop[0] + crop[2] > screen[0] or crop[1] + crop[3] > screen[1]:
        raise ValueError(f"Crop exceeds screen in {name}")
    return screen, crop, fixture


def rasterize(path):
    """Rasterize the requested cell rectangle without changing vector content.

    Args:
        path: Production SVG under the output directory.
    Returns:
        Manifest entry containing the fixture, terminal profile, crop and source digest.
    Raises:
        subprocess.CalledProcessError: The SVG renderer failed.
        ValueError: The crop is invalid.
    """
    name = path.relative_to(ROOT).with_suffix("").as_posix()
    screen, crop, fixture = geometry(path, name)
    x, y, width, height = crop
    scale = 1 if screen == [120, 50] else 2
    cell_w, cell_h = 9 * scale, 18 * scale
    png = path.with_suffix(".png")
    run("rsvg-convert", "-z", str(scale), "--page-width", str(width * cell_w),
        "--page-height", str(height * cell_h), f"--left={-x * cell_w}",
        f"--top={-y * cell_h}", "-o", png, path)
    palette = "RGB"
    ascii_only = name.startswith(("parts/compact-", "parts/ascii-"))
    mouse = name.startswith(("automation/", "parts/button-")) or name.startswith((
        "parts/combo-", "parts/editable-", "parts/tabs-", "parts/open-menu", "parts/enabled-menu",
        "parts/error-details", "parts/label", "parts/text", "parts/gauge-", "parts/window"))
    mode = "modern"
    if fixture.startswith(("Workbench ", "CounterDesktop ")):
        mode = fixture.split()[1]
        ascii_only = "ascii=true" in fixture
        palette = re.search(r"palette=(\w+)", fixture).group(1)
        mouse = "mouse=true" in fixture
    elif name == "budget-validation":
        ascii_only = True
        palette = "MONO"
        mode = "legacy"
    elif name.startswith(("automation/", "accepted", "handover")):
        mode = "legacy"
        mouse = name.startswith("automation/") and name.split("/")[-1] not in ("tick", "loading", "settle", "posted")
        if not mouse and name.startswith("automation/"):
            mode = "modern"
    elif fixture == "Published example":
        mode = "legacy"
    elif name.endswith(("retro", "retro-pressed")):
        mode = "retro"
    glyphs = mode if mode in ("basic", "extended", "custom", "ascii") else (
        "legacy" if mode == "legacy" else "modern")
    profile = {"palette": palette, "ascii": ascii_only, "mouse": mouse, "glyphs": glyphs}
    return {"state": name, "fixture": fixture, "profile": profile, "screen": screen, "crop": crop,
            "scale": scale, "svg_sha256": hashlib.sha256(path.read_bytes()).hexdigest()}


def install():
    """Install complete output and record source, SVG and raster digests.

    Raises:
        ValueError: An existing asset lacks a capture or geometry is invalid.
        OSError: An input or output file could not be accessed.
        subprocess.CalledProcessError: A renderer or encoder failed.
    """
    files = sorted(path for base in ("core/src/main", "terminal/src/main", "examples/src/main", CAPTURE)
                   for path in Path(base).rglob("*.java"))
    files.extend([Path(__file__).resolve().relative_to(Path.cwd()), *sorted(ROOT.glob("*.java"))])
    digest = hashlib.sha256()
    for path in files:
        digest.update(path.as_posix().encode() + b"\0" + hashlib.sha256(path.read_bytes()).digest())
    manifest = {"source_sha256": digest.hexdigest(), "clock": "2026-12-29T09:30:00Z",
                "assets": [], "animation": []}
    for path in sorted(ROOT.rglob("*.svg")):
        entry = rasterize(path)
        if entry["state"].startswith("motion/"):
            manifest["animation"].append(entry)
            continue
        target = path.with_suffix(".webp")
        run("cwebp", "-lossless", "-quiet", path.with_suffix(".png"), "-o", target)
        entry["asset"] = str(ASSETS / target.relative_to(ROOT))
        entry["sha256"] = hashlib.sha256(target.read_bytes()).hexdigest()
        manifest["assets"].append(entry)
    animation = ROOT / "activity.png"
    run("ffmpeg", "-loglevel", "error", "-y", "-framerate", "10", "-i", ROOT / "motion/%02d.png",
        "-plays", "0", "-f", "apng", animation)
    manifest["assets"].append({"asset": str(ASSETS / "activity.png"), "state": "20 frames at 100 ms",
                               "sha256": hashlib.sha256(animation.read_bytes()).hexdigest()})
    generated = {Path(entry["asset"]) for entry in manifest["assets"]}
    missing = (set(ASSETS.rglob("*.webp")) | set(ASSETS.rglob("*.png"))) - generated
    if missing:
        raise ValueError(f"Unmapped existing assets: {sorted(missing)}")
    for asset in sorted(generated):
        asset.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ROOT / asset.relative_to(ASSETS), asset)
    (ASSETS / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")


if __name__ == "__main__":
    if ROOT.exists():
        shutil.rmtree(ROOT)
    (ROOT / "parts").mkdir(parents=True)
    CLASSES.mkdir()
    generate(compile_examples())
    install()
