"""Stream selection, conversion, and metadata for YTMD."""
import os, re, sys, shutil, subprocess, time
from pathlib import Path
from urllib.parse import urlsplit, parse_qs

ROOT=Path(__file__).resolve().parent
sys.path[:0]=[str(ROOT),str(ROOT/'yt-dlp.zip')]
WIN=sys.platform=='win32'
NATIVE=os.environ.get('YTMD_NATIVE')
FF=str(Path(NATIVE)/'libffmpeg.so') if NATIVE else (str(ROOT/'ffmpeg.exe') if WIN else 'ffmpeg')
JS,EXE=(('quickjs',str(Path(NATIVE)/'libqjs.so')) if NATIVE else
        ('deno',str(ROOT/'deno.exe')) if WIN else ('node',shutil.which('node')))
if (ROOT/'certifi/cacert.pem').is_file():os.environ['SSL_CERT_FILE']=str(ROOT/'certifi/cacert.pem')
os.environ.update(DENO_NO_UPDATE_CHECK='1',DENO_NO_PROMPT='1')
VID=re.compile(r'^[A-Za-z0-9_-]{11}$')
LIST=re.compile(r'^[A-Za-z0-9_-]{8,160}$')
WATCH='https://www.youtube.com/watch?v='
PLAY='https://www.youtube.com/playlist?list='

class Problem(Exception): pass
class Pause(Exception): pass
class Storage(Exception): pass

def parse(raw):
    full=bool(raw.get('all')) if isinstance(raw,dict) else False
    value=raw.get('url') if isinstance(raw,dict) else raw
    bad=Problem('Enter a YouTube video or public playlist link.')
    if not isinstance(value,str) or len(value)>4096:raise bad
    value=value.strip()
    if not re.match('^https?://',value,re.I):value='https://'+value
    try:
        u=urlsplit(value)
        if u.username is not None or u.port is not None or '\\' in value:raise bad
    except ValueError:raise bad
    parts=u.path.strip('/').split('/')
    q=parse_qs(u.query)
    playlist=q.get('list',[''])[0]
    video=''
    if u.hostname in ('www.youtu.be','youtu.be') and len(parts)==1:video=parts[0]
    elif u.hostname in ('www.youtube.com','youtube.com','m.youtube.com','music.youtube.com','youtube-nocookie.com','www.youtube-nocookie.com'):
        if parts==['watch']:video=q.get('v',[''])[0]
        elif parts==['playlist'] or parts==['embed','videoseries']:full=True
        elif len(parts)==2 and parts[0] in ('shorts','embed','live','v'):video=parts[1]
        else:raise bad
    else:raise bad
    if full or (playlist and not video):
        if playlist in ('WL','LL','HL') or playlist.startswith('RD'):
            raise Problem('Private lists and endless mixes are unavailable.')
        if not LIST.fullmatch(playlist):raise bad
        return 'list',playlist
    if VID.fullmatch(video):return 'video',video
    raise bad

def filename(s):
    s=re.sub(r'[\x00-\x1f\x7f<>:"/\\|?*\u202a-\u202e\u2066-\u2069]','_',s).strip(' .') or 'Video'
    if re.fullmatch(r'(?i)(aux|prn|nul|con|com[0-9¹²³]|lpt[0-9¹²³])\s*(\..*)?',s):s='_'+s
    return s.encode()[:208].decode(errors='ignore').rstrip(' .')

def clean(v):
    return str(v or '').replace('\x00','').strip()

def metadata(info):
    desc=clean(info.get('description'))
    words=[]
    for line in desc.splitlines():
        line=re.sub(r'https?://\S+','',line,flags=re.I)
        words.extend(re.findall(r'(?<![\w/#])#([\w][\w\u0300-\u036f-]{0,99})',line))
        match=re.match(r'^\s*(?:теги|тэги|tags|хештеги|хэштеги|ключевые слова|keywords)\s*[:：]\s*(.+)',line,re.I)
        if match:words.extend(x for x in re.split(r'[,;|•]',match[1]) if '#' not in x)
    tags={}
    for item in words+list(info.get('tags') or []):
        v=clean(item).strip('# .\t')
        if 0<len(v)<=100:tags.setdefault(v.casefold(),v)
        if len(tags)>=150:break
    def line(keys):
        match=re.search(r'(?im)^[ \t]*(?:'+keys+r')[ \t]*[:：][ \t]*([^\r\n]{1,160})$',desc)
        return clean(match[1]) if match else ''
    channel=clean(info.get('channel') or info.get('uploader'))
    artist=clean(info.get('artist') or line('artist|исполнитель|артист') or info.get('creator') or channel)
    album=clean(info.get('album') or line('album|альбом'))
    date=clean(info.get('release_date') or info.get('upload_date'))
    if re.fullmatch(r'\d{8}',date):date=f'{date[:4]}-{date[4:6]}-{date[6:]}'
    return dict(title=clean(info.get('title')) or info['id'],artist=artist,channel=channel,album=album,
                date=date,desc=desc,tags=list(tags.values()),url=WATCH+info['id'],
                license=clean(info.get('license')),rights=clean(info.get('copyright') or info.get('rights')))

