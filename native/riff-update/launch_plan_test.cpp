#include "launch_plan.h"

#include <cstdlib>
#include <fstream>
#include <iostream>
#include <string>

namespace fs = std::filesystem;
using namespace riff::update;

namespace {
int failures = 0;
void expect(bool condition, const char* what) {
    if (!condition) { std::cout << "FAIL: " << what << "\n"; ++failures; }
}

void write_record(const fs::path& file, const std::string& kind, const std::string& fields) {
    const auto body = "kind=" + kind + "\nformat=1\n" + fields;
    std::ofstream out(file, std::ios::binary | std::ios::trunc);
    out << body << "\nsha256=" << sha256_hex(body) << "\n";
}

void touch(const fs::path& file) { std::ofstream out(file, std::ios::binary); out << "x"; }

const std::string previous = "0.40.0-" + std::string(64, 'a');
const std::string candidate = "0.40.1-" + std::string(64, 'b');

struct Layout {
    fs::path root, install, data, state;
    explicit Layout(const fs::path& base) : root(base), install(base / "install"), data(base / "data"), state(base / "state") {
        fs::remove_all(base);
        for (const auto& version : {previous, candidate}) {
            fs::create_directories(install / "versions" / version);
            touch(install / "versions" / version / "Riff.exe");
            touch(install / "versions" / version / "RiffAudioWorker.exe");
        }
        fs::create_directories(data / "generations" / "g000001");
        fs::create_directories(data / "generations" / "g000002");
        fs::create_directories(state);
        write_record(state / "accepted.receipt", "receipt", "transaction=" + std::string(32, '1') + "\nversion=" + previous +
            "\nbinary=" + std::string(64, 'a') + "\ndata=g000001\npublisher=CN=Riff Test\nstarts=1");
        pointer(previous, "g000001");
    }
    void pointer(const std::string& version, const std::string& generation) const {
        write_record(state / "current.pointer", "pointer", "version=" + version + "\ndata=" + generation);
    }
    void journal(const std::string& state_name) const {
        write_record(state / "activation.journal", "journal", "transaction=" + std::string(32, '2') + "\noffer=" + std::string(64, 'c') +
            "\nprevious=" + previous + "\ncandidate=" + candidate + "\npreviousData=g000001\ncandidateData=g000002\nstate=" + state_name);
    }
    LaunchDecision resolve() const { return resolve_launch(install, data, state); }
};
}

int main(int argc, char** argv) {
    if (argc != 2) return 1;
    const fs::path base(argv[1]);

    { Layout layout(base / "accepted");
      const auto decision = layout.resolve();
      expect(decision.launch.has_value(), "the accepted pair launches");
      expect(decision.launch && !decision.launch->candidate, "and is not a candidate");
      expect(decision.launch && decision.launch->executable == layout.install / "versions" / previous / "Riff.exe", "Riff.exe from its version folder");
      expect(decision.launch && decision.launch->worker.parent_path() == decision.launch->executable.parent_path(), "the worker from the same folder");
      expect(decision.launch && decision.launch->command_line.find(L"--riff-data-generation=g000001") != std::wstring::npos, "the data generation on the command line");
      expect(decision.launch && decision.launch->command_line.find(L"nonce") == std::wstring::npos, "no nonce on the command line"); }

    { Layout layout(base / "candidate");
      layout.pointer(candidate, "g000002");
      expect(layout.resolve().recovery_reason == "POINTER_NOT_ACCEPTED", "an unaccepted pointer without a journal recovers");
      layout.journal("HealthPending");
      const auto decision = layout.resolve();
      expect(decision.launch && decision.launch->candidate, "the journal's waiting candidate launches as a candidate");
      layout.journal("Committed");
      expect(layout.resolve().recovery_reason == "POINTER_NOT_ACCEPTED", "a finished journal does not vouch for a pointer");
      layout.journal("Installed");
      expect(!layout.resolve().launch, "a pointer the journal had not yet published does not launch");
      // Pass E, 23 November 2026: a journal without its previous pair recovers instead of throwing out of the launcher.
      write_record(layout.state / "activation.journal", "journal", "transaction=" + std::string(32, '2') + "\ncandidate=" + candidate +
          "\ncandidateData=g000002\nstate=HealthPending");
      try { expect(layout.resolve().recovery_reason == "POINTER_NOT_ACCEPTED", "a journal missing its previous pair recovers"); }
      catch (...) { expect(false, "a journal missing its previous pair must not throw"); } }

    { Layout layout(base / "tampered");
      std::ofstream out(layout.state / "accepted.receipt", std::ios::app); out << "starts=9\n"; out.close();
      expect(layout.resolve().recovery_reason == "NO_ACCEPTED_RECEIPT", "a changed receipt is not trusted");
      fs::remove(layout.state / "accepted.receipt");
      expect(layout.resolve().recovery_reason == "NO_ACCEPTED_RECEIPT", "a missing receipt recovers");
      fs::remove(layout.state / "current.pointer");
      expect(layout.resolve().recovery_reason == "NO_POINTER", "a missing pointer recovers"); }

    { Layout layout(base / "missing");
      fs::remove(layout.install / "versions" / previous / "RiffAudioWorker.exe");
      expect(layout.resolve().recovery_reason == "LAUNCHER_MISSING", "a version folder without its worker recovers");
      fs::remove_all(layout.install / "versions" / previous);
      expect(layout.resolve().recovery_reason == "VERSION_FOLDER_UNSAFE", "a missing version folder recovers"); }

    { Layout layout(base / "junction");
      const auto real = layout.root / "elsewhere";
      fs::create_directories(real);
      fs::remove_all(layout.data / "generations" / "g000001");
      const auto command = "cmd /c mklink /J \"" + (layout.data / "generations" / "g000001").string() + "\" \"" + real.string() + "\" >nul";
      const bool made = std::system(command.c_str()) == 0;
      expect(made, "the test can make a junction");
      expect(layout.resolve().recovery_reason == "DATA_FOLDER_UNSAFE", "a junction in the data path is refused");
      if (made) fs::remove(layout.data / "generations" / "g000001"); }

    { expect(!parse_helper_record("kind=receipt\nformat=1\nversion=x\nversion=y\nsha256=" + sha256_hex("kind=receipt\nformat=1\nversion=x\nversion=y") + "\n", "receipt"),
          "a repeated field rejects the record");
      const std::string body = "kind=pointer\nformat=1\nversion=a\ndata=b";
      expect(!parse_helper_record(body + "\nsha256=" + sha256_hex(body) + "\n", "receipt"), "the wrong kind rejects the record"); }

    fs::remove_all(base);
    if (failures) return 2;
    std::cout << "Launch plan tests passed\n";
    return 0;
}
