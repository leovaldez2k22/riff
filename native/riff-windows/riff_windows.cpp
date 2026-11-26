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
    event_token buttons{}, seek{}, shuffle{}, repeat{};
    std::shared_ptr<CallbackState> events;
    int64_t generation=-1;
    int64_t duration=0;
    ~Session() noexcept {
        if(events) { std::lock_guard lock(events->mutex);events->active=false; }
        if(controls) {
            try { controls.ButtonPressed(buttons); } catch(...) {}
            try { controls.PlaybackPositionChangeRequested(seek); } catch(...) {}
            try { controls.ShuffleEnabledChangeRequested(shuffle); } catch(...) {}
            try { controls.AutoRepeatModeChangeRequested(repeat); } catch(...) {}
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
        // Shuffle 8 (value 0 or 1) and Repeat 9 (0 none, 1 track, 2 list): the overlay's own buttons ask; Riff decides.
        session->shuffle=session->controls.ShuffleEnabledChangeRequested([events](auto const&,ShuffleEnabledChangeRequestedEventArgs const& args) {
            emit(events,8,args.RequestedShuffleEnabled()?1:0);
        });
        session->repeat=session->controls.AutoRepeatModeChangeRequested([events](auto const&,AutoRepeatModeChangeRequestedEventArgs const& args) {
            auto mode=args.RequestedAutoRepeatMode();
            emit(events,9,mode==MediaPlaybackAutoRepeatMode::Track?1:mode==MediaPlaybackAutoRepeatMode::List?2:0);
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
/** Shuffle 0 or 1; repeat 0 none, 1 track, 2 list. Shown by the Windows overlay once set. */
EXPORT int32_t rw_session_set_modes(uint64_t id,int32_t shuffle,int32_t repeat) noexcept {
    if(shuffle<0||shuffle>1||repeat<0||repeat>2) return E_INVALIDARG;
    try {
        std::lock_guard lock(registryMutex);auto& session=checked(id);
        session.controls.ShuffleEnabled(shuffle!=0);
        session.controls.AutoRepeatMode(repeat==1?MediaPlaybackAutoRepeatMode::Track:repeat==2?MediaPlaybackAutoRepeatMode::List:MediaPlaybackAutoRepeatMode::None);
        return S_OK;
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

#include <windns.h>
struct MdnsWait {
    HANDLE event = nullptr;
    std::atomic<DWORD> status{ERROR_TIMEOUT};
    std::atomic<int> refs{2};
    MdnsWait() { event = CreateEventW(nullptr, TRUE, FALSE, nullptr); }
    ~MdnsWait() { if (event) CloseHandle(event); }
    void release() noexcept { if (refs.fetch_sub(1) == 1) delete this; }
};
struct MdnsRegistration {
    PDNS_SERVICE_INSTANCE instance = nullptr;
    ~MdnsRegistration() noexcept { if (instance) DnsServiceFreeInstance(instance); }
};
static std::mutex mdnsMutex;
static std::unordered_map<uint64_t, std::unique_ptr<MdnsRegistration>> mdnsRegistrations;
static std::atomic<uint64_t> nextMdnsId{1};
static VOID WINAPI mdnsRegisterCallback(DWORD status, PVOID context, PDNS_SERVICE_INSTANCE instance) {
    if (instance) DnsServiceFreeInstance(instance);
    auto* wait = reinterpret_cast<MdnsWait*>(context);
    if (!wait) return;
    wait->status.store(status);
    if (wait->event) SetEvent(wait->event);
    wait->release();
}
static std::wstring localMdnsHost() {
    DWORD size = 0;
    GetComputerNameExW(ComputerNameDnsHostname, nullptr, &size);
    if (size == 0 || size > 255) return L"localhost.local";
    std::wstring name(size, L'\0');
    if (!GetComputerNameExW(ComputerNameDnsHostname, name.data(), &size) || size == 0) return L"localhost.local";
    name.resize(size);
    return name + L".local";
}
EXPORT int32_t rw_mdns_register(wchar_t const* instanceName, wchar_t const* id, wchar_t const* version,
    wchar_t const* displayName, uint16_t port, uint64_t* out) noexcept {
    if (!instanceName || !id || !version || !displayName || !out || port == 0) return E_INVALIDARG;
    *out = 0;
    size_t nLen = wcslen(instanceName), idLen = wcslen(id), vLen = wcslen(version), dLen = wcslen(displayName);
    if (nLen == 0 || nLen > 63 || idLen == 0 || idLen > 64 || vLen == 0 || vLen > 16 || dLen == 0 || dLen > 80) return E_INVALIDARG;
    for (size_t i = 0; i < nLen; ++i) if (instanceName[i] == L'.' || instanceName[i] < 0x20) return E_INVALIDARG;
    try {
        std::wstring serviceName = std::wstring(instanceName) + L"._riff._tcp.local";
        std::wstring hostName = localMdnsHost();
        PCWSTR keys[3] = {L"id", L"v", L"name"};
        PCWSTR values[3] = {id, version, displayName};
        auto reg = std::make_unique<MdnsRegistration>();
        reg->instance = DnsServiceConstructInstance(serviceName.c_str(), hostName.c_str(), nullptr, nullptr, port, 0, 0, 3, keys, values);
        if (!reg->instance) return E_OUTOFMEMORY;
        auto* wait = new MdnsWait();
        if (!wait->event) { delete wait; return E_OUTOFMEMORY; }
        DNS_SERVICE_REGISTER_REQUEST request{};
        request.Version = DNS_QUERY_REQUEST_VERSION1;
        request.InterfaceIndex = 0;
        request.pServiceInstance = reg->instance;
        request.pRegisterCompletionCallback = mdnsRegisterCallback;
        request.pQueryContext = wait;
        request.hCredentials = nullptr;
        request.unicastEnabled = FALSE;
        DNS_SERVICE_CANCEL cancel{};
        DWORD status = DnsServiceRegister(&request, &cancel);
        if (status == DNS_REQUEST_PENDING) {
            DWORD waited = WaitForSingleObject(wait->event, 5000);
            if (waited == WAIT_OBJECT_0) status = wait->status.load();
            else { DnsServiceRegisterCancel(&cancel); status = ERROR_TIMEOUT; }
            wait->release();
        } else {
            // Callback will not fire when DnsServiceRegister returns synchronously.
            delete wait;
        }
        if (status != ERROR_SUCCESS) return HRESULT_FROM_WIN32(status);
        uint64_t handle = nextMdnsId.fetch_add(1);
        { std::lock_guard lock(mdnsMutex); mdnsRegistrations.emplace(handle, std::move(reg)); }
        *out = handle;
        return S_OK;
    } catch (...) { return errorCode(); }
}
EXPORT int32_t rw_mdns_unregister(uint64_t handle) noexcept {
    if (!handle) return E_INVALIDARG;
    std::unique_ptr<MdnsRegistration> reg;
    {
        std::lock_guard lock(mdnsMutex);
        auto found = mdnsRegistrations.find(handle);
        if (found == mdnsRegistrations.end()) return E_INVALIDARG;
        reg = std::move(found->second);
        mdnsRegistrations.erase(found);
    }
    try {
        auto* wait = new MdnsWait();
        if (!wait->event) { delete wait; return E_OUTOFMEMORY; }
        DNS_SERVICE_REGISTER_REQUEST request{};
        request.Version = DNS_QUERY_REQUEST_VERSION1;
        request.InterfaceIndex = 0;
        request.pServiceInstance = reg->instance;
        request.pRegisterCompletionCallback = mdnsRegisterCallback;
        request.pQueryContext = wait;
        request.hCredentials = nullptr;
        request.unicastEnabled = FALSE;
        DWORD status = DnsServiceDeRegister(&request, nullptr);
        if (status == DNS_REQUEST_PENDING) {
            DWORD waited = WaitForSingleObject(wait->event, 5000);
            status = (waited == WAIT_OBJECT_0) ? wait->status.load() : ERROR_TIMEOUT;
            wait->release();
        } else {
            delete wait;
        }
        return status == ERROR_SUCCESS ? S_OK : HRESULT_FROM_WIN32(status);
    } catch (...) { return errorCode(); }
}
EXPORT uint32_t rw_mdns_count() noexcept { std::lock_guard lock(mdnsMutex); return uint32_t(mdnsRegistrations.size()); }
