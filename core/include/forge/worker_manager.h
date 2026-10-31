#pragma once

#include "forge/task_queue.h"

#include <functional>
#include <string>
#include <thread>
#include <vector>

namespace forge {

class WorkerManager {
public:
    using EventCallback = std::function<void(const std::string&)>;

    WorkerManager(std::size_t worker_count, EventCallback callback);
    ~WorkerManager();

    void submit(Task task);
    void stop();

private:
    void run(std::size_t worker_index);
    static std::string json_escape(const std::string& value);
    static std::int64_t epoch_millis();

    TaskQueue queue_;
    EventCallback callback_;
    std::vector<std::thread> workers_;
};

} // namespace forge
