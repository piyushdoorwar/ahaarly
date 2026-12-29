"""Serve the HTML preview and render its SVG assets from Android drawables."""

import argparse
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from io import BytesIO
from pathlib import Path
from urllib.parse import urlsplit
from xml.etree import ElementTree as ET

PREVIEW = Path(__file__).resolve().parent
DRAWABLES = PREVIEW.parent / "app/src/main/res/drawable"
ANDROID = "{http://schemas.android.com/apk/res/android}"
SVG = "http://www.w3.org/2000/svg"
SIZES = {"width", "height", "viewportWidth", "viewportHeight"}
PATH_ATTRIBUTES = {
    "pathData": "d",
    "strokeWidth": "stroke-width",
    "strokeLineCap": "stroke-linecap",
    "strokeLineJoin": "stroke-linejoin",
    "strokeMiterLimit": "stroke-miterlimit",
}
PAINT_ATTRIBUTES = {"fillColor", "fillAlpha", "fillType", "strokeColor", "strokeAlpha"}


def svg_color(value):
    """Translate Android alpha-first colors into SVG alpha-last colors."""
    if value.startswith("#") and len(value) in (5, 9):
        alpha_chars = 1 if len(value) == 5 else 2
        return "#" + value[1 + alpha_chars:] + value[1:1 + alpha_chars]
    if value.startswith("#"):
        return value
    return {"@android:color/black": "#000", "@android:color/white": "#fff",
            "@android:color/transparent": "#0000"}[value]


def convert_path(path, tinted):
    attrs = {key.removeprefix(ANDROID): value for key, value in path.attrib.items()}
    unsupported = attrs.keys() - PATH_ATTRIBUTES.keys() - PAINT_ATTRIBUTES
    if unsupported or len(path) or path.tag != "path" or "pathData" not in attrs:
        raise ValueError(f"Unsupported VectorDrawable path: {path.tag} {sorted(unsupported)}")
    result = {dest: attrs[src] for src, dest in PATH_ATTRIBUTES.items() if src in attrs}
    result["fill"] = "none"
    if attrs.get("fillType") == "evenOdd":
        result["fill-rule"] = "evenodd"
    for paint in ("fill", "stroke"):
        value = attrs.get(paint + "Color")
        if value is None:
            continue
        color = svg_color(value)
        opacity = float(attrs.get(paint + "Alpha", 1))
        if tinted:
            if len(color) in (5, 9):
                # Compose applies the tint through the original alpha channel.
                alpha = color[-1:] * 2 if len(color) == 5 else color[-2:]
                opacity *= int(alpha, 16) / 255
            color = "currentColor"
        result[paint] = color
        if paint == "stroke":
            result.setdefault("stroke-width", "0")
            result.setdefault("stroke-miterlimit", "4")
        if opacity != 1:
            result[paint + "-opacity"] = f"{opacity:.6g}"
    return ET.Element("path", result)


def convert_element(element, tinted):
    if element.tag == "group" and element.attrib.keys() == {ANDROID + "translateY"}:
        offset = element.attrib[ANDROID + "translateY"]
        group = ET.Element("g", {"transform": f"translate(0 {offset})"})
        group.extend(convert_element(child, tinted) for child in element)
        return group
    return convert_path(element, tinted)


def vector(name, tinted):
    source = DRAWABLES / f"ic_{name}.xml"
    root = ET.parse(source).getroot()
    unsupported = {key.removeprefix(ANDROID) for key in root.attrib} - SIZES
    if root.tag != "vector" or unsupported:
        raise ValueError(f"Unsupported VectorDrawable: {source.name} {sorted(unsupported)}")
    try:
        box = "0 0 " + root.attrib[ANDROID + "viewportWidth"] + " " + root.attrib[ANDROID + "viewportHeight"]
        return box, [convert_element(element, tinted) for element in root]
    except (KeyError, ValueError) as error:
        raise ValueError(f"Couldn't convert {source.name}: {error}") from error


def sprite():
    svg = ET.Element("svg", {
        "xmlns": SVG, "class": "icon-sprite", "width": "0", "height": "0", "aria-hidden": "true",
    })
    for source in sorted(DRAWABLES.glob("ic_*.xml")):
        if source.name.startswith("ic_shortcut_"):
            continue  # NV-18: drawn by the launcher, not inside the app.
        name = source.stem.removeprefix("ic_")
        if name in {"launcher", "launcher_background"}:
            continue
        view_box, paths = vector(name, tinted=True)
        icon_id = "bowl" if name == "launcher_foreground" else name.replace("_", "-")
        ET.SubElement(svg, "symbol", {"id": icon_id, "viewBox": view_box}).extend(paths)
    return ET.tostring(svg, encoding="utf-8")


def page():
    index = (PREVIEW / "index.html").read_bytes()
    return index.replace(b"<!-- Android icon sprite -->", sprite(), 1)


def favicon():
    view_box, foreground = vector("launcher_foreground", tinted=False)
    _, background = vector("launcher_background", tinted=False)
    svg = ET.Element("svg", {"xmlns": SVG, "viewBox": view_box})
    width, height = view_box.split()[-2:]
    clip = ET.SubElement(svg, "clipPath", {"id": "tile"})
    ET.SubElement(clip, "rect", {"width": width, "height": height, "rx": str(float(width) * 2 / 9)})
    ET.SubElement(svg, "g", {"clip-path": "url(#tile)"}).extend(background + foreground)
    return ET.tostring(svg, encoding="utf-8")


def insight_rules():
    """Expose the checked-in shared rules only, not the rest of the repository."""
    rules = PREVIEW.parent / "shared/label-insights/LI-2026-1.json"
    return b"const PreviewInsightRules = " + rules.read_bytes() + b";\nconst PreviewInsightRulesV2 = " + (rules.parent / "LI-2026-2.json").read_bytes() + b";\n"


class PreviewHandler(SimpleHTTPRequestHandler):
    def end_headers(self):
        # Always serve the current files so a reload shows each edit.
        if "Cache-Control" not in self._headers_buffer_text():
            self.send_header("Cache-Control", "no-store")
        super().end_headers()

    def _headers_buffer_text(self):
        return b"".join(getattr(self, "_headers_buffer", [])).decode("latin-1")

    def send_head(self):
        asset = {
            "/label-insights-rules.js": (insight_rules, "application/javascript; charset=utf-8"),
            "/": (page, "text/html; charset=utf-8"),
            "/index.html": (page, "text/html; charset=utf-8"),
            "/assets/mark.svg": (favicon, "image/svg+xml"),
        }.get(urlsplit(self.path).path)
        if asset is None:
            return super().send_head()
        render, content_type = asset
        try:
            content = render()
        except (ET.ParseError, OSError, ValueError) as error:
            self.send_error(500, "Couldn't convert Android vector artwork", str(error))
            return None
        self.send_response(200)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(content)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        return BytesIO(content)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", default=8765, type=int)
    args = parser.parse_args()
    handler = partial(PreviewHandler, directory=PREVIEW)
    with ThreadingHTTPServer(("127.0.0.1", args.port), handler) as server:
        print(f"Ahaarly preview at http://127.0.0.1:{server.server_port}", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
