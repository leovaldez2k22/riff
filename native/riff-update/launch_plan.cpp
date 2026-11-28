#include "launch_plan.h"
#include "activation_pointer.h"

#define WIN32_LEAN_AND_MEAN
#define NOMINMAX
#include <windows.h>
#include <bcrypt.h>

#include <array>
#include <regex>
#include <set>
#include <vector>

namespace riff::update {
namespace {
constexpr size_t max_record_bytes = 4096;

const std::map<std::string, std::set<std::string>>& allowed_fields() {
    static const std::map<std::string, std::set<std::string>> fields = {
        {"receipt", {"transaction", "version", "binary", "data", "publisher", "starts"}},
        {"journal", {"transaction", "offer", "previous", "candidate", "previousData", "candidateData", "state", "reason"}},
        {"pointer", {"version", "data"}},
    };
    return fields;
}

bool valid_version_folder(const std::string& name) {
    static const std::regex pattern(R"([0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}(-rc[0-9]{1,4})?-[0-9a-f]{64})");
    return std::regex_match(name, pattern);
}

bool valid_generation(const std::string& name) {
    static const std::regex pattern(R"(g[0-9]{6})");
    return std::regex_match(name, pattern);
}

// Every component from the trusted root down to [target] must be a plain directory, not a junction or link.
bool plain_directory_chain(const std::filesystem::path& root, const std::filesystem::path& target) {
    std::error_code error;
    const auto relative = std::filesystem::relative(target, root, error);
    if (error || relative.empty() || relative.native().starts_with(L"..")) return false;
    auto current = root;
    std::vector<std::filesystem::path> chain{root};
    for (const auto& part : relative) { current /= part; chain.push_back(current); }
    for (const auto& step : chain) {
        const auto attributes = GetFileAttributesW(step.c_str());
        if (attributes == INVALID_FILE_ATTRIBUTES || !(attributes & FILE_ATTRIBUTE_DIRECTORY) ||
            (attributes & FILE_ATTRIBUTE_REPARSE_POINT)) return false;
    }
    return true;
}

bool plain_file(const std::filesystem::path& file) {
    const auto attributes = GetFileAttributesW(file.c_str());
    return attributes != INVALID_FILE_ATTRIBUTES && !(attributes & (FILE_ATTRIBUTE_DIRECTORY | FILE_ATTRIBUTE_REPARSE_POINT));
}

LaunchDecision recover(std::string reason) { return LaunchDecision{std::nullopt, std::move(reason)}; }
}

std::string sha256_hex(std::string_view body) {
    BCRYPT_ALG_HANDLE algorithm = nullptr;
    if (BCryptOpenAlgorithmProvider(&algorithm, BCRYPT_SHA256_ALGORITHM, nullptr, 0) < 0) return {};
    std::array<UCHAR, 32> digest{};
    BCRYPT_HASH_HANDLE hash = nullptr;
    auto result = BCryptCreateHash(algorithm, &hash, nullptr, 0, nullptr, 0, 0);
    if (result >= 0) {
        result = BCryptHashData(hash, reinterpret_cast<PUCHAR>(const_cast<char*>(body.data())), static_cast<ULONG>(body.size()), 0);
        if (result >= 0) result = BCryptFinishHash(hash, digest.data(), static_cast<ULONG>(digest.size()), 0);
        BCryptDestroyHash(hash);
    }
    BCryptCloseAlgorithmProvider(algorithm, 0);
    if (result < 0) return {};
    constexpr char hex[] = "0123456789abcdef";
    std::string encoded;
    for (auto byte : digest) { encoded += hex[byte >> 4]; encoded += hex[byte & 0xf]; }
    return encoded;
}

std::optional<std::map<std::string, std::string>> parse_helper_record(std::string_view record, std::string_view kind) {
    const auto allowed = allowed_fields().find(std::string(kind));
    if (allowed == allowed_fields().end() || record.size() > max_record_bytes || !record.ends_with('\n')) return std::nullopt;
    const auto hash_at = record.rfind("\nsha256=");
    if (hash_at == record.npos) return std::nullopt;
    const auto body = record.substr(0, hash_at);
    const auto digest = record.substr(hash_at + 8, record.size() - hash_at - 9);
    if (digest.size() != 64 || sha256_hex(body) != digest) return std::nullopt;

    std::map<std::string, std::string> fields;
    size_t start = 0;
    int line = 0;
    while (start <= body.size()) {
        auto end = body.find('\n', start);
        if (end == body.npos) end = body.size();
        const auto text = body.substr(start, end - start);
        const auto equals = text.find('=');
        if (equals == text.npos || equals == 0) return std::nullopt;
        const std::string key(text.substr(0, equals)), value(text.substr(equals + 1));
        if (line == 0 && (key != "kind" || value != kind)) return std::nullopt;
        if (line == 1 && (key != "format" || value != "1")) return std::nullopt;
        if (line >= 2) {
            if (!allowed->second.contains(key) || fields.contains(key)) return std::nullopt;
            fields.emplace(key, value);
        }
        ++line;
        if (end == body.size()) break;
        start = end + 1;
    }
    if (line < 3) return std::nullopt;
    return fields;
}

std::optional<std::map<std::string, std::string>> read_helper_record(const std::filesystem::path& path, std::string_view kind) {
    const auto file = CreateFileW(path.c_str(), GENERIC_READ, FILE_SHARE_READ | FILE_SHARE_DELETE, nullptr, OPEN_EXISTING,
        FILE_FLAG_OPEN_REPARSE_POINT, nullptr);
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
    return parse_helper_record(std::string_view(buffer.data(), count), kind);
}

LaunchDecision resolve_launch(const std::filesystem::path& install_root, const std::filesystem::path& data_root,
    const std::filesystem::path& state_directory) {
    const auto pointer = read_activation_pointer(state_directory / L"current.pointer");
    if (!pointer) return recover("NO_POINTER");
    const auto receipt = read_helper_record(state_directory / L"accepted.receipt", "receipt");
    if (!receipt) return recover("NO_ACCEPTED_RECEIPT");
    const auto& accepted = *receipt;
    if (!accepted.contains("version") || !accepted.contains("data") || !valid_version_folder(accepted.at("version")) ||
        !valid_generation(accepted.at("data"))) return recover("RECEIPT_INVALID");

    bool candidate = false;
    if (pointer->version_directory != accepted.at("version") || pointer->data_generation != accepted.at("data")) {
        // Only the candidate an unfinished activation published may run before it is accepted.
        const auto journal = read_helper_record(state_directory / L"activation.journal", "journal");
        // Every field read below must be present: map::at on a missing one would throw out of the launcher.
        if (!journal) return recover("POINTER_NOT_ACCEPTED");
        for (const auto* field : {"state", "candidate", "candidateData", "previous", "previousData"})
            if (!journal->contains(field)) return recover("POINTER_NOT_ACCEPTED");
        const auto& state = journal->at("state");
        if ((state != "PointerPublished" && state != "HealthPending") || journal->at("candidate") != pointer->version_directory ||
            journal->at("candidateData") != pointer->data_generation || journal->at("previous") != accepted.at("version") ||
            journal->at("previousData") != accepted.at("data")) return recover("POINTER_NOT_ACCEPTED");
        candidate = true;
    }

    const auto versions = install_root / L"versions";
    const auto generations = data_root / L"generations";
    const auto version_directory = versions / std::filesystem::path(pointer->version_directory);
    const auto data_directory = generations / std::filesystem::path(pointer->data_generation);
    if (!plain_directory_chain(install_root, version_directory)) return recover("VERSION_FOLDER_UNSAFE");
    if (!plain_directory_chain(data_root, data_directory)) return recover("DATA_FOLDER_UNSAFE");
    const auto executable = version_directory / L"Riff.exe";
    const auto worker = version_directory / L"RiffAudioWorker.exe";
    if (!plain_file(executable) || !plain_file(worker)) return recover("LAUNCHER_MISSING");

    LaunchSpec spec;
    spec.executable = executable;
    spec.worker = worker;
    spec.data_directory = data_directory;
    spec.data_generation = pointer->data_generation;
    spec.candidate = candidate;
    spec.command_line = L"\"" + executable.native() + L"\" --riff-data-generation=" +
        std::wstring(pointer->data_generation.begin(), pointer->data_generation.end());
    return LaunchDecision{spec, {}};
}
}
