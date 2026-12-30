"""Exercise the actual Android bundled SVG and theme scripts in isolated Chromium."""
import argparse
import html
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile
from comment_cards import browser_path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ("icons.js", "theme.js", "flux.css", "mobile.css")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--browser", help="Path to installed Chromium/Chrome/Edge")
    parser.add_argument("--apk", type=Path, help="Verify actual embedded release assets")
    args = parser.parse_args()
    browser = args.browser or browser_path()
    if args.apk:
        with ZipFile(args.apk) as package:
            assets = {name: package.read("assets/" + name).decode("utf-8") for name in ASSETS}
    else:
        assets = {name: (ROOT / "assets" / name).read_text(encoding="utf-8") for name in ASSETS}
    template = (ROOT / "tests/ui-icons.html").read_text(encoding="utf-8")
    bundle = assets["flux.css"] + "\n" + assets["mobile.css"]
    fixture = template.replace("CSS_LITERAL", json.dumps(bundle)).replace("ICON_LITERAL", json.dumps(assets["icons.js"])).replace("THEME_LITERAL", json.dumps(assets["theme.js"]))
    with tempfile.TemporaryDirectory(prefix="carbonrounds-ui-icons-") as directory:
        work = Path(directory)
        page = work / "test.html"
        page.write_text(fixture, encoding="utf-8")
        proc = subprocess.run(
            [browser, "--headless=new", "--disable-background-networking", "--no-first-run",
             "--disable-gpu", "--no-default-browser-check", "--virtual-time-budget=10000",
             "--run-all-compositor-stages-before-draw", f"--user-data-dir={work / 'profile'}",
             "--dump-dom", page.as_uri()],
            capture_output=True, timeout=60, creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
        )
        match = re.search(r"<output>(.*?)</output>", proc.stdout.decode("utf-8", errors="replace"))
        outcome = html.unescape(match[1]) if match else "(missing DOM output)"
        if proc.returncode or outcome != "PASS 1386":
            raise RuntimeError(f"{outcome}\n{proc.stderr.decode(errors='replace')[-600:]}")
        print(outcome)


if __name__ == "__main__":
    main()