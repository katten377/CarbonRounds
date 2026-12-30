"""Exercise the Android WebView catalog and ratings fixes through actual theme injection."""
import argparse
import html
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile
from blog_heading import browser_path

ROOT = Path(__file__).resolve().parents[1]

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--browser")
    parser.add_argument("--apk", type=Path, help="Optional release APK; use its actual assets")
    parser.add_argument("--flux-css", type=Path, help="Override flux.css for baseline reproduction only")
    args = parser.parse_args()
    names = ("theme.js", "flux.css", "mobile.css")
    if args.apk:
        if args.flux_css:
            parser.error("--apk and --flux-css are mutually exclusive")
        with ZipFile(args.apk) as package:
            assets = {name: package.read("assets/" + name).decode("utf-8") for name in names}
    else:
        assets = {name: (ROOT / "assets" / name).read_text(encoding="utf-8") for name in names}
        if args.flux_css:
            assets["flux.css"] = args.flux_css.read_text(encoding="utf-8")
    browser = args.browser or browser_path()
    css = assets["flux.css"] + "\n" + assets["mobile.css"]
    with tempfile.TemporaryDirectory(prefix="carbonrounds-catalog-ratings-") as directory:
        work = Path(directory)
        for fixture, expected in (("catalog-mobile", 1089), ("ratings-pagination", 1359)):
            template = (ROOT / "tests" / (fixture + ".html")).read_text(encoding="utf-8")
            body = template.replace("THEME_SCRIPT", assets["theme.js"]).replace("CSS_LITERAL", json.dumps(css))
            page = work / (fixture + ".html")
            page.write_text(body, encoding="utf-8")
            proc = subprocess.run(
                [browser, "--headless=new", "--disable-background-networking", "--no-first-run",
                 "--disable-gpu", "--no-default-browser-check",
                 f"--user-data-dir={work / fixture}", "--virtual-time-budget=3000",
                 "--dump-dom", page.as_uri()],
                capture_output=True, timeout=60,
                creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
            )
            match = re.search(r"<output>(.*?)</output>", proc.stdout.decode("utf-8", errors="replace"))
            outcome = html.unescape(match[1]) if match else "(no DOM output)"
            print(f"{fixture}: {outcome}")
            if proc.returncode or outcome != f"PASS {expected}":
                raise RuntimeError(f"{fixture}: {outcome}\n{proc.stderr.decode(errors='replace')[-600:]}")

if __name__ == "__main__":
    main()
