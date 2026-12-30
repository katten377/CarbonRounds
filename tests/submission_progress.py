"""Exercise native Portal's exact injected scripts in a mock mobile DOM, offline."""
import argparse
import html
import json
import os
import re
import shutil
import subprocess
import tempfile
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]

def browser():
    for name in (os.environ.get('CHROME_BIN'), 'chromium', 'google-chrome', 'msedge'):
        if name and shutil.which(name):
            return shutil.which(name)
    for folder in (os.environ.get('PROGRAMFILES(X86)'), os.environ.get('PROGRAMFILES')):
        if folder:
            for relative in ('Microsoft/Edge/Application/msedge.exe','Google/Chrome/Application/chrome.exe'):
                path = Path(folder) / relative
                if path.is_file():
                    return str(path)
    raise RuntimeError('Chromium/Edge required')

def read(name):
    return (ROOT / name).read_text(encoding='utf-8')

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--red', action='store_true')
    parser.add_argument('--red-stale', action='store_true')
    args=parser.parse_args()
    source='(()=>null)' if args.red else read('assets/submission-progress.js')
    if args.red_stale:
        old='observer?.disconnect(); observer=null; suppress();'
        assert source.count(old)==1
        source=source.replace(old,'observer?.disconnect(); observer=null; pending=null; clearAll();')
    content=read('tests/submission-progress.html').replace('THEME_LITERAL',json.dumps(read('assets/theme.js'))).replace('CSS_LITERAL',json.dumps(read('assets/flux.css')+'\n'+read('assets/mobile.css'))).replace('PROGRESS_LITERAL',json.dumps(source))
    with tempfile.TemporaryDirectory(prefix='rounds-progress-') as name:
        path=Path(name)/'fixture.html';path.write_text(content,encoding='utf-8')
        proc=subprocess.run([browser(),'--headless=new','--disable-background-networking','--no-first-run','--disable-gpu','--window-size=392,850',f'--user-data-dir={name}/profile','--virtual-time-budget=10000','--dump-dom',path.as_uri()],capture_output=True,timeout=45,creationflags=subprocess.CREATE_NO_WINDOW if os.name=='nt' else 0)
        match=re.search(r'<output>(.*?)</output>',proc.stdout.decode('utf-8',errors='replace'))
        result=html.unescape(match[1]) if match else '(no output)'
        if args.red:
            assert result.startswith('FAIL stale own submission probe'),result
        elif args.red_stale:
            assert result.startswith('FAIL unobserved final-rejudge never restores cached API final'),result
        else:
            assert proc.returncode==0 and result=='PASS 43',result+'\n'+proc.stderr.decode(errors='replace')[-600:]
        print(result)

if __name__=='__main__':main()
