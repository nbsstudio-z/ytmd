"""Restartable queue. Host and worker exchange JSON Lines over stdio."""
import json, os, shutil, sys, time, uuid
from pathlib import Path
import media
from media import Problem, Pause, Storage, reason

def encode(o):
    return json.dumps(o,ensure_ascii=False,separators=(',',':'))

def store(path,value):
    p=Path(path)
    tmp=p.with_suffix('.tmp')
    with tmp.open('w',encoding='utf-8') as f:
        f.write(encode(value))
        f.flush()
        os.fsync(f.fileno())
    os.replace(tmp,p)

def read(path,default=None):
    try:return json.loads(Path(path).read_text('utf-8'))
    except (ValueError,OSError):return default

def emit(data):print(encode(data),flush=True)

def save_out(request):
    emit(request)
    answer=json.loads(sys.stdin.readline())
    if not answer.get('ok'):raise Storage(answer.get('error') or 'Could not save this file. Check your folder.')
    return answer['name']

def blank(job):
    return {'status':'idle','done':0,'total':0,'failed':0,'missing':0,'duplicates':0,'errors':[]}

def start_state(job):
    state=read(job/'brief.json') or blank(job)
    if state['status']=='busy' or (state['status']=='idle' and (job/'queue.json').is_file()):
        state.update(status='paused',stage='Download interrupted')
    return state

def reset(job):
    for name in ('queue.json','journal','receipt.json','brief.json','pause'):
        (job/name).unlink(missing_ok=True)
    shutil.rmtree(job/'work',ignore_errors=True)

def plan(req):
    links=req.get('links')
    if not isinstance(links,list) or not links:raise Problem('Add a link first.')
    if req.get('mode') not in ('mp4','m4a','mp3'):raise Problem('Choose a format.')
    sources=[]
    seen=set()
    dup=0
    for i,link in enumerate(links,1):
        try:t,key=media.parse(link)
        except Problem as ex:raise Problem(f'Link {i}. {ex}')
        if (t,key) in seen:dup+=1;continue
        seen.add((t,key))
        src=dict(kind=t,key=key,rows=[])
        if t=='video':src['rows']=[dict(id=key,title=key)]
        sources.append(src)
    return dict(token=uuid.uuid4().hex,mode=req['mode'],cap=req.get('cap') if req.get('cap') in (360,480,720,1080,1440,2160) else 0,
        rate=320 if req.get('rate')==320 else 192,sources=sources,duplicates=dup)

def flatten(q):
    items={}
    dup=q['duplicates']
    for src in q['sources']:
        for row in src['rows']:
            if row['id'] in items:dup+=1
            else:items[row['id']]=row
    return list(items.values()),dup

def expand(y,src,check,report):
    check()
    y.params['logger'].incomplete=False
    pl=y.extract_info(media.PLAY+src['key'],download=False,process=False,ie_key='YoutubeTab')
    if not pl or pl.get('entries') is None:raise Problem('Playlist unavailable.')
    title=pl.get('title') or 'Playlist'
    src['title']=title
    n=pl.get('playlist_count')
    expected=int(n) if str(n).isdigit() else 0
    rows=[]
    skipped=0
    pos=0
    for pos,row in enumerate(pl['entries'],1):
        check()
        if row and media.VID.fullmatch(str(row.get('id') or '')):
            rows.append(dict(id=row['id'],title=row.get('title') or row['id'],pos=pos))
        else:skipped+=1
        if pos==1 or pos%25==0:report(title,pos,expected)
    if not rows:raise Problem('No accessible videos in this playlist.')
    if y.params['logger'].incomplete and (not expected or pos<expected):
        raise Problem('Incomplete playlist response. Retry later.')
    if expected>pos:src['warning']=f'Found {pos} of {expected}. Some videos may be hidden.'
    else:src.pop('warning',None)
    src['rows']=rows
    src['skipped']=skipped
    report(title,pos,expected)

