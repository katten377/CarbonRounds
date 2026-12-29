"""Exercise the local mock in headless Chromium. Never visit or submit to CF."""
from pathlib import Path
import json, re, shutil, subprocess, tempfile
root = Path(__file__).resolve().parent.parent
def read(name):
    return (root/name).read_text(encoding='utf-8')
html = read('tests/form.html').replace('ACCOUNT_SCRIPT',read('assets/account.js')).replace('THEME_SCRIPT',read('assets/theme.js')).replace('CSS_LITERAL',json.dumps(read('assets/flux.css')+'\n'+read('assets/mobile.css')))
with tempfile.TemporaryDirectory() as d:
    path = Path(d)/'test.html'
    path.write_text(html,encoding='utf-8')
    result = subprocess.run([shutil.which('chromium') or 'google-chrome','--headless','--disable-background-networking','--disable-gpu','--user-data-dir='+d+'/profile','--dump-dom',path.as_uri()],capture_output=True,timeout=30)
    if result.returncode:
        raise RuntimeError(result.stderr.decode()[-600:])
    match = re.search('<output>(.*?)</output>',result.stdout.decode())
    if not match or not match[1].startswith('PASS'):
        raise RuntimeError(match[1] if match else 'Missing DOM test output')
    print(match[1])
