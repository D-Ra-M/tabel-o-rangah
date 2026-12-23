"""Verify the application id, providers and permissions of a test APK."""
from pathlib import Path
import subprocess
import sys
import re

base = Path(__file__).resolve().parents[1]
props = dict(line.split('=', 1) for line in (base/'version.properties').read_text().splitlines())
assert props['versionName'] == '1.0.1'


def manifest(path):
    raw = subprocess.check_output(['aapt', 'dump', 'xmltree', path, 'AndroidManifest.xml'], text=True)
    package = re.search(r'package="([^"]+)"', raw)[1]
    authorities = set(re.findall(r'android:authorities[^=]*="([^"]+)"', raw))
    return package, authorities, raw


debug = props['applicationId'] + props['debugSuffix']
package, authorities, xml = manifest(sys.argv[1])
assert package == debug
assert authorities and all(name.startswith(debug + '.') for name in authorities), authorities
assert 'android.permission.INTERNET' not in xml
print('Package, providers and permissions verified.', package)
