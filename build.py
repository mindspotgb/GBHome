"""Builds GBHome.apk without Gradle: aapt2 + javac + d8 + apksigner.

  python build.py            uses local/screenscraper.txt and local/signing.properties when present
  python build.py --public   leaves the ScreenScraper credential out

Needs ANDROID_HOME (platform android-34, build-tools), JAVA_HOME (JDK 17) and Python 3.10+."""
import hashlib, os, shutil, subprocess, sys, zipfile
from pathlib import Path
ROOT = Path(__file__).resolve().parent; APP = ROOT/'app'; OUT = ROOT/'out'; TMP = OUT/'build'; LOCAL = ROOT/'local'
sys.path.insert(0, str(ROOT/'tools'))
import key, strings
WIN = os.name == 'nt'
def sdk():
    for p in (os.environ.get('ANDROID_HOME'), os.environ.get('ANDROID_SDK_ROOT'), str(Path(os.environ.get('LOCALAPPDATA', '/'))/'Android/Sdk'), str(Path.home()/'Android/Sdk')):
        if p and (Path(p)/'platforms/android-34/android.jar').is_file(): return Path(p)
    sys.exit('Android SDK with platform android-34 not found: set ANDROID_HOME')
def java(name):
    h = os.environ.get('JAVA_HOME'); p = Path(h)/'bin'/(name+('.exe' if WIN else '')) if h else None
    return str(p) if p and p.is_file() else name
def run(*a, env=None): subprocess.run([str(x) for x in a], check=True, cwd=ROOT, env={**os.environ, **(env or {})})
def signing():
    """local/signing.properties: store, alias, storepass. Without it, a debug key is created."""
    f = LOCAL/'signing.properties'
    if f.is_file():
        c = {k.strip(): v.strip() for k, v in (l.split('=', 1) for l in f.read_text(encoding='utf-8').splitlines() if '=' in l and not l.startswith('#'))}
        return Path(c['store']), c.get('alias'), c['storepass']
    k = LOCAL/'debug.jks'; LOCAL.mkdir(exist_ok=True)
    if not k.is_file(): run(java('keytool'), '-genkeypair', '-keystore', k, '-alias', 'debug', '-storepass', 'android', '-keypass', 'android', '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000', '-dname', 'CN=GBHome Debug')
    print('Signing with a debug key: it cannot update an official GBHome.'); return k, 'debug', 'android'
def main():
    store, alias, pw = signing()
    s = sdk(); bt = sorted((s/'build-tools').iterdir(), key=lambda p: [int(x) if x.isdigit() else -1 for x in p.name.replace('-', '.').split('.')])[-1] if not os.environ.get('BUILD_TOOLS') else s/'build-tools'/os.environ['BUILD_TOOLS']
    jar = s/'platforms/android-34/android.jar'; exe = lambda n: bt/(n+('.exe' if WIN else ''))
    shutil.rmtree(TMP, ignore_errors=True); (TMP/'gen').mkdir(parents=True); (TMP/'classes').mkdir(); res = TMP/'res'
    shutil.copytree(APP/'res', res); strings.write(res)
    run(exe('aapt2'), 'compile', '--dir', res, '-o', TMP/'r.zip')
    run(exe('aapt2'), 'link', '-A', APP/'assets', '-I', jar, '--java', TMP/'gen', '--manifest', APP/'AndroidManifest.xml', '-o', TMP/'u.apk', TMP/'r.zip')
    try:   # the credential never stays on disk, even if the build fails
        has = key.write(TMP/'gen/Chave.java', None if '--public' in sys.argv else LOCAL/'screenscraper.txt')
        run(java('javac'), '-encoding', 'UTF-8', '--release', '11', '-cp', jar, '-d', TMP/'classes', *sorted((APP/'java').rglob('*.java')), *(TMP/'gen').rglob('*.java'))
        run(java('java'), '-cp', bt/'lib/d8.jar', 'com.android.tools.r8.D8', '--release', '--min-api', '31', '--lib', jar, '--output', TMP, *sorted((TMP/'classes').rglob('*.class')))
    finally:
        (TMP/'gen/Chave.java').unlink(missing_ok=True); [f.unlink() for f in TMP.rglob('Chave.class')]
    with zipfile.ZipFile(TMP/'u.apk', 'a') as z: z.write(TMP/'classes.dex', 'classes.dex', zipfile.ZIP_DEFLATED)
    run(exe('zipalign'), '-f', '4', TMP/'u.apk', TMP/'a.apk')
    apk = OUT/('GBHome-public.apk' if '--public' in sys.argv else 'GBHome.apk')
    run(java('java'), '-jar', bt/'lib/apksigner.jar', 'sign', '--ks', store, *(('--ks-key-alias', alias) if alias else ()), '--ks-pass', 'env:GBHOME_PW', '--v4-signing-enabled', 'false', '--out', apk, TMP/'a.apk', env={'GBHOME_PW': pw})
    shutil.rmtree(TMP)
    print(apk, apk.stat().st_size, 'bytes', 'ScreenScraper:', 'yes' if has else 'no'); print(hashlib.sha256(apk.read_bytes()).hexdigest())
if __name__ == '__main__': main()
