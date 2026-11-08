#include <windows.h>
#include <systemmediatransportcontrolsinterop.h>
#include <winrt/Windows.Foundation.h>
#include <winrt/Windows.Media.h>
#include <winrt/Windows.Storage.h>
#include <winrt/Windows.Storage.Streams.h>
#include <atomic>
#include <memory>
#include <mutex>
#include <unordered_map>
#include <string>
#include <cstring>

using namespace winrt;
using namespace Windows::Media;
using namespace Windows::Storage;
using namespace Windows::Storage::Streams;
using EventCallback = void(__cdecl*)(int32_t, int64_t, int64_t);
struct CallbackState { std::mutex mutex; bool active=true; EventCallback callback=nullptr; std::atomic<int64_t> generation{0}; };
struct Session {
    DWORD owner=GetCurrentThreadId();
    SystemMediaTransportControls controls{nullptr};
    event_token buttons{}, seek{};
    std::shared_ptr<CallbackState> events;
    int64_t generation=-1;
    int64_t duration=0;
    ~Session() noexcept {
        if(events) { std::lock_guard lock(events->mutex);events->active=false; }
        if(controls) {
            try { controls.ButtonPressed(buttons); } catch(...) {}
            try { controls.PlaybackPositionChangeRequested(seek); } catch(...) {}
            try { controls.IsEnabled(false);controls.DisplayUpdater().ClearAll(); } catch(...) {}
        }
    }
};
static std::mutex registryMutex;
static std::unordered_map<uint64_t,std::unique_ptr<Session>> sessions;
static std::atomic<uint64_t> nextId{1};
#define EXPORT extern "C" __declspec(dllexport)
static void emit(std::shared_ptr<CallbackState> const& state,int32_t command,int64_t value=0) {
    std::lock_guard lock(state->mutex);
    if(state->active && state->callback) state->callback(command,value,state->generation.load());
}
static Session& checked(uint64_t id) {
    auto found=sessions.find(id);
    if(found==sessions.end()) throw hresult_invalid_argument();
    if(found->second->owner!=GetCurrentThreadId()) throw hresult_error(RPC_E_WRONG_THREAD);
    return *found->second;
}
static int32_t errorCode() noexcept { return to_hresult().value; }
EXPORT int32_t rw_session_create(uint64_t window,EventCallback callback,uint64_t* out) noexcept {
    if(!out || !callback) return E_INVALIDARG;
    *out=0;
    HWND hwnd=reinterpret_cast<HWND>(window); DWORD pid=0;
    if(!IsWindow(hwnd) || !GetWindowThreadProcessId(hwnd,&pid) || pid!=GetCurrentProcessId() || GetAncestor(hwnd,GA_ROOT)!=hwnd) return E_INVALIDARG;
    bool initialized=false; int32_t result=E_FAIL;
    try {
        init_apartment(apartment_type::multi_threaded); initialized=true;
        auto session=std::make_unique<Session>();
        auto factory=get_activation_factory<SystemMediaTransportControls,ISystemMediaTransportControlsInterop>();
        check_hresult(factory->GetForWindow(hwnd,guid_of<SystemMediaTransportControls>(),put_abi(session->controls)));
        session->events=std::make_shared<CallbackState>(); session->events->callback=callback;
        auto events=session->events;
        session->buttons=session->controls.ButtonPressed([events](auto const&,SystemMediaTransportControlsButtonPressedEventArgs const& args) {
            switch(args.Button()) {
                case SystemMediaTransportControlsButton::Play:emit(events,1);break;
                case SystemMediaTransportControlsButton::Pause:emit(events,2);break;
                case SystemMediaTransportControlsButton::Next:emit(events,4);break;
                case SystemMediaTransportControlsButton::Previous:emit(events,5);break;
                case SystemMediaTransportControlsButton::Stop:emit(events,6);break;
                default:break;
            }
        });
        session->seek=session->controls.PlaybackPositionChangeRequested([events](auto const&,PlaybackPositionChangeRequestedEventArgs const& args) {
            emit(events,7,args.RequestedPlaybackPosition().count()/10000);
        });
        session->controls.IsEnabled(false);
        auto id=nextId.fetch_add(1);
        {std::lock_guard lock(registryMutex);sessions.emplace(id,std::move(session));}
        *out=id; return S_OK;
    } catch(...) {result=errorCode();}
    if(initialized) uninit_apartment();
    return result;
}
EXPORT int32_t rw_session_publish(uint64_t id,wchar_t const* title,wchar_t const* artist,wchar_t const* album,
    int64_t durationMs,int64_t positionMs,int32_t status,int32_t canSeek,int32_t canNext,int32_t canPrevious,int64_t generation) noexcept {
    if(!title||!artist||!album || wcslen(title)>16384 || wcslen(artist)>16384 || wcslen(album)>16384 ||
       durationMs<0 || durationMs>INT64_MAX/10000 || positionMs<0 || positionMs>INT64_MAX/10000 || status<0||status>3) return E_INVALIDARG;
    try {
        std::lock_guard lock(registryMutex);auto& session=checked(id);auto controls=session.controls;
        auto display=controls.DisplayUpdater();display.Type(MediaPlaybackType::Music);
        if(generation!=session.generation) display.Thumbnail(nullptr);
        auto music=display.MusicProperties();music.Title(title);music.Artist(artist);music.AlbumTitle(album);
        controls.IsPlayEnabled(true);controls.IsPauseEnabled(true);controls.IsStopEnabled(true);
        controls.IsNextEnabled(canNext!=0);controls.IsPreviousEnabled(canPrevious!=0);
        controls.PlaybackStatus(status==2?MediaPlaybackStatus::Playing:status==1?MediaPlaybackStatus::Paused:status==3?MediaPlaybackStatus::Changing:MediaPlaybackStatus::Stopped);
        SystemMediaTransportControlsTimelineProperties timeline;
        timeline.StartTime(Windows::Foundation::TimeSpan(0));timeline.MinSeekTime(Windows::Foundation::TimeSpan(0));timeline.EndTime(Windows::Foundation::TimeSpan(durationMs*10000));
        timeline.MaxSeekTime(Windows::Foundation::TimeSpan((canSeek?durationMs:0)*10000));
        timeline.Position(Windows::Foundation::TimeSpan((durationMs>0?std::min(positionMs,durationMs):positionMs)*10000));
        controls.UpdateTimelineProperties(timeline);
        session.generation=generation;session.duration=durationMs;session.events->generation.store(generation);
        display.Update();controls.IsEnabled(*title!=0);return S_OK;
    } catch(...) {return errorCode();}
}
EXPORT int32_t rw_session_set_art(uint64_t id,wchar_t const* path,int64_t generation) noexcept {
    if(!path||wcslen(path)>32767) return E_INVALIDARG;
    try {
        std::lock_guard lock(registryMutex);auto& session=checked(id);
        if(generation!=session.generation)return S_FALSE;
        auto display=session.controls.DisplayUpdater();
        if(*path==0) display.Thumbnail(nullptr);
        else {
            WIN32_FILE_ATTRIBUTE_DATA attributes{};
            if(!GetFileAttributesExW(path,GetFileExInfoStandard,&attributes) || attributes.dwFileAttributes&FILE_ATTRIBUTE_DIRECTORY || attributes.nFileSizeHigh || attributes.nFileSizeLow>16*1024*1024) return E_INVALIDARG;
            auto file=StorageFile::GetFileFromPathAsync(path).get();
            display.Thumbnail(RandomAccessStreamReference::CreateFromFile(file));
        }
        display.Update();return S_OK;
    }catch(...){return errorCode();}
}
EXPORT int32_t rw_session_close(uint64_t id) noexcept {
    int32_t result=S_OK; bool removed=false;
    {
        try {
            std::lock_guard lock(registryMutex);auto& session=checked(id);
            sessions.erase(id);removed=true;
        }catch(...){result=errorCode();}
    }
    if(removed)uninit_apartment();
    return result;
}
EXPORT uint32_t rw_handle_count() noexcept {DWORD count=0;GetProcessHandleCount(GetCurrentProcess(),&count);return count;}
EXPORT uint32_t rw_session_count() noexcept {std::lock_guard lock(registryMutex);return uint32_t(sessions.size());}

