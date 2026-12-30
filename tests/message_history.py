"""Run CarbonStyle's actual combined CSS and theme.js in synthetic mobile dialogues."""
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
WIDTHS = (320, 392, 768, 1120)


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
    parser.add_argument("--browser")
    parser.add_argument("--apk", type=Path, help="verify assets from the built Android APK")
    args = parser.parse_args()
    browser = args.browser or browser_path()
    template = (ROOT / "tests/message-history.html").read_text(encoding="utf-8")
    names = ("flux.css", "mobile.css", "theme.js", "icons.js")
    if args.apk:
        with ZipFile(args.apk) as archive:
            flux, mobile, script, icons = (archive.read(f"assets/{name}").decode("utf-8") for name in names)
    else:
        flux, mobile, script, icons = ((ROOT / "assets" / name).read_text(encoding="utf-8") for name in names)
    bundle = flux + "\n" + mobile
    frames = []
    for width in WIDTHS:
        frame = (template.replace("CSS_LITERAL", json.dumps(bundle)).replace("THEME_SCRIPT", script)
                 .replace("ICONS_SCRIPT", icons).replace("WIDTH_LITERAL", str(width)))
        frames.append(f'<iframe width="{width}" height="900" style="border:0" srcdoc="{html.escape(frame, quote=True)}"></iframe>')
    wrapper = """<!doctype html><meta charset="utf-8"><title>Isolated viewport harness</title><output>WAIT</output>""" + "".join(frames) + """
<script>
addEventListener('load',()=>{
 const started=performance.now();
 function collect(){
   const results=[...document.querySelectorAll('iframe')].map(f=>f.width+': '+f.contentDocument.querySelector('output').textContent);
   if(results.some(s=>s.endsWith('WAIT'))&&performance.now()-started<6500){setTimeout(collect,20);return;}
   document.querySelector('output').textContent=results.join('; ');
 }
 collect();
});
</script>"""
    with tempfile.TemporaryDirectory(prefix="carbonrounds-message-history-") as directory:
        work = Path(directory)
        page = work / "test.html"
        page.write_text(wrapper, encoding="utf-8")
        proc = subprocess.run(
            [browser, "--headless=new", "--disable-background-networking", "--no-first-run",
             "--disable-gpu", "--no-default-browser-check", f"--user-data-dir={work / 'profile'}",
             "--virtual-time-budget=7000", "--dump-dom", page.as_uri()],
            capture_output=True, timeout=45,
            creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
        )
        match = re.search(r"<output>(.*?)</output>", proc.stdout.decode("utf-8", errors="replace"))
        outcome = html.unescape(match[1]) if match else "(no DOM output)"
        expected = "; ".join(f"{w}: PASS 119" for w in WIDTHS)
        if proc.returncode or outcome != expected:
            raise RuntimeError(f"{outcome}\n{proc.stderr.decode(errors='replace')[-600:]}")
        print(outcome)


if __name__ == "__main__":
    main()
