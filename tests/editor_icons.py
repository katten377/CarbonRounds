"""Verify editor icon masks using CarbonStyle's actual combined Android assets."""
import argparse
import html
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
WIDTHS = (392, 1280)
START = "/* Native Codeforces editor controls: crisp vector masks in existing slots."
END = "/* End native editor vector controls. */"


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


def bundle(apk=None):
    """Same order and JavaScript asset as CarbonStyle.apply; optionally inspect an APK."""
    names = ("flux.css", "mobile.css", "theme.js")
    if apk:
        with ZipFile(apk) as archive:
            files = [archive.read(f"assets/{name}").decode("utf-8") for name in names]
    else:
        files = [(ROOT / "assets" / name).read_text(encoding="utf-8") for name in names]
    return files[0] + "\n" + files[1], files[2]


def run_fixture(template, widths, browser, expected, substitutions):
    frames = []
    for width in widths:
        frame = template
        for key, value in substitutions.items():
            frame = frame.replace(key, value)
        frame = frame.replace("VIEWPORT_LITERAL", str(width)).replace("WIDTH_LITERAL", str(width))
        frames.append(f'<iframe width="{width}" height="900" style="border:0" srcdoc="{html.escape(frame, quote=True)}"></iframe>')
    wrapper = ('<!doctype html><meta charset="utf-8"><output>WAIT</output>' + "".join(frames)
               + """<script>addEventListener('load',()=>{
const results=[...document.querySelectorAll('iframe')].map(f=>f.width+': '+f.contentDocument.querySelector('output').textContent);
document.querySelector('output').textContent=results.join('; ');
});</script>""")
    with tempfile.TemporaryDirectory(prefix="carbonrounds-native-editor-icons-") as directory:
        work = Path(directory)
        page = work / "test.html"
        page.write_text(wrapper, encoding="utf-8")
        proc = subprocess.run(
            [browser, "--headless=new", "--disable-background-networking", "--no-first-run",
             "--disable-gpu", "--no-default-browser-check", f"--user-data-dir={work / 'profile'}",
             "--virtual-time-budget=3000", "--dump-dom", page.as_uri()],
            capture_output=True, timeout=45,
            creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
        )
        match = re.search(r"<output>(.*?)</output>", proc.stdout.decode("utf-8", errors="replace"))
        outcome = html.unescape(match[1]) if match else "(no DOM output)"
        if proc.returncode or outcome != expected:
            raise RuntimeError(f"{outcome}\n{proc.stderr.decode(errors='replace')[-600:]}")
        print(outcome)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--browser")
    parser.add_argument("--apk", type=Path, help="verify assets from the built Android APK")
    args = parser.parse_args()
    browser = args.browser or browser_path()
    template = (ROOT / "tests/editor-icons.html").read_text(encoding="utf-8")
    mapping = (ROOT / "tests/editor-mapping.json").read_text(encoding="utf-8")
    packed, script = bundle(args.apk)
    # Derive the baseline from the same assets, not a copy of the CSS patch.
    assert packed.count(START) == packed.count(END) == 1
    start = packed.index(START)
    end = packed.index(END) + len(END)
    assert end > start
    before = packed[:start] + packed[end:]
    run_fixture(template, WIDTHS, browser, "392: PASS 1156; 1280: PASS 1156",
                {"BASE_LITERAL": json.dumps(before), "PACKED_LITERAL": json.dumps(packed),
                 "MAPPING_LITERAL": mapping, "THEME_LITERAL": script})


if __name__ == "__main__":
    main()
