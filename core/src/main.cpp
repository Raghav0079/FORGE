#include "forge/socket_server.h"

#include <csignal>
#include <cstdlib>
#include <iostream>
#include <memory>

namespace {
std::unique_ptr<forge::SocketServer> server;

void handle_signal(int) {
    if (server) {
        server->stop();
    }
}
}

int main(int argc, char** argv) {
    const auto port = static_cast<std::uint16_t>(
        argc > 1 ? std::strtoul(argv[1], nullptr, 10) : 9090);
    const auto workers = static_cast<std::size_t>(
        argc > 2 ? std::strtoul(argv[2], nullptr, 10) : 4);
    server = std::make_unique<forge::SocketServer>(port, workers);
    std::signal(SIGINT, handle_signal);
    std::signal(SIGTERM, handle_signal);
    try {
        server->run();
    } catch (const std::exception& exception) {
        std::cerr << exception.what() << "\n";
        return 1;
    }
    return 0;
}
