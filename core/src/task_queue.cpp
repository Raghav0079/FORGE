#include "forge/task_queue.h"

#include <algorithm>
#include <cstdint>

namespace forge {

namespace {

std::string choose_adaptive_algorithm(const std::deque<Task>& tasks) {
    if (tasks.size() >= 8) {
        return "ROUND_ROBIN";
    }
    if (tasks.empty()) {
        return "FCFS";
    }

    auto min_execution_time = std::max<std::int64_t>(1, tasks.front().execution_time_ms);
    auto max_execution_time = min_execution_time;
    auto min_priority = tasks.front().priority;
    auto max_priority = min_priority;
    for (const auto& task : tasks) {
        const auto execution_time = std::max<std::int64_t>(1, task.execution_time_ms);
        min_execution_time = std::min(min_execution_time, execution_time);
        max_execution_time = std::max(max_execution_time, execution_time);
        min_priority = std::min(min_priority, task.priority);
        max_priority = std::max(max_priority, task.priority);
    }

    if (static_cast<double>(max_execution_time) / min_execution_time >= 4.0) {
        return "SJF";
    }
    if (static_cast<std::int64_t>(max_priority) - min_priority >= 5) {
        return "PRIORITY";
    }
    return "FCFS";
}

} // namespace

void TaskQueue::push(Task task) {
    {
        std::lock_guard lock(mutex_);
        if (stopped_) {
            return;
        }
        task.enqueued_at = std::chrono::steady_clock::now();
        tasks_.push_back(std::move(task));
    }
    condition_.notify_one();
}

std::optional<Task> TaskQueue::wait_and_pop() {
    std::unique_lock lock(mutex_);
    condition_.wait(lock, [this] { return stopped_ || !tasks_.empty(); });
    if (tasks_.empty()) {
        return std::nullopt;
    }

    auto selected = tasks_.begin();
    const auto algorithm = selected->algorithm == "ADAPTIVE"
        ? choose_adaptive_algorithm(tasks_)
        : selected->algorithm;
    if (algorithm == "SJF") {
        selected = std::min_element(tasks_.begin(), tasks_.end(),
            [](const Task& left, const Task& right) {
                return left.execution_time_ms < right.execution_time_ms;
            });
    } else if (algorithm == "PRIORITY") {
        selected = std::max_element(tasks_.begin(), tasks_.end(),
            [](const Task& left, const Task& right) {
                return left.priority < right.priority;
            });
    } else if (algorithm == "ROUND_ROBIN") {
        // FIFO selection plus quantum slicing in WorkerManager.
        selected = tasks_.begin();
    } else {
        selected = tasks_.begin(); // FCFS and unsupported future policies.
    }

    Task task = std::move(*selected);
    tasks_.erase(selected);
    return task;
}

void TaskQueue::stop() {
    {
        std::lock_guard lock(mutex_);
        stopped_ = true;
    }
    condition_.notify_all();
}

} // namespace forge