def tag_output(path,m,jpeg):
    from mutagen.mp4 import MP4,MP4Cover,MP4FreeForm
    from mutagen.id3 import ID3,TIT2,TALB,TPE1,TPE2,TDRC,TCON,COMM,TXXX,WOAS,APIC,TRCK,TCOP,ID3NoHeaderError
    labels='; '.join(m['tags'])
    if path.suffix=='.mp3':
        try:data=ID3(path)
        except ID3NoHeaderError:data=ID3()
        if m.get('rights'):data.add(TCOP(encoding=3,text=[m['rights']]))
        if m.get('license'):data.add(TXXX(encoding=3,desc='LICENSE',text=[m['license']]))
        for cls,val in [(TIT2,m['title']),(TPE1,m['artist']),(TPE2,m['channel']),(TALB,m['album']),
                        (TDRC,m['date']),(TCON,labels),(TRCK,str(m.get('track') or ''))]:
            if val:data.add(cls(encoding=3,text=[val]))
        if labels:data.add(TXXX(encoding=3,desc='KEYWORDS',text=[labels]))
        if m['desc']:data.add(COMM(encoding=3,lang='eng',desc='',text=[m['desc']]))
        data.add(WOAS(url=m['url']))
        if jpeg:data.add(APIC(encoding=3,mime='image/jpeg',type=3,desc='Cover',data=jpeg))
        data.save(path,v2_version=3)
    else:
        f=MP4(path)
        if f.tags is None:f.add_tags()
        for key,val in {'©nam':m['title'],'©ART':m['artist'],'aART':m['channel'],'©alb':m['album'],
                        '©day':m['date'],'©cmt':m['desc'],'ldes':m['desc'],'desc':m['desc'][:240],
                        '©gen':labels,'keyw':labels,'purl':m['url']}.items():
            if val:f[key]=[val]
        if m.get('rights'):f['cprt']=[m['rights']]
        if m.get('license'):f['----:com.apple.iTunes:LICENSE']=[MP4FreeForm(m['license'].encode())]
        if labels:f['----:com.apple.iTunes:KEYWORDS']=[MP4FreeForm(labels.encode())]
        if jpeg:f['covr']=[MP4Cover(jpeg,imageformat=MP4Cover.FORMAT_JPEG)]
        if 0<(m.get('track') or 0)<=65535:f['trkn']=[(m['track'],0)]
        f.save()

def verify(path,m,jpeg):
    from mutagen.mp4 import MP4
    from mutagen.mp3 import MP3
    if path.suffix=='.mp3':
        f=MP3(path)
        ok=((not m.get('license') or str(f['TXXX:LICENSE'])==m['license']) and
            (not m.get('rights') or str(f['TCOP'])==m['rights']) and
            str(f['TIT2'])==m['title'] and (not jpeg or f.tags.getall('APIC')[0].data==jpeg)
            and (not m['tags'] or str(f['TXXX:KEYWORDS'])=='; '.join(m['tags'])))
    else:
        f=MP4(path)
        ok=((not m.get('license') or f['----:com.apple.iTunes:LICENSE'][0]==m['license'].encode()) and
            (not m.get('rights') or f['cprt'][0]==m['rights']) and
            f['©nam'][0]==m['title'] and (not jpeg or f['covr'][0]==jpeg)
            and (not m['tags'] or f['keyw'][0]=='; '.join(m['tags'])))
    if not ok or not f.info.length>0:raise Problem('Could not verify the file or metadata.')

def ff(args,check,limit=7200):
    check()
    with open('ff.log','wb') as log:
        proc=subprocess.Popen([FF,'-nostdin','-hide_banner','-y','-loglevel','error','-xerror',*args],
            stdin=subprocess.DEVNULL,stdout=subprocess.DEVNULL,stderr=log,
            creationflags=subprocess.CREATE_NO_WINDOW if WIN else 0)
        start=time.monotonic()
        try:
            while proc.poll() is None:
                check()
                if time.monotonic()-start>limit:raise Problem('Processing timed out.')
                try:proc.wait(timeout=.18)
                except subprocess.TimeoutExpired:pass
        finally:
            if proc.poll() is None:proc.kill();proc.wait()
    if proc.returncode:
        if 'No space left' in Path('ff.log').read_text('utf-8','replace'):raise Storage('Not enough storage space.')
        raise Problem('FFmpeg could not process this track.')

