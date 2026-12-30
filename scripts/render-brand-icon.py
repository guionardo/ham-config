#!/usr/bin/env python3
"""Render the Google Play / README icon from the Android vector source (requires Inkscape)."""

from pathlib import Path
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app/src/main/res"
ANDROID = "{http://schemas.android.com/apk/res/android}"
SVG = "http://www.w3.org/2000/svg"


def main():
    source = ET.parse(RES / "drawable/ic_launcher_foreground.xml").getroot()
    colors = ET.parse(RES / "values/colors.xml").getroot()
    background = colors.find("color[@name='ic_launcher_background']").text
    if background is None or not background.startswith("#FF") or len(background) != 9:
        raise ValueError("Expected an opaque ARGB launcher background.")
    if source.get(ANDROID + "viewportWidth") != "108" or source.get(ANDROID + "viewportHeight") != "108":
        raise ValueError("Expected the 108 dp square adaptive icon viewport.")

    ET.register_namespace("", SVG)
    svg = ET.Element("{" + SVG + "}svg", width="512", height="512", viewBox="18 18 72 72")
    ET.SubElement(svg, "{" + SVG + "}rect", x="18", y="18", width="72", height="72",
                  fill="#" + background[3:])
    for path in source:
        if path.tag != "path":
            raise ValueError("The exporter supports flat, filled paths only.")
        color = path.get(ANDROID + "fillColor", "")
        if not color.startswith("#FF") or len(color) != 9:
            raise ValueError("Expected opaque ARGB path fill.")
        attrs = {"fill": "#" + color[3:], "d": path.attrib[ANDROID + "pathData"]}
        if path.get(ANDROID + "fillType") == "evenOdd":
            attrs["fill-rule"] = "evenodd"
        ET.SubElement(svg, "{" + SVG + "}path", attrs)

    destination = ROOT / "docs/branding/ham-config-icon.png"
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="ham-config-brand-") as temporary:
        artwork = Path(temporary) / "icon.svg"
        ET.ElementTree(svg).write(artwork, encoding="utf-8", xml_declaration=True)
        subprocess.run([
            "inkscape", str(artwork), "--export-type=png",
            "--export-filename=" + str(destination),
            "--export-width=512", "--export-height=512",
        ], check=True)
    print(destination)


if __name__ == "__main__":
    main()
