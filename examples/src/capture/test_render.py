# Copyright (c) 2026, Leo Galambos
# SPDX-License-Identifier: BSD-3-Clause
"""Smoke checks for the capture pipeline after the documented generation command."""

import hashlib
import json
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

import render


class CaptureTest(unittest.TestCase):
    def test_receipt_is_available_after_lost_reply(self):
        """Check the rendered button marker once the worker has retired."""
        cells = ET.parse(render.ROOT / "control.svg").getroot()
        text = [cell for cell in cells if cell.tag.endswith("text")]
        self.assertIn("UNKNOWN", "".join(cell.text or "" for cell in text))
        buttons = "".join(cell.text or "" for cell in text if cell.attrib["y"] == "860")
        self.assertEqual("[-Acknowledge][Checkreceipt]", buttons)

    def test_tool_output_and_failure(self):
        """Preserve stdout, including empty output, and propagate tool failures."""
        import subprocess
        import sys
        self.assertEqual(b"ok\n", render.run(sys.executable, "-c", "print('ok')"))
        self.assertEqual(b"", render.run(sys.executable, "-c", "pass"))
        with self.assertRaises(subprocess.CalledProcessError):
            render.run(sys.executable, "-c", "raise SystemExit(1)")

    def test_published_sources(self):
        for name in render.EXAMPLES:
            self.assertIn("class " + name, render.source(name))
        self.assertIn("driver.screenshot()", render.write_svg("example"))
        with self.assertRaises(ValueError):
            render.capture_source("Control", [("missing marker", "unused")])
        self.assertIn("driver.screenshot()", render.capture_source(
            "Control", [('Monitoring.key(driver, "a");', render.write_svg("example"))]))

    def test_invalid_crop(self):
        with tempfile.TemporaryDirectory(dir="build") as directory:
            path = Path(directory) / "crop.svg"
            path.write_bytes((render.ROOT / "dark-0.svg").read_bytes())
            path.with_suffix(".txt").write_text("Outside screen\n99 1 2 3\n")
            with self.assertRaises(ValueError):
                render.geometry(path, "crop")
            with self.assertRaises(ValueError):
                render.rasterize(path)

    def test_manifest(self):
        manifest = json.loads((render.ASSETS / "manifest.json").read_text())
        assets = {Path(item["asset"]) for item in manifest["assets"]}
        self.assertEqual(assets, set(render.ASSETS.rglob("*.webp")) | set(render.ASSETS.rglob("*.png")))
        self.assertEqual(20, len(manifest["animation"]))
        for entry in manifest["assets"]:
            self.assertEqual(entry["sha256"], hashlib.sha256(Path(entry["asset"]).read_bytes()).hexdigest())
            if "crop" in entry:
                path = render.ROOT / (entry["state"] + ".svg")
                self.assertEqual(entry["svg_sha256"], hashlib.sha256(path.read_bytes()).hexdigest())
                self.assertEqual(entry["crop"], render.geometry(path, entry["state"])[1])

    def test_semantic_crops(self):
        manifest = json.loads((render.ASSETS / "manifest.json").read_text())
        by_name = {item["state"]: item for item in manifest["assets"]}
        for name, expected in {
            "budget-validation": "Choose at least one row",
            "parts/reference-preview": "Courier",
            "parts/reference-validation": "Enter 1 to 64 characters",
            "parts/menu-export": "CSV",
            "parts/actions-help-count": "Clicks: 1",
            "parts/actions-help-reset": "Reset clears the counter.",
            "parts/duplicate-status": "Duplicate ID",
            "parts/reconciled-status": "SUCCEEDED",
            "parts/spark": "▂▃▅▇▅▂",
            "parts/indicators": "BRAILLE",
            "parts/reference-generated": "Report options",
        }.items():
            entry = by_name[name]
            x, y, width, height = entry["crop"]
            cells = ET.parse(render.ROOT / (name + ".svg")).getroot()
            visible = "".join(cell.text or "" for cell in cells if cell.tag.endswith("text")
                              and x <= int(cell.attrib["x"]) // 9 < x + width
                              and y <= int(cell.attrib["y"]) // 18 < y + height)
            self.assertIn(expected.replace(" ", ""), visible.replace(" ", ""), name)
