"""YTMD Windows host. Local session, native folder picker and durable settings."""
import ctypes, json, os, secrets, shutil, subprocess, sys, threading, time, uuid, webbrowser
from pathlib import Path
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
import batch, compliance
from media import ROOT, WIN, Storage, filename

def default_lang():
    return 'ru' if WIN and (ctypes.windll.kernel32.GetUserDefaultUILanguage() & 1023)==25 else 'en'

def downloads():
    if WIN:
        ptr=ctypes.c_wchar_p()
        folder=uuid.UUID('374DE290-123F-4565-9164-39C4925E467B').bytes_le
        if ctypes.windll.shell32.SHGetKnownFolderPath(folder,0,None,ctypes.byref(ptr))==0:
            try:return Path(ptr.value)
            finally:ctypes.windll.ole32.CoTaskMemFree(ptr)
    return Path.home()/'Downloads'

def choose_folder(lang='en'):
    if not WIN:
        from tkinter import Tk,filedialog
        root=Tk();root.withdraw()
        try:return filedialog.askdirectory(title='Download folder')
        finally:root.destroy()
    from ctypes import wintypes as w
    class BrowseInfo(ctypes.Structure):
        _fields_=[('owner',w.HWND),('root',ctypes.c_void_p),('display',w.LPWSTR),
                  ('title',w.LPCWSTR),('flags',w.UINT),('callback',ctypes.c_void_p),
                  ('data',w.LPARAM),('image',ctypes.c_int)]
    ole=ctypes.windll.ole32
    shell=ctypes.windll.shell32
    shell.SHBrowseForFolderW.restype=ctypes.c_void_p
    shell.SHGetPathFromIDListW.argtypes=[ctypes.c_void_p,w.LPWSTR]
    ole.CoTaskMemFree.argtypes=[ctypes.c_void_p]
    ole.CoInitialize(None)
    try:
        display=ctypes.create_unicode_buffer(512)
        path=ctypes.create_unicode_buffer(32768)
        from winframe import handle
        title='YTMD · Папка для загрузок' if lang=='ru' else 'YTMD · Download folder'
        b=BrowseInfo(handle(),None,ctypes.cast(display,w.LPWSTR),title,0x51,None,0,0)
        pidl=shell.SHBrowseForFolderW(ctypes.byref(b))
        if not pidl:return ''
        try:
            if shell.SHGetPathFromIDListW(pidl,path):return path.value
        finally:ole.CoTaskMemFree(pidl)
    finally:ole.CoUninitialize()
    return ''

def save_file(job,directory,msg):
    mode=msg['mode']
    if mode not in ('mp4','m4a','mp3'):raise Storage('Unsupported format.')
    src=job/'work'/('result.'+mode)
    stem=filename(msg['name'].rsplit('.',1)[0])
    directory=Path(directory)
    dest=directory/('.ytmd-'+uuid.uuid4().hex+'.part')
    try:
        directory.mkdir(exist_ok=True,parents=True)
        if WIN:
            size=244-len(str(directory).encode('utf-16-le'))//2
            if size<10:raise OSError()
            stem=filename(stem.encode('utf-16-le')[:2*size].decode('utf-16-le','ignore'))
        with dest.open('xb') as f,src.open('rb') as r:
            shutil.copyfileobj(r,f,512*1024)
            f.flush();os.fsync(f.fileno())
        index=1
        while True:
            name=stem+('' if index==1 else f' ({index})')+'.'+mode
            target=directory/name
            try:
                if WIN:os.rename(dest,target)
                else:os.link(dest,target)
                break
            except FileExistsError:index+=1
        batch.store(job/'receipt.json',dict(msg,ok=True,name=name))
        return name
    except OSError as e:
        if e.errno==28:raise Storage('Not enough space in the download folder.')
        raise Storage('Cannot save the file. Check the folder and available space.')
    finally:
        try:dest.unlink(missing_ok=True)
        except OSError:pass

