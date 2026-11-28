#pragma once

#include <filesystem>
#include <optional>
#include <string>
#include <string_view>

namespace riff::update {
struct ActivationPointer {
    std::string version_directory;
    std::string data_generation;
};

// Accepts the canonical, digest-checked record written by InstallHelperState.kt.
std::optional<ActivationPointer> parse_activation_pointer(std::string_view record);

// Reads one bounded snapshot of current.pointer. An absent or invalid record has no launch target.
std::optional<ActivationPointer> read_activation_pointer(const std::filesystem::path& path);
}
