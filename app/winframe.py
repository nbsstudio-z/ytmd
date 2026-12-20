"""Fixed native Win32 window. Content comes from the desktop host on loopback."""
import ctypes
from ctypes import wintypes as w
from pathlib import Path
import re
def open_app(directory,url,profile,lang,theme):
    if not re.fullmatch(r'http://127\.0\.0\.1:\d+/[\w-]+/',url):raise ValueError("Invalid local origin")
    try:
        lib=ctypes.WinDLL(str(Path(directory)/'YTMDWindow.dll'))
        launch=lib.ShowYTMD
        launch.argtypes=[ctypes.c_wchar_p,ctypes.c_wchar_p,ctypes.c_int,ctypes.c_int]
        launch.restype=ctypes.c_int
        if launch(url,str(profile),int(lang=='ru'),int(theme=='light'))!=1:return
    except OSError:pass
    info="Не удалось открыть окно. Переустановите YTMD." if lang=='ru' else "Could not open the window. Reinstall YTMD."
    ctypes.windll.user32.MessageBoxW(None,info,'YTMD',0x10)

def handle():
    u=ctypes.windll.user32
    u.FindWindowW.argtypes=[w.LPCWSTR,w.LPCWSTR]
    u.FindWindowW.restype=w.HWND
    return u.FindWindowW('YTMD.NBS.5.Fixed',None)
def activate():
    u=ctypes.windll.user32
    h=handle()
    if h:
        h=w.HWND(h)
        if u.IsIconic(h):u.ShowWindow(h,9)
        u.SetForegroundWindow(h)
    return bool(h)
def update_titlebar(theme):
    u=ctypes.windll.user32
    u.PostMessageW.argtypes=[w.HWND,w.UINT,w.WPARAM,w.LPARAM]
    h=handle()
    if h:u.PostMessageW(h,0x8005,int(theme=='dark'),0)
def clipboard_text():
    u,k=ctypes.windll.user32,ctypes.windll.kernel32
    u.GetClipboardData.argtypes=[ctypes.c_uint]
    u.GetClipboardData.restype=ctypes.c_void_p
    k.GlobalLock.argtypes=[ctypes.c_void_p]
    k.GlobalLock.restype=ctypes.c_void_p
    k.GlobalUnlock.argtypes=[ctypes.c_void_p]
    if not u.OpenClipboard(None):return ''
    try:
        data=u.GetClipboardData(13)
        if not data:return ''
        ptr=k.GlobalLock(data)
        if not ptr:return ''
        try:return ctypes.wstring_at(ptr)
        finally:k.GlobalUnlock(data)
    finally:u.CloseClipboard()
