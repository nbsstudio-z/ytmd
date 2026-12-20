"""Record the exact binaries, sources and notices used in one YTMD build."""
import sys,json,hashlib
from pathlib import Path
from zipfile import ZipFile
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import build
from build import SRC,OUT,BASE
def sha(data):return hashlib.sha256(data).hexdigest()
files={}
for name in ['YTMD-5.0-Android.apk','YTMD-5.0-Windows-x64.zip']:
    p=OUT/name
    with ZipFile(p) as bundle:
        files[name]=dict(size=p.stat().st_size,sha256=build.digest(p),
            entries={entry:sha(bundle.read(entry)) for entry in sorted(bundle.namelist()) if not entry.endswith('/')})
installer=OUT/'YTMD-5.0-Setup-x64.exe'
files[installer.name]=dict(size=installer.stat().st_size,sha256=build.digest(installer))
media={}
for arch in ['windows',*build.ABIS]:
    binary=build.media_binary(arch)
    media[arch]=dict(sha256=build.digest(binary),
        configuration=(binary.parent.parent/'configuration.txt').read_text('utf-8').replace(str(BASE),'$YTMD_WORK').strip())
upstream={
'ffmpeg-8.1.4.tar.xz':'https://ffmpeg.org/releases/ffmpeg-8.1.4.tar.xz',
'ffmpeg-8.1.4.tar.xz.asc':'https://ffmpeg.org/releases/ffmpeg-8.1.4.tar.xz.asc',
'lame-3.100.tar.gz':'https://deb.debian.org/debian/pool/main/l/lame/lame_3.100.orig.tar.gz',
'quickjs-2025-04-26.tar.xz':'https://bellard.org/quickjs/quickjs-2025-04-26.tar.xz',
'mutagen-1.48.1.tar.gz':'https://files.pythonhosted.org/packages/source/m/mutagen/mutagen-1.48.1.tar.gz'}
inputs=dict(build.DEPS)
for name,url in upstream.items():inputs[name]=dict(url=url,sha256=build.digest(SRC/'vendor'/name))
info=dict(product='YTMD',version='5.0',publisher=build.compliance.PUBLISHER,
    consent_sha256=build.compliance.data()['digest'],inputs=inputs,
    licenses={f.name:build.digest(f) for f in sorted((SRC/'licenses').glob('*.txt'))},
    media=media,files=files)
(OUT/'inventory.json').write_text(json.dumps(info,ensure_ascii=False,indent=2)+'\n','utf-8')
