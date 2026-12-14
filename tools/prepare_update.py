"""Check the signed release before changing either update feed."""
import json
import os
from pathlib import Path
import re
import subprocess
import sys

CERT = 'bb0d1ae78ad86adc759a32e5aa284817422f8a8ae0cd32b5e4cda7f22e7fc2ea'


def metadata(path):
    certs = subprocess.check_output(['apksigner', 'verify', '--print-certs', path], text=True)
    if re.findall(r'^Signer #\d+ certificate SHA-256 digest: (.+)$', certs, re.M) != [CERT]:
        raise ValueError('Signer does not match Void Music')
    info = subprocess.check_output(['aapt', 'dump', 'badging', path], text=True)
    match = re.search(r"^package: name='app\.mephware\.voidmusic' versionCode='(\d+)' versionName='(\d+\.\d+\.\d+)'", info)
    if not match or 'application-debuggable' in info:
        raise ValueError('Expected a production Void APK')
    abis = set(re.findall(r"'([^']+)'", next((s for s in info.splitlines() if s.startswith('native-code:')), '')))
    if not {'arm64-v8a', 'armeabi-v7a', 'x86', 'x86_64'} <= abis:
        raise ValueError('Missing device architectures')
    return int(match[1]), match[2]


def write_feed(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + '\n')


def prepare(apk):
    feed = Path('updates.json')
    legacy = Path('version.json')
    first = not feed.exists()
    previous = json.loads((legacy if first else feed).read_text())
    code, name = metadata(apk)
    old_code = 9 if first else previous['versionCode']
    if code <= old_code or tuple(map(int, name.split('.'))) <= tuple(map(int, previous['version'].split('.'))):
        raise ValueError('Increase versionCode and versionName before publishing')
    data = dict(version=name, versionCode=code, apk=f'https://github.com/mephistoggz/void-mobile/releases/download/v{name}/Void.apk',
                notes=os.environ.get('NOTES', ''), notes_tr=os.environ.get('NOTES_TR', ''))
    if first:
        if previous['version'] != '1.3.0' or name != '1.4.0':
            raise ValueError('Expected the 1.3.0 to 1.4.0 migration')
        write_feed(legacy, dict(data, apk='https://github.com/mephistoggz/void-mobile/releases/latest/download/Void.apk',
            notes='Important: Void Music installs as a separate app. Local data does not transfer automatically. Keep the old app until you have checked your library.',
            notes_tr='Önemli! Void Music ayrı bir uygulama olarak kurulur. Yerel veriler otomatik aktarılmaz. Arşivini kontrol etmeden eski uygulamayı silme.'))
    write_feed(feed, data)
    print(name)


if __name__ == '__main__':
    prepare(sys.argv[1])
