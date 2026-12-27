#include <windows.h>
#include <roapi.h>
#include <systemmediatransportcontrolsinterop.h>
#include <winrt/Windows.Foundation.h>
#include <winrt/Windows.Media.h>
#include <jni.h>
#include "buttons.h"

using namespace winrt;
using namespace winrt::Windows::Media;
static SystemMediaTransportControls session{nullptr};
static event_token token{};
static Buttons pending;
static bool apartment=false;

#define API extern "C" JNIEXPORT
API void JNICALL Java_miumiu_Media_stop(JNIEnv*, jobject) {
    pending.stop();
    if (session) {
        try { session.ButtonPressed(token); } catch (...) {}
        try { session.IsEnabled(false); } catch (...) {}
        try { session.DisplayUpdater().ClearAll(); } catch (...) {}
        try { session.DisplayUpdater().Update(); } catch (...) {}
        session=nullptr;
    }
    if (apartment) { uninit_apartment(); apartment=false; }
}

API jint JNICALL Java_miumiu_Media_start(JNIEnv* env, jobject self, jlong handle) {
    try {
        auto hr=RoInitialize(RO_INIT_SINGLETHREADED);
        apartment=SUCCEEDED(hr);
        if (hr!=RPC_E_CHANGED_MODE) check_hresult(hr);
        auto interop=get_activation_factory<SystemMediaTransportControls,ISystemMediaTransportControlsInterop>();
        check_hresult(interop->GetForWindow(reinterpret_cast<HWND>(handle),
            guid_of<SystemMediaTransportControls>(),put_abi(session)));
        session.IsEnabled(false);
        session.IsPlayEnabled(true);
        session.IsPauseEnabled(true);
        session.IsNextEnabled(true);
        session.IsPreviousEnabled(true);
        session.IsStopEnabled(true);
        auto epoch=pending.start();
        token=session.ButtonPressed([epoch](auto const&, SystemMediaTransportControlsButtonPressedEventArgs const& args) {
            try { pending.push(epoch,static_cast<int>(args.Button())); } catch (...) {}
        });
        return 0;
    } catch (...) {
        auto code=to_hresult();
        Java_miumiu_Media_stop(env,self);
        return code;
    }
}

static hstring text(JNIEnv* env,jstring s) {
    std::wstring value(env->GetStringLength(s),0);
    env->GetStringRegion(s,0,static_cast<jsize>(value.size()),reinterpret_cast<jchar*>(value.data()));
    return hstring(value);
}

API jboolean JNICALL Java_miumiu_Media_publish(JNIEnv* env,jobject,jstring title,jstring artist,jstring album,jint state,jlong generation) {
    pending.track(state ? generation : -1);
    try {
        if (!state) { session.IsEnabled(false); return true; }
        auto data=session.DisplayUpdater();
        data.Type(MediaPlaybackType::Music);
        auto music=data.MusicProperties();
        music.Title(text(env,title));
        music.Artist(text(env,artist));
        music.AlbumTitle(text(env,album));
        data.Update();
        session.PlaybackStatus(state==1 ? MediaPlaybackStatus::Playing : MediaPlaybackStatus::Paused);
        session.IsEnabled(true);
        return true;
    } catch (...) { return false; }
}

API jint JNICALL Java_miumiu_Media_poll(JNIEnv*,jobject,jlong generation) {
    return pending.pop(generation);
}