class Host:
    def __init__(self,home):
        self.home=Path(home)
        self.job=self.home/'job'
        self.job.mkdir(parents=True,exist_ok=True)
        self.docs=compliance.data()
        self.consent=self.home/'consent.json'
        self.prefs=self.home/'settings.json'
        self.default=downloads()/'YTMD'
        self.settings=batch.read(self.prefs,{})
        self.folder=Path(self.settings.get('folder') or self.default)
        self.lock=threading.RLock()
        self.idle=time.monotonic()
        self.busy=False
        self.picking=False
        self.error=''
        self.state=batch.start_state(self.job)
    def snapshot(self):
        with self.lock:
            self.idle=time.monotonic()
            record=batch.read(self.consent)
            if not compliance.current(record,self.docs):
                return dict(accepted=False,notice=self.error,settings={'theme':self.settings.get('theme','dark'),'lang':self.settings.get('lang',default_lang())})
            return dict(self.state,accepted=True,acceptedAt=record['acceptedAt'],platform='windows',folder=str(self.folder),settings=self.settings,
                        picking=self.picking,busy=self.busy,notice=self.error)
    def setfolder(self,path):
        with self.lock:
            p=Path(path) if path else self.default
            if not p.is_absolute() or (path and not p.is_dir()):raise OSError()
            prefs=dict(self.settings,folder=str(p))
            batch.store(self.prefs,prefs)
            self.settings=prefs
            self.folder=p
    def picker(self):
        try:
            path=choose_folder(self.settings.get('lang',default_lang()))
            if path:self.setfolder(path)
        except Exception:self.error='Unable to select a folder.'
        finally:self.picking=False
    def action(self,req):
        action=req.get('action')
        if action=='state':return self.snapshot()
        with self.lock:
            self.error=''
            if action=='accept':
                if req.get('agree') is True and req.get('digest')==self.docs['digest'] and req.get('version')==self.docs['version']:
                    if not compliance.current(batch.read(self.consent),self.docs):
                        try:
                            if req.get('lang') in ('en','ru'):
                                self.settings['lang']=req['lang']
                                batch.store(self.prefs,self.settings)
                            batch.store(self.consent,compliance.receipt(self.docs))
                        except OSError:self.error='Cannot save your choice. Check local storage and try again.'
                else:self.error='Please review the current terms.'
                return self.snapshot()
            if not compliance.current(batch.read(self.consent),self.docs) and action!='pause':
                self.error='Review the terms before continuing.'
                return self.snapshot()
            if action=='settings':
                prefs=self.settings.copy()
                for key,allowed in [('lang',('en','ru')),('theme',('dark','light')),('mode',('audio','video')),('audio',(0,1,2)),('video',(0,1,2,3,4))]:
                    if req.get(key) in allowed:prefs[key]=req[key]
                batch.store(self.prefs,prefs)
                if WIN and self.settings.get('theme','dark')!=prefs.get('theme','dark'):
                    from winframe import update_titlebar
                    update_titlebar(prefs['theme'])
                self.settings=prefs
            elif action=='channel':
                try:
                    if WIN:os.startfile('https://t.me/nbs_st')
                    else:webbrowser.open('https://t.me/nbs_st')
                except OSError:self.error='Unable to open Telegram.'
            elif action=='paste' and WIN:
                from winframe import clipboard_text
                text=clipboard_text()
                if not text:self.error='Clipboard is empty.'
                return dict(self.snapshot(),incoming=[text] if text else [])
            elif action=='pause' and self.busy:
                (self.job/'pause').touch()
                self.state['stage']='Pausing…'
            elif action=='open':
                try:
                    self.folder.mkdir(parents=True,exist_ok=True)
                    if WIN:os.startfile(str(self.folder))
                    else:subprocess.Popen(['xdg-open',str(self.folder)])
                except OSError:self.error='Could not open the download folder.'
            elif not self.busy and not self.picking:
                if action=='pick':
                    self.picking=True
                    threading.Thread(target=self.picker,daemon=True).start()
                elif action=='clear':
                    batch.reset(self.job)
                    self.state=batch.blank(self.job)
                elif action in ('test','start','resume','retry'):
                    if action=='start':
                        try:batch.plan(req)
                        except batch.Problem as e:
                            self.error=str(e)
                            return self.snapshot()
                    (self.job/'pause').unlink(missing_ok=True)
                    self.busy=True
                    self.state=dict(batch.blank(self.job),status='busy',stage='Preparing',test=action=='test')
                    threading.Thread(target=self.worker,args=(req,),daemon=True).start()
            return self.snapshot()
    def worker(self,req):
        def answer(data):
            proc.stdin.write(batch.encode(data)+'\n');proc.stdin.flush()
        try:
            exe=str(ROOT/'python.exe') if WIN else sys.executable
            with subprocess.Popen([exe,'-B','-X','utf8','-u',str(ROOT/'batch.py')],cwd=self.job,
                    stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,
                    encoding='utf-8',errors='replace',creationflags=subprocess.CREATE_NO_WINDOW if WIN else 0) as proc:
                answer(req)
                for line in proc.stdout:
                    try:d=json.loads(line)
                    except ValueError:continue
                    if d.get('kind')=='ready':
                        try:reply=dict(ok=True,name=save_file(self.job,self.folder,d))
                        except (OSError,Storage) as e:reply=dict(ok=False,error=str(e) if isinstance(e,Storage) else 'Cannot write to the selected folder.')
                        answer(reply)
                    elif d.get('kind')=='state':
                        with self.lock:self.state=d
        finally:
            with self.lock:
                if self.state['status']=='busy':
                    self.state=batch.start_state(self.job)
                    if self.state['status']!='paused':self.state.update(status='error',stage='Unable to start. Extract the complete archive.')
                self.busy=False
                self.idle=time.monotonic()

