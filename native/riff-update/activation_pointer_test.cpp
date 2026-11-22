#include "activation_pointer.h"

#include <fstream>
#include <iostream>

using riff::update::parse_activation_pointer;
using riff::update::read_activation_pointer;

int main(int argc, char** argv) {
    if (argc != 2) return 1;
    const std::filesystem::path fixture(argv[1]);
    const std::string valid = "kind=pointer\nformat=1\nversion=0.40.0-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\ndata=g000042\nsha256=fc9df07ac9fc3637afa5118f5aaf5f656dbfa8e573799e8ae5a20ebd69981119\n";
    const auto version = "0.40.0-" + std::string(64, 'a');
    const auto parsed = parse_activation_pointer(valid);
    if (!parsed || parsed->version_directory != version || parsed->data_generation != "g000042") return 2;

    auto tampered = valid;
    tampered.replace(tampered.find("g000042"), 7, "g000043");
    auto traversal = valid;
    traversal.insert(traversal.find(version), "../");
    auto duplicate = valid;
    duplicate.insert(duplicate.find("sha256"), "data=g000042\n");
    if (parse_activation_pointer(tampered) || parse_activation_pointer(traversal) ||
        parse_activation_pointer(duplicate) || parse_activation_pointer(valid + "\n") ||
        parse_activation_pointer(valid.substr(0, valid.size() - 1)) ||
        parse_activation_pointer(valid + std::string(4096, 'x'))) return 3;

    {
        std::ofstream file(fixture, std::ios::binary | std::ios::trunc);
        file << valid;
        if (!file) return 4;
    }
    const auto from_file = read_activation_pointer(fixture);
    if (!from_file || from_file->version_directory != version || from_file->data_generation != "g000042") return 5;
    std::cout << "Activation pointer fixture passed\n";
    return 0;
}
