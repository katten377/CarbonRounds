"""Exercise the Android WebView theme.js injection and native comment cards offline."""
import argparse
import html
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]


def browser_path():
    for name in (os.environ.get("CHROME_BIN"), "chromium", "google-chrome", "chromium-browser", "msedge"):
        if name and shutil.which(name):
            return shutil.which(name)
    for folder in (os.environ.get("PROGRAMFILES(X86)"), os.environ.get("PROGRAMFILES")):
        if folder:
            for relative in ("Microsoft/Edge/Application/msedge.exe", "Google/Chrome/Application/chrome.exe"):
                binary = Path(folder) / relative
                if binary.is_file():
                    return str(binary)
    raise RuntimeError("Chromium/Chrome/Edge required; set CHROME_BIN or --browser")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--browser", help="Path to installed Chromium/Chrome/Edge")
    args = parser.parse_args()
    browser = args.browser or browser_path()
    read = lambda name: (ROOT / name).read_text(encoding="utf-8")
    css = read("assets/flux.css") + "\n" + read("assets/mobile.css")
    fixture = read("tests/comment-cards.html").replace("THEME_SCRIPT", read("assets/theme.js")).replace("CSS_LITERAL", json.dumps(css))
    with tempfile.TemporaryDirectory(prefix="carbonrounds-comment-cards-") as directory:
        work = Path(directory)
        page = work / "test.html"
        page.write_text(fixture, encoding="utf-8")
        proc = subprocess.run(
            [browser, "--headless=new", "--disable-background-networking", "--no-first-run",
             "--disable-gpu", "--no-default-browser-check", f"--user-data-dir={work / 'profile'}",
             "--dump-dom", page.as_uri()],
            capture_output=True, timeout=60, creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
        )
        match = re.search(r"<output>(.*?)</output>", proc.stdout.decode("utf-8", errors="replace"))
        outcome = html.unescape(match[1]) if match else "(missing DOM output)"
        if proc.returncode or outcome != "PASS 1633":
            raise RuntimeError(f"{outcome}\n{proc.stderr.decode(errors='replace')[-600:]}")
        print(outcome)


if __name__ == "__main__":
    main()