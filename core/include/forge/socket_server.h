#pragma once

#include "forge/task.h"
#include "forge/worker_manager.h"

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <optional>
#include <string>
#include <thread>
#include <vector>

namespace forge {

class SocketServer {
public:
    using SocketHandle = std::intptr_t;

    SocketServer(std::uint16_t port, std::size_t worker_count);
    ~SocketServer();

    void run();
    void stop();

private:
    void accept_loop();
    void client_loop(SocketHandle client);
    void broadcast(const std::string& message);
    static std::optional<std::string> json_string(const std::string& json, const std::string& key);
    static std::optional<std::int64_t> json_integer(const std::string& json, const std::string& key);
    static Task parse_task(const std::string& json);
    static bool send_line(SocketHandle client, const std::string& message);
    static void close_socket(SocketHandle socket);

    std::uint16_t port_;
    std::size_t worker_count_;
    std::atomic<bool> running_{false};
    SocketHandle server_socket_{-1};
    std::thread accept_thread_;
    std::mutex clients_mutex_;
    std::vector<SocketHandle> clients_;
    std::unique_ptr<WorkerManager> workers_;
};

} // namespace forge
