"""Build the Android and Windows packages on Linux, using Python 3.11+ and JDK 21."""
from pathlib import Path
import html as markup, xml.etree.ElementTree as ET
import io, re, base64, hashlib, json, os, secrets, shutil, subprocess, sys
from zipfile import ZipFile, ZIP_DEFLATED

SRC=Path(__file__).resolve().parent
sys.path.insert(0,str(SRC/"app"))
import compliance
BASE=Path(os.environ.get('YTMD_WORK',SRC/'build')).resolve()
CACHE,TEMP,OUT=[BASE/n for n in ('cache','tmp','dist')]
DEPS=json.loads((SRC/'dependencies.json').read_text('utf-8'))

def run(*cmd):subprocess.run(list(map(str,cmd)),check=True)
def digest(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def get(name):
    p=SRC/'vendor'/name
    if not p.exists():p=CACHE/name
    d=DEPS[name]
    if not p.exists():run('curl','-fSL','--retry','3',d['url'],'-o',p)
    if digest(p)!=d['sha256']:raise RuntimeError('SHA256 mismatch: '+name)
    return p

def html():
    text=lambda n:(SRC/'ui'/n).read_text('utf-8')
    data=lambda n:base64.b64encode((SRC/'ui'/n).read_bytes()).decode('ascii')
    css=text('base.css').replace('FONTDATA',data('mcpaintstyle.ttf'))
    sprites=text('sprites.js').replace('/*RECTS*/',text('sprites/rects.json')).replace('ATLASDATA',data('sprites/atlas.png'))
    locale=text('i18n.js').replace('/*DICT*/',text('ru.json'))
    page=text('index.html').replace('ICONDATA',data('icon.png')).replace('LIGHTMARK',data('mark-light.png')).replace('/*STYLE*/',css)
    return page.replace('/*SPRITES*/',sprites).replace('/*I18N*/',locale).replace('/*JS*/',text('app.js')).replace('/*LEGAL*/',compliance.pack().decode('utf-8').replace('<','\\u003c')).encode('utf-8')
def ico():
    return (SRC/'windows/YTMD.ico').read_bytes()

def launcher():
    root=SRC/'windows'
    obj=TEMP/'launcher.o'
    output=TEMP/'YTMD.exe'
    run('x86_64-w64-mingw32-windres','-I',root,'-O','coff','-i',root/'launcher.rc','-o',obj)
    run('x86_64-w64-mingw32-gcc','-municode','-mwindows','-std=c11','-O2','-Wall','-Wextra',
        '-Wl,--no-insert-timestamp','-Wl,--nxcompat','-Wl,--dynamicbase','-s',
        root/'launcher.c',obj,'-o',output)
    return output

def worker(z,pre=''):
    for path in sorted((SRC/'app').iterdir()):
        if path.is_file() and path.name not in ('desktop.py','winframe.py'):z.write(path,pre+path.name)
    z.write(get('yt-dlp.zip'),pre+'yt-dlp.zip')
    for wh,folder in [('mut.whl','mutagen'),('cert.whl','certifi')]:
        with ZipFile(get(wh)) as package:
            for n in package.namelist():
                if n.startswith(folder+'/') and not n.endswith('/'):z.writestr(pre+n,package.read(n))
    for f in (SRC/'licenses').glob('*.txt'):z.write(f,pre+'licenses/'+f.name)
    for n in ['dependencies.json','NOTICE.txt']:z.write(SRC/n,pre+n)

def win_readme():
    instructions=r"""YTMD 5.0 • Windows x64

Run YTMD.exe. Read the terms and licences before accepting.
Click the path under Download to change it. Settings contains En / Ru
and Dark / Light switches. Self-test checks media processing offline.
Windows stores preferences under %LOCALAPPDATA%\YTMD. Uninstalling YTMD
leaves saved files and preferences intact. The UI uses Microsoft WebView2.

"""
    return (instructions+(SRC/'NOTICE.txt').read_text('utf-8')).encode('utf-8-sig')

def window_lib():
    root=SRC/'windows'
    sdk=TEMP/'wvsdk'
    with ZipFile(get('webview.nupkg')) as nuget:nuget.extract('build/native/include/WebView2.h',sdk)
    header=sdk/'build/native/include'
    (header/'EventToken.h').write_text('#include <eventtoken.h>\n')
    obj=TEMP/'window.o';out=TEMP/'YTMDWindow.dll'
    run('x86_64-w64-mingw32-windres','-I',root,'-O','coff','-i',root/'window.rc','-o',obj)
    run('x86_64-w64-mingw32-g++','-std=c++17','-DUNICODE','-O2','-I',header,'-shared','-static',
        '-Wl,--no-insert-timestamp','-Wl,--nxcompat','-Wl,--dynamicbase','-s',
        root/'window.cpp',obj,'-lole32','-luuid','-lgdi32','-ldwmapi','-o',out)
    return out

def installer(target):
    stage=TEMP/'windows-payload'
    if stage.exists():shutil.rmtree(stage)
    with ZipFile(target) as z:z.extractall(stage)
    folder=stage/'YTMD'
    lines=[]
    for f in sorted(folder.rglob('*'),key=lambda f:-len(f.parts)):
        name=str(f.relative_to(folder)).replace('/','\\')
        lines.append(('RMDir' if f.is_dir() else 'Delete')+' "$INSTDIR\\'+name+'"')
    cleanup=TEMP/'cleanup.nsh'
    cleanup.write_text('\n'.join(lines)+'\n',encoding='utf-8')
    exe=OUT/'YTMD-5.0-Setup-x64.exe'
    run('makensis','-V2','-INPUTCHARSET','UTF8','-DOUTPUT='+str(exe),'-DPAYLOAD='+str(folder),
        '-DICONPATH='+str(SRC/'windows/YTMD.ico'),'-DBOOTSTRAP='+str(get('WebView2Setup.exe')),
        '-DCLEANUP='+str(cleanup),SRC/'windows/setup.nsi')
    print(exe,digest(exe))

def windows():
    pre='YTMD/runtime/'
    target=OUT/'YTMD-5.0-Windows-x64.zip'
    with ZipFile(target,'w',ZIP_DEFLATED,compresslevel=5) as z:
        worker(z,pre)
        z.writestr(pre+'index.html',html())
        for file in ('desktop.py','winframe.py'):z.write(SRC/'app'/file,pre+file)
        z.write(window_lib(),pre+'YTMDWindow.dll')
        with ZipFile(get('webview.nupkg')) as sdk:z.writestr(pre+'WebView2Loader.dll',sdk.read('build/native/x64/WebView2Loader.dll'))
        z.writestr('YTMD/YTMD.ico',ico())
        z.write(launcher(),'YTMD/YTMD.exe')
        z.writestr('YTMD/README.txt',win_readme())
        with ZipFile(get('python.zip')) as p:
            for n in p.namelist():z.writestr(pre+n,p.read(n))
        with ZipFile(get('deno.zip')) as p:z.writestr(pre+'deno.exe',p.read('deno.exe'))
        z.write(media_binary('windows'),pre+'ffmpeg.exe')
        z.writestr(pre+'legal.json',compliance.pack())
    with ZipFile(target) as z:assert z.testzip() is None
    print(target,digest(target))
    installer(target)
ABIS=['arm64-v8a','armeabi-v7a','x86_64']
def media_binary(target):
    folder=BASE/'media'/target
    if not (folder/'configuration.txt').exists():
        run('bash',SRC/'tools/build-media.sh',target)
    config=(folder/'configuration.txt').read_text('utf-8')
    for flag in ['--disable-network','--disable-gpl','--disable-nonfree','LGPL version 2.1 or later']:
        if flag not in config:raise RuntimeError('Unexpected FFmpeg configuration')
    return folder/'bin'/('ffmpeg.exe' if target=='windows' else 'ffmpeg')

def trim_runtime(package):
    # Copy retained files, timestamps and symlink modes from the upstream package.
    exclusions=r'^(lib(gdbm(_compat)?|history|readline|crypt|ncursesw?|curses|formw?|tic|menuw?|termcap|tinfo|panelw?)\.so(\.|$)|(_crypt|_gdbm|_dbm|_curses(_panel)?|readline)\.cpython-)'
    buf=io.BytesIO()
    with ZipFile(io.BytesIO(package)) as p,ZipFile(buf,'w',ZIP_DEFLATED) as z:
        for item in p.infolist():
            if not re.match(exclusions,Path(item.filename).name):
                z.writestr(item,p.read(item))
    return buf.getvalue()

def native_files():
    with ZipFile(get('library.aar')) as pkg:
        for abi in ABIS:
            for name in ['libpython.so','libpython.zip.so','libqjs.so']:
                value=pkg.read('jni/'+abi+'/'+name)
                yield 'lib/'+abi+'/'+name,trim_runtime(value) if name=='libpython.zip.so' else value
            yield 'lib/'+abi+'/libffmpeg.so',media_binary(abi).read_bytes()

def android():
    sdk=TEMP/'tools/android-16'
    api=TEMP/'api/android-36/android.jar'
    if not (sdk/'aapt2').exists():run('unzip','-oq',get('tools.zip'),'-d',TEMP/'tools')
    if not api.exists():run('unzip','-oq',get('platform.zip'),'android-36/android.jar','-d',TEMP/'api')
    root=TEMP/'assembly'
    if root.exists():shutil.rmtree(root)
    res=SRC/'android'
    assets,gen,classes,dex=[root/n for n in ['assets','gen','classes','dex']]
    for p in (assets,gen,classes,dex):p.mkdir(parents=True)
    for n in ('mcpaintstyle.ttf','ru.json','icon.png','mark-light.png','sprites/rects.json','sprites/atlas.png'):
        shutil.copyfile(SRC/'ui'/n,assets/Path(n).name)
    (assets/'legal.json').write_bytes(compliance.pack())
    with ZipFile(assets/'worker.zip','w',ZIP_DEFLATED,compresslevel=5) as z:worker(z)
    base=root/'base.apk'
    run(sdk/'aapt2','compile','--no-crunch','--dir',res/'res','-o',root/'compiled.zip')
    run(sdk/'aapt2','link','-o',base,'-I',api,'--manifest',res/'AndroidManifest.xml','--java',gen,'-A',assets,'-0','zip',root/'compiled.zip')
    java=['java','-Djava.io.tmpdir='+str(TEMP)]
    run(*java,'-m','jdk.compiler/com.sun.tools.javac.Main','-source','8','-target','8','-Xlint:-options',
        '-bootclasspath',str(sdk/'core-lambda-stubs.jar')+':'+str(api),'-encoding','UTF-8','-d',classes,*res.glob('*.java'),*gen.rglob('*.java'))
    run(*java,'-cp',sdk/'lib/d8.jar','com.android.tools.r8.D8','--min-api','29','--lib',api,'--output',dex,*classes.rglob('*.class'))
    with ZipFile(base,'a',ZIP_DEFLATED,compresslevel=5) as z:
        z.write(dex/'classes.dex','classes.dex')
        for name,value in native_files():z.writestr(name,value)
    aligned=root/'aligned.apk'
    run(sdk/'zipalign','-f','-P','16','4',base,aligned)
    if ('YTMD_KEYSTORE' in os.environ)!=('YTMD_KEYPASS' in os.environ):
        raise RuntimeError('Set YTMD_KEYSTORE and YTMD_KEYPASS together')
    if 'YTMD_KEYSTORE' in os.environ and not Path(os.environ['YTMD_KEYSTORE']).is_file():
        raise RuntimeError('Publisher keystore missing. Refusing to replace your key.')
    key=Path(os.environ.get('YTMD_KEYSTORE',TEMP/'ytmd.p12'))
    if 'YTMD_KEYPASS' not in os.environ:
        print('Local test key only. Use your own stable key for distribution.')
        secret=TEMP/'keypass'
        if not secret.exists():
            with os.fdopen(os.open(secret,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600),'w') as f:f.write(secrets.token_urlsafe(27))
        os.environ['YTMD_KEYPASS']=secret.read_text().strip()
    if not key.exists():
        run('keytool','-genkeypair','-keystore',key,'-storetype','PKCS12','-storepass:env','YTMD_KEYPASS',
            '-alias','ytmd','-keyalg','RSA','-keysize','3072','-validity','9400','-dname','CN=YTMD')
        key.chmod(0o600)
    target=OUT/'YTMD-5.0-Android.apk'
    signer=[*java,'-jar',sdk/'lib/apksigner.jar']
    run(*signer,'sign','--ks',key,'--ks-pass','env:YTMD_KEYPASS','--v4-signing-enabled','false','--out',target,aligned)
    run(*signer,'verify','--verbose','--print-certs',target)
    run(sdk/'zipalign','-c','-P','16','4',target)
    print(target,digest(target))

if __name__=='__main__':
    for p in (CACHE,TEMP,OUT):p.mkdir(parents=True,exist_ok=True)
    targets=sys.argv[1:] or ['android','windows']
    for target in targets:{'windows':windows,'android':android}[target]()
