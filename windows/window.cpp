// GPL-3.0-or-later. Fixed native frame around YTMD's loopback UI.
#define WIN32_LEAN_AND_MEAN
#define NOMINMAX
#include <windows.h>
#include <shellapi.h>
#include <string>
#include <algorithm>
#include <objbase.h>
#include <shobjidl.h>
#include <dwmapi.h>
#include "WebView2.h"
namespace {
constexpr DWORD style=WS_CAPTION|WS_SYSMENU|WS_MINIMIZEBOX|WS_CLIPCHILDREN;
constexpr DWORD extra=WS_EX_APPWINDOW;
constexpr wchar_t windowClass[]=L"YTMD.NBS.5.Fixed";
HWND mainWindow=nullptr;
ICoreWebView2Controller* controller=nullptr;
std::wstring location;
bool russian=false,problem=false;
int fixedWidth=0,fixedHeight=0;
void resizeContent(){
    if(!controller||!mainWindow)return;
    RECT rect={};GetClientRect(mainWindow,&rect);
    controller->put_Bounds(rect);
}
void place(HWND h,HMONITOR monitor,UINT dpi,const RECT* suggested=nullptr){
    MONITORINFO m={};m.cbSize=sizeof(m);
    if(!GetMonitorInfoW(monitor,&m))return;
    RECT rect={0,0,MulDiv(548,dpi,96),MulDiv(528,dpi,96)};
    AdjustWindowRectExForDpi(&rect,style,FALSE,extra,dpi);
    const auto &a=m.rcWork;
    int w=a.right-a.left,high=a.bottom-a.top;
    int padding=std::min({(int)dpi/4,w/14,high/14});
    fixedWidth=std::min<int>(rect.right-rect.left,w-2*padding);
    fixedHeight=std::min<int>(rect.bottom-rect.top,high-2*padding);
    int left=a.left+(w-fixedWidth)/2,top=a.top+(high-fixedHeight)/2;
    if(suggested){
        left=std::clamp<LONG>(suggested->left,a.left,a.right-fixedWidth);
        top=std::clamp<LONG>(suggested->top,a.top,a.bottom-fixedHeight);
    }
    SetWindowPos(h,nullptr,left,top,fixedWidth,fixedHeight,SWP_NOZORDER|SWP_NOACTIVATE);
    resizeContent();
}
void failure(){
    if(problem||!mainWindow)return;
    problem=true;
    MessageBoxW(mainWindow,russian?
        L"Не удалось запустить WebView2. Переустановите YTMD.":
        L"Could not start WebView2. Please reinstall YTMD.",L"YTMD",MB_OK|MB_ICONERROR);
    PostMessageW(mainWindow,WM_CLOSE,0,0);
}
LRESULT CALLBACK procedure(HWND h,UINT message,WPARAM w,LPARAM l){
    switch(message){
        case WM_APP+5:{
            BOOL dark=w!=0;
            DwmSetWindowAttribute(h,20,&dark,sizeof(dark));return 0;
        }
        case WM_GETMINMAXINFO:
            if(fixedWidth>0){
                auto m=reinterpret_cast<MINMAXINFO*>(l);
                m->ptMinTrackSize=m->ptMaxTrackSize=POINT{fixedWidth,fixedHeight};
                return 0;
            }break;
        case WM_SYSCOMMAND:
            if((w&0xfff0)==SC_MAXIMIZE||(w&0xfff0)==SC_SIZE)return 0;
            break;
        case WM_NCLBUTTONDBLCLK:if(w==HTCAPTION)return 0;break;
        case WM_WINDOWPOSCHANGING:{
            auto p=reinterpret_cast<WINDOWPOS*>(l);
            if(fixedWidth&&!(p->flags&SWP_NOSIZE)&&!IsIconic(h)){
                p->cx=fixedWidth;p->cy=fixedHeight;
            }break;
        }
        case WM_DPICHANGED:{
            auto r=reinterpret_cast<RECT*>(l);
            place(h,MonitorFromRect(r,MONITOR_DEFAULTTONEAREST),HIWORD(w),r);return 0;
        }
        case WM_DISPLAYCHANGE:place(h,MonitorFromWindow(h,MONITOR_DEFAULTTONEAREST),GetDpiForWindow(h));break;
        case WM_MOVE:if(controller)controller->NotifyParentWindowPositionChanged();break;
        case WM_SIZE:
            if(controller)controller->put_IsVisible(w!=SIZE_MINIMIZED);
            if(w!=SIZE_MINIMIZED)resizeContent();
            return 0;
        case WM_SETFOCUS:
            if(controller)controller->MoveFocus(COREWEBVIEW2_MOVE_FOCUS_REASON_PROGRAMMATIC);
            break;
        case WM_DESTROY:
            mainWindow=nullptr;
            if(controller){controller->Close();controller->Release();controller=nullptr;}
            PostQuitMessage(0);return 0;
    }
    return DefWindowProcW(h,message,w,l);
}
template<class T> class Callback:public T{
    LONG ref=1;IID iid={};
protected:
    explicit Callback(const wchar_t* id){IIDFromString(id,&iid);}
    virtual ~Callback()=default;
public:
    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID id,void** out) override {
        if(!out)return E_POINTER;
        *out=nullptr;
        if(!IsEqualIID(id,IID_IUnknown)&&!IsEqualIID(id,iid))return E_NOINTERFACE;
        *out=static_cast<T*>(this);AddRef();return S_OK;
    }
    ULONG STDMETHODCALLTYPE AddRef() override {return InterlockedIncrement(&ref);}
    ULONG STDMETHODCALLTYPE Release() override {ULONG n=InterlockedDecrement(&ref);if(!n)delete this;return n;}
};
class Ready final:public Callback<ICoreWebView2CreateCoreWebView2ControllerCompletedHandler>{
public:
    Ready():Callback(L"{6c4819f3-c9b7-4260-8127-c9f5bde7f68c}"){}
    HRESULT STDMETHODCALLTYPE Invoke(HRESULT result,ICoreWebView2Controller* view) override {
        if(!mainWindow)return S_OK;
        if(FAILED(result)||!view){failure();return S_OK;}
        controller=view;controller->AddRef();
        ICoreWebView2* web=nullptr;
        if(FAILED(view->get_CoreWebView2(&web))||!web){failure();return S_OK;}
        ICoreWebView2Settings* s=nullptr;
        if(SUCCEEDED(web->get_Settings(&s))&&s){
            s->put_IsStatusBarEnabled(FALSE);s->put_AreDevToolsEnabled(FALSE);
            s->put_IsZoomControlEnabled(FALSE);s->put_AreHostObjectsAllowed(FALSE);
            s->put_IsWebMessageEnabled(FALSE);
            IID iid={};IIDFromString(L"{fdb5ab74-af33-4854-84f0-0a631deb5eba}",&iid);
            ICoreWebView2Settings3* s3=nullptr;
            if(SUCCEEDED(s->QueryInterface(iid,reinterpret_cast<void**>(&s3)))&&s3){
                s3->put_AreBrowserAcceleratorKeysEnabled(FALSE);s3->Release();
            }
            s->Release();
        }
        resizeContent();view->put_IsVisible(TRUE);
        HRESULT hr=web->Navigate(location.c_str());
        web->Release();if(FAILED(hr))failure();
        return S_OK;
    }
};
class Environment final:public Callback<ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler>{
public:
    Environment():Callback(L"{4e8a3389-c9d8-4bd2-b6b5-124fee6cc14d}"){}
    HRESULT STDMETHODCALLTYPE Invoke(HRESULT result,ICoreWebView2Environment* env) override {
        if(!mainWindow)return S_OK;
        if(FAILED(result)||!env){failure();return S_OK;}
        auto ready=new Ready();
        HRESULT hr=env->CreateCoreWebView2Controller(mainWindow,ready);
        ready->Release();if(FAILED(hr))failure();
        return S_OK;
    }
};
}
extern "C" __declspec(dllexport) int WINAPI ShowYTMD(const wchar_t* url,const wchar_t* profile,int ru,int light){
    if(!url||!profile||wcsncmp(url,L"http://127.0.0.1:",17)!=0)return 1;
    SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
    if(FAILED(OleInitialize(nullptr)))return 1;
    HMODULE mod=GetModuleHandleW(L"YTMDWindow.dll");
    location=url;russian=ru;
    WNDCLASSEXW wc={};wc.cbSize=sizeof(wc);wc.hInstance=mod;wc.lpszClassName=windowClass;
    wc.lpfnWndProc=procedure;wc.hCursor=LoadCursorW(nullptr,IDC_ARROW);
    wc.hbrBackground=(HBRUSH)GetStockObject(light?WHITE_BRUSH:BLACK_BRUSH);
    wc.hIcon=LoadIconW(mod,MAKEINTRESOURCEW(1));
    wc.hIconSm=(HICON)LoadImageW(mod,MAKEINTRESOURCEW(1),IMAGE_ICON,16,16,LR_DEFAULTCOLOR);
    if(!RegisterClassExW(&wc)){OleUninitialize();return 1;}
    POINT pointer={};GetCursorPos(&pointer);
    HMONITOR display=MonitorFromPoint(pointer,MONITOR_DEFAULTTONEAREST);
    mainWindow=CreateWindowExW(extra,windowClass,L"YTMD",style,pointer.x,pointer.y,1,1,nullptr,nullptr,mod,nullptr);
    if(!mainWindow){OleUninitialize();return 1;}
    place(mainWindow,display,GetDpiForWindow(mainWindow));
    BOOL dark=!light;DwmSetWindowAttribute(mainWindow,20,&dark,sizeof(dark));
    ShowWindow(mainWindow,SW_SHOWNORMAL);UpdateWindow(mainWindow);
    auto loader=LoadLibraryExW(L"WebView2Loader.dll",nullptr,LOAD_LIBRARY_SEARCH_APPLICATION_DIR);
    auto create=loader?reinterpret_cast<decltype(&CreateCoreWebView2EnvironmentWithOptions)>(
        GetProcAddress(loader,"CreateCoreWebView2EnvironmentWithOptions")):nullptr;
    if(!create)failure();
    else{
        auto callback=new Environment();
        HRESULT result=create(nullptr,profile,nullptr,callback);
        callback->Release();
        if(FAILED(result))failure();
    }
    MSG msg={};
    while(GetMessageW(&msg,nullptr,0,0)>0){TranslateMessage(&msg);DispatchMessageW(&msg);}
    OleUninitialize();
    return problem?2:0;
}
