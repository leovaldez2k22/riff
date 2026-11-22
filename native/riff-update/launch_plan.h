#pragma once

#include <filesystem>
#include <map>
#include <optional>
#include <string>
#include <string_view>

namespace riff::update {
// One digest-checked helper record (InstallHelperState.kt's format): "kind=<kind>\nformat=1\n" + fields, then
// "sha256=<hex of everything before it>". Field order is the writer's; unknown or repeated keys reject the record.
std::optional<std::map<std::string, std::string>> parse_helper_record(std::string_view record, std::string_view kind);
std::optional<std::map<std::string, std::string>> read_helper_record(const std::filesystem::path& path, std::string_view kind);
std::string sha256_hex(std::string_view body);

struct LaunchSpec {
    std::filesystem::path executable;   // <install root>\versions\<version folder>\Riff.exe
    std::filesystem::path worker;       // the worker launcher beside it, from the same version folder
    std::filesystem::path data_directory; // <data root>\generations\<generation>
    std::string data_generation;
    bool candidate = false;             // true while the helper still waits for this build's health receipt
    std::wstring command_line;          // quoted executable plus the data generation; never a nonce or secret
};

struct LaunchDecision {
    std::optional<LaunchSpec> launch;
    std::string recovery_reason;        // set when there is nothing safe to launch: the helper must recover
};

// Task 11.5 / report F3 step 5: what the bootstrapper may start. The pointer must name either the accepted-install
// receipt's pair or the candidate an unfinished journal is waiting on; both folders must sit directly beneath their
// trusted roots with no reparse point on the way. Anything else asks the helper to recover.
LaunchDecision resolve_launch(const std::filesystem::path& install_root, const std::filesystem::path& data_root,
    const std::filesystem::path& state_directory);
}
