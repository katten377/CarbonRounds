"""Android WebView Gym/Colorbox native sprite and standings heading regression."""
import argparse
import html
import json
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path
from zipfile import ZipFile


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--browser')
    parser.add_argument('--apk',type=Path,help='Optional release APK; use its actual assets')
    parser.add_argument('--repo',type=Path,default=Path(__file__).resolve().parents[1],help=argparse.SUPPRESS)
    parser.add_argument('--flux',type=Path,help=argparse.SUPPRESS)
    args=parser.parse_args()
    root=args.repo.resolve();sys.path.insert(0,str(root/'tests'))
    from blog_heading import browser_path
    names=('icons.js','theme.js','flux.css','mobile.css')
    if args.apk:
        with ZipFile(args.apk) as package:
            assets={n:package.read('assets/'+n).decode('utf-8') for n in names}
    else:
        assets={n:(root/'assets'/n).read_text(encoding='utf-8') for n in names}
    if args.flux: assets['flux.css']=args.flux.read_text(encoding='utf-8')
    fixture=Path(__file__).with_name('technical-icons.html').read_text(encoding='utf-8').replace('ICON_SCRIPT',assets['icons.js']).replace('THEME_SCRIPT',assets['theme.js']).replace('CSS_LITERAL',json.dumps(assets['flux.css']+'\n'+assets['mobile.css']))
    with tempfile.TemporaryDirectory(prefix='carbonrounds-technical-icons-') as name:
        work=Path(name);page=work/'fixture.html';page.write_text(fixture,encoding='utf-8')
        proc=subprocess.run([args.browser or browser_path(),'--headless=new','--disable-background-networking','--no-first-run','--disable-gpu','--no-default-browser-check',f'--user-data-dir={work/"profile"}','--virtual-time-budget=5000','--dump-dom',page.as_uri()],capture_output=True,timeout=60,creationflags=subprocess.CREATE_NO_WINDOW if os.name=='nt' else 0)
        match=re.search(r'<output>(.*?)</output>',proc.stdout.decode('utf-8',errors='replace'))
        status=html.unescape(match[1]) if match else '(no DOM output)'
        if proc.returncode or status!='PASS 446':raise RuntimeError(status+'\n'+proc.stderr.decode(errors='replace')[-600:])
        print(status)


if __name__=='__main__':main()
