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
        task->remaining_time_ms = task->remaining_time_ms > 0
            ? task->remaining_time_ms
            : std::max<std::int64_t>(1, task->execution_time_ms);
        const auto dispatch_time = std::chrono::steady_clock::now();
        const auto waiting = std::max<std::int64_t>(0,
            std::chrono::duration_cast<std::chrono::milliseconds>(
                dispatch_time - task->enqueued_at).count());
        task->waiting_time_ms += waiting;
        if (!task->started) {
            task->started = true;
            task->first_start_time_ms = epoch_millis();
            task->response_time_ms = waiting;
        }

        std::ostringstream dispatched;
        dispatched << "{\"event\":\"TASK_DISPATCHED\",\"task_id\":\""
                  << json_escape(task->task_id) << "\",\"worker_id\":\"cpp-worker-"
                  << worker_index << "\",\"start_time_ms\":" << epoch_millis()
                  << ",\"response_time_ms\":" << task->response_time_ms
                  << ",\"preemption_count\":" << task->preemption_count << "}";
        callback_(dispatched.str());

        const auto base_quantum = std::max<std::int64_t>(1, task->quantum_ms);
        std::int64_t quantum = task->remaining_time_ms;
        if (task->algorithm == "ROUND_ROBIN") {
            quantum = base_quantum;
        } else if (task->algorithm == "MULTILEVEL_FEEDBACK_QUEUE") {
            quantum = base_quantum * (std::int64_t{1} << std::min(task->queue_level, 2));
        } else if (task->algorithm == "SRTF") {
            quantum = 1;
        }

        const auto slice = std::min(task->remaining_time_ms, quantum);
        const auto execution_start = std::chrono::steady_clock::now();
        std::this_thread::sleep_for(std::chrono::milliseconds(slice));
        const auto execution_end = std::chrono::steady_clock::now();
        task->executed_time_ms += std::max<std::int64_t>(1,
            std::chrono::duration_cast<std::chrono::milliseconds>(
                execution_end - execution_start).count());
        task->remaining_time_ms -= slice;

        if (task->remaining_time_ms > 0) {
            if (task->algorithm == "SRTF") {
                if (queue_.has_shorter_srtf_task(task->remaining_time_ms)) {
                   ++task->preemption_count;
                }
                queue_.push(std::move(*task));
                continue;
            }
            if (task->algorithm == "ROUND_ROBIN") {
                queue_.push(std::move(*task));
                continue;
            }
            if (task->algorithm == "MULTILEVEL_FEEDBACK_QUEUE") {
                task->queue_level = std::min(task->queue_level + 1, 2);
                queue_.push(std::move(*task));
                continue;
            }
        }

        const auto end = epoch_millis();
        const auto duration = task->executed_time_ms;
        const auto turnaround = task->waiting_time_ms + duration;
        std::ostringstream completed;
        completed << "{\"event\":\"TASK_COMPLETED\",\"task_id\":\""
                  << json_escape(task->task_id) << "\",\"worker_id\":\"cpp-worker-"
                  << worker_index << "\",\"start_time_ms\":" << task->first_start_time_ms
                  << ",\"end_time_ms\":" << end
                  << ",\"duration_ms\":" << duration
                  << ",\"waiting_time_ms\":" << task->waiting_time_ms
                  << ",\"response_time_ms\":" << task->response_time_ms
                  << ",\"turnaround_time_ms\":" << turnaround
                  << ",\"preemption_count\":" << task->preemption_count << "}";
        callback_(completed.str());

        std::ostringstream metrics;
        metrics << "{\"event\":\"METRICS_UPDATE\",\"task_id\":\""
                << json_escape(task->task_id) << "\",\"waiting_time_ms\":" << task->waiting_time_ms
                << ",\"turnaround_time_ms\":" << turnaround
                << ",\"duration_ms\":" << duration << "}";
        callback_(metrics.str());
    }
}

} // namespace forge
