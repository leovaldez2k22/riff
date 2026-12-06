// Riff-owned WebView2 window. Constructed only by an explicit owner action, never by headless checks.
#include <windows.h>
#include <objbase.h>
#include <WebView2.h>
#include <WebView2GuidCompat.h>
#include <atomic>
#include <functional>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_map>
#include <algorithm>
using Event = int(__cdecl*)(int,const wchar_t*);
constexpr UINT CAPTURE=WM_APP+41;
// HOST-08: a WebView2 environment/controller that never completes must not leave the sign-in window alive forever.
constexpr UINT_PTR kCreationWatchdogTimerId=1;
constexpr UINT kCreationWatchdogMs=15000;
struct Browser;
static std::mutex registryMutex;
static std::unordered_map<unsigned long long,std::shared_ptr<Browser>> registry;
static std::atomic<unsigned long long> nextId{1};
struct Browser {
 unsigned long long id=0; DWORD thread=0; HWND window=nullptr; HWND owner=nullptr; HWND continueButton=nullptr;
 HMODULE loader=nullptr; ICoreWebView2Environment* environment=nullptr;
 ICoreWebView2Controller* controller=nullptr; ICoreWebView2* view=nullptr;
 std::wstring loaderPath,folder,url,source;
 std::atomic<bool> cancelled{false}; std::atomic<HWND> publishedWindow{nullptr};
 Event callback=nullptr; unsigned long long navigation=0;
 int emit(int kind,const wchar_t* text=L""){return callback?callback(kind,text):0;}
};
template<class I,class... Args> struct Handler final:I {
 std::atomic<ULONG> refs{1}; std::function<HRESULT(Args...)> function;
 explicit Handler(std::function<HRESULT(Args...)> f):function(std::move(f)){}
 HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid,void** out) override {
  if(!out)return E_POINTER;*out=nullptr;
  if(IsEqualGUID(iid,__uuidof(IUnknown))||IsEqualGUID(iid,__uuidof(I))){*out=static_cast<I*>(this);AddRef();return S_OK;}return E_NOINTERFACE;
 }
 ULONG STDMETHODCALLTYPE AddRef() override{return ++refs;}
 ULONG STDMETHODCALLTYPE Release() override{auto count=--refs;if(!count)delete this;return count;}
 HRESULT STDMETHODCALLTYPE Invoke(Args... args) override{try{return function(args...);}catch(...){return E_FAIL;}}
};
static std::wstring quote(const std::wstring& input){
 std::wstring out=L"\"";for(wchar_t c:input){if(c==L'"'||c==L'\\'){out+=L'\\';out+=c;}else if(c>=32)out+=c;else out+=L' ';}return out+L'"';
}
static bool music(const std::wstring& source){return source.rfind(L"https://music.youtube.com/",0)==0;}
static void fail(const std::shared_ptr<Browser>& b,const wchar_t* reason){if(!b->cancelled)b->emit(4,reason);}
static void capture(const std::shared_ptr<Browser>& b){
 if(b->cancelled||!b->view||!music(b->source)){fail(b,L"not_music");return;}
 auto epoch=b->navigation;std::weak_ptr<Browser> weak=b;
 using Script=Handler<ICoreWebView2ExecuteScriptCompletedHandler,HRESULT,LPCWSTR>;
 auto script=new Script([weak,epoch](HRESULT status,LPCWSTR result)->HRESULT{
  auto s=weak.lock();if(!s||s->cancelled||s->navigation!=epoch||!music(s->source))return S_OK;
  if(FAILED(status)||!result||wcsnlen(result,32769)>32768){fail(s,L"config_unavailable");return S_OK;}
  std::wstring config=result;
  ICoreWebView2_2* version2=nullptr;ICoreWebView2CookieManager* cookies=nullptr;
  if(FAILED(s->view->QueryInterface(__uuidof(ICoreWebView2_2),(void**)&version2))){fail(s,L"unsupported_runtime");return S_OK;}
  HRESULT hr=version2->get_CookieManager(&cookies);version2->Release();
  if(FAILED(hr)||!cookies){fail(s,L"cookies_unavailable");return S_OK;}
  using Cookies=Handler<ICoreWebView2GetCookiesCompletedHandler,HRESULT,ICoreWebView2CookieList*>;
  auto handler=new Cookies([weak,epoch,config](HRESULT status,ICoreWebView2CookieList* list)->HRESULT{
   auto b=weak.lock();if(!b||b->cancelled||b->navigation!=epoch||!music(b->source))return S_OK;
   UINT count=0;if(FAILED(status)||!list||FAILED(list->get_Count(&count))||count>256){fail(b,L"cookies_unavailable");return S_OK;}
   std::wstring header;
   for(UINT i=0;i<count;i++){
    ICoreWebView2Cookie* cookie=nullptr;LPWSTR name=nullptr,value=nullptr;
    if(FAILED(list->GetValueAtIndex(i,&cookie))||!cookie){fail(b,L"cookies_unavailable");return S_OK;}
    HRESULT n=cookie->get_Name(&name),v=cookie->get_Value(&value);cookie->Release();
    bool valid=SUCCEEDED(n)&&SUCCEEDED(v)&&name&&value&&wcsnlen(name,257)<=256&&wcsnlen(value,8193)<=8192;
    if(valid){for(const wchar_t* p=name;*p;p++)if(*p<=32||*p>=127||*p==L';'||*p==L'=')valid=false;
     for(const wchar_t* p=value;*p;p++)if(*p<32||*p>=127||*p==L';')valid=false;}
    if(valid){if(!header.empty())header+=L"; ";header+=name;header+=L"=";header+=value;}
    CoTaskMemFree(name);if(value){SecureZeroMemory(value,wcslen(value)*sizeof(wchar_t));CoTaskMemFree(value);}
    if(!valid||header.size()>32768){fail(b,L"cookies_unavailable");return S_OK;}
   }
   std::wstring payload=L"{\"cookie\":"+quote(header)+L",\"config\":"+config+L",\"source\":"+quote(b->source)+L"}";
   b->emit(3,payload.c_str());SecureZeroMemory(payload.data(),payload.size()*sizeof(wchar_t));SecureZeroMemory(header.data(),header.size()*sizeof(wchar_t));return S_OK;
  });
  hr=cookies->GetCookies(L"https://music.youtube.com/",handler);handler->Release();cookies->Release();if(FAILED(hr))fail(s,L"cookies_unavailable");return S_OK;
 });
 HRESULT hr=b->view->ExecuteScript(L"(function(){var c=(window.ytcfg&&window.ytcfg.data_)||(window.yt&&window.yt.config_)||{};return JSON.stringify({v:c.VISITOR_DATA||null,d:c.DATASYNC_ID||null,a:c.SESSION_INDEX==null?null:String(c.SESSION_INDEX)});})()",script);
 script->Release();if(FAILED(hr))fail(b,L"config_unavailable");
}
static void releaseBrowser(Browser* b){
 if(b->controller)b->controller->Close();
 if(b->view){b->view->Release();b->view=nullptr;}
 if(b->controller){b->controller->Release();b->controller=nullptr;}
 if(b->environment){b->environment->Release();b->environment=nullptr;}
}
static void layout(Browser* b){
 RECT bounds;GetClientRect(b->window,&bounds);int footer=MulDiv(52,GetDpiForWindow(b->window),96);
 if(b->continueButton)MoveWindow(b->continueButton,12,bounds.bottom-footer+8,std::max(1L,bounds.right-24),footer-16,TRUE);
 bounds.bottom=std::max(0L,bounds.bottom-footer);if(b->controller)b->controller->put_Bounds(bounds);
}
static LRESULT CALLBACK procedure(HWND hwnd,UINT message,WPARAM w,LPARAM l){
 auto b=(Browser*)GetWindowLongPtrW(hwnd,GWLP_USERDATA);
 if(message==WM_NCCREATE){b=(Browser*)((CREATESTRUCTW*)l)->lpCreateParams;SetWindowLongPtrW(hwnd,GWLP_USERDATA,(LONG_PTR)b);}
 if(b){
  if(message==WM_SIZE){layout(b);return 0;}
  if(message==WM_TIMER&&w==kCreationWatchdogTimerId){
   KillTimer(hwnd,kCreationWatchdogTimerId);
   if(!b->controller){if(!b->cancelled)b->emit(4,L"startup_failed");PostMessageW(hwnd,WM_CLOSE,0,0);}
   return 0;
  }
  if(message==WM_COMMAND&&LOWORD(w)==1001){PostMessageW(hwnd,CAPTURE,0,0);return 0;}
  if(message==CAPTURE){std::shared_ptr<Browser> alive;{std::lock_guard guard(registryMutex);auto it=registry.find(b->id);if(it!=registry.end())alive=it->second;}if(alive)capture(alive);return 0;}
  if(message==WM_CLOSE){b->cancelled=true;DestroyWindow(hwnd);return 0;}
  if(message==WM_DESTROY){b->cancelled=true;b->publishedWindow=nullptr;KillTimer(hwnd,kCreationWatchdogTimerId);releaseBrowser(b);PostQuitMessage(0);return 0;}
 }
 return DefWindowProcW(hwnd,message,w,l);
}
static void configure(const std::shared_ptr<Browser>& s){
 std::weak_ptr<Browser> weak=s;
 ICoreWebView2Settings* settings=nullptr;
 if(SUCCEEDED(s->view->get_Settings(&settings))){settings->put_IsScriptEnabled(TRUE);settings->put_IsWebMessageEnabled(FALSE);settings->put_AreHostObjectsAllowed(FALSE);settings->put_AreDevToolsEnabled(FALSE);settings->put_AreDefaultContextMenusEnabled(FALSE);settings->Release();}
 EventRegistrationToken token{};
 using Navigation=Handler<ICoreWebView2NavigationStartingEventHandler,ICoreWebView2*,ICoreWebView2NavigationStartingEventArgs*>;
 auto starting=new Navigation([weak](ICoreWebView2*,ICoreWebView2NavigationStartingEventArgs* args)->HRESULT{
  auto b=weak.lock();if(!b||b->cancelled){args->put_Cancel(TRUE);return S_OK;}
  LPWSTR uri=nullptr;args->get_Uri(&uri);
  bool allowed=uri&&wcsnlen(uri,8193)<=8192&&b->emit(1,uri)==1;
  if(!allowed)args->put_Cancel(TRUE);else {++b->navigation;b->source=uri;EnableWindow(b->continueButton,FALSE);}
  CoTaskMemFree(uri);return S_OK;
 });s->view->add_NavigationStarting(starting,&token);starting->Release();
 using Complete=Handler<ICoreWebView2NavigationCompletedEventHandler,ICoreWebView2*,ICoreWebView2NavigationCompletedEventArgs*>;
 auto completed=new Complete([weak](ICoreWebView2*,ICoreWebView2NavigationCompletedEventArgs* args)->HRESULT{
  auto b=weak.lock();if(!b||b->cancelled)return S_OK;BOOL success=FALSE;args->get_IsSuccess(&success);
  if(!success){fail(b,L"navigation_failed");return S_OK;}
  LPWSTR source=nullptr;if(SUCCEEDED(b->view->get_Source(&source))&&source&&wcsnlen(source,8193)<=8192){
   b->source=source;auto begin=b->source.find(L"://");auto end=b->source.find_first_of(L"/:?#",begin==std::wstring::npos?0:begin+3);
   std::wstring host=begin==std::wstring::npos?L"Google":b->source.substr(begin+3,end-(begin+3));
   SetWindowTextW(b->window,(L"Riff sign-in — "+host).c_str());EnableWindow(b->continueButton,music(b->source));b->emit(2,source);
  }CoTaskMemFree(source);return S_OK;
 });s->view->add_NavigationCompleted(completed,&token);completed->Release();
 using Popup=Handler<ICoreWebView2NewWindowRequestedEventHandler,ICoreWebView2*,ICoreWebView2NewWindowRequestedEventArgs*>;
 auto popup=new Popup([](ICoreWebView2*,ICoreWebView2NewWindowRequestedEventArgs* args)->HRESULT{args->put_Handled(TRUE);return S_OK;});s->view->add_NewWindowRequested(popup,&token);popup->Release();
 using Permission=Handler<ICoreWebView2PermissionRequestedEventHandler,ICoreWebView2*,ICoreWebView2PermissionRequestedEventArgs*>;
 auto permission=new Permission([](ICoreWebView2*,ICoreWebView2PermissionRequestedEventArgs* args)->HRESULT{args->put_State(COREWEBVIEW2_PERMISSION_STATE_DENY);return S_OK;});s->view->add_PermissionRequested(permission,&token);permission->Release();
 ICoreWebView2_4* version4=nullptr;
 if(SUCCEEDED(s->view->QueryInterface(__uuidof(ICoreWebView2_4),(void**)&version4))){
  using Download=Handler<ICoreWebView2DownloadStartingEventHandler,ICoreWebView2*,ICoreWebView2DownloadStartingEventArgs*>;
  auto download=new Download([](ICoreWebView2*,ICoreWebView2DownloadStartingEventArgs* args)->HRESULT{args->put_Cancel(TRUE);return S_OK;});version4->add_DownloadStarting(download,&token);download->Release();version4->Release();
 }else {fail(s,L"unsupported_runtime");PostMessageW(s->window,WM_CLOSE,0,0);return;}
 layout(s.get());s->controller->put_IsVisible(TRUE);s->view->Navigate(s->url.c_str());
}
static void finish(const std::shared_ptr<Browser>& s,bool initialized){
 s->cancelled=true;s->publishedWindow=nullptr;releaseBrowser(s.get());
 if(s->loader){FreeLibrary(s->loader);s->loader=nullptr;}
 if(initialized)CoUninitialize();
 auto callback=s->callback;s->callback=nullptr;if(callback)callback(5,L"");
 std::lock_guard guard(registryMutex);registry.erase(s->id);
}
static void run(const std::shared_ptr<Browser>& s){
 s->thread=GetCurrentThreadId();HRESULT init=CoInitializeEx(nullptr,COINIT_APARTMENTTHREADED);
 if(FAILED(init)){s->emit(4,L"startup_failed");finish(s,false);return;}
 s->loader=LoadLibraryExW(s->loaderPath.c_str(),nullptr,LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR|LOAD_LIBRARY_SEARCH_SYSTEM32);
 using Create=HRESULT(STDAPICALLTYPE*)(PCWSTR,PCWSTR,ICoreWebView2EnvironmentOptions*,ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler*);
 auto create=s->loader?(Create)GetProcAddress(s->loader,"CreateCoreWebView2EnvironmentWithOptions"):nullptr;
 if(!create){s->emit(4,L"startup_failed");finish(s,true);return;}
 WNDCLASSW wc{};wc.lpfnWndProc=procedure;wc.hInstance=GetModuleHandleW(nullptr);wc.lpszClassName=L"RiffOwnedMusicSignIn";wc.hCursor=LoadCursorW(nullptr,IDC_ARROW);RegisterClassW(&wc);
 s->window=CreateWindowExW(0,wc.lpszClassName,L"Riff — Google sign-in",WS_OVERLAPPEDWINDOW,CW_USEDEFAULT,CW_USEDEFAULT,900,760,s->owner,nullptr,wc.hInstance,s.get());s->publishedWindow=s->window;
 if(!s->window){s->emit(4,L"startup_failed");finish(s,true);return;}
 s->continueButton=CreateWindowExW(0,L"BUTTON",L"Continue to Riff",WS_CHILD|WS_VISIBLE|BS_PUSHBUTTON,0,0,0,0,s->window,(HMENU)1001,wc.hInstance,nullptr);EnableWindow(s->continueButton,FALSE);layout(s.get());
 std::weak_ptr<Browser> weak=s;
 using Environment=Handler<ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler,HRESULT,ICoreWebView2Environment*>;
 auto environment=new Environment([weak](HRESULT status,ICoreWebView2Environment* env)->HRESULT{
  auto b=weak.lock();if(!b||b->cancelled)return S_OK;
  if(FAILED(status)||!env){fail(b,L"startup_failed");PostMessageW(b->window,WM_CLOSE,0,0);return S_OK;}
  b->environment=env;env->AddRef();
  using Controller=Handler<ICoreWebView2CreateCoreWebView2ControllerCompletedHandler,HRESULT,ICoreWebView2Controller*>;
  auto controller=new Controller([weak](HRESULT status,ICoreWebView2Controller* control)->HRESULT{
   auto b=weak.lock();if(!b||b->cancelled)return S_OK;
   KillTimer(b->window,kCreationWatchdogTimerId);
   if(FAILED(status)||!control){fail(b,L"startup_failed");PostMessageW(b->window,WM_CLOSE,0,0);return S_OK;}
   b->controller=control;control->AddRef();if(FAILED(control->get_CoreWebView2(&b->view))){fail(b,L"startup_failed");PostMessageW(b->window,WM_CLOSE,0,0);return S_OK;}
   configure(b);return S_OK;
  });HRESULT hr=env->CreateCoreWebView2Controller(b->window,controller);controller->Release();if(FAILED(hr)){fail(b,L"startup_failed");PostMessageW(b->window,WM_CLOSE,0,0);}return S_OK;
 });
 SetTimer(s->window,kCreationWatchdogTimerId,kCreationWatchdogMs,nullptr);
 HRESULT hr=create(nullptr,s->folder.c_str(),nullptr,environment);environment->Release();
 if(FAILED(hr)){fail(s,L"startup_failed");PostMessageW(s->window,WM_CLOSE,0,0);}
 ShowWindow(s->window,SW_SHOW);SetForegroundWindow(s->window);
 if(s->cancelled)PostMessageW(s->window,WM_CLOSE,0,0);
 MSG message;while(GetMessageW(&message,nullptr,0,0)>0){TranslateMessage(&message);DispatchMessageW(&message);}
 finish(s,true);
}
extern "C" __declspec(dllexport) int riff_webview_available(const wchar_t* loader){
 if(!loader)return 0;HMODULE module=LoadLibraryExW(loader,nullptr,LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR|LOAD_LIBRARY_SEARCH_SYSTEM32);if(!module)return 0;
 using Available=HRESULT(STDAPICALLTYPE*)(PCWSTR,LPWSTR*);auto function=(Available)GetProcAddress(module,"GetAvailableCoreWebView2BrowserVersionString");
 LPWSTR value=nullptr;HRESULT hr=function?function(nullptr,&value):E_FAIL;int result=SUCCEEDED(hr)&&value&&*value;CoTaskMemFree(value);FreeLibrary(module);return result;
}
extern "C" __declspec(dllexport) unsigned long long riff_webview_begin(const wchar_t* loader,const wchar_t* folder,const wchar_t* url,void* owner,Event callback){
 // No headless or ownerless path may accidentally create an app window.
 if(!loader||!folder||!url||!callback||!owner||!IsWindow((HWND)owner)||wcsnlen(url,8193)>8192)return 0;
 DWORD ownerPid=0;GetWindowThreadProcessId((HWND)owner,&ownerPid);if(ownerPid!=GetCurrentProcessId())return 0;
 std::shared_ptr<Browser> s;try{s=std::make_shared<Browser>();s->id=nextId++;s->loaderPath=loader;s->folder=folder;s->url=url;s->owner=(HWND)owner;s->callback=callback;
 {std::lock_guard guard(registryMutex);registry.emplace(s->id,s);}
 std::thread([s]{run(s);}).detach();return s->id;}catch(...){if(s){std::lock_guard guard(registryMutex);registry.erase(s->id);}return 0;}
}
extern "C" __declspec(dllexport) void riff_webview_capture(unsigned long long id){std::lock_guard guard(registryMutex);auto it=registry.find(id);if(it!=registry.end())if(auto hwnd=it->second->publishedWindow.load())PostMessageW(hwnd,CAPTURE,0,0);}
extern "C" __declspec(dllexport) void riff_webview_close(unsigned long long id){std::lock_guard guard(registryMutex);auto it=registry.find(id);if(it!=registry.end()){it->second->cancelled=true;if(auto hwnd=it->second->publishedWindow.load())PostMessageW(hwnd,WM_CLOSE,0,0);}}
