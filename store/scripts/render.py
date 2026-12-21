#!/usr/bin/env python3
"""Draws the Play Store icon and feature graphic from the launcher icon's own vectors.

  python3 -I store/scripts/render.py

Both are rendered by a headless Chromium, which $CHROMIUM names, from pages this script writes to a
temporary directory. The feature graphic's text is set in Roboto, read from the directory $ROBOTO
names. store/README.md says what each output is for and where the tools come from.
"""
import os
import pathlib
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[2]
STORE = ROOT / "store"
RES = ROOT / "app" / "src" / "main" / "res"
ANDROID = "{http://schemas.android.com/apk/res/android}"

# Play shows the 512px icon under its own mask, so it is the visible 72 of the 108 units, full bleed
VISIBLE = "18 18 72 72"


def background() -> str:
  colors = ET.parse(RES / "values" / "colors.xml").getroot()
  return next(c.text for c in colors if c.get("name") == "ic_launcher_background")


def foreground_paths() -> str:
  vector = ET.parse(RES / "drawable" / "ic_launcher_foreground.xml").getroot()
  paths = []
  for path in vector.iter("path"):
    rule = "evenodd" if path.get(ANDROID + "fillType") == "evenOdd" else "nonzero"
    paths.append(f'<path fill="{path.get(ANDROID + "fillColor")}" fill-rule="{rule}" d="{path.get(ANDROID + "pathData")}"/>')
  return "".join(paths)


def icon_svg(view_box: str = VISIBLE) -> str:
  return (
    f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{view_box}">'
    f'<rect x="0" y="0" width="108" height="108" fill="{background()}"/>{foreground_paths()}</svg>'
  )


def font_faces() -> str:
  roboto = os.environ.get("ROBOTO")
  if not roboto:
    sys.exit("Set ROBOTO to a directory holding roboto-latin-{400,700}-normal.woff2 (store/README.md says where)")
  faces = ""
  for weight in (400, 700):
    font = pathlib.Path(roboto) / f"roboto-latin-{weight}-normal.woff2"
    if not font.is_file():
      sys.exit(f"Missing {font}")
    faces += f"@font-face {{ font-family: Roboto; font-weight: {weight}; src: url('{font.as_uri()}'); }}\n"
  return faces


def feature_html() -> str:
  name = "Simple News"
  return f"""<!DOCTYPE html>
<html><head><meta charset="utf-8"><style>
{font_faces()}
html, body {{ margin: 0; width: 1024px; height: 500px; overflow: hidden; }}
body {{
  background: radial-gradient(circle at 30% 40%, #2A6478 0%, {background()} 55%, #173B48 100%);
  font-family: Roboto, sans-serif; color: #FFFFFF;
  display: flex; align-items: center; justify-content: center; gap: 56px;
}}
.icon {{ width: 240px; height: 240px; border-radius: 50%; overflow: hidden;
  box-shadow: 0 18px 40px rgba(0, 0, 0, 0.35); }}
.icon svg {{ width: 100%; height: 100%; display: block; }}
h1 {{ margin: 0; font-weight: 700; font-size: 92px; letter-spacing: -1px; line-height: 1; }}
p {{ margin: 22px 0 0; font-weight: 400; font-size: 34px; line-height: 1.3; color: #D6E6EC; }}
.accent {{ color: #FFB74D; }}
</style></head><body>
<div class="icon">{icon_svg()}</div>
<div><h1>{name}</h1><p>The feeds you follow,<br><span class="accent">from yesterday and today.</span></p></div>
</body></html>"""


def icon_html() -> str:
  return f"""<!DOCTYPE html>
<html><head><style>html, body {{ margin: 0; width: 512px; height: 512px; overflow: hidden; }}
svg {{ display: block; width: 512px; height: 512px; }}</style></head><body>{icon_svg()}</body></html>"""


def screenshot(html: str, width: int, height: int, out: pathlib.Path, png_type: str, work: pathlib.Path):
  chromium = os.environ.get("CHROMIUM")
  if not chromium:
    sys.exit("Set CHROMIUM to a headless Chromium launcher (store/README.md says which)")
  page = work / f"{out.stem}.html"
  page.write_text(html, encoding="utf-8")
  raw = work / f"{out.stem}.raw.png"
  subprocess.run(
    [chromium, "--headless", "--hide-scrollbars", "--force-device-scale-factor=1", "--allow-file-access-from-files",
     f"--window-size={width},{height}", f"--screenshot={raw}", page.as_uri()],
    check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL
  )
  # Play wants the icon as 32-bit PNG and the feature graphic as 24-bit PNG with no alpha.
  # -strip drops the timestamps ImageMagick would otherwise write, so a rerun gives the same bytes
  subprocess.run(["magick", str(raw), "-strip", "-alpha", "on" if png_type == "PNG32" else "off",
                  f"{png_type}:{out}"], check=True)
  print(f"wrote {out.relative_to(ROOT)}")


def main():
  with tempfile.TemporaryDirectory() as tmp:
    work = pathlib.Path(tmp)
    screenshot(icon_html(), 512, 512, STORE / "ic_launcher-playstore.png", "PNG32", work)
    screenshot(feature_html(), 1024, 500, STORE / "feature_graphic.png", "PNG24", work)


if __name__ == "__main__":
  main()
