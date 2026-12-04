"""Assert that a signed release packages the exact production web assets."""
from pathlib import Path
import argparse
import hashlib
import zipfile
import re
root=Path(__file__).resolve().parent.parent
p=argparse.ArgumentParser()
p.add_argument('apk',type=Path)
args=p.parse_args()
web=root/'web'
with zipfile.ZipFile(args.apk) as apk:
    assert apk.testzip() is None, 'Invalid ZIP data'
    names=set(apk.namelist())
    for name in ['classes.dex','AndroidManifest.xml','assets/index.html','assets/app.js','assets/data.js','assets/models.js','assets/histology.js']:
        assert name in names, f'APK missing {name}'
    webfiles={str(f.relative_to(web)) for f in web.rglob('*') if f.is_file()}
    embedded={n.removeprefix('assets/') for n in names if n.startswith('assets/') and not n.endswith('/')}
    assert embedded == webfiles, f'Missing or unexpected assets: {embedded ^ webfiles}'
    for name in sorted(webfiles):
        assert apk.read('assets/'+name)==(web/name).read_bytes(), 'Asset differs from tested file: '+name
    scripts=re.findall(r'<script[^>]*\bsrc="([^"]+)"',apk.read('assets/index.html').decode())
    assert all(script in embedded for script in scripts)
    assert 'histology.js' in scripts
    assert not [n for n in names if n.lower().endswith('.pdf')], 'Unexpected past-paper PDF in APK'
print(f'Exact APK asset match: {len(embedded)} files. SHA-256: {hashlib.sha256(args.apk.read_bytes()).hexdigest()}')