#include <sddl.h>
#include <vector>
struct Instance { GUID nonce{}; Instance(){check_hresult(CoCreateGuid(&nonce));} HANDLE mutex=nullptr,pipe=INVALID_HANDLE_VALUE; bool connected=false; bool replied=false; ULONGLONG since=0; ~Instance(){
        if(pipe!=INVALID_HANDLE_VALUE&&replied)for(int i=0;i<100;i++){
            BYTE ack=0;DWORD count=0;
            if(ReadFile(pipe,&ack,1,&count,nullptr)||GetLastError()==ERROR_BROKEN_PIPE)break;
            Sleep(10);
        }
        if(pipe!=INVALID_HANDLE_VALUE)CloseHandle(pipe);if(mutex)CloseHandle(mutex);} };
static std::wstring userSid(HANDLE process=GetCurrentProcess()) {
    HANDLE token=nullptr;check_bool(OpenProcessToken(process,TOKEN_QUERY,&token));
    DWORD size=0;GetTokenInformation(token,TokenUser,nullptr,0,&size);std::vector<BYTE> data(size);
    BOOL ok=GetTokenInformation(token,TokenUser,data.data(),size,&size);CloseHandle(token);check_bool(ok);
    LPWSTR value=nullptr;check_bool(ConvertSidToStringSidW(reinterpret_cast<TOKEN_USER*>(data.data())->User.Sid,&value));
    std::wstring sid(value);LocalFree(value);return sid;
}
static std::wstring instanceName(wchar_t const* scope) {DWORD session=0;check_bool(ProcessIdToSessionId(GetCurrentProcessId(),&session));return L"Riff-"+userSid()+L"-"+std::to_wstring(session)+L"-"+scope;}
EXPORT int32_t rw_instance_acquire(wchar_t const* scope,uint64_t* out) noexcept {
    if(!scope||!out||wcslen(scope)>128)return E_INVALIDARG;*out=0;
    try {
        auto value=std::make_unique<Instance>();auto name=instanceName(scope);
        PSECURITY_DESCRIPTOR descriptor=nullptr;auto sddl=L"D:P(A;;GA;;;"+userSid()+L")";
        check_bool(ConvertStringSecurityDescriptorToSecurityDescriptorW(sddl.c_str(),SDDL_REVISION_1,&descriptor,nullptr));
        SECURITY_ATTRIBUTES security{sizeof(SECURITY_ATTRIBUTES),descriptor,FALSE};
        value->mutex=CreateMutexW(&security,FALSE,(L"Local\\"+name).c_str());DWORD error=GetLastError();
        if(!value->mutex){LocalFree(descriptor);return HRESULT_FROM_WIN32(error);}
        if(error==ERROR_ALREADY_EXISTS){LocalFree(descriptor);return S_FALSE;}
        value->pipe=CreateNamedPipeW((L"\\\\.\\pipe\\"+name).c_str(),PIPE_ACCESS_DUPLEX|FILE_FLAG_FIRST_PIPE_INSTANCE,
            PIPE_TYPE_MESSAGE|PIPE_READMODE_MESSAGE|PIPE_NOWAIT|PIPE_REJECT_REMOTE_CLIENTS,1,65536,65536,0,&security);
        error=GetLastError();LocalFree(descriptor);
        if(value->pipe==INVALID_HANDLE_VALUE)return HRESULT_FROM_WIN32(error);
        *out=reinterpret_cast<uint64_t>(value.release());return S_OK;
    }catch(...){return errorCode();}
}
EXPORT int32_t rw_instance_poll(uint64_t id,char* buffer,uint32_t capacity) noexcept {
    if(!id||!buffer||capacity!=65536)return -1;auto& value=*reinterpret_cast<Instance*>(id);
    if(!value.connected) {
        if(ConnectNamedPipe(value.pipe,nullptr)||GetLastError()==ERROR_PIPE_CONNECTED) {
            value.connected=true;value.since=GetTickCount64();DWORD sent=0;
            if(!WriteFile(value.pipe,&value.nonce,sizeof(value.nonce),&sent,nullptr)||sent!=sizeof(value.nonce)) {
                DisconnectNamedPipe(value.pipe);value.connected=false;return 0;
            }
        }
        else return 0;
    }
    DWORD count=0;
    if(ReadFile(value.pipe,buffer,capacity,&count,nullptr)) {
        if(value.replied){DisconnectNamedPipe(value.pipe);value.connected=false;value.replied=false;return 0;}
        if(count<=sizeof(value.nonce)||memcmp(buffer,&value.nonce,sizeof(value.nonce))!=0) {
            DisconnectNamedPipe(value.pipe);value.connected=false;return 0;
        }
        count-=sizeof(value.nonce);memmove(buffer,buffer+sizeof(value.nonce),count);
        return static_cast<int32_t>(count);
    }
    DWORD error=GetLastError();
    if(error==ERROR_MORE_DATA||error==ERROR_BROKEN_PIPE||GetTickCount64()-value.since>5000){DisconnectNamedPipe(value.pipe);value.connected=false;value.replied=false;}
    return 0;
}
EXPORT void rw_instance_reply(uint64_t id,int32_t accepted) noexcept {
    if(!id)return;auto& value=*reinterpret_cast<Instance*>(id);BYTE response=accepted?1:0;DWORD count=0;
    WriteFile(value.pipe,&response,1,&count,nullptr);value.replied=true;
}
EXPORT int32_t rw_instance_forward(wchar_t const* scope,char const* buffer,uint32_t size) noexcept {
    if(!scope||!buffer||size==0||size>65520)return E_INVALIDARG;
    try {
        auto name=L"\\\\.\\pipe\\"+instanceName(scope);
        HANDLE pipe=CreateFileW(name.c_str(),GENERIC_READ|GENERIC_WRITE,0,nullptr,OPEN_EXISTING,0,nullptr);
        if(pipe==INVALID_HANDLE_VALUE)return 0;
        ULONG pid=0;
        if(!GetNamedPipeServerProcessId(pipe,&pid)){CloseHandle(pipe);return E_ACCESSDENIED;}
        HANDLE process=OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION,FALSE,pid);
        if(!process){CloseHandle(pipe);return E_ACCESSDENIED;}
        bool sameUser=false;
        try {sameUser=userSid(process)==userSid();}catch(...){CloseHandle(process);CloseHandle(pipe);return E_ACCESSDENIED;}
        CloseHandle(process);
        if(!sameUser){CloseHandle(pipe);return E_ACCESSDENIED;}
        DWORD mode=PIPE_READMODE_MESSAGE|PIPE_NOWAIT;SetNamedPipeHandleState(pipe,&mode,nullptr,nullptr);
        GUID challenge{};DWORD count=0;bool received=false;
        for(int i=0;i<500;i++) {
            if(ReadFile(pipe,&challenge,sizeof(challenge),&count,nullptr)&&count==sizeof(challenge)){received=true;break;}
            auto error=GetLastError();if(error!=ERROR_NO_DATA&&error!=ERROR_PIPE_LISTENING)break;Sleep(10);
        }
        if(!received){CloseHandle(pipe);return 0;}
        std::vector<BYTE> framed(sizeof(challenge)+size);memcpy(framed.data(),&challenge,sizeof(challenge));memcpy(framed.data()+sizeof(challenge),buffer,size);
        BOOL ok=WriteFile(pipe,framed.data(),static_cast<DWORD>(framed.size()),&count,nullptr);
        int result=0;
        if(ok&&count==framed.size())for(int i=0;i<500;i++) {
            BYTE reply=0;if(ReadFile(pipe,&reply,1,&count,nullptr)&&count==1){result=reply?1:-1;WriteFile(pipe,&reply,1,&count,nullptr);break;}
            auto error=GetLastError();if(error!=ERROR_NO_DATA&&error!=ERROR_PIPE_LISTENING)break;Sleep(10);
        }
        CloseHandle(pipe);return result;
    }catch(...){return errorCode();}
}
EXPORT void rw_instance_close(uint64_t id) noexcept {delete reinterpret_cast<Instance*>(id);}
