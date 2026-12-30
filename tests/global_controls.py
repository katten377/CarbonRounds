"""Android's exact combined Portal CSS: global control icons and search ordinal."""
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
START='/* Preserve native global control geometry, hover/visibility and state. */'
ORDINAL="/* Public search result ordinal: the site's fixed blue fails dark contrast. */"
END='/* End CarbonRounds global controls port. */'

def browser():
    for name in (os.environ.get('CHROME_BIN'),'chromium','google-chrome','msedge'):
        if name and shutil.which(name):
            return shutil.which(name)
    for folder in (os.environ.get('PROGRAMFILES(X86)'),os.environ.get('PROGRAMFILES')):
        if folder:
            for relative in ('Microsoft/Edge/Application/msedge.exe','Google/Chrome/Application/chrome.exe'):
                path=Path(folder)/relative
                if path.is_file():
                    return str(path)
    raise RuntimeError('Chromium/Edge required')

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--red',action='store_true')
    parser.add_argument('--red-ordinal',action='store_true')
    parser.add_argument('--apk',type=Path,help='read the exact packaged assets from an existing APK')
    args=parser.parse_args()
    if args.apk:
        with ZipFile(args.apk) as z:
            css=z.read('assets/flux.css').decode('utf-8')+'\n'+z.read('assets/mobile.css').decode('utf-8')
    else:
        css=(ROOT/'assets/flux.css').read_text(encoding='utf-8')+'\n'+(ROOT/'assets/mobile.css').read_text(encoding='utf-8')
    if args.red:
        a,b=css.index(START),css.index(END)+len(END)
        css=css[:a]+css[b:]
    elif args.red_ordinal:
        a,b=css.index(ORDINAL),css.index(END)
        css=css[:a]+css[b:]
    content=(ROOT/'tests/global-controls.html').read_text(encoding='utf-8').replace('CSS_LITERAL',json.dumps(css))
    with tempfile.TemporaryDirectory(prefix='rounds-global-controls-') as name:
        page=Path(name)/'fixture.html';page.write_text(content,encoding='utf-8')
        proc=subprocess.run([browser(),'--headless=new','--disable-background-networking','--no-first-run','--disable-gpu','--window-size=392,850',f'--user-data-dir={name}/profile','--virtual-time-budget=10000','--dump-dom',page.as_uri()],capture_output=True,timeout=45,creationflags=subprocess.CREATE_NO_WINDOW if os.name=='nt' else 0)
        match=re.search(r'<output>(.*?)</output>',proc.stdout.decode('utf-8',errors='replace'));result=html.unescape(match[1]) if match else '(no output)'
        if args.red:
            assert result.startswith('FAIL 320 dark native glyph hidden only'),result
        elif args.red_ordinal:
            assert result.startswith('FAIL 320 dark search ordinal contrast'),result
        else:
            assert proc.returncode==0 and result=='PASS 425',result+'\n'+proc.stderr.decode(errors='replace')[-600:]
        print(result)

if __name__=='__main__':main()
