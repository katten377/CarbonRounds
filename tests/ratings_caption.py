"""Verify native ratings caption and search hit target from Android assets."""
import argparse
import json
from pathlib import Path

from editor_icons import ROOT, browser_path, bundle, run_fixture

WIDTHS = (320, 392, 768, 1280)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--browser")
    parser.add_argument("--apk", type=Path, help="verify assets from the built Android APK")
    args = parser.parse_args()
    browser = args.browser or browser_path()
    template = (ROOT / "tests/ratings-caption.html").read_text(encoding="utf-8")
    css, script = bundle(args.apk)
    run_fixture(template, WIDTHS, browser, "320: PASS 24; 392: PASS 24; 768: PASS 24; 1280: PASS 24",
                {"CSS_LITERAL": json.dumps(css), "THEME_LITERAL": script})


if __name__ == "__main__":
    main()
