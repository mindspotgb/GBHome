"""Writes Chave.java with your own ScreenScraper developer credential, read from local/screenscraper.txt.

Without that file the app still builds and uses the libretro artwork only. The credential goes into the APK
as plain text, so do not share an APK built with it. Official releases use a different version of this file."""
import json, urllib.parse
from pathlib import Path
KEYS = ('devid', 'devpassword', 'softname')
def read(path):
    if not path or not Path(path).is_file(): return {}
    return {k.strip(): v.strip() for k, v in (l.split('=', 1) for l in Path(path).read_text(encoding='utf-8-sig').splitlines() if '=' in l and not l.startswith('#'))}
def write(dest, path):
    c = read(path); ok = all(c.get(k) for k in KEYS)
    v = urllib.parse.urlencode({k: c[k] for k in KEYS}, quote_via=urllib.parse.quote) if ok else ''   # a personal user/password never goes into the app
    Path(dest).write_text('package gbdroid.inicio;\nfinal class Chave {\n    static final boolean TEM = %s;\n    static String le(android.content.Context c) { return %s; }\n}\n' % (str(ok).lower(), json.dumps(v)), encoding='utf-8')
    return ok