def run(req,job,notify=emit,save=save_out,factory=None,delay=1.1):
    job=Path(job).resolve()
    job.mkdir(exist_ok=True,parents=True)
    work=job/'work'
    work.mkdir(exist_ok=True)
    prev=Path.cwd()
    os.chdir(work)
    def clean():
        for p in work.iterdir():
            if p.is_file():p.unlink()
            elif p.is_dir():shutil.rmtree(p)
    def check():
        if (job/'pause').exists():raise Pause('Paused')
    def send(**patch):
        state.update(**patch)
        notify(dict(kind='state',**state))
    def commit(**patch):
        state.update(**patch)
        store(job/'brief.json',state)
        notify(dict(kind='state',**state))
    def update(stage,pct):
        send(stage=stage,pct=pct,title=(item.get('title') if item else ''))
    state=blank(job)
    state.update(status='busy',stage='Preparing',pct=0)
    item=None
    q=None
    records={}
    def journal(data):
        with (job/'journal').open('ab') as f:
            f.write(b'\n'+encode(data).encode()+b'\n')
            f.flush();os.fsync(f.fileno())
        records[data['id']]=data
    def finish(status,message):
        if q:commit(status=status,stage=message,pct=100 if status=='finished' else 0)
        else:send(status=status,stage=message,pct=0)
    try:
        clean()
        action=req.get('action')
        if action=='test':
            send(test=True,stage='Checking engine')
            media.selftest(check,update)
            send(status='tested',stage='Self-test passed',title='MP4, M4A, MP3, tags and cover art',pct=100)
            return
        if action=='start':
            new=plan(req)
            store(job/'queue.json',new)
            q=new
            for name in ('receipt.json','journal'):(job/name).unlink(missing_ok=True)
        elif action in ('resume','retry'):
            q=read(job/'queue.json')
            if not q:raise Problem('No saved queue.')
            if (job/'journal').exists():
                with (job/'journal').open('rb') as f:
                    for raw in f:
                        if not raw.strip():continue
                        try:r=json.loads(raw)
                        except ValueError:continue
                        if r.get('token')==q['token']:records[r['id']]=r
            receipt=read(job/'receipt.json')
            if receipt and receipt.get('token')==q['token'] and receipt.get('ok'):
                if not records.get(receipt['id'],{}).get('ok'):journal(receipt)
        else:raise Problem('Unknown action.')
        state['mode']=q['mode']
        state['done']=sum(1 for r in records.values() if r.get('ok'))
        state['total']=len(flatten(q)[0])
        state['last']=next((r['name'] for r in reversed(list(records.values())) if r.get('ok')),'')
        commit(stage='Preparing queue')
        if factory is None:
            from yt_dlp import YoutubeDL
            factory=YoutubeDL
        check()
        sources=q['sources']
        pending=[s for s in sources if s['kind']=='list' and (not s['rows'] or (action=='retry' and s.get('warning')))]
        if pending:
            with factory(media.config(True)) as y:
                for idx,src in enumerate(pending,1):
                    prefix='Playlist '+str(idx)+' of '+str(len(pending))
                    def listing(name,pos,total):
                        send(stage=prefix+' · '+str(pos)+(' / '+str(total) if total else '')+' items',title=name,pct=min(100,int(100*pos/total)) if total else 0)
                    send(stage=prefix,title='Reading playlist',pct=0)
                    try:
                        expand(y,src,check,listing)
                        src.pop('error',None)
                    except (Pause,Storage):raise
                    except Exception as exc:src['error']=reason(exc)
                    store(job/'queue.json',q)
                    check()
        items,dup=flatten(q)
        issue=[(s.get('title') or s['key'])+' — '+(s.get('error') or s.get('warning')) for s in sources if s.get('error') or s.get('warning')]
        missing=sum(s.get('skipped',0) for s in sources)
        state.update(total=len(items),duplicates=dup,missing=missing,sourceErrors=len(issue),title='',stage='Queue ready',pct=0)
        def counts():
            errs=[r['error'] for r in records.values() if not r.get('ok')]
            state.update(done=sum(1 for r in records.values() if r.get('ok')),failed=len(errs),errors=(issue+errs)[-5:],
                noCover=sum(1 for r in records.values() if r.get('ok') and r.get('noCover')))
        counts()
        commit()
        streak=0
        with factory(media.config()) as y:
            for index,item in enumerate(items,1):
                key=item['id']
                if key in records and (records[key].get('ok') or action!='retry'):continue
                check()
                clean()
                state.update(current=index,title=item['title'],pct=0)
                data=dict(id=key,token=q['token'])
                update('Reading video details',1)
                try:
                    path,name,cover=media.convert(y,item,q,check,update)
                    update('Saving file',98)
                    check()
                    data['noCover']=not cover
                    actual=save(dict(kind='ready',name=name,mode=q['mode'],**data))
                    data.update(ok=True,name=actual)
                    state['last']=actual
                    streak=0
                except (Pause,Storage):raise
                except Exception as ex:
                    check()
                    message=reason(ex)
                    if isinstance(ex,OSError) and ex.errno in (28,13,30):raise Storage(message)
                    if 'rate limit' in message or 'sign-in' in message:raise Pause(message)
                    streak=streak+1 if any(s in message for s in ('403','connection','Certificate')) else 0
                    if streak>=3:raise Pause(message+' Queue paused.')
                    data.update(ok=False,error=item['title']+' — '+message)
                journal(data)
                (job/'receipt.json').unlink(missing_ok=True)
                counts()
                commit(pct=100,stage='Saved' if data['ok'] else 'Skipped')
                clean()
                if delay and index<len(items):
                    end=time.monotonic()+delay
                    while end>time.monotonic():
                        check()
                        time.sleep(min(.22,max(0,end-time.monotonic())))
        finish('finished','Finished with issues' if issue or state['failed'] or missing else 'Download complete')
    except (Pause,Storage) as e:
        finish('paused' if q else 'error',str(e))
    except Exception as ex:
        finish('paused' if q else 'error',reason(ex))
    finally:
        try:clean()
        except OSError:pass
        os.chdir(prev)

if __name__=='__main__':run(json.loads(sys.stdin.readline()),Path.cwd())
