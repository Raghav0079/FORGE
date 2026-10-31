#include "forge/worker_manager.h"

#include <algorithm>
#include <chrono>
#include <iomanip>
#include <sstream>

namespace forge {

WorkerManager::WorkerManager(std::size_t worker_count, EventCallback callback)
    : callback_(std::move(callback)) {
    worker_count = std::max<std::size_t>(1, worker_count);
    for (std::size_t i = 0; i < worker_count; ++i) {
        workers_.emplace_back(&WorkerManager::run, this, i);
    }
}

WorkerManager::~WorkerManager() {
    stop();
}

void WorkerManager::submit(Task task) {
    queue_.push(std::move(task));
}

void WorkerManager::stop() {
    queue_.stop();
    for (auto& worker : workers_) {
        if (worker.joinable()) {
            worker.join();
        }
    }
    workers_.clear();
}

std::int64_t WorkerManager::epoch_millis() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::system_clock::now().time_since_epoch()).count();
}

std::string WorkerManager::json_escape(const std::string& value) {
    std::string result;
    for (const char character : value) {
        if (character == '"' || character == '\\') {
            result.push_back('\\');
        }
        result.push_back(character);
    }
    return result;
}

void WorkerManager::run(std::size_t worker_index) {
    while (auto task = queue_.wait_and_pop()) {
        const auto start = epoch_millis();
        const auto waiting = std::chrono::duration_cast<std::chrono::milliseconds>(
            std::chrono::steady_clock::now() - task->enqueued_at).count();

        std::ostringstream dispatched;
        dispatched << "{\"event\":\"TASK_DISPATCHED\",\"task_id\":\""
                   << json_escape(task->task_id) << "\",\"worker_id\":\"cpp-worker-"
                   << worker_index << "\",\"start_time_ms\":" << start << "}";
        callback_(dispatched.str());

        const auto quantum = task->algorithm == "ROUND_ROBIN"
            ? std::max<std::int64_t>(1, task->quantum_ms)
            : task->execution_time_ms;
        auto remaining = std::max<std::int64_t>(1, task->execution_time_ms);
        while (remaining > 0) {
            const auto slice = std::min(remaining, quantum);
            std::this_thread::sleep_for(std::chrono::milliseconds(slice));
            remaining -= slice;
        }

        const auto end = epoch_millis();
        const auto duration = std::max<std::int64_t>(0, end - start);
        std::ostringstream completed;
        completed << "{\"event\":\"TASK_COMPLETED\",\"task_id\":\""
                  << json_escape(task->task_id) << "\",\"worker_id\":\"cpp-worker-"
                  << worker_index << "\",\"start_time_ms\":" << start
                  << ",\"end_time_ms\":" << end
                  << ",\"duration_ms\":" << duration
                  << ",\"waiting_time_ms\":" << waiting
                  << ",\"turnaround_time_ms\":" << waiting + duration << "}";
        callback_(completed.str());

        std::ostringstream metrics;
        metrics << "{\"event\":\"METRICS_UPDATE\",\"task_id\":\""
                << json_escape(task->task_id) << "\",\"waiting_time_ms\":" << waiting
                << ",\"turnaround_time_ms\":" << waiting + duration
                << ",\"duration_ms\":" << duration << "}";
        callback_(metrics.str());
    }
}

} // namespace forge