def cover_bytes(raw,check):
    Path('thumb.jpg').write_bytes(raw)
    ff(['-protocol_whitelist','file,pipe','-i','thumb.jpg','-an','-frames:v','1',
        '-vf',"scale='min(iw,1280)':-2",'-q:v','2','cover.jpg'],check,150)
    return Path('cover.jpg').read_bytes()

def thumbnail(y,info,check):
    base='https://i.ytimg.com/vi/'+info['id']+'/'
    links=[base+'maxresdefault.jpg',base+'hqdefault.jpg',base+'mqdefault.jpg']
    for pic in reversed(info.get('thumbnails') or []):
        url=pic.get('url') or ''
        if url.startswith(('https://i.ytimg.com/','https://i9.ytimg.com/')) and '.jpg' in url:
            links.insert(1,url);break
    for url in dict.fromkeys(links):
        check()
        try:
            with y.urlopen(url) as r:raw=r.read(8*1024*1024+1)
            if 500<len(raw)<=8*1024*1024:return cover_bytes(raw,check)
        except (Pause,Storage):raise
        except Exception:continue
    return None

def render(mode,video,audio,copy_audio,m,cover,check,rate=192):
    out=Path('result.'+mode)
    inp=lambda p: ['-protocol_whitelist','file,pipe','-i',str(p)]
    if mode=='mp4':
        split=audio!=video
        args=inp(video)+(inp(audio) if split else [])+['-map','0:v:0','-map',('1' if split else '0')+':a:0','-c:v','copy']
    else:args=inp(audio)+['-map','0:a:0','-vn']
    if mode=='mp3':args+=['-c:a','libmp3lame','-b:a',str(rate)+'k','-ac','2']
    elif copy_audio:args+=['-c:a','copy']
    else:args+=['-c:a','aac','-b:a','192k','-ac','2']
    if mode!='mp3':args+=['-movflags','+faststart']
    ff(args+['-map_metadata','0',str(out)],check)
    check()
    tag_output(out,m,cover)
    verify(out,m,cover)
    return out

def codec(f,k):
    return str(f.get(k) or 'none').lower()

def select_tracks(formats,mode,cap):
    valid=[f for f in formats if f.get('url') and not f.get('has_drm')
        and f.get('protocol') in ('http','https','m3u8_native','http_dash_segments')]
    videos=[f for f in valid if codec(f,'vcodec').startswith(('avc','av01','vp9','vp0','hev','hvc','h26'))]
    audios=[f for f in valid if codec(f,'acodec') not in ('none','unknown')
            and not codec(f,'acodec').startswith(('iamf','dts'))]
    def side(f):
        h,w=f.get('height') or 0,f.get('width') or 0
        return min(h,w) if h and w else h
    def ak(f):
        aac=codec(f,'acodec').startswith(('mp4a','aac'))
        return (codec(f,'vcodec')=='none',f.get('language_preference') or 0,(f.get('audio_channels') or 2)<=2,
            f.get('protocol')=='https',aac if mode!='mp3' else True,f.get('abr') or f.get('tbr') or 0)
    def vk(f):
        return (side(f),f.get('protocol')=='https',codec(f,'vcodec').startswith('avc'),f.get('fps') or 0,f.get('vbr') or f.get('tbr') or 0)
    if not audios:raise Problem('No accessible audio stream.')
    audio=max(reversed(audios),key=ak)
    if mode!='mp4':return None,audio
    if cap:videos=[f for f in videos if 0<side(f)<=cap]
    if not videos:raise Problem('No video at this resolution. Try Best.')
    video=max(reversed(videos),key=vk)
    if video in audios and codec(audio,'vcodec')!='none':audio=video
    return video,audio

class Log:
    def debug(self,msg): pass
    def warning(self,msg):
        if 'incomplete data' in msg.lower() or 'unable to download api page' in msg.lower():self.incomplete=True
    def error(self,msg): pass
    incomplete=False

def config(playlist=False):
    opts=dict(logger=Log(),quiet=True,no_warnings=False,noprogress=True,cachedir=False,
        js_runtimes={JS:{'path':EXE}},socket_timeout=20,extractor_retries=2,retries=3,
        fragment_retries=3,skip_unavailable_fragments=False,hls_prefer_native=True,fixup='never',
        noplaylist=not playlist,overwrites=True,format='bestaudio/best/bestvideo',
        ignore_no_formats_error=True,remote_components=set())
    if playlist:opts.update(extract_flat='in_playlist',lazy_playlist=True,skip_download=True)
    if NATIVE or WIN:opts['ffmpeg_location']=FF
    return opts

