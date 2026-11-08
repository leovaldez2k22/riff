#include <windows.h>
#include <systemmediatransportcontrolsinterop.h>
#include <winrt/Windows.Foundation.h>
#include <winrt/Windows.Media.h>
#include <cstdio>

static int probe() {
    const auto instance = GetModuleHandleW(nullptr);
    WNDCLASSW wc{}; wc.lpfnWndProc = DefWindowProcW; wc.hInstance = instance; wc.lpszClassName = L"RiffSmtcSpike";
    if (!RegisterClassW(&wc) && GetLastError() != ERROR_CLASS_ALREADY_EXISTS) return 2;
    for (bool messageOnly : {true, false}) {
        HWND window = CreateWindowExW(0, wc.lpszClassName, L"Riff bridge probe", WS_OVERLAPPED, 0, 0, 1, 1,
            messageOnly ? HWND_MESSAGE : nullptr, nullptr, instance, nullptr);
        if (!window) return 3;
        int result = 4;
        try {
            auto factory = winrt::get_activation_factory<winrt::Windows::Media::SystemMediaTransportControls, ISystemMediaTransportControlsInterop>();
            winrt::Windows::Media::SystemMediaTransportControls controls{nullptr};
            winrt::check_hresult(factory->GetForWindow(window, winrt::guid_of<decltype(controls)>(), winrt::put_abi(controls)));
            controls.IsEnabled(false);
            std::printf("SMTC_ACQUIRED window=%s enabled=%d\n", messageOnly ? "message-only" : "hidden-top-level", controls.IsEnabled());
            result = 0;
        } catch (winrt::hresult_error const& error) {
            std::printf("SMTC_REJECTED window=%s hresult=%08x\n", messageOnly ? "message-only" : "hidden-top-level", unsigned(error.code().value));
        }
        DestroyWindow(window);
        if (result == 0) return 0;
    }
    return 4;
}
int main() {
    std::setbuf(stdout, nullptr);
    winrt::init_apartment(winrt::apartment_type::multi_threaded);
    int result = probe();
    winrt::uninit_apartment();
    return result;
}
