#include "activation_pointer.h"

#define WIN32_LEAN_AND_MEAN
#define NOMINMAX
#include <windows.h>
#include <bcrypt.h>

#include <algorithm>
#include <array>
#include <regex>

namespace riff::update {
namespace {
constexpr size_t max_record_bytes = 4096;
constexpr std::string_view header = "kind=pointer\nformat=1\nversion=";

std::string hash_body(std::string_view body) {
    BCRYPT_ALG_HANDLE algorithm = nullptr;
    if (BCryptOpenAlgorithmProvider(&algorithm, BCRYPT_SHA256_ALGORITHM, nullptr, 0) < 0) return {};
    std::array<UCHAR, 32> digest{};
    BCRYPT_HASH_HANDLE hash = nullptr;
    auto result = BCryptCreateHash(algorithm, &hash, nullptr, 0, nullptr, 0, 0);
    if (result >= 0) {
        result = BCryptHashData(hash, reinterpret_cast<PUCHAR>(const_cast<char*>(body.data())),
            static_cast<ULONG>(body.size()), 0);
        if (result >= 0) result = BCryptFinishHash(hash, digest.data(), static_cast<ULONG>(digest.size()), 0);
        BCryptDestroyHash(hash);
    }
    BCryptCloseAlgorithmProvider(algorithm, 0);
    if (result < 0) return {};

    constexpr char hex[] = "0123456789abcdef";
    std::string encoded;
    encoded.reserve(digest.size() * 2);
    for (auto byte : digest) {
        encoded += hex[byte >> 4];
        encoded += hex[byte & 0xf];
    }
    return encoded;
}
}

std::optional<ActivationPointer> parse_activation_pointer(std::string_view record) {
    if (record.size() > max_record_bytes || !record.starts_with(header) || !record.ends_with('\n')) {
        return std::nullopt;
    }
    const auto data_at = record.find("\ndata=", header.size());
    const auto hash_at = record.find("\nsha256=", header.size());
    if (data_at == record.npos || hash_at == record.npos || hash_at < data_at + 6) return std::nullopt;

    const auto version = record.substr(header.size(), data_at - header.size());
    const auto generation = record.substr(data_at + 6, hash_at - data_at - 6);
    static const std::regex version_pattern(R"([0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}(-rc[0-9]{1,4})?-[0-9a-f]{64})");
    static const std::regex generation_pattern(R"(g[0-9]{6})");
    if (!std::regex_match(version.begin(), version.end(), version_pattern) ||
        !std::regex_match(generation.begin(), generation.end(), generation_pattern)) {
        return std::nullopt;
    }

    const auto digest = record.substr(hash_at + 8, record.size() - hash_at - 9);
    if (digest.size() != 64 || hash_body(record.substr(0, hash_at)) != digest) return std::nullopt;
    return ActivationPointer{std::string(version), std::string(generation)};
}

std::optional<ActivationPointer> read_activation_pointer(const std::filesystem::path& path) {
    const auto file = CreateFileW(path.c_str(), GENERIC_READ, FILE_SHARE_READ | FILE_SHARE_DELETE,
        nullptr, OPEN_EXISTING, FILE_FLAG_OPEN_REPARSE_POINT, nullptr);
    if (file == INVALID_HANDLE_VALUE) return std::nullopt;

    FILE_ATTRIBUTE_TAG_INFO info{};
    std::array<char, max_record_bytes + 1> buffer{};
    DWORD count = 0;
    const bool read = GetFileType(file) == FILE_TYPE_DISK &&
        GetFileInformationByHandleEx(file, FileAttributeTagInfo, &info, sizeof(info)) &&
        !(info.FileAttributes & (FILE_ATTRIBUTE_REPARSE_POINT | FILE_ATTRIBUTE_DIRECTORY)) &&
        ReadFile(file, buffer.data(), static_cast<DWORD>(buffer.size()), &count, nullptr);
    CloseHandle(file);
    if (!read) return std::nullopt;
    return parse_activation_pointer(std::string_view(buffer.data(), count));
}
}