// Short, opt-in notification. Never attach input or activate a foreign window.
static HWND island=nullptr;
static HFONT font=nullptr;
static WNDPROC previous=nullptr;
static HMONITOR monitor=nullptr;
static RECT work{};
static bool safe() {
    HWND front=GetForegroundWindow();
    RECT r{};
    MONITORINFO info{sizeof(info)};
    if (!front || !GetWindowRect(front,&r) || !GetMonitorInfoW(monitor,&info)
        || !EqualRect(&work,&info.rcWork)) return false;
    RECT m=info.rcMonitor;
    return r.left>m.left || r.top>m.top || r.right<m.right || r.bottom<m.bottom;
}
static LRESULT CALLBACK islandProc(HWND hwnd,UINT msg,WPARAM w,LPARAM l) {
    switch(msg) {
        case WM_NCHITTEST: return HTTRANSPARENT;
        case WM_MOUSEACTIVATE: return MA_NOACTIVATE;
        case WM_ERASEBKGND: return 1;
        case WM_TIMER:
            if (w==1 || !safe()) DestroyWindow(hwnd);
            return 0;
        case WM_PAINT: {
            PAINTSTRUCT ps{};
            auto dc=BeginPaint(hwnd,&ps);
            RECT r{};
            GetClientRect(hwnd,&r);
            wchar_t line[512]{};
            GetWindowTextW(hwnd,line,512);
            SetDCBrushColor(dc,RGB(27,27,34));
            FillRect(dc,&r,(HBRUSH)GetStockObject(DC_BRUSH));
            SetTextColor(dc,RGB(245,245,247));
            SetBkMode(dc,TRANSPARENT);
            auto original=SelectObject(dc,font);
            InflateRect(&r,-r.bottom/2,0);
            DrawTextW(dc,line,-1,&r,DT_CENTER|DT_SINGLELINE|DT_VCENTER|DT_END_ELLIPSIS|DT_NOPREFIX);
            SelectObject(dc,original);
            EndPaint(hwnd,&ps);
            return 0;
        }
        case WM_NCDESTROY:
            island=nullptr;
            DeleteObject(font);
            font=nullptr;
            break;
    }
    return CallWindowProcW(previous,hwnd,msg,w,l);
}

API jboolean JNICALL Java_miumiu_Media_notice(JNIEnv* env,jobject,jlong owner,jstring label) {
    if (island) DestroyWindow(island);
    if (!label) return false;
    monitor=MonitorFromWindow((HWND)owner,MONITOR_DEFAULTTONEAREST);
    MONITORINFO info{sizeof(info)};
    if (!GetMonitorInfoW(monitor,&info)) return false;
    work=info.rcWork;
    if (!safe()) return false;
    int dpi=GetDpiForWindow((HWND)owner);
    int w=MulDiv(344,dpi,96),h=MulDiv(48,dpi,96);
    if (!h || work.right-work.left<w || work.bottom-work.top<2*h) return false;
    HWND before=GetForegroundWindow();
    try {
        island=CreateWindowExW(WS_EX_TOOLWINDOW|WS_EX_NOACTIVATE|WS_EX_LAYERED|WS_EX_TRANSPARENT,
            L"STATIC",text(env,label).c_str(),WS_POPUP,(work.left+work.right-w)/2,work.top+h/3,w,h,
            nullptr,nullptr,GetModuleHandleW(nullptr),nullptr);
    } catch (...) { return false; }
    if (!island) return false;
    previous=(WNDPROC)SetWindowLongPtrW(island,GWLP_WNDPROC,(LONG_PTR)islandProc);
    if (!previous) { DestroyWindow(island); island=nullptr; return false; }
    font=CreateFontW(-h/3,0,0,0,FW_SEMIBOLD,0,0,0,DEFAULT_CHARSET,0,0,CLEARTYPE_QUALITY,0,L"Microsoft YaHei UI");
    auto region=CreateRoundRectRgn(0,0,w+1,h+1,h,h);
    if (!SetWindowRgn(island,region,FALSE)) DeleteObject(region);
    SetLayeredWindowAttributes(island,0,240,LWA_ALPHA);
    if (!SetTimer(island,1,2400,nullptr) || !SetTimer(island,2,80,nullptr) || !safe()) {
        DestroyWindow(island);
        return false;
    }
    SetWindowPos(island,HWND_TOP,0,0,0,0,SWP_SHOWWINDOW|SWP_NOACTIVATE|SWP_NOSIZE|SWP_NOMOVE);
    return before==GetForegroundWindow() && IsWindowVisible(island);
}
