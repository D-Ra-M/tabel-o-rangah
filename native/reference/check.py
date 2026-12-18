"""Verify the frozen baseline and reserve distinct installation identifiers."""
from pathlib import Path
from hashlib import sha256
import subprocess
import sys
import re

base = Path(__file__).resolve().parents[1]
props = dict(line.split('=', 1) for line in (base/'version.properties').read_text().splitlines())
assert props['versionName'] == '1.0'
apk = base.parent/'downloads/Tabel-3.7.apk'
assert sha256(apk.read_bytes()).hexdigest() == 'ef601c05183aeade1e80a91eebf64738efcbcc747452f24df5304e61710b938c'
def manifest(path):
    raw = subprocess.check_output(['aapt', 'dump', 'xmltree', path, 'AndroidManifest.xml'], text=True)
    package = re.search(r'package="([^"]+)"', raw)[1]
    authorities = set(re.findall(r'android:authorities[^=]*="([^"]+)"', raw))
    return package, authorities, raw

old, providers, _ = manifest(apk)
release = props['applicationId']
debug = release + props['debugSuffix']
assert len({old, release, debug}) == 3
assert not {release+'.share', debug+'.share'} & providers
print('Baseline OK.', old, release, debug)
if len(sys.argv) > 1:
    package, authorities, xml = manifest(sys.argv[1])
    assert package == debug and not providers & authorities
    assert 'android.permission.INTERNET' not in xml
    print('Independent package and providers verified.')
