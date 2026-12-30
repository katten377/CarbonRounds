"""Verify CarbonRounds' native blog heading through exact bundled theme injection."""
import argparse
import html
import json
import os
import re
import shutil
import subprocess
import tempfile
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]

def browser_path():
    for name in (os.environ.get('CHROME_BIN'), 'chromium', 'google-chrome', 'msedge'):
        if name and shutil.which(name):
            return shutil.which(name)
    for folder in (os.environ.get('PROGRAMFILES(X86)'), os.environ.get('PROGRAMFILES')):
        if folder:
            for relative in ('Microsoft/Edge/Application/msedge.exe','Google/Chrome/Application/chrome.exe'):
                path=Path(folder)/relative
                if path.is_file():
                    return str(path)
    raise RuntimeError('Chromium/Chrome/Edge required; set CHROME_BIN or --browser')

def run_fixture(fixture, expected, description=__doc__):
    parser=argparse.ArgumentParser(description=description)
    parser.add_argument('--browser')
    parser.add_argument('--apk',type=Path,help='Optional release APK; use its actual assets')
    args=parser.parse_args()
    names=('icons.js','theme.js','flux.css','mobile.css')
    if args.apk:
        with ZipFile(args.apk) as package:
            assets={name:package.read('assets/'+name).decode('utf-8') for name in names}
    else:
        assets={name:(ROOT/'assets'/name).read_text(encoding='utf-8') for name in names}
    template=(ROOT/'tests'/fixture).read_text(encoding='utf-8')
    body=template.replace('ICONS_SCRIPT',assets['icons.js']).replace('THEME_SCRIPT',assets['theme.js']).replace('CSS_LITERAL',json.dumps(assets['flux.css']+'\n'+assets['mobile.css']))
    with tempfile.TemporaryDirectory(prefix='carbonrounds-blog-') as name:
        work=Path(name)
        path=work/'fixture.html'
        path.write_text(body,encoding='utf-8')
        cmd=[args.browser or browser_path(),'--headless=new','--disable-background-networking','--no-first-run','--disable-gpu','--no-default-browser-check',f'--user-data-dir={work/"profile"}','--virtual-time-budget=3000','--dump-dom',path.as_uri()]
        proc=subprocess.run(cmd,capture_output=True,timeout=40,creationflags=subprocess.CREATE_NO_WINDOW if os.name=='nt' else 0)
        match=re.search(r'<output>(.*?)</output>',proc.stdout.decode('utf-8',errors='replace'))
        outcome=html.unescape(match[1]) if match else '(no DOM output)'
        if proc.returncode or outcome!=f'PASS {expected}':
            raise RuntimeError(outcome+'\n'+proc.stderr.decode(errors='replace')[-600:])
        print(outcome)

if __name__=='__main__': run_fixture('blog_heading.html',172)