def server(host,html):
    key='/'+secrets.token_urlsafe(27)+'/'
    class Handler(BaseHTTPRequestHandler):
        def log_message(self,*a):pass
        def good(self):return self.headers.get('Host')==address
        def respond(self,data,mime):
            self.send_response(200)
            self.send_header('Content-Type',mime+'; charset=utf-8')
            self.send_header('Cache-Control','no-store')
            self.send_header('Content-Security-Policy',"default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; font-src data:; img-src data:; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'")
            self.send_header('X-Content-Type-Options','nosniff')
            self.send_header('Referrer-Policy','no-referrer')
            self.send_header('Content-Length',str(len(data)))
            self.end_headers();self.wfile.write(data)
        def do_GET(self):
            if self.good() and self.path==key:
                theme=host.settings.get('theme','dark')
                return self.respond(html.replace(b'data-theme="dark"',b'data-theme="light"',1) if theme=='light' else html,'text/html')
            self.send_error(404)
        def do_POST(self):
            if (not self.good() or self.path!=key+'api' or self.headers.get('Origin')!=origin
                or self.headers.get('X-YTMD')!='1'):return self.send_error(403)
            try:
                size=int(self.headers.get('Content-Length','0'))
                if size<1 or size>32*1024*1024:return self.send_error(413)
                d=host.action(json.loads(self.rfile.read(size)))
                self.respond(batch.encode(d).encode(),'application/json')
            except (ValueError,OSError,TypeError,AttributeError):self.send_error(400)
    srv=ThreadingHTTPServer(('127.0.0.1',0),Handler)
    address='127.0.0.1:'+str(srv.server_address[1])
    origin='http://'+address
    return srv,origin+key

def main():
    home=Path(os.getenv('LOCALAPPDATA',Path.home()/'.local/share'))/'YTMD'
    home.mkdir(exist_ok=True,parents=True)
    if WIN:
        import msvcrt,winframe
        guard=(home/'instance.lock').open('a+b')
        guard.seek(0)
        try:msvcrt.locking(guard.fileno(),msvcrt.LK_NBLCK,1)
        except OSError:
            for i in range(12):
                if winframe.activate():return
                time.sleep(.15)
            return
    host=Host(home)
    srv,url=server(host,(ROOT/'index.html').read_bytes())
    thread=threading.Thread(target=srv.serve_forever,daemon=True)
    thread.start()
    try:
        if WIN:
            winframe.open_app(ROOT,url,home/'WebView',host.settings.get('lang',default_lang()),host.settings.get('theme','dark'))
            if host.busy:host.action({'action':'pause'})
        else:webbrowser.open(url)
        while host.busy or host.picking or (not WIN and time.monotonic()-host.idle<150):time.sleep(.25)
    finally:
        srv.shutdown();srv.server_close()
if __name__=='__main__':main()
