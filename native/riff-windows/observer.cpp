#include <windows.h>
#include <winrt/Windows.Foundation.h>
#include <winrt/Windows.Foundation.Collections.h>
#include <winrt/Windows.Media.Control.h>
#include <winrt/Windows.Storage.Streams.h>
#include <cstdio>
#include <string>
#include <chrono>
#include <thread>
using namespace winrt;
using namespace Windows::Media::Control;
static int observe(std::wstring const& title,bool commands) {
    auto manager=GlobalSystemMediaTransportControlsSessionManager::RequestAsync().get();
    for(int attempt=0;attempt<150;attempt++) {
        for(auto const& session:manager.GetSessions()) {
            try {
                auto properties=session.TryGetMediaPropertiesAsync().get();
                if(properties.Title()!=title)continue;
                auto timeline=session.GetTimelineProperties();
                auto playback=session.GetPlaybackInfo();
                uint64_t bytes=0;
                if(properties.Thumbnail())bytes=properties.Thumbnail().OpenReadAsync().get().Size();
                bool play=true,next=true,seek=true;
                if(commands) {
                    play=session.TryPlayAsync().get();
                    next=session.TrySkipNextAsync().get();
                    seek=session.TryChangePlaybackPositionAsync(123450000).get();
                }
                std::printf("{\"observed\":true,\"positionMs\":%lld,\"durationMs\":%lld,\"status\":%d,\"thumbnailBytes\":%llu,\"playAccepted\":%s,\"nextAccepted\":%s,\"seekAccepted\":%s}\n",
                    (long long)(timeline.Position().count()/10000),(long long)(timeline.EndTime().count()/10000),int(playback.PlaybackStatus()),
                    (unsigned long long)bytes,play?"true":"false",next?"true":"false",seek?"true":"false");
                return play&&next&&seek?0:3;
            }catch(hresult_error const&) {}
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(100));
    }
    std::puts("{\"observed\":false}");return 2;
}
int wmain(int argc,wchar_t** argv) {
    if(argc<2)return 1;
    SetErrorMode(SEM_FAILCRITICALERRORS|SEM_NOGPFAULTERRORBOX|SEM_NOOPENFILEERRORBOX);
    init_apartment(apartment_type::multi_threaded);
    int result=4;
    {try {result=observe(argv[1],argc>2 && std::wstring(argv[2])==L"--commands");}
    catch(hresult_error const& error){std::printf("{\"hresult\":%u}\n",unsigned(error.code().value));}}
    uninit_apartment();return result;
}