def reason(exc):
    if isinstance(exc,(Problem,Storage,Pause)):return str(exc)
    if isinstance(exc,OSError) and exc.errno in (28,13,30):return 'Check storage space and folder access.'
    line=str(exc).lower()
    if '429' in line or 'too many requests' in line:return 'YouTube rate limit reached. Try later.'
    if any(s in line for s in ('age-restricted','confirm your age','age verification','inappropriate')):return 'Age verification required.'
    if 'private' in line or 'members-only' in line:return 'Private or members-only content.'
    if 'sign in' in line or 'not a bot' in line or 'login required' in line:return 'YouTube requires sign-in or verification.'
    if '403' in line:return 'YouTube denied access to the stream (403).'
    if 'certificate' in line:return 'Certificate error. Check the date and connection.'
    if any(s in line for s in ('timeout','timed out','network is unreachable','name resolution','connection','getaddrinfo')):return 'Unable to reach YouTube. Check your connection.'
    if 'unavailable' in line or 'does not exist' in line or 'removed' in line or 'not available' in line:return 'Removed or unavailable.'
    if 'format' in line:return 'No stream in this format.'
    return 'Processing failed ('+type(exc).__name__+').'

def fetch(y,info,fmt,name,check,report):
    last=0
    def progress(d):
        nonlocal last
        check()
        t=time.monotonic()
        if t-last<.45:return
        last=t
        total=d.get('total_bytes') or d.get('total_bytes_estimate') or 0
        size=d.get('downloaded_bytes') or 0
        report(min(1,size/total) if total else 0)
    track={k:info.get(k) for k in ('id','title','extractor','extractor_key','webpage_url','duration')}
    track.update(fmt)
    y.add_progress_hook(progress)
    try:ok,_=y.dl(name,track)
    finally:y._progress_hooks.remove(progress)
    if not ok or not Path(name).stat().st_size:raise Problem('Incomplete download.')
    return name

def convert(y,item,cfg,check,update):
    check()
    info=y.extract_info(WATCH+item['id'],download=False,ie_key='Youtube')
    check()
    if not info or info.get('id')!=item['id']:raise Problem('No video information available.')
    if info.get('availability') in ('private','premium_only','subscriber_only','needs_auth') or info.get('age_limit',0) and int(info['age_limit'])>=18:
        raise Problem('This item requires restricted access.')
    if info.get('has_drm') or info.get('_has_drm') is True:
        raise Problem('Protected streams are not supported.')
    if info.get('live_status') in ('is_live','is_upcoming','post_live') or info.get('is_live'):
        raise Problem('This stream is live or still processing.')
    m=metadata(info)
    item['title']=m['title']
    if item.get('pos'):m['track']=item['pos']
    mode=cfg['mode']
    video,audio=select_tracks(info.get('formats') or [],mode,cfg['cap'])
    update('Fetching cover',4)
    cover=thumbnail(y,info,check)
    vfile=None
    if video:
        update('Downloading video',8)
        vfile=fetch(y,info,video,'video.bin',check,lambda f:update('Downloading video',8+int(68*f)))
    offset=76 if video else 8
    if video is audio:afile=vfile
    else:
        update('Downloading audio',offset)
        afile=fetch(y,info,audio,'audio.bin',check,lambda f:update('Downloading audio',offset+int((89-offset)*f)))
    update('Adding tags and cover',90)
    path=render(mode,vfile,afile,codec(audio,'acodec').startswith(('aac','mp4a')),m,cover,check,cfg['rate'])
    check()
    return path,filename(m['title'])+path.suffix,bool(cover)

def selftest(check,report):
    from yt_dlp import YoutubeDL
    with YoutubeDL(config()) as y:
        engine=y._js_runtimes.get(JS)
        if not engine or not engine.info or not engine.info.supported:raise Problem('Could not start '+JS+'.')
    report('Checking cover',22)
    cover=cover_bytes((ROOT/'check.jpg').read_bytes(),check)
    m=metadata({'id':'00000000000','title':'YTMD Test','channel':'YTMD','license':'Test licence','copyright':'Test rights','description':'#Audio\nTags: rock, pop'})
    for i,mode in enumerate(('m4a','mp3','mp4')):
        report('Checking '+mode.upper(),32+i*21)
        out=render(mode,ROOT/'check.mp4',ROOT/'check.m4a',True,m,cover,check)
        ff(['-i',str(out),'-map','0:a:0','-f','null','-'],check,150)
