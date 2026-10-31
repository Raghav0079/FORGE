#include "forge/socket_server.h"

#include <algorithm>
#include <cstring>
#include <iostream>
#include <regex>
#include <sstream>
#include <stdexcept>

#ifdef _WIN32
#include <winsock2.h>
#include <ws2tcpip.h>
#else
#include <arpa/inet.h>
#include <netinet/in.h>
#include <sys/socket.h>
#include <unistd.h>
#endif

namespace forge {

namespace {
constexpr SocketServer::SocketHandle invalid_socket = -1;
}

SocketServer::SocketServer(std::uint16_t port, std::size_t worker_count)
    : port_(port), worker_count_(worker_count),
      workers_(std::make_unique<WorkerManager>(worker_count,
          [this](const std::string& event) { broadcast(event); })) {}

SocketServer::~SocketServer() {
    stop();
}

void SocketServer::run() {
#ifdef _WIN32
    WSADATA data{};
    WSAStartup(MAKEWORD(2, 2), &data);
#endif
    server_socket_ = static_cast<SocketHandle>(::socket(AF_INET, SOCK_STREAM, 0));
    if (server_socket_ == invalid_socket) {
        throw std::runtime_error("Unable to create TCP socket");
    }

    int reuse = 1;
    setsockopt(static_cast<int>(server_socket_), SOL_SOCKET, SO_REUSEADDR,
               reinterpret_cast<const char*>(&reuse), sizeof(reuse));
    sockaddr_in address{};
    address.sin_family = AF_INET;
    address.sin_addr.s_addr = htonl(INADDR_ANY);
    address.sin_port = htons(port_);
    if (::bind(static_cast<int>(server_socket_), reinterpret_cast<sockaddr*>(&address),
               sizeof(address)) < 0 ||
        ::listen(static_cast<int>(server_socket_), 16) < 0) {
        close_socket(server_socket_);
        throw std::runtime_error("Unable to bind/listen on port " + std::to_string(port_));
    }

    running_ = true;
    std::cout << "FORGE C++ core listening on port " << port_ << "\n";
    accept_thread_ = std::thread(&SocketServer::accept_loop, this);
    accept_thread_.join();
}

void SocketServer::stop() {
    if (!running_.exchange(false)) {
        return;
    }
    close_socket(server_socket_);
    if (accept_thread_.joinable()) {
        accept_thread_.join();
    }
    {
        std::lock_guard lock(clients_mutex_);
        for (const auto client : clients_) {
            close_socket(client);
        }
        clients_.clear();
    }
    if (workers_) {
        workers_->stop();
    }
#ifdef _WIN32
    WSACleanup();
#endif
}

void SocketServer::accept_loop() {
    while (running_) {
        sockaddr_in client_address{};
        int length = sizeof(client_address);
        const auto client = static_cast<SocketHandle>(
            ::accept(static_cast<int>(server_socket_),
                     reinterpret_cast<sockaddr*>(&client_address), &length));
        if (client == invalid_socket) {
            continue;
        }
        {
            std::lock_guard lock(clients_mutex_);
            clients_.push_back(client);
        }
        std::thread(&SocketServer::client_loop, this, client).detach();
    }
}

void SocketServer::client_loop(SocketHandle client) {
    std::string buffer;
    char chunk[4096];
    while (running_) {
        const auto read = ::recv(static_cast<int>(client), chunk, sizeof(chunk), 0);
        if (read <= 0) {
            break;
        }
        buffer.append(chunk, static_cast<std::size_t>(read));
        std::size_t newline;
        while ((newline = buffer.find('\n')) != std::string::npos) {
            std::string line = buffer.substr(0, newline);
            buffer.erase(0, newline + 1);
            if (line.find("\"type\":\"SUBMIT_TASK\"") != std::string::npos) {
                workers_->submit(parse_task(line));
            } else if (line.find("\"type\":\"HEARTBEAT\"") != std::string::npos) {
                send_line(client, "{\"event\":\"HEARTBEAT_ACK\"}");
            }
        }
    }
    close_socket(client);
    std::lock_guard lock(clients_mutex_);
    clients_.erase(std::remove(clients_.begin(), clients_.end(), client), clients_.end());
}

void SocketServer::broadcast(const std::string& message) {
    std::lock_guard lock(clients_mutex_);
    for (auto it = clients_.begin(); it != clients_.end();) {
        if (!send_line(*it, message)) {
            close_socket(*it);
            it = clients_.erase(it);
        } else {
            ++it;
        }
    }
}

bool SocketServer::send_line(SocketHandle client, const std::string& message) {
    const std::string wire = message + "\n";
    const auto sent = ::send(static_cast<int>(client), wire.data(),
                             static_cast<int>(wire.size()), 0);
    return sent == static_cast<int>(wire.size());
}

std::optional<std::string> SocketServer::json_string(const std::string& json, const std::string& key) {
    const std::regex pattern("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"");
    std::smatch match;
    return std::regex_search(json, match, pattern)
        ? std::optional<std::string>(match[1].str()) : std::nullopt;
}

std::optional<std::int64_t> SocketServer::json_integer(const std::string& json, const std::string& key) {
    const std::regex pattern("\"" + key + "\"\\s*:\\s*(-?[0-9]+)");
    std::smatch match;
    if (!std::regex_search(json, match, pattern)) {
        return std::nullopt;
    }
    return std::stoll(match[1].str());
}

Task SocketServer::parse_task(const std::string& json) {
    Task task;
    task.task_id = json_string(json, "task_id").value_or("");
    task.priority = static_cast<int>(json_integer(json, "priority").value_or(5));
    task.execution_time_ms = json_integer(json, "execution_time_ms").value_or(1);
    task.algorithm = json_string(json, "algorithm").value_or("FCFS");
    task.quantum_ms = json_integer(json, "quantum_ms").value_or(500);
    if (task.task_id.empty()) {
        throw std::invalid_argument("SUBMIT_TASK requires task_id");
    }
    return task;
}

void SocketServer::close_socket(SocketHandle socket) {
    if (socket == invalid_socket) {
        return;
    }
#ifdef _WIN32
    ::closesocket(static_cast<SOCKET>(socket));
#else
    ::close(static_cast<int>(socket));
#endif
}

} // namespace forge
